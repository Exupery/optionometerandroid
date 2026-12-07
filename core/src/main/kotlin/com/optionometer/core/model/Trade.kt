package com.optionometer.core.model

import com.optionometer.core.math.BlackScholes
import com.optionometer.core.math.RISK_FREE_RATE
import java.math.BigDecimal
import kotlin.math.max

/**
 * A combination of option legs opened together. Every value here is per
 * share for one "unit" of the trade (one contract per leg); multiply by
 * 100 × contracts for dollar totals.
 *
 * Buys are assumed filled at the ask and sells at the bid. Commission is
 * charged once per leg when opening; trades are assumed to expire rather
 * than be closed.
 */
class Trade(
    val buys: List<OptionContract>,
    val sells: List<OptionContract>,
    val commissionPerShare: Double,
) {
    val legs: List<OptionContract> get() = buys + sells

    /** Premium received minus premium paid, before commissions. */
    val netPremium: Double = sells.sumOf { it.bid } - buys.sumOf { it.ask }

    val totalCommission: Double = commissionPerShare * (buys.size + sells.size)

    /** Distinct strikes in ascending order; the expiration P/L only bends at these. */
    val strikes: List<Double> = (buys + sells).map { it.strike }.distinct().sorted()

    fun profitLossAtExpiration(price: Double): Double {
        var total = netPremium - totalCommission
        for (option in buys) total += intrinsicValue(option, price)
        for (option in sells) total -= intrinsicValue(option, price)
        return total
    }

    /**
     * Theoretical P/L if the underlying were at [price] with [years] left to
     * expiration, valuing each leg with Black-Scholes at its own IV.
     */
    fun theoreticalProfitLoss(price: Double, years: Double, rate: Double = RISK_FREE_RATE): Double {
        var total = netPremium - totalCommission
        for (option in buys) total += BlackScholes.price(option, price, years, rate)
        for (option in sells) total -= BlackScholes.price(option, price, years, rate)
        return total
    }

    /** e.g. "BUY [PUT 698] - SELL [PUT 699]", or "SELL [PUT 680]" for a single-sided trade. */
    fun description(): String {
        val parts = mutableListOf<String>()
        if (buys.isNotEmpty()) parts += "BUY [${buys.joinToString(", ") { it.legLabel() }}]"
        if (sells.isNotEmpty()) parts += "SELL [${sells.joinToString(", ") { it.legLabel() }}]"
        return parts.joinToString(" - ")
    }

    /** Compact strike list for narrow screens, e.g. "698/699". */
    fun strikesLabel(): String = legs.map { it.strike }.sorted().joinToString("/") { formatStrike(it) }

    companion object {
        fun intrinsicValue(option: OptionContract, price: Double): Double = when (option.side) {
            Side.CALL -> max(price - option.strike, 0.0)
            Side.PUT -> max(option.strike - price, 0.0)
        }

        /** 698.0 -> "698", 698.5 -> "698.5". */
        fun formatStrike(strike: Double): String =
            BigDecimal.valueOf(strike).stripTrailingZeros().toPlainString()

        private fun OptionContract.legLabel(): String = "${side.name} ${formatStrike(strike)}"
    }
}
