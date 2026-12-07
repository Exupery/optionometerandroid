package com.optionometer.core.strategy

import com.optionometer.core.math.Normal
import com.optionometer.core.math.PriceDistribution
import com.optionometer.core.model.Trade
import com.optionometer.core.put
import com.optionometer.core.call
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.exp
import kotlin.math.sqrt

class TradeMathTest {

    private val distribution = PriceDistribution(spot = 700.0, volatility = 0.18, years = 21.0 / 365.0)

    /** Brute-force check: integrate the lognormal density over prices where P/L > threshold. */
    private fun numericProbability(trade: Trade, dist: PriceDistribution, threshold: Double): Double {
        val sigmaRootT = dist.volatility * sqrt(dist.years)
        val drift = (dist.rate - 0.5 * dist.volatility * dist.volatility) * dist.years
        val step = 2e-5 // the indicator's edge adds at most pdf * step / 2 of error
        var z = -12.0
        var total = 0.0
        while (z < 12.0) {
            val mid = z + step / 2
            val price = dist.spot * exp(drift + sigmaRootT * mid)
            if (trade.profitLossAtExpiration(price) > threshold) total += Normal.pdf(mid) * step
            z += step
        }
        return total
    }

    @Test
    fun `bull put probability is the chance of finishing above the adjusted breakeven`() {
        val trade = Trade(listOf(put(680.0, ask = 1.0)), listOf(put(690.0, bid = 2.0)), 0.005)
        val threshold = 0.05
        val probability = TradeMath.probabilityOfProfit(trade, distribution, threshold)
        // P/L = 0.99 above 690, falling 1:1 below it, so P/L > 0.05 above 690 - 0.94.
        assertEquals(1.0 - distribution.cdf(689.06), probability, 1e-12)
        assertEquals(numericProbability(trade, distribution, threshold), probability, 1e-5)
    }

    @Test
    fun `naked put probability`() {
        val trade = Trade(emptyList(), listOf(put(670.0, bid = 1.5)), 0.005)
        val probability = TradeMath.probabilityOfProfit(trade, distribution, 0.05)
        assertEquals(1.0 - distribution.cdf(670.0 - (1.495 - 0.05)), probability, 1e-12)
        assertEquals(numericProbability(trade, distribution, 0.05), probability, 1e-5)
    }

    @Test
    fun `handles trades profitable in two separate ranges`() {
        // Long strangle: profitable far below 680 and far above 720.
        val strangle = Trade(listOf(put(680.0, ask = 2.0), call(720.0, ask = 2.0)), emptyList(), 0.0)
        val probability = TradeMath.probabilityOfProfit(strangle, distribution, 0.0)
        val expected = distribution.cdf(676.0) + (1.0 - distribution.cdf(724.0))
        assertEquals(expected, probability, 1e-12)
        assertEquals(numericProbability(strangle, distribution, 0.0), probability, 1e-5)
    }

    @Test
    fun `includes the upper tail that oomwin's 2 SD grid dropped`() {
        val trade = Trade(listOf(put(600.0, ask = 0.05)), listOf(put(610.0, bid = 0.40)), 0.0)
        val probability = TradeMath.probabilityOfProfit(trade, distribution, 0.05)
        val upperTwoSd = 700.0 + 2 * distribution.standardDeviation
        val oomwinStyle = distribution.probabilityBetween(610.0 - 0.30, upperTwoSd)
        assertTrue(probability - oomwinStyle > 0.015, "exact=$probability oomwin-style=$oomwinStyle")
    }

    @Test
    fun `annualized return uses fractional trades per year and the margin used`() {
        // 365/14 trades per year * (0.8 * 1000 - 0.2 * 2000) / 10,000
        val result = TradeMath.annualizedReturn(80.0, 1000.0, -2000.0, 10_000.0, 14.0)
        assertEquals(365.0 / 14.0 * 400.0 / 10_000.0 * 100.0, result, 1e-9)
    }

    @Test
    fun `annualized return treats very short trades as 7 days`() {
        val threeDays = TradeMath.annualizedReturn(80.0, 1000.0, -2000.0, 10_000.0, 3.0)
        val sevenDays = TradeMath.annualizedReturn(80.0, 1000.0, -2000.0, 10_000.0, 7.0)
        assertEquals(sevenDays, threeDays, 1e-12)
        assertEquals(365.0 / 7.0 * 400.0 / 10_000.0 * 100.0, sevenDays, 1e-9)
    }
}
