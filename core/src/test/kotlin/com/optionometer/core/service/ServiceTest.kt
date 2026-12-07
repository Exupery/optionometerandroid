package com.optionometer.core.service

import com.optionometer.core.TEST_EXPIRATION
import com.optionometer.core.TEST_EXPIRATION_DATE
import com.optionometer.core.assertThrowsSuspend
import com.optionometer.core.call
import com.optionometer.core.marketdata.ChainData
import com.optionometer.core.marketdata.ChainQuery
import com.optionometer.core.marketdata.MarketDataApi
import com.optionometer.core.marketdata.MarketDataException
import com.optionometer.core.model.OptionContract
import com.optionometer.core.model.Side
import com.optionometer.core.put
import com.optionometer.core.strategy.BullPutSpreadStrategy
import com.optionometer.core.strategy.ScreenCriteria
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs

/** Emulates Market Data's chain filtering over a fixed universe of options. */
private class FakeMarketDataApi(
    private val spot: Double,
    private val universe: List<OptionContract>,
    private val expirations: List<LocalDate> = listOf(TEST_EXPIRATION_DATE),
    private val noDataForRanges: Boolean = false,
) : MarketDataApi {
    val chainQueries = mutableListOf<ChainQuery>()
    var expirationCalls = 0

    override suspend fun expirations(symbol: String): List<LocalDate> {
        expirationCalls++
        if (symbol == "NOPE") throw MarketDataException(MarketDataException.Kind.NO_DATA, "No data returned")
        return expirations
    }

    override suspend fun optionChain(query: ChainQuery): ChainData {
        chainQueries += query
        if (noDataForRanges && (query.minStrike != null || query.maxStrike != null)) {
            throw MarketDataException(MarketDataException.Kind.NO_DATA, "No data returned")
        }
        var options = universe.filter { query.side == null || it.side == query.side }
        if (query.outOfTheMoneyOnly) {
            options = options.filter { (it.side == Side.PUT && it.strike < spot) || (it.side == Side.CALL && it.strike > spot) }
        }
        query.minStrike?.let { min -> options = options.filter { it.strike >= min } }
        query.maxStrike?.let { max -> options = options.filter { it.strike <= max } }
        query.strikeLimit?.let { limit ->
            options = options.groupBy { it.side }.values.flatMap { side -> side.sortedBy { abs(it.strike - spot) }.take(limit) }
        }
        if (options.isEmpty()) throw MarketDataException(MarketDataException.Kind.NO_DATA, "No data returned")
        return ChainData(query.symbol, spot, options)
    }
}

private fun clockAt(instant: Instant): Clock = Clock.fixed(instant, ZoneOffset.UTC)

private val FOURTEEN_DAYS_OUT = TEST_EXPIRATION.minus(Duration.ofDays(14))

class ExpirationResolverTest {

    private val dates = listOf(LocalDate.of(2026, 12, 4), LocalDate.of(2026, 12, 9), LocalDate.of(2026, 12, 11))

    @Test
    fun `uses the requested date when options expire on it`() = runTest {
        val resolver = ExpirationResolver(FakeMarketDataApi(700.0, emptyList(), dates), clockAt(Instant.parse("2026-12-07T15:00:00Z")))
        val resolved = resolver.resolve("SPY", LocalDate.of(2026, 12, 9))
        assertEquals(LocalDate.of(2026, 12, 9), resolved.actual)
        assertFalse(resolved.isSubstitute)
    }

    @Test
    fun `falls forward to the next expiration`() = runTest {
        val resolver = ExpirationResolver(FakeMarketDataApi(700.0, emptyList(), dates), clockAt(Instant.parse("2026-12-07T15:00:00Z")))
        val resolved = resolver.resolve("SPY", LocalDate.of(2026, 12, 10))
        assertEquals(LocalDate.of(2026, 12, 11), resolved.actual)
        assertTrue(resolved.isSubstitute)
    }

    @Test
    fun `skips an expiration that already settled today`() = runTest {
        // 4:30 PM ET on Wednesday 12/9
        val resolver = ExpirationResolver(FakeMarketDataApi(700.0, emptyList(), dates), clockAt(Instant.parse("2026-12-09T21:30:00Z")))
        assertEquals(LocalDate.of(2026, 12, 11), resolver.resolve("SPY", LocalDate.of(2026, 12, 9)).actual)
    }

    @Test
    fun `caches expirations for the day`() = runTest {
        val api = FakeMarketDataApi(700.0, emptyList(), dates)
        val resolver = ExpirationResolver(api, clockAt(Instant.parse("2026-12-07T15:00:00Z")))
        resolver.resolve("SPY", LocalDate.of(2026, 12, 9))
        resolver.resolve("spy", LocalDate.of(2026, 12, 11))
        assertEquals(1, api.expirationCalls)
    }

