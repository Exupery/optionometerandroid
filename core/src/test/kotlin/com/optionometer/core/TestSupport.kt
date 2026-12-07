package com.optionometer.core

import com.optionometer.core.market.MarketTime
import com.optionometer.core.model.OptionContract
import com.optionometer.core.model.Side
import org.junit.jupiter.api.Assertions.fail
import java.time.Instant
import java.time.LocalDate

val TEST_EXPIRATION_DATE: LocalDate = LocalDate.of(2026, 12, 18)
val TEST_EXPIRATION: Instant = MarketTime.expirationInstant(TEST_EXPIRATION_DATE)

fun put(
    strike: Double,
    bid: Double = 1.0,
    ask: Double = bid + 0.02,
    iv: Double = 0.2,
    underlying: String = "SPY",
    expiration: Instant = TEST_EXPIRATION,
) = OptionContract(
    symbol = "$underlying-P-$strike",
    underlying = underlying,
    side = Side.PUT,
    strike = strike,
    expiration = expiration,
    bid = bid,
    ask = ask,
    impliedVolatility = iv,
)

fun call(
    strike: Double,
    bid: Double = 1.0,
    ask: Double = bid + 0.02,
    iv: Double = 0.2,
    underlying: String = "SPY",
    expiration: Instant = TEST_EXPIRATION,
) = put(strike, bid, ask, iv, underlying, expiration).copy(side = Side.CALL, symbol = "$underlying-C-$strike")

suspend inline fun <reified T : Throwable> assertThrowsSuspend(block: suspend () -> Unit): T {
    try {
        block()
    } catch (e: Throwable) {
        if (e is T) return e
        throw e
    }
    fail<Unit>("Expected ${T::class.simpleName} to be thrown")
    throw IllegalStateException()
}
