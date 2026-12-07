package com.optionometer.core.service

import com.optionometer.core.marketdata.ChainData
import com.optionometer.core.marketdata.ChainQuery
import com.optionometer.core.marketdata.MarketDataApi
import com.optionometer.core.marketdata.MarketDataException
import com.optionometer.core.model.OptionChain
import com.optionometer.core.screener.ScreenOutcome
import com.optionometer.core.screener.Screener
import com.optionometer.core.strategy.ScreenCriteria
import com.optionometer.core.strategy.Strategy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

/** Everything a results screen needs from one screen run. */
data class ScreenRun(
    val strategy: Strategy,
    val symbol: String,
    /** Underlying price when the chain was fetched. */
    val underlyingPrice: Double,
    val expiration: ResolvedExpiration,
    val expirationInstant: Instant,
    val fetchedAt: Instant,
    val criteria: ScreenCriteria,
    val outcome: ScreenOutcome,
    val optionsFetched: Int,
)

/** Fetches the chain a strategy needs and screens it. */
class ScreenerService(
    private val api: MarketDataApi,
    private val resolver: ExpirationResolver,
    private val screener: Screener = Screener(),
    private val clock: Clock = Clock.systemUTC(),
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    suspend fun run(
        strategy: Strategy,
        symbol: String,
        requestedExpiration: LocalDate,
        criteria: ScreenCriteria,
        maxStrikes: Int,
    ): ScreenRun {
        val ticker = symbol.trim().uppercase()
        val expiration = resolver.resolve(ticker, requestedExpiration)
        val data = api.optionChain(
            ChainQuery(
                symbol = ticker,
                expiration = expiration.actual,
                side = strategy.chainSelection.side,
                outOfTheMoneyOnly = strategy.chainSelection.outOfTheMoneyOnly,
                strikeLimit = maxStrikes,
            ),
        )
        val chain = data.toChain(ticker, expiration.actual)
        val now = clock.instant()
        val outcome = withContext(computeDispatcher) { screener.screen(strategy, chain, criteria, now) }
        return ScreenRun(
            strategy = strategy,
            symbol = ticker,
            underlyingPrice = chain.underlyingPrice,
            expiration = expiration,
            expirationInstant = chain.expiration,
            fetchedAt = now,
            criteria = criteria,
            outcome = outcome,
            optionsFetched = data.options.size,
        )
    }
}

/** Builds a single-expiration chain, using the settlement time Market Data reports. */
internal fun ChainData.toChain(symbol: String, expiration: LocalDate): OptionChain {
    if (options.isEmpty()) {
        throw MarketDataException(MarketDataException.Kind.NO_DATA, "No usable $symbol options for $expiration")
    }
    val settlement = options.groupingBy { it.expiration }.eachCount().maxBy { it.value }.key
    return OptionChain(symbol, underlyingPrice, settlement, options.filter { it.expiration == settlement })
}
