package com.optionometer.core.strategy

import com.optionometer.core.math.PriceDistribution
import com.optionometer.core.model.Trade
import kotlin.math.abs
import kotlin.math.max

/** Calculations shared by strategies. */
object TradeMath {

    /**
     * Probability (0..1) that [trade]'s P/L at expiration is above
     * [threshold] per share.
     *
     * The expiration P/L is piecewise linear with bends only at strikes, so
     * on each segment between strikes the region above the threshold is
     * solved exactly and its probability summed. This covers every price
     * from 0 to infinity (oomwin only sampled whole-dollar prices within
     * ±2 standard deviations, which understated the probability).
     */
    fun probabilityOfProfit(trade: Trade, distribution: PriceDistribution, threshold: Double): Double {
        val bounds = buildList {
            add(0.0)
            trade.strikes.filter { it > 0.0 }.forEach { add(it) }
            add(Double.POSITIVE_INFINITY)
        }
        var total = 0.0
        for (i in 0 until bounds.size - 1) {
            val low = bounds[i]
            val high = bounds[i + 1]
            val plAtLow = trade.profitLossAtExpiration(low)
            val slope = if (high.isInfinite()) {
                trade.profitLossAtExpiration(low + 1.0) - plAtLow
            } else {
                (trade.profitLossAtExpiration(high) - plAtLow) / (high - low)
            }

            val (from, to) = if (abs(slope) < 1e-12) {
                if (plAtLow > threshold) low to high else continue
            } else {
                val crossing = low + (threshold - plAtLow) / slope
                if (slope > 0) max(low, crossing) to high else low to minOf(high, crossing)
            }
            if (to > from) total += distribution.probabilityBetween(from, to)
        }
        return total.coerceIn(0.0, 1.0)
    }

    /**
     * oomwin's annualized return: the yearly profit expected from repeating
     * the trade, weighting the max profit by the probability of profit and a
     * "typical" (managed) loss by the probability of loss, divided by the
     * margin the trade uses. Short trades are counted as if they took at
     * least 7 days, so a 1-DTE trade isn't annualized 365 times.
     *
     * @param probability percent
     * @param maxProfit total dollars
     * @param typicalLoss total dollars (negative)
     * @param marginUsed total dollars
     * @return percent
     */
    fun annualizedReturn(
        probability: Double,
        maxProfit: Double,
        typicalLoss: Double,
        marginUsed: Double,
        days: Double,
    ): Double {
        if (marginUsed <= 0.0) return 0.0
        val tradesPerYear = 365.0 / max(days, MIN_ANNUALIZATION_DAYS)
        val p = probability / 100.0
        val expectedPerTrade = p * maxProfit + (1.0 - p) * typicalLoss
        return tradesPerYear * expectedPerTrade / marginUsed * 100.0
    }

    const val MIN_ANNUALIZATION_DAYS = 7.0
}
