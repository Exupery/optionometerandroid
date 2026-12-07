package com.optionometer.core.strategy

import com.optionometer.core.TEST_EXPIRATION
import com.optionometer.core.math.PriceDistribution
import com.optionometer.core.model.OptionChain
import com.optionometer.core.model.Trade
import com.optionometer.core.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration
import kotlin.math.max
import kotlin.math.min

private val CRITERIA = ScreenCriteria(
    minProbability = 0.0,
    minPercentBelow = 1.0,
    minAnnualReturn = -1e9,
    minProfitPerShare = 0.05,
    maxMargin = 50_000.0,
    commissionPerContract = 0.50,
)

// Exactly 14 days before the 4 PM ET settlement.
private val MARKET = MarketContext("SPY", 700.0, TEST_EXPIRATION, TEST_EXPIRATION.minus(Duration.ofDays(14)))

class BullPutSpreadStrategyTest {

    private fun spread(longStrike: Double, longAsk: Double, shortStrike: Double, shortBid: Double) =
        Trade(listOf(put(longStrike, ask = longAsk)), listOf(put(shortStrike, bid = shortBid)), 0.005)

    @Test
    fun `evaluates margin, contracts, profit and loss`() {
        val evaluation = BullPutSpreadStrategy.evaluate(spread(680.0, 1.0, 690.0, 2.0), MARKET, CRITERIA)
        assertNotNull(evaluation)
        evaluation!!
        assertEquals(14.0, MARKET.days, 1e-9)
        // (width 10 - credit 1.00) * 100
        assertEquals(900.0, evaluation.marginPerContract, 1e-9)
        assertEquals(55, evaluation.contracts) // floor(50,000 / 900)
        assertEquals(0.99 * 5500.0, evaluation.maxProfit, 1e-9)
        assertEquals(-9.01 * 5500.0, evaluation.maxLoss, 1e-9)
        assertEquals(0.99 / 9.01, evaluation.profitLossRatio, 1e-12)

        val distribution = PriceDistribution(700.0, 0.2, 14.0 / 365.0)
        val probability = (1.0 - distribution.cdf(690.0 - (0.99 - 0.05))) * 100.0
        assertEquals(probability, evaluation.probability, 1e-9)

        // Width is 1.4% of the short strike, so the typical loss is 15% of max loss.
        val expected = TradeMath.annualizedReturn(
            probability, 0.99 * 5500.0, -9.01 * 5500.0 * 0.15, 55 * 900.0, 14.0,
        )
        assertEquals(expected, evaluation.annualizedReturn, 1e-9)
    }

    @Test
    fun `narrow spreads assume a larger typical loss`() {
        val evaluation = BullPutSpreadStrategy.evaluate(spread(685.0, 1.0, 690.0, 1.5), MARKET, CRITERIA)!!
        val expected = TradeMath.annualizedReturn(
            evaluation.probability, evaluation.maxProfit, evaluation.maxLoss * 0.30, evaluation.totalMargin, 14.0,
        )
        assertEquals(expected, evaluation.annualizedReturn, 1e-9)
    }

    @Test
    fun `rejects spreads that don't fit in max margin`() {
        val criteria = CRITERIA.copy(maxMargin = 899.0)
        assertNull(BullPutSpreadStrategy.evaluate(spread(680.0, 1.0, 690.0, 2.0), MARKET, criteria))
    }

    @Test
    fun `rejects by probability, annual return and minimum profit`() {
        val trade = spread(680.0, 1.0, 690.0, 2.0)
        val evaluation = BullPutSpreadStrategy.evaluate(trade, MARKET, CRITERIA)!!
        assertNull(BullPutSpreadStrategy.evaluate(trade, MARKET, CRITERIA.copy(minProbability = evaluation.probability + 0.01)))
        assertNull(BullPutSpreadStrategy.evaluate(trade, MARKET, CRITERIA.copy(minAnnualReturn = evaluation.annualizedReturn + 0.01)))
        // Credit 0.05 minus 0.01 commission can't clear a 0.05 minimum profit.
        assertNull(BullPutSpreadStrategy.evaluate(spread(680.0, 1.0, 690.0, 1.05), MARKET, CRITERIA))
    }

