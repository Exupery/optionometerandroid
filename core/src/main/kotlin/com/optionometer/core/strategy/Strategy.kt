package com.optionometer.core.strategy

import com.optionometer.core.market.MarketTime
import com.optionometer.core.math.PriceDistribution
import com.optionometer.core.model.OptionChain
import com.optionometer.core.model.Side
import com.optionometer.core.model.Trade
import java.time.Instant

/**
 * An option strategy the screener can search for. To add a new strategy,
 * implement this interface and add it to [Strategies.all]; the screening
 * engine, results table and P/L chart work with any [Trade].
 */
interface Strategy {
    /** Stable identifier, used for navigation and saved settings. */
    val id: String
    val displayName: String

    /** Which part of the option chain to download for this strategy. */
    val chainSelection: ChainSelection

    /** Every trade worth evaluating from [chain] (cheap structural filters only). */
    fun candidates(chain: OptionChain, criteria: ScreenCriteria): List<Trade>

    /** Full evaluation of one candidate, or null if it fails any filter. */
    fun evaluate(trade: Trade, market: MarketContext, criteria: ScreenCriteria): Evaluation?
}

/** Restricts the chain download: [side] null means both sides. */
data class ChainSelection(val side: Side?, val outOfTheMoneyOnly: Boolean)

/** User inputs and settings that drive a screen. */
data class ScreenCriteria(
    /** Percent, e.g. 75.0. */
    val minProbability: Double,
    /** Minimum distance of the sold strike below the underlying price, percent. */
    val minPercentBelow: Double,
    /** Percent. */
    val minAnnualReturn: Double,
    /** Dollars per share. A price only counts as "profitable" above this P/L. */
    val minProfitPerShare: Double,
    /** Dollars available for the trade. */
    val maxMargin: Double,
    /** Dollars per contract per leg. */
    val commissionPerContract: Double,
) {
    val commissionPerShare: Double get() = commissionPerContract / 100.0

    /** Highest strike allowed for the sold put. */
    fun maxShortStrike(underlyingPrice: Double): Double = underlyingPrice * (1.0 - minPercentBelow / 100.0)
}

/** Market state shared by all candidates in one screen. */
data class MarketContext(
    val underlying: String,
    val underlyingPrice: Double,
    val expiration: Instant,
    val now: Instant,
) {
    /** Time to expiration in years (fractional, measured to the 4 PM ET settlement). */
    val years: Double = MarketTime.yearsUntil(expiration, now)

    /** Time to expiration in fractional calendar days. */
    val days: Double get() = years * 365.0
}

/** A candidate that passed every filter, with its metrics. Dollar amounts are totals for all contracts. */
data class Evaluation(
    val trade: Trade,
    val contracts: Int,
    val marginPerContract: Double,
    /** Probability of ending with a profit above the minimum profit, percent. */
    val probability: Double,
    val maxProfit: Double,
    /** Negative. */
    val maxLoss: Double,
    val profitLossRatio: Double,
    /** Percent. */
    val annualizedReturn: Double,
    /** Price distribution used for this trade's probabilities (also used by the chart). */
    val distribution: PriceDistribution,
) {
    val totalMargin: Double get() = contracts * marginPerContract
}
