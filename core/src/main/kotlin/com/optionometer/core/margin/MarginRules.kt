package com.optionometer.core.margin

import com.optionometer.core.model.OptionContract
import kotlin.math.max

/**
 * Strategy-based (Reg T) margin requirements, following Cboe's minimums
 * (https://www.cboe.com/us/options/strategy_based_margin). All amounts are
 * dollars per contract.
 */
object MarginRules {

    /**
     * Underlyings whose uncovered options get Cboe's broad-based index rate
     * (15%) instead of the 20% equity rate. E*TRADE's requirement for SPY
     * matches 15%. Add symbols here as needed.
     */
    val BROAD_BASED_INDEX_ETFS: Set<String> = setOf("SPY", "QQQ", "IWM", "DIA", "VOO", "IVV")

    const val BROAD_BASED_INDEX_RATE = 0.15
    const val EQUITY_RATE = 0.20

    /** Minimum for an uncovered put: proceeds plus 10% of the strike. */
    const val PUT_MINIMUM_STRIKE_RATE = 0.10

    fun uncoveredRate(underlying: String): Double =
        if (underlying.uppercase() in BROAD_BASED_INDEX_ETFS) BROAD_BASED_INDEX_RATE else EQUITY_RATE

    /**
     * Uncovered (naked) short put: 100% of the premium received plus the
     * larger of (rate × underlying price − out-of-the-money amount) and
     * 10% of the strike.
     */
    fun nakedPutMarginPerContract(put: OptionContract, underlyingPrice: Double): Double {
        val outOfTheMoney = max(0.0, underlyingPrice - put.strike)
        val requirement = max(
            uncoveredRate(put.underlying) * underlyingPrice - outOfTheMoney,
            PUT_MINIMUM_STRIKE_RATE * put.strike,
        )
        return (put.bid + requirement) * 100.0
    }

    /** Credit spread (e.g. bull put): (strike width − net credit) × 100. */
    fun creditSpreadMarginPerContract(width: Double, netCredit: Double): Double = (width - netCredit) * 100.0
}
