package com.optionometer.core.strategy

import com.optionometer.core.margin.MarginRules
import com.optionometer.core.math.PriceDistribution
import com.optionometer.core.model.OptionChain
import com.optionometer.core.model.Side
import com.optionometer.core.model.Trade
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Selling uncovered (naked) puts. */
object NakedPutStrategy : Strategy {
    override val id = "naked-puts"
    override val displayName = "Naked Puts"

    override val chainSelection = ChainSelection(side = Side.PUT, outOfTheMoneyOnly = true)

    /**
     * A naked put's loss is unbounded down to zero, so (like oomwin) "max loss"
     * is the loss at the price the underlying has this probability of falling
     * below.
     */
    const val MAX_LOSS_PROBABILITY = 0.05

    override fun candidates(chain: OptionChain, criteria: ScreenCriteria): List<Trade> {
        val maxShortStrike = criteria.maxShortStrike(chain.underlyingPrice)
        return chain.puts
            .filter { it.strike <= maxShortStrike && it.bid > 0.0 && it.impliedVolatility > 0.0 }
            .map { Trade(buys = emptyList(), sells = listOf(it), commissionPerShare = criteria.commissionPerShare) }
    }

    override fun evaluate(trade: Trade, market: MarketContext, criteria: ScreenCriteria): Evaluation? {
        if (trade.buys.isNotEmpty() || trade.sells.size != 1) return null
        val put = trade.sells.single()
        if (put.side != Side.PUT) return null

        val maxProfitPerShare = put.bid - trade.totalCommission
        if (maxProfitPerShare <= criteria.minProfitPerShare) return null

        val distribution = PriceDistribution(market.underlyingPrice, put.impliedVolatility, market.years)
        val probability = TradeMath.probabilityOfProfit(trade, distribution, criteria.minProfitPerShare) * 100.0
        if (probability < criteria.minProbability) return null

        val marginPerContract = MarginRules.nakedPutMarginPerContract(put, market.underlyingPrice)
        val contracts = floor(criteria.maxMargin / marginPerContract).toInt()
        if (contracts < 1) return null
        val scale = contracts * 100.0

        // Max loss: loss at the 5%-probability price, kept at least $1 below the
        // strike so it is never zero (oomwin's rule).
        val worstPrice = min(distribution.quantile(MAX_LOSS_PROBABILITY), put.strike - 1.0)
        val maxLossPerShare = -max(0.0, (put.strike - worstPrice) - maxProfitPerShare)

        // Typical loss: loss at the price halfway (in probability) between the
        // breakeven and the max-loss price (oomwin's rule). It can never be a gain.
        val breakeven = put.strike - maxProfitPerShare
        val typicalLossProbability = (distribution.cdf(breakeven) + MAX_LOSS_PROBABILITY) / 2.0
        val typicalLossPrice = distribution.quantile(typicalLossProbability)
        val typicalLossPerShare = max(0.0, put.strike - typicalLossPrice) - maxProfitPerShare
        val maxLoss = maxLossPerShare * scale
        val typicalLoss = min(max(-typicalLossPerShare * scale, maxLoss), 0.0)

        val maxProfit = maxProfitPerShare * scale
        val annualizedReturn = TradeMath.annualizedReturn(
            probability = probability,
            maxProfit = maxProfit,
            typicalLoss = typicalLoss,
            marginUsed = contracts * marginPerContract,
            days = market.days,
        )
        if (annualizedReturn < criteria.minAnnualReturn) return null

        return Evaluation(
            trade = trade,
            contracts = contracts,
            marginPerContract = marginPerContract,
            probability = probability,
            maxProfit = maxProfit,
            maxLoss = maxLoss,
            profitLossRatio = if (maxLossPerShare < 0.0) maxProfitPerShare / -maxLossPerShare else maxProfitPerShare,
            annualizedReturn = annualizedReturn,
            distribution = distribution,
        )
    }
}