    @Test
    fun `explains unknown symbols and dates past the last expiration`() = runTest {
        val resolver = ExpirationResolver(FakeMarketDataApi(700.0, emptyList(), dates), clockAt(Instant.parse("2026-12-07T15:00:00Z")))
        val unknown = assertThrowsSuspend<MarketDataException> { resolver.resolve("NOPE", LocalDate.of(2026, 12, 9)) }
        assertEquals("No options found for NOPE", unknown.message)
        val tooLate = assertThrowsSuspend<MarketDataException> { resolver.resolve("SPY", LocalDate.of(2027, 1, 15)) }
        assertEquals(MarketDataException.Kind.NO_DATA, tooLate.kind)
    }
}

class ScreenerServiceTest {

    @Test
    fun `fetches out-of-the-money puts for the resolved expiration and screens them`() = runTest {
        val universe = (600..699).map { put(it.toDouble(), bid = (it - 590) * 0.05, ask = (it - 590) * 0.05 + 0.03, iv = 0.2) } +
            (701..760).map { call(it.toDouble()) }
        val api = FakeMarketDataApi(700.0, universe, listOf(TEST_EXPIRATION_DATE))
        val clock = clockAt(FOURTEEN_DAYS_OUT)
        val service = ScreenerService(api, ExpirationResolver(api, clock), clock = clock)
        val criteria = ScreenCriteria(
            minProbability = 75.0, minPercentBelow = 3.0, minAnnualReturn = 0.0,
            minProfitPerShare = 0.05, maxMargin = 50_000.0, commissionPerContract = 0.5,
        )

        val run = service.run(BullPutSpreadStrategy, " spy ", LocalDate.of(2026, 12, 16), criteria, maxStrikes = 40)

        val query = api.chainQueries.single()
        assertEquals(ChainQuery("SPY", TEST_EXPIRATION_DATE, Side.PUT, outOfTheMoneyOnly = true, strikeLimit = 40), query)
        assertEquals("SPY", run.symbol)
        assertTrue(run.expiration.isSubstitute)
        assertEquals(TEST_EXPIRATION, run.expirationInstant)
        assertEquals(40, run.optionsFetched)
        assertEquals(FOURTEEN_DAYS_OUT, run.fetchedAt)
        assertTrue(run.outcome.results.isNotEmpty())
    }
}

class ProbabilityServiceTest {

    private val spot = 700.0
    private val fullUniverse = (400..695 step 5).map { put(it.toDouble(), iv = 0.2) } +
        (705..1000 step 5).map { call(it.toDouble(), iv = 0.2) }

    private fun service(api: FakeMarketDataApi): ProbabilityService {
        val clock = clockAt(TEST_EXPIRATION.minus(Duration.ofDays(30)))
        return ProbabilityService(api, ExpirationResolver(api, clock), clock)
    }

    @Test
    fun `one request when the strike limit covers the edges`() = runTest {
        val api = FakeMarketDataApi(spot, fullUniverse)
        val run = service(api).run("SPY", TEST_EXPIRATION_DATE, maxStrikes = 100)
        assertEquals(1, api.chainQueries.size)
        val query = api.chainQueries.single()
        assertEquals(null, query.side)
        assertTrue(query.outOfTheMoneyOnly)
        assertEquals(50, query.strikeLimit)
        assertFalse(run.curve.usesLowExtrapolation)
        assertFalse(run.curve.usesHighExtrapolation)
    }

    @Test
    fun `fetches only the missing strikes when the first request falls short`() = runTest {
        val api = FakeMarketDataApi(spot, fullUniverse)
        val run = service(api).run("SPY", TEST_EXPIRATION_DATE, maxStrikes = 9) // 5 strikes per side: 675-695, 705-725
        assertEquals(3, api.chainQueries.size)
        val (_, puts, calls) = api.chainQueries
        assertEquals(Side.PUT, puts.side)
        assertEquals(675.0, puts.maxStrike)
        assertTrue(puts.minStrike!! < run.curve.lowEdge)
        assertEquals(Side.CALL, calls.side)
        assertEquals(725.0, calls.minStrike)
        assertTrue(calls.maxStrike!! >= run.curve.highEdge)
        assertFalse(run.curve.usesLowExtrapolation)
        assertFalse(run.curve.usesHighExtrapolation)
    }

    @Test
    fun `extrapolates when the chain ends`() = runTest {
        val api = FakeMarketDataApi(spot, fullUniverse, noDataForRanges = true)
        val run = service(api).run("SPY", TEST_EXPIRATION_DATE, maxStrikes = 9)
        assertTrue(run.curve.usesLowExtrapolation)
        assertTrue(run.curve.usesHighExtrapolation)
    }
}
