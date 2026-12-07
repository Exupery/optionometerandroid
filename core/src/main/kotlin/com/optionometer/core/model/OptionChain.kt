package com.optionometer.core.model

import com.optionometer.core.market.MarketTime
import java.time.Instant
import java.time.LocalDate

/** All fetched contracts for one underlying and one expiration. */
data class OptionChain(
    val underlying: String,
    val underlyingPrice: Double,
    val expiration: Instant,
    val options: List<OptionContract>,
) {
    val puts: List<OptionContract> by lazy {
        options.filter { it.side == Side.PUT }.sortedBy { it.strike }
    }
    val calls: List<OptionContract> by lazy {
        options.filter { it.side == Side.CALL }.sortedBy { it.strike }
    }
    val expirationDate: LocalDate
        get() = expiration.atZone(MarketTime.ZONE).toLocalDate()
}
