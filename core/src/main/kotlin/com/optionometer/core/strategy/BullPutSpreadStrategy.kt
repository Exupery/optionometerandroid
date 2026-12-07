package com.optionometer.core.strategy

import com.optionometer.core.margin.MarginRules
import com.optionometer.core.math.PriceDistribution
import com.optionometer.core.model.OptionChain
import com.optionometer.core.model.Side
import com.optionometer.core.model.Trade
import kotlin.math.abs
import kotlin.math.floor

/**
 * Selling a bull put spread: sell a put and buy a lower-strike put with the
 * same expiration, for a net credit.
 */
object BullPutSpreadStrategy : Strategy {
    override val id = "bull-put-spreads"
    override val displayName = "Bull Put Spreads"

    // Both legs sit below the current price, so out-of-the-money puts are all
    // that's needed.
    override val chainSelection = ChainSelection(side = Side.PUT, outOfTheMoneyOnly = true)

    /** oomwin's assumed loss when a spread loses, as a share of its max loss (managed exit). */
    const val TYPICAL_LOSS_SHARE_NARROW = 0.30
    const val TYPICAL_LOSS_SHARE_WIDE = 0.15

    /** Spreads narrower than this share of the short strike use [TYPICAL_LOSS_SHARE_NARROW]. */
    const val NARROW_SPREAD_WIDTH = 0.01

    override fun candidates(chain: OptionChain, criteria: ScreenCriteria): List<Trade> {
        val maxShortStrike = criteria.maxShortStrike(chain.underlyingPrice)
        val puts = chain.puts.filter { it.strike <= maxShortStrike && it.impliedVolatility > 0.0 }
        val trades = mutableListOf<Trade>()
        for (i in puts.indices) {
            val long = puts[i]
            if (long.ask <= 0.0) continue
            for (j in i + 1 until puts.size) {
                val short = puts[j]
                if (short.bid <= 0.0 || short.strike <= long.strike) continue
                trades += Trade(buys = listOf(long), sells = listOf(short), commissionPerShare = criteria.commissionPerShare)
            }
        }
        return trades
    }

    override fun evaluate(trade: Trade, market: MarketContext, criteria: ScreenCriteria): Evaluation? {
        if (trade.buys.size != 1 || trade.sells.size != 1) return null
        val long = trade.buys.single()
        val short = trade.sells.single()
        if (long.side != Side.PUT || short.side != Side.PUT || long.strike >= short.strike) return null

        val credit = short.bid - long.ask
        val maxProfitPerShare = credit - trade.totalCommission
        // The best case (price above the short strike) must clear the minimum profit.
        if (maxProfitPerShare <= criteria.minProfitPerShare) return null

        val distribution = PriceDistribution(market.underlyingPrice, short.impliedVolatility, market.years)
        val probability = TradeMath.probabilityOfProfit(trade, distribution, criteria.minProfitPerShare) * 100.0
        if (probability < criteria.minProbability) return null

        val width = short.strike - long.strike
        val marginPerContract = MarginRules.creditSpreadMarginPerContract(width, credit)
        if (marginPerContract <= 0.0) return null
        val contracts = floor(criteria.maxMargin / marginPerContract).toInt()
        if (contracts < 1) return null

        val maxLossPerShare = -(width - credit + trade.totalCommission)
        val scale = contracts * 100.0
        val maxProfit = maxProfitPerShare * scale
        val maxLoss = maxLossPerShare * scale

        val lossShare = if (width / short.strike < NARROW_SPREAD_WIDTH) TYPICAL_LOSS_SHARE_NARROW else TYPICAL_LOSS_SHARE_WIDE
        val annualizedReturn = TradeMath.annualizedReturn(
            probability = probability,
            maxProfit = maxProfit,
            typicalLoss = maxLoss * lossShare,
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
            profitLossRatio = maxProfitPerShare / abs(maxLossPerShare),
            annualizedReturn = annualizedReturn,
            distribution = distribution,
        )
    }
}
