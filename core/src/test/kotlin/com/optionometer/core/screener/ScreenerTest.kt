package com.optionometer.core.screener

import com.optionometer.core.TEST_EXPIRATION
import com.optionometer.core.math.BlackScholes
import com.optionometer.core.math.PriceDistribution
import com.optionometer.core.model.OptionChain
import com.optionometer.core.model.Trade
import com.optionometer.core.put
import com.optionometer.core.strategy.BullPutSpreadStrategy
import com.optionometer.core.strategy.Evaluation
import com.optionometer.core.strategy.NakedPutStrategy
import com.optionometer.core.strategy.ScreenCriteria
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration
import kotlin.math.max

class ScoringTest {

    @Test
    fun `percentile ranks are evenly spaced`() {
        assertEquals(listOf(0.0, 100.0, 50.0), Scoring.percentileRanks(listOf(10.0, 30.0, 20.0)))
    }

    @Test
    fun `ties share a rank`() {
        assertEquals(listOf(0.0, 50.0, 50.0, 100.0), Scoring.percentileRanks(listOf(10.0, 20.0, 20.0, 30.0)))
    }

    @Test
    fun `non-positive values rank zero`() {
        assertEquals(listOf(0.0, 50.0, 100.0), Scoring.percentileRanks(listOf(-5.0, 10.0, 20.0)))
        assertEquals(listOf(0.0, 100.0), Scoring.percentileRanks(listOf(0.0, 10.0)))
    }

    @Test
    fun `single value ranks 100`() {
        assertEquals(listOf(100.0), Scoring.percentileRanks(listOf(3.0)))
        assertEquals(emptyList<Double>(), Scoring.percentileRanks(emptyList()))
    }

    @Test
    fun `score weights annualized return 80 percent`() {
        fun evaluation(annualized: Double, probability: Double, ratio: Double) = Evaluation(
            trade = Trade(emptyList(), listOf(put(680.0)), 0.0),
            contracts = 1, marginPerContract = 1000.0, probability = probability, maxProfit = 100.0,
            maxLoss = -100.0, profitLossRatio = ratio, annualizedReturn = annualized,
            distribution = PriceDistribution(700.0, 0.2, 0.1),
        )
        val scored = Scoring.score(listOf(evaluation(50.0, 80.0, 0.1), evaluation(20.0, 90.0, 0.2)))
        assertEquals(80.0, scored[0].score, 1e-12)
        assertEquals(20.0, scored[1].score, 1e-12)
    }
}

class ScreenerTest {

    // A realistic-looking chain: $1 strikes from 600 to 699, priced with Black-Scholes at 18% IV.
    private val chain = OptionChain(
        "SPY", 700.0, TEST_EXPIRATION,
        (600..699).map { strike ->
            val fair = BlackScholes.putPrice(700.0, strike.toDouble(), 14.0 / 365.0, 0.18)
            put(strike.toDouble(), bid = max(fair - 0.02, 0.0), ask = fair + 0.02, iv = 0.18)
        },
    )
    private val criteria = ScreenCriteria(
        minProbability = 75.0, minPercentBelow = 3.0, minAnnualReturn = 0.0,
        minProfitPerShare = 0.05, maxMargin = 50_000.0, commissionPerContract = 0.50,
    )
    private val now = TEST_EXPIRATION.minus(Duration.ofDays(14))

    @Test
    fun `keeps the 50 best by score, highest first`() {
        val outcome = Screener().screen(BullPutSpreadStrategy, chain, criteria, now)
        assertTrue(outcome.totalMatches > 50, "matches=${outcome.totalMatches}")
        assertEquals(50, outcome.results.size)
        assertEquals(outcome.results.sortedByDescending { it.score }, outcome.results)
        for (result in outcome.results) {
            val evaluation = result.evaluation
            assertTrue(evaluation.probability >= 75.0)
            assertTrue(evaluation.trade.sells.single().strike <= 700.0 * 0.97)
        }
    }

    @Test
    fun `naked puts`() {
        val outcome = Screener().screen(NakedPutStrategy, chain, criteria, now)
        assertTrue(outcome.results.isNotEmpty())
        assertTrue(outcome.results.size <= 50)
        assertEquals(outcome.results.size, outcome.totalMatches.coerceAtMost(50))
    }
}
