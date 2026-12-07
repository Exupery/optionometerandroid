package com.optionometer.core.service

import com.optionometer.core.market.MarketTime
import com.optionometer.core.marketdata.MarketDataApi
import com.optionometer.core.marketdata.MarketDataException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate

/** The expiration actually used for a requested date. */
data class ResolvedExpiration(val requested: LocalDate, val actual: LocalDate) {
    /** True when nothing expired on the requested date and a later expiration was used. */
    val isSubstitute: Boolean get() = actual != requested
}

/**
 * Picks the first expiration on or after a requested date that hasn't
 * settled yet. Expiration lists are cached per symbol for the trading day,
 * so refreshes don't spend another credit.
 */
class ExpirationResolver(
    private val api: MarketDataApi,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val mutex = Mutex()
    private val cache = mutableMapOf<String, Pair<LocalDate, List<LocalDate>>>()

    suspend fun resolve(symbol: String, requested: LocalDate): ResolvedExpiration {
        val key = symbol.uppercase()
        val expirations = expirationsFor(key)
        val now = clock.instant()
        val actual = expirations.firstOrNull { it >= requested && MarketTime.expirationInstant(it).isAfter(now) }
            ?: throw MarketDataException(
                MarketDataException.Kind.NO_DATA,
                "No $key options expire on or after $requested",
            )
        return ResolvedExpiration(requested, actual)
    }

    private suspend fun expirationsFor(symbol: String): List<LocalDate> {
        val today = MarketTime.today(clock)
        mutex.withLock { cache[symbol]?.takeIf { it.first == today }?.let { return it.second } }
        val expirations = try {
            api.expirations(symbol)
        } catch (e: MarketDataException) {
            if (e.kind == MarketDataException.Kind.NO_DATA) {
                throw MarketDataException(MarketDataException.Kind.NO_DATA, "No options found for $symbol", e)
            }
            throw e
        }
        mutex.withLock { cache[symbol] = today to expirations }
        return expirations
    }
}
