package com.optionometer.android.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate

/** The values on the Settings screen. */
data class AppSettings(
    val maxStrikes: Int = 100,
    /** Dollars per contract per leg. */
    val commission: Double = 0.50,
    /** Percent. */
    val minAnnualReturn: Double = 5.0,
    /** Dollars per share. */
    val minProfitAmount: Double = 0.05,
    /** Dollars, shared by every mode. */
    val maxMargin: Double = 50_000.0,
)

/** Last-used inputs for one screener mode. */
data class SavedScreenerInputs(
    val symbol: String = "SPY",
    val minProbability: Double = 75.0,
    val minPercentBelow: Double = 3.0,
    /** Null means "use the default" (next Friday). */
    val expiration: LocalDate? = null,
)

data class SavedProbabilityInputs(
    val symbol: String = "SPY",
    val date: LocalDate? = null,
)

data class RateLimitStatus(val remaining: Int, val updatedAt: Instant)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Persists settings, the last inputs of each mode, and the last known API rate limit. */
class SettingsRepository(context: Context) {

    private val store = context.applicationContext.dataStore

    val settings: Flow<AppSettings> = store.data.map { p ->
        val defaults = AppSettings()
        AppSettings(
            maxStrikes = p[MAX_STRIKES] ?: defaults.maxStrikes,
            commission = p[COMMISSION] ?: defaults.commission,
            minAnnualReturn = p[MIN_ANNUAL_RETURN] ?: defaults.minAnnualReturn,
            minProfitAmount = p[MIN_PROFIT_AMOUNT] ?: defaults.minProfitAmount,
            maxMargin = p[MAX_MARGIN] ?: defaults.maxMargin,
        )
    }

    suspend fun saveSettings(settings: AppSettings) {
        store.edit { p ->
            p[MAX_STRIKES] = settings.maxStrikes
            p[COMMISSION] = settings.commission
            p[MIN_ANNUAL_RETURN] = settings.minAnnualReturn
            p[MIN_PROFIT_AMOUNT] = settings.minProfitAmount
            p[MAX_MARGIN] = settings.maxMargin
        }
    }

    fun screenerInputs(strategyId: String): Flow<SavedScreenerInputs> = store.data.map { p ->
        val keys = ScreenerKeys(strategyId)
        val defaults = SavedScreenerInputs()
        SavedScreenerInputs(
            symbol = p[keys.symbol] ?: defaults.symbol,
            minProbability = p[keys.minProbability] ?: defaults.minProbability,
            minPercentBelow = p[keys.minPercentBelow] ?: defaults.minPercentBelow,
            expiration = p[keys.expiration]?.let(::parseDate),
        )
    }

    suspend fun saveScreenerInputs(strategyId: String, inputs: SavedScreenerInputs) {
        val keys = ScreenerKeys(strategyId)
        store.edit { p ->
            p[keys.symbol] = inputs.symbol
            p[keys.minProbability] = inputs.minProbability
            p[keys.minPercentBelow] = inputs.minPercentBelow
            if (inputs.expiration != null) p[keys.expiration] = inputs.expiration.toString() else p.remove(keys.expiration)
        }
    }

    val probabilityInputs: Flow<SavedProbabilityInputs> = store.data.map { p ->
        SavedProbabilityInputs(
            symbol = p[PROBABILITY_SYMBOL] ?: SavedProbabilityInputs().symbol,
            date = p[PROBABILITY_DATE]?.let(::parseDate),
        )
    }

    suspend fun saveProbabilityInputs(inputs: SavedProbabilityInputs) {
        store.edit { p ->
            p[PROBABILITY_SYMBOL] = inputs.symbol
            if (inputs.date != null) p[PROBABILITY_DATE] = inputs.date.toString() else p.remove(PROBABILITY_DATE)
        }
    }

    val rateLimit: Flow<RateLimitStatus?> = store.data.map { p ->
        val remaining = p[RATE_LIMIT_REMAINING] ?: return@map null
        val updatedAt = p[RATE_LIMIT_UPDATED_AT] ?: return@map null
        RateLimitStatus(remaining, Instant.ofEpochMilli(updatedAt))
    }

    suspend fun saveRateLimit(remaining: Int, at: Instant) {
        store.edit { p ->
            p[RATE_LIMIT_REMAINING] = remaining
            p[RATE_LIMIT_UPDATED_AT] = at.toEpochMilli()
        }
    }

    private class ScreenerKeys(strategyId: String) {
        val symbol = stringPreferencesKey("screener.$strategyId.symbol")
        val minProbability = doublePreferencesKey("screener.$strategyId.min_probability")
        val minPercentBelow = doublePreferencesKey("screener.$strategyId.min_percent_below")
        val expiration = stringPreferencesKey("screener.$strategyId.expiration")
    }

    private companion object {
        val MAX_STRIKES = intPreferencesKey("max_strikes")
        val COMMISSION = doublePreferencesKey("commission")
        val MIN_ANNUAL_RETURN = doublePreferencesKey("min_annual_return")
        val MIN_PROFIT_AMOUNT = doublePreferencesKey("min_profit_amount")
        val MAX_MARGIN = doublePreferencesKey("max_margin")
        val PROBABILITY_SYMBOL = stringPreferencesKey("probability.symbol")
        val PROBABILITY_DATE = stringPreferencesKey("probability.date")
        val RATE_LIMIT_REMAINING = intPreferencesKey("rate_limit.remaining")
        val RATE_LIMIT_UPDATED_AT = longPreferencesKey("rate_limit.updated_at")

        fun parseDate(value: String): LocalDate? = runCatching { LocalDate.parse(value) }.getOrNull()
    }
}
