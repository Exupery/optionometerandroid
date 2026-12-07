package com.optionometer.android.ui

import com.optionometer.android.data.AppSettings
import com.optionometer.android.ui.common.Formatters
import com.optionometer.android.ui.screener.ResultColumn
import com.optionometer.android.ui.screener.ScreenerFields
import com.optionometer.android.ui.screener.header
import com.optionometer.android.ui.screener.sortResults
import com.optionometer.android.ui.screener.tradeText
import com.optionometer.android.ui.settings.SettingsFields
import com.optionometer.core.math.PriceDistribution
import com.optionometer.core.model.OptionContract
import com.optionometer.core.model.Side
import com.optionometer.core.model.Trade
import com.optionometer.core.screener.ScoredEvaluation
import com.optionometer.core.strategy.Evaluation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class FormattersTest {

    @Test
    fun dollarsRoundToWholeDollars() {
        assertEquals("$1,235", Formatters.dollars(1234.5))
        assertEquals("-$49,530", Formatters.dollars(-49_530.4))
        assertEquals("$0", Formatters.dollars(0.2))
    }

    @Test
    fun percentAndPrice() {
        assertEquals("12.35%", Formatters.percent(12.3456))
        assertEquals("$719.68", Formatters.price(719.678))
        assertEquals("$1,234.50", Formatters.price(1234.5))
    }

    @Test
    fun age() {
        val now = Instant.parse("2026-12-07T15:00:00Z")
        assertEquals("just now", Formatters.age(now.minusSeconds(2), now))
        assertEquals("45s ago", Formatters.age(now.minusSeconds(45), now))
        assertEquals("3m ago", Formatters.age(now.minusSeconds(200), now))
        assertEquals("2h 5m ago", Formatters.age(now.minusSeconds(7500), now))
    }

    @Test
    fun editableNumbers() {
        assertEquals("0.50", Formatters.money(0.5))
        assertEquals("0.05", Formatters.money(0.05))
        assertEquals("1.125", Formatters.money(1.125))
        assertEquals("50000", Formatters.editable(50_000.0))
        assertEquals("2.5", Formatters.editable(2.5))
    }

    @Test
    fun dates() {
        assertEquals("Fri, Dec 11, 2026", Formatters.date(LocalDate.of(2026, 12, 11)))
        assertEquals("Fri, Dec 11", Formatters.shortDate(LocalDate.of(2026, 12, 11)))
        assertEquals(
            "Using Mon, Dec 14; no SPY options expiring Dec 12",
            Formatters.substituteExpiration("SPY", LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 14)),
        )
    }
}

class SettingsFieldsTest {

    @Test
    fun defaultsRoundTrip() {
        val fields = SettingsFields.from(AppSettings())
        assertEquals("100", fields.maxStrikes)
        assertEquals("0.50", fields.commission)
        assertEquals("5", fields.minAnnualReturn)
        assertEquals("0.05", fields.minProfitAmount)
        assertEquals("50000", fields.maxMargin)
        assertEquals(AppSettings(), fields.toSettings())
    }

    @Test
    fun invalidValuesAreRejected() {
        val valid = SettingsFields.from(AppSettings())
        assertNotNull(valid.copy(maxStrikes = "1").errors().maxStrikes)
        assertNotNull(valid.copy(maxStrikes = "2.5").errors().maxStrikes)
        assertNotNull(valid.copy(commission = "-1").errors().commission)
        assertNotNull(valid.copy(minProfitAmount = "").errors().minProfitAmount)
        assertNotNull(valid.copy(maxMargin = "0").errors().maxMargin)
        assertNull(valid.copy(maxMargin = "0").toSettings())
        assertNull(valid.copy(minAnnualReturn = "-3").errors().minAnnualReturn)
    }
}

class ScreenerFieldsTest {

    private val fields = ScreenerFields("spy ", "75", "3", LocalDate.of(2026, 12, 11))

    @Test
    fun validInputsAreNormalized() {
        val saved = fields.toSaved()!!
        assertEquals("SPY", saved.symbol)
        assertEquals(75.0, saved.minProbability, 0.0)
        assertEquals(3.0, saved.minPercentBelow, 0.0)
        assertEquals(LocalDate.of(2026, 12, 11), saved.expiration)
    }

    @Test
    fun invalidInputs() {
        assertNotNull(fields.copy(symbol = " ").errors().symbol)
        assertNotNull(fields.copy(minProbability = "100").errors().minProbability)
        assertNotNull(fields.copy(minPercentBelow = "abc").errors().minPercentBelow)
        assertNull(fields.copy(minProbability = "").toSaved())
    }
}

class ResultSortingTest {

    private fun put(strike: Double) = OptionContract(
        "P$strike", "SPY", Side.PUT, strike, Instant.EPOCH, bid = 1.0, ask = 1.1, impliedVolatility = 0.2,
    )

    private fun result(long: Double, short: Double, annualized: Double, contracts: Int = 10) = ScoredEvaluation(
        Evaluation(
            trade = Trade(listOf(put(long)), listOf(put(short)), 0.005),
            contracts = contracts, marginPerContract = 100.0, probability = 80.0, maxProfit = 100.0,
            maxLoss = -900.0, profitLossRatio = 0.1, annualizedReturn = annualized,
            distribution = PriceDistribution(700.0, 0.2, 0.01),
        ),
        score = 0.0,
    )

    private val results = listOf(result(695.0, 700.0, 20.0), result(995.0, 1000.0, 50.0), result(90.0, 100.0, 35.0))

    @Test
    fun sortsByAnnualizedKeepingOriginalIndexes() {
        val sorted = sortResults(results, ResultColumn.ANNUALIZED, descending = true)
        assertEquals(listOf(1, 2, 0), sorted.map { it.index })
    }

    @Test
    fun strikesSortNumerically() {
        val sorted = sortResults(results, ResultColumn.STRIKES, descending = false)
        // Numeric order: 90/100, 695/700, 995/1000 (a text sort would put "90/100" last).
        assertEquals(listOf(2, 0, 1), sorted.map { it.index })
    }

    @Test
    fun tradeText() {
        assertEquals("10 x BUY [PUT 695] - SELL [PUT 700]", results[0].tradeText())
    }

    @Test
    fun strikesHeaderIsSingularForSingleLegTrades() {
        val nakedPut = ScoredEvaluation(
            results[0].evaluation.copy(trade = Trade(emptyList(), listOf(put(680.0)), 0.005)),
            score = 0.0,
        )
        assertEquals("Strikes", ResultColumn.STRIKES.header(results))
        assertEquals("Strike", ResultColumn.STRIKES.header(listOf(nakedPut)))
        assertEquals("Strikes", ResultColumn.STRIKES.header(results + nakedPut))
        assertEquals("Probability", ResultColumn.PROBABILITY.header(listOf(nakedPut)))
    }
}
