package com.optionometer.core.market

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class MarketTimeTest {

    @Test
    fun `next Friday is strictly after today`() {
        assertEquals(LocalDate.of(2026, 12, 11), MarketTime.nextFriday(LocalDate.of(2026, 12, 7))) // Monday
        assertEquals(LocalDate.of(2026, 12, 11), MarketTime.nextFriday(LocalDate.of(2026, 12, 10))) // Thursday
        assertEquals(LocalDate.of(2026, 12, 18), MarketTime.nextFriday(LocalDate.of(2026, 12, 11))) // Friday
        assertEquals(LocalDate.of(2026, 12, 18), MarketTime.nextFriday(LocalDate.of(2026, 12, 12))) // Saturday
    }

    @Test
    fun `expiration is 4 PM Eastern in winter and summer`() {
        assertEquals(Instant.parse("2026-12-18T21:00:00Z"), MarketTime.expirationInstant(LocalDate.of(2026, 12, 18)))
        assertEquals(Instant.parse("2026-07-17T20:00:00Z"), MarketTime.expirationInstant(LocalDate.of(2026, 7, 17)))
    }

    @Test
    fun `years until expiration are fractional with a one hour floor`() {
        val expiration = Instant.parse("2026-12-18T21:00:00Z")
        assertEquals(1.0, MarketTime.yearsUntil(expiration, expiration.minus(Duration.ofDays(365))), 1e-12)
        assertEquals(0.5 / 365.0, MarketTime.yearsUntil(expiration, expiration.minus(Duration.ofHours(12))), 1e-12)
        assertEquals(MarketTime.MIN_YEARS, MarketTime.yearsUntil(expiration, expiration.plusSeconds(60)))
    }

    @Test
    fun `today is the Eastern date`() {
        // 10 PM Eastern on Monday 12/7 is already Tuesday in UTC.
        val clock = Clock.fixed(Instant.parse("2026-12-08T03:00:00Z"), ZoneOffset.UTC)
        assertEquals(LocalDate.of(2026, 12, 7), MarketTime.today(clock))
    }

    @Test
    fun `calendar days to expiration`() {
        assertEquals(4, MarketTime.calendarDaysUntil(LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 7)))
        assertEquals(0, MarketTime.calendarDaysUntil(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 7)))
    }
}
