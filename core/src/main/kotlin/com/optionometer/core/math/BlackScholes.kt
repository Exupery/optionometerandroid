package com.optionometer.core.math

import com.optionometer.core.model.OptionContract
import com.optionometer.core.model.Side
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/** Black-Scholes prices for European options on a non-dividend-paying underlying. */
object BlackScholes {

    fun callPrice(spot: Double, strike: Double, years: Double, volatility: Double, rate: Double = RISK_FREE_RATE): Double {
        if (years <= 0.0) return max(spot - strike, 0.0)
        if (spot <= 0.0) return 0.0
        val discountedStrike = strike * exp(-rate * years)
        if (volatility <= 0.0) return max(spot - discountedStrike, 0.0)
        val sqrtT = sqrt(years)
        val d1 = (ln(spot / strike) + (rate + 0.5 * volatility * volatility) * years) / (volatility * sqrtT)
        val d2 = d1 - volatility * sqrtT
        return spot * Normal.cdf(d1) - discountedStrike * Normal.cdf(d2)
    }

    fun putPrice(spot: Double, strike: Double, years: Double, volatility: Double, rate: Double = RISK_FREE_RATE): Double {
        if (years <= 0.0) return max(strike - spot, 0.0)
        val discountedStrike = strike * exp(-rate * years)
        if (spot <= 0.0) return discountedStrike
        if (volatility <= 0.0) return max(discountedStrike - spot, 0.0)
        val sqrtT = sqrt(years)
        val d1 = (ln(spot / strike) + (rate + 0.5 * volatility * volatility) * years) / (volatility * sqrtT)
        val d2 = d1 - volatility * sqrtT
        return discountedStrike * Normal.cdf(-d2) - spot * Normal.cdf(-d1)
    }

    fun price(option: OptionContract, spot: Double, years: Double, rate: Double = RISK_FREE_RATE): Double =
        when (option.side) {
            Side.CALL -> callPrice(spot, option.strike, years, option.impliedVolatility, rate)
            Side.PUT -> putPrice(spot, option.strike, years, option.impliedVolatility, rate)
        }
}