    @Test
    fun `candidates respect the minimum distance below and tradable quotes`() {
        val chain = OptionChain(
            "SPY", 700.0, TEST_EXPIRATION,
            listOf(
                put(670.0, bid = 0.5, ask = 0.55),
                put(680.0, bid = 1.0, ask = 1.05),
                put(685.0, bid = 0.0, ask = 1.30), // no bid: can only be the long leg
                put(690.0, bid = 2.0, ask = 2.05),
                put(695.0, bid = 3.0, ask = 3.05), // only 0.7% below 700: never sold
            ),
        )
        val pairs = BullPutSpreadStrategy.candidates(chain, CRITERIA)
            .map { it.buys.single().strike to it.sells.single().strike }
            .toSet()
        assertEquals(
            setOf(670.0 to 680.0, 670.0 to 690.0, 680.0 to 690.0, 685.0 to 690.0),
            pairs,
        )
    }
}

class NakedPutStrategyTest {

    private fun naked(strike: Double, bid: Double, underlying: String = "SPY") =
        Trade(emptyList(), listOf(put(strike, bid = bid, underlying = underlying)), 0.005)

    @Test
    fun `evaluates margin, contracts and oomwin-style losses`() {
        val evaluation = NakedPutStrategy.evaluate(naked(680.0, 3.0), MARKET, CRITERIA)!!
        // (3.00 + max(0.15 * 700 - 20, 68)) * 100
        assertEquals(8800.0, evaluation.marginPerContract, 1e-9)
        assertEquals(5, evaluation.contracts)
        assertEquals(2.995 * 500.0, evaluation.maxProfit, 1e-9)

        val distribution = PriceDistribution(700.0, 0.2, 14.0 / 365.0)
        val worst = min(distribution.quantile(0.05), 679.0)
        val maxLossPerShare = -((680.0 - worst) - 2.995)
        assertEquals(maxLossPerShare * 500.0, evaluation.maxLoss, 1e-9)

        val typicalProbability = (distribution.cdf(680.0 - 2.995) + 0.05) / 2.0
        val typicalLossPerShare = max(0.0, 680.0 - distribution.quantile(typicalProbability)) - 2.995
        val typicalLoss = min(max(-typicalLossPerShare * 500.0, maxLossPerShare * 500.0), 0.0)
        val expected = TradeMath.annualizedReturn(evaluation.probability, 2.995 * 500.0, typicalLoss, 5 * 8800.0, 14.0)
        assertEquals(expected, evaluation.annualizedReturn, 1e-9)
    }

    @Test
    fun `typical loss is never counted as a gain`() {
        // Breakeven is far beyond the 5% price, so oomwin's formula would produce a "loss" that is a gain.
        val evaluation = NakedPutStrategy.evaluate(naked(600.0, 0.50), MARKET, CRITERIA)!!
        val expected = TradeMath.annualizedReturn(evaluation.probability, evaluation.maxProfit, 0.0, evaluation.totalMargin, 14.0)
        assertEquals(expected, evaluation.annualizedReturn, 1e-9)
        // Max loss uses the "$1 below the strike" floor: (600 - 599) - 0.495
        assertEquals(-0.505 * evaluation.contracts * 100.0, evaluation.maxLoss, 1e-9)
    }

    @Test
    fun `stocks use the higher margin rate`() {
        val spy = NakedPutStrategy.evaluate(naked(680.0, 3.0), MARKET, CRITERIA)!!
        val stock = NakedPutStrategy.evaluate(naked(680.0, 3.0, underlying = "XYZ"), MARKET, CRITERIA)!!
        assertTrue(stock.marginPerContract > spy.marginPerContract)
        assertEquals((3.0 + 0.20 * 700 - 20) * 100, stock.marginPerContract, 1e-9)
    }

    @Test
    fun `rejects when one contract exceeds max margin`() {
        assertNull(NakedPutStrategy.evaluate(naked(680.0, 3.0), MARKET, CRITERIA.copy(maxMargin = 8799.0)))
    }

    @Test
    fun `candidates are puts at least the minimum distance below with a bid`() {
        val chain = OptionChain(
            "SPY", 700.0, TEST_EXPIRATION,
            listOf(put(650.0, bid = 0.0), put(660.0, bid = 0.4), put(679.0, bid = 2.0), put(680.0, bid = 2.1)),
        )
        val strikes = NakedPutStrategy.candidates(chain, CRITERIA.copy(minPercentBelow = 3.0)).map { it.sells.single().strike }
        assertEquals(listOf(660.0, 679.0), strikes) // 680 is only 2.86% below 700
    }
}
