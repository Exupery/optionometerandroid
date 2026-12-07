package com.optionometer.core.market

import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.max

/** Market-calendar helpers. All market dates are in US Eastern time. */
object MarketTime {
    val ZONE: ZoneId = ZoneId.of("America/New_York")

    /** Equity and ETF options settle at the 4:00 PM ET close on expiration day. */
    val CLOSE: LocalTime = LocalTime.of(16, 0)

    private const val SECONDS_PER_YEAR = 365.0 * 24.0 * 60.0 * 60.0

    /**
     * Smallest time to expiration used in pricing (one hour), so the math
     * stays well-behaved in the last minutes before expiration.
     */
    const val MIN_YEARS = 1.0 / (365.0 * 24.0)

    fun today(clock: Clock): LocalDate = LocalDate.now(clock.withZone(ZONE))

    /** The settlement instant for options expiring on [date]. */
    fun expirationInstant(date: LocalDate): Instant = ZonedDateTime.of(date, CLOSE, ZONE).toInstant()

    /** Fractional years (365-day) from [now] until [expiration], floored at [MIN_YEARS]. */
    fun yearsUntil(expiration: Instant, now: Instant): Double =
        max(Duration.between(now, expiration).seconds / SECONDS_PER_YEAR, MIN_YEARS)

    /** Whole calendar days from [today] to [expirationDate] (the usual "DTE"). */
    fun calendarDaysUntil(expirationDate: LocalDate, today: LocalDate): Int =
        ChronoUnit.DAYS.between(today, expirationDate).toInt()

    /** The first Friday strictly after [today]: Monday 12/7 -> 12/11, Friday 12/11 -> 12/18. */
    fun nextFriday(today: LocalDate): LocalDate = today.with(TemporalAdjusters.next(DayOfWeek.FRIDAY))
}
