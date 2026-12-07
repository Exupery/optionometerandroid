package com.optionometer.android

import android.content.Context
import com.optionometer.android.data.SettingsRepository
import com.optionometer.core.marketdata.MarketDataClient
import com.optionometer.core.service.ExpirationResolver
import com.optionometer.core.service.ProbabilityService
import com.optionometer.core.service.ScreenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Clock

/** App-wide singletons, created once by [OptionometerApplication]. */
class AppContainer(context: Context) {

    val clock: Clock = Clock.systemUTC()

    /** For work that should outlive any one screen (e.g. saving the rate limit). */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val settingsRepository = SettingsRepository(context)

    private val marketDataClient = MarketDataClient(
        apiToken = BuildConfig.MARKETDATA_API_TOKEN,
        onRateLimit = { rateLimit ->
            val now = clock.instant()
            applicationScope.launch { settingsRepository.saveRateLimit(rateLimit.remaining, now) }
        },
    )

    private val expirationResolver = ExpirationResolver(marketDataClient, clock)

    val screenerService = ScreenerService(marketDataClient, expirationResolver, clock = clock)

    val probabilityService = ProbabilityService(marketDataClient, expirationResolver, clock)
}
