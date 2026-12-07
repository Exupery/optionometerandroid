package com.optionometer.core.math

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/** Annual risk-free rate used for pricing and the drift of price distributions (same as oomwin). */
const val RISK_FREE_RATE = 0.05

/**
 * Lognormal (risk-neutral) distribution of the underlying's price at
 * expiration, implied by a volatility: ln(S_T / S_0) is normal with mean
 * (r − σ²/2)·T and standard deviation σ·√T. This is the same model oomwin
 * uses for probabilities.
 */
class PriceDistribution(
    val spot: Double,
    val volatility: Double,
    val years: Double,
    val rate: Double = RISK_FREE_RATE,
) {
    private val sigmaRootT = volatility * sqrt(years)
    private val drift = (rate - 0.5 * volatility * volatility) * years

    /** One standard deviation of the price move in dollars, as oomwin defines it (S·σ·√T). */
    val standardDeviation: Double get() = spot * sigmaRootT

    /** Probability that the price at expiration is below [price]. */
    fun cdf(price: Double): Double {
        if (price <= 0.0) return 0.0
        if (price == Double.POSITIVE_INFINITY) return 1.0
        if (sigmaRootT <= 0.0) return if (price >= spot * exp(rate * years)) 1.0 else 0.0
        return Normal.cdf((ln(price / spot) - drift) / sigmaRootT)
    }

    /** Probability that the price at expiration ends between [low] and [high]. */
    fun probabilityBetween(low: Double, high: Double): Double =
        if (high <= low) 0.0 else (cdf(high) - cdf(low)).coerceIn(0.0, 1.0)

    /** The price that the underlying has probability [p] of finishing below. */
    fun quantile(p: Double): Double {
        if (p <= 0.0) return 0.0
        if (p >= 1.0) return Double.POSITIVE_INFINITY
        if (sigmaRootT <= 0.0) return spot * exp(rate * years)
        return spot * exp(drift + sigmaRootT * Normal.inverseCdf(p))
    }
}
