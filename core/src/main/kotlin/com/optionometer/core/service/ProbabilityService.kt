package com.optionometer.core.service

import com.optionometer.core.market.MarketTime
import com.optionometer.core.marketdata.ChainQuery
import com.optionometer.core.marketdata.MarketDataApi
import com.optionometer.core.marketdata.MarketDataException
import com.optionometer.core.math.PriceDistribution
import com.optionometer.core.model.OptionContract
import com.optionometer.core.model.Side
import com.optionometer.core.probability.ProbabilityCurve
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.floor

data class ProbabilityRun(
    val symbol: String,
    val underlyingPrice: Double,
    val expiration: ResolvedExpiration,
    val expirationInstant: Instant,
    val fetchedAt: Instant,
    val curve: ProbabilityCurve,
    val optionsFetched: Int,
)

/**
 * Fetches out-of-the-money puts and calls for one expiration and builds the
 * probability curve. If the first fetch doesn't reach the chart's edges, one
 * follow-up request per side fetches only the missing strikes.
 */
class ProbabilityService(
    private val api: MarketDataApi,
    private val resolver: ExpirationResolver,
    private val clock: Clock = Clock.systemUTC(),
) {
    suspend fun run(symbol: String, requestedExpiration: LocalDate, maxStrikes: Int): ProbabilityRun {
        val ticker = symbol.trim().uppercase()
        val expiration = resolver.resolve(ticker, requestedExpiration)
        val first = api.optionChain(
            ChainQuery(
                symbol = ticker,
                expiration = expiration.actual,
                side = null,
                outOfTheMoneyOnly = true,
                // Applies to puts and calls separately, so split the setting.
                strikeLimit = ceil(maxStrikes / 2.0).toInt().coerceAtLeast(1),
            ),
        )
        val chain = first.toChain(ticker, expiration.actual)
        val spot = chain.underlyingPrice
        val now = clock.instant()
        val years = MarketTime.yearsUntil(chain.expiration, now)
        val options = chain.options.toMutableList()

        fun build(): ProbabilityCurve = ProbabilityCurve.build(options, spot, years)
            ?: throw MarketDataException(
                MarketDataException.Kind.NO_DATA,
                "Not enough $ticker option data for ${expiration.actual} to calculate probabilities",
            )

        var curve = build()

        if (curve.usesLowExtrapolation) {
            val lowestPut = options.filter { it.side == Side.PUT && it.strike < spot }.minByOrNull { it.strike }
            if (lowestPut != null) {
                // Deeper puts usually have higher IV (skew), so look a bit further out.
                val estimate = PriceDistribution(spot, lowestPut.impliedVolatility * SKEW_ALLOWANCE, years)
                    .quantile(ProbabilityCurve.EDGE_PROBABILITY)
                if (estimate < lowestPut.strike) {
                    options += fetchRange(ticker, expiration.actual, Side.PUT, floor(estimate), lowestPut.strike)
                        .filter { it.strike < lowestPut.strike }
                    curve = build()
                }
            }
        }

        if (curve.usesHighExtrapolation) {
            val highestCall = options.filter { it.side == Side.CALL && it.strike > spot }.maxByOrNull { it.strike }
            if (highestCall != null) {
                val target = ceil(curve.highEdge * (1.0 + HIGH_EDGE_MARGIN))
                options += fetchRange(ticker, expiration.actual, Side.CALL, highestCall.strike, target)
                    .filter { it.strike > highestCall.strike }
                curve = build()
            }
        }

        return ProbabilityRun(
            symbol = ticker,
            underlyingPrice = spot,
            expiration = expiration,
            expirationInstant = chain.expiration,
            fetchedAt = now,
            curve = curve,
            optionsFetched = options.size,
        )
    }

    private suspend fun fetchRange(
        symbol: String,
        expiration: LocalDate,
        side: Side,
        minStrike: Double,
        maxStrike: Double,
    ): List<OptionContract> = try {
        api.optionChain(
            ChainQuery(
                symbol = symbol,
                expiration = expiration,
                side = side,
                outOfTheMoneyOnly = true,
                minStrike = minStrike,
                maxStrike = maxStrike,
            ),
        ).options
    } catch (e: MarketDataException) {
        // The chain simply doesn't go out that far; the curve is extrapolated instead.
        if (e.kind == MarketDataException.Kind.NO_DATA) emptyList() else throw e
    }

    companion object {
        /** Multiplier on the outermost put's IV when estimating how far down to fetch. */
        const val SKEW_ALLOWANCE = 1.25

        /** Fetch calls slightly past the right edge so the last segment is covered. */
        const val HIGH_EDGE_MARGIN = 0.005
    }
}
