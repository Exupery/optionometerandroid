package com.optionometer.core.marketdata

import com.optionometer.core.model.OptionContract
import com.optionometer.core.model.Side
import java.time.LocalDate

/** The Market Data endpoints the app uses (an interface so services can be tested with fakes). */
interface MarketDataApi {
    /** Expiration dates with listed options, ascending. Costs 1 credit. */
    suspend fun expirations(symbol: String): List<LocalDate>

    /** Option chain for one expiration. Costs 1 credit per option returned. */
    suspend fun optionChain(query: ChainQuery): ChainData
}

data class ChainQuery(
    val symbol: String,
    val expiration: LocalDate,
    /** Null for both calls and puts. */
    val side: Side? = null,
    val outOfTheMoneyOnly: Boolean = false,
    /** Keep only this many strikes nearest the money (per side when [side] is null). */
    val strikeLimit: Int? = null,
    /** Inclusive strike range. */
    val minStrike: Double? = null,
    val maxStrike: Double? = null,
)

data class ChainData(
    val underlying: String,
    val underlyingPrice: Double,
    val options: List<OptionContract>,
)

class MarketDataException(val kind: Kind, message: String, cause: Throwable? = null) : Exception(message, cause) {
    enum class Kind { NO_DATA, UNAUTHORIZED, PAYMENT_REQUIRED, RATE_LIMITED, API_ERROR, NETWORK, BAD_RESPONSE }
}
