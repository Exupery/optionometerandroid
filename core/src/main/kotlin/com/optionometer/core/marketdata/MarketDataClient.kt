package com.optionometer.core.marketdata

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** Credits left in the current Market Data rate-limit window, from response headers. */
data class RateLimit(val remaining: Int, val limit: Int?)

/** HTTP client for https://api.marketdata.app (docs: https://www.marketdata.app/docs/api). */
class MarketDataClient(
    private val apiToken: String,
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val baseUrl: HttpUrl = "https://api.marketdata.app/".toHttpUrl(),
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** Called with the remaining credits after every response that reports them. */
    private val onRateLimit: (RateLimit) -> Unit = {},
) : MarketDataApi {

    override suspend fun expirations(symbol: String): List<LocalDate> {
        val url = baseUrl.newBuilder()
            .addPathSegments("v1/options/expirations")
            .addPathSegment(symbol.uppercase())
            .addPathSegment("")
            .build()
        return MarketDataParser.parseExpirations(get(url))
    }

    override suspend fun optionChain(query: ChainQuery): ChainData {
        val symbol = query.symbol.uppercase()
        return MarketDataParser.parseChain(get(chainUrl(query)), symbol)
    }

    internal fun chainUrl(query: ChainQuery): HttpUrl {
        val builder = baseUrl.newBuilder()
            .addPathSegments("v1/options/chain")
            .addPathSegment(query.symbol.uppercase())
            .addPathSegment("")
            .addQueryParameter("expiration", query.expiration.toString())
        query.side?.let { builder.addQueryParameter("side", it.name.lowercase()) }
        if (query.outOfTheMoneyOnly) builder.addQueryParameter("range", "otm")
        query.strikeLimit?.let { builder.addQueryParameter("strikeLimit", it.toString()) }
        val min = query.minStrike
        val max = query.maxStrike
        when {
            min != null && max != null -> builder.addQueryParameter("strike", "${plain(min)}-${plain(max)}")
            min != null -> builder.addQueryParameter("strike", ">=${plain(min)}")
            max != null -> builder.addQueryParameter("strike", "<=${plain(max)}")
        }
        return builder.build()
    }

    private suspend fun get(url: HttpUrl): String {
        if (apiToken.isBlank()) {
            throw MarketDataException(
                MarketDataException.Kind.UNAUTHORIZED,
                "No Market Data API token. Put it in .marketdataapitoken in the project root and rebuild.",
            )
        }
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $apiToken")
            .header("Accept", "application/json")
            .build()
        return runInterruptible(dispatcher) {
            try {
                httpClient.newCall(request).execute().use { response ->
                    response.header(RATE_LIMIT_REMAINING)?.trim()?.toIntOrNull()?.let { remaining ->
                        onRateLimit(RateLimit(remaining, response.header(RATE_LIMIT_LIMIT)?.trim()?.toIntOrNull()))
                    }
                    val body = response.body.string()
                    when (response.code) {
                        200, 203 -> body
                        204 -> throw MarketDataException(MarketDataException.Kind.NO_DATA, "No data returned")
                        else -> throw errorFor(response.code, body)
                    }
                }
            } catch (e: MarketDataException) {
                throw e
            } catch (e: IOException) {
                throw MarketDataException(
                    MarketDataException.Kind.NETWORK,
                    "Couldn't reach Market Data. Check your internet connection. (${e.message ?: e.javaClass.simpleName})",
                    e,
                )
            }
        }
    }

    private fun errorFor(code: Int, body: String): MarketDataException {
        val apiMessage = MarketDataParser.errorMessage(body)
        val detail = apiMessage?.let { ": $it" }.orEmpty()
        return when {
            code == 404 || MarketDataParser.status(body) == "no_data" ->
                MarketDataException(MarketDataException.Kind.NO_DATA, "No data returned")
            code == 401 -> MarketDataException(
                MarketDataException.Kind.UNAUTHORIZED,
                "Market Data rejected the request (401)${detail.ifEmpty { ": check the API token" }}",
            )
            code == 402 -> MarketDataException(
                MarketDataException.Kind.PAYMENT_REQUIRED,
                "Your Market Data plan doesn't include this data (402)$detail",
            )
            code == 429 -> MarketDataException(
                MarketDataException.Kind.RATE_LIMITED,
                "Out of Market Data credits or too many requests (429)$detail",
            )
            else -> MarketDataException(MarketDataException.Kind.API_ERROR, "Market Data error ($code)$detail")
        }
    }

    companion object {
        const val RATE_LIMIT_REMAINING = "X-Api-Ratelimit-Remaining"
        const val RATE_LIMIT_LIMIT = "X-Api-Ratelimit-Limit"

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

        private fun plain(value: Double): String = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
    }
}
