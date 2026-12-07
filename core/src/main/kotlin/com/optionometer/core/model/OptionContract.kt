package com.optionometer.core.model

import java.time.Instant

enum class Side { CALL, PUT }

/** A single option contract quote from an option chain. */
data class OptionContract(
    val symbol: String,
    val underlying: String,
    val side: Side,
    val strike: Double,
    /** Settlement time (4:00 PM ET on expiration day for equity/ETF options). */
    val expiration: Instant,
    val bid: Double,
    val ask: Double,
    /** Annualized implied volatility as a fraction, e.g. 0.15 for 15%. */
    val impliedVolatility: Double,
    val delta: Double = 0.0,
)
