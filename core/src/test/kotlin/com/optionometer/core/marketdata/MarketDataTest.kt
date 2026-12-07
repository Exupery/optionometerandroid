package com.optionometer.core.marketdata

import com.optionometer.core.assertThrowsSuspend
import com.optionometer.core.model.Side
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Instant
import java.time.LocalDate

private const val CHAIN_JSON = """
{
  "s": "ok",
  "optionSymbol": ["SPY261218P00690000", "SPY261218P00695000", "SPY261218C00705000"],
  "underlying": ["SPY", "SPY", "SPY"],
  "expiration": [1797627600, 1797627600, 1797627600],
  "side": ["put", "put", "call"],
  "strike": [690, 695, 705],
  "dte": [11, 11, 11],
  "bid": [1.85, null, 2.10],
  "ask": [1.88, 2.40, 2.14],
  "underlyingPrice": [700.25, 700.25, 700.25],
  "iv": [0.171, 0.165, null],
  "delta": [-0.31, -0.40, 0.42]
}
"""

class MarketDataParserTest {

    @Test
    fun `parses chain columns`() {
        val data = MarketDataParser.parseChain(CHAIN_JSON, "SPY")
        assertEquals(700.25, data.underlyingPrice)
        // The call has no IV and is dropped.
        assertEquals(2, data.options.size)
        val first = data.options[0]
        assertEquals(Side.PUT, first.side)
        assertEquals(690.0, first.strike)
        assertEquals(1.85, first.bid)
        assertEquals(1.88, first.ask)
        assertEquals(0.171, first.impliedVolatility)
        assertEquals(Instant.ofEpochSecond(1797627600), first.expiration)
        assertEquals("SPY", first.underlying)
        // Missing bid becomes 0 (not sellable).
        assertEquals(0.0, data.options[1].bid)
    }

    @Test
    fun `parses expirations`() {
        val dates = MarketDataParser.parseExpirations(
            """{"s":"ok","expirations":["2026-12-11","2026-12-09","2026-12-18"],"updated":1765130000}""",
        )
        assertEquals(listOf(LocalDate.of(2026, 12, 9), LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 18)), dates)
    }

    @Test
    fun `no data and errors`() {
        val noData = assertThrows<MarketDataException> { MarketDataParser.parseChain("""{"s":"no_data"}""", "SPY") }
        assertEquals(MarketDataException.Kind.NO_DATA, noData.kind)
        val error = assertThrows<MarketDataException> {
            MarketDataParser.parseExpirations("""{"s":"error","errmsg":"Invalid symbol"}""")
        }
        assertEquals(MarketDataException.Kind.API_ERROR, error.kind)
        assertEquals("Invalid symbol", error.message)
        val garbage = assertThrows<MarketDataException> { MarketDataParser.parseChain("<html>", "SPY") }
        assertEquals(MarketDataException.Kind.BAD_RESPONSE, garbage.kind)
    }
}

class MarketDataClientTest {

    private lateinit var server: MockWebServer
    private val rateLimits = mutableListOf<RateLimit>()

    @BeforeEach
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @AfterEach
    fun tearDown() {
        server.close()
    }

    private fun client(token: String = "test-token") =
        MarketDataClient(token, baseUrl = server.url("/"), onRateLimit = { rateLimits += it })

    private fun response(code: Int, body: String, remaining: Int? = null): MockResponse {
        val builder = MockResponse.Builder().code(code).body(body)
        if (remaining != null) builder.addHeader("X-Api-Ratelimit-Remaining", remaining.toString())
        return builder.build()
    }

    @Test
    fun `chain request uses the expected query, token and reports the rate limit`() = runTest {
        server.enqueue(response(200, CHAIN_JSON, remaining = 9876))
        val data = client().optionChain(
            ChainQuery("spy", LocalDate.of(2026, 12, 18), side = Side.PUT, outOfTheMoneyOnly = true, strikeLimit = 100),
        )
        assertEquals(2, data.options.size)

        val request = server.takeRequest()
        assertEquals("/v1/options/chain/SPY/", request.url.encodedPath)
        assertEquals("2026-12-18", request.url.queryParameter("expiration"))
        assertEquals("put", request.url.queryParameter("side"))
        assertEquals("otm", request.url.queryParameter("range"))
        assertEquals("100", request.url.queryParameter("strikeLimit"))
        assertNull(request.url.queryParameter("strike"))
        assertEquals("Bearer test-token", request.headers["Authorization"])
        assertEquals(listOf(RateLimit(9876, null)), rateLimits)
    }

    @Test
    fun `strike ranges`() {
        val client = client()
        val date = LocalDate.of(2026, 12, 18)
        assertEquals("650-697.5", client.chainUrl(ChainQuery("SPY", date, minStrike = 650.0, maxStrike = 697.5)).queryParameter("strike"))
        assertEquals(">=650", client.chainUrl(ChainQuery("SPY", date, minStrike = 650.0)).queryParameter("strike"))
        assertEquals("<=700", client.chainUrl(ChainQuery("SPY", date, maxStrike = 700.0)).queryParameter("strike"))
    }

    @Test
    fun `expirations request`() = runTest {
        server.enqueue(response(203, """{"s":"ok","expirations":["2026-12-11"]}"""))
        assertEquals(listOf(LocalDate.of(2026, 12, 11)), client().expirations("qqq"))
        assertEquals("/v1/options/expirations/QQQ/", server.takeRequest().url.encodedPath)
    }

    @Test
    fun `http errors map to readable exceptions`() = runTest {
        server.enqueue(response(401, """{"s":"error","errmsg":"Invalid token"}"""))
        server.enqueue(response(429, """{"s":"error","errmsg":"Daily limit exceeded"}""", remaining = 0))
        server.enqueue(response(404, """{"s":"no_data"}"""))
        server.enqueue(response(500, "oops"))

        val unauthorized = assertThrowsSuspend<MarketDataException> { client().expirations("SPY") }
        assertEquals(MarketDataException.Kind.UNAUTHORIZED, unauthorized.kind)
        assertEquals("Market Data rejected the request (401): Invalid token", unauthorized.message)

        val limited = assertThrowsSuspend<MarketDataException> { client().expirations("SPY") }
        assertEquals(MarketDataException.Kind.RATE_LIMITED, limited.kind)
        assertEquals(listOf(RateLimit(0, null)), rateLimits)

        val noData = assertThrowsSuspend<MarketDataException> { client().expirations("SPY") }
        assertEquals(MarketDataException.Kind.NO_DATA, noData.kind)

        val serverError = assertThrowsSuspend<MarketDataException> { client().expirations("SPY") }
        assertEquals(MarketDataException.Kind.API_ERROR, serverError.kind)
        assertEquals("Market Data error (500)", serverError.message)
    }

    @Test
    fun `missing token fails without a request`() = runTest {
        val error = assertThrowsSuspend<MarketDataException> { client(token = " ").expirations("SPY") }
        assertEquals(MarketDataException.Kind.UNAUTHORIZED, error.kind)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `network failures`() = runTest {
        val url = server.url("/")
        server.close()
        val client = MarketDataClient("token", baseUrl = url)
        val error = assertThrowsSuspend<MarketDataException> { client.expirations("SPY") }
        assertEquals(MarketDataException.Kind.NETWORK, error.kind)
    }
}
