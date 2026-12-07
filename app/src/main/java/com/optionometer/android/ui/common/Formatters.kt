package com.optionometer.android.ui.common

import java.text.NumberFormat
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

object Formatters {
    private val wholeNumber: NumberFormat = NumberFormat.getIntegerInstance(Locale.US)
    private val dateFormat = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.US)
    private val shortDateFormat = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
    private val monthDayFormat = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val timeFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private val dateTimeFormat = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US)

    /** "$1,235" / "-$1,235" — rounded to whole dollars like oomwin. */
    fun dollars(value: Double): String {
        val rounded = value.roundToLong()
        return if (rounded < 0) "-$" + wholeNumber.format(-rounded) else "$" + wholeNumber.format(rounded)
    }

    /** "$721.43" */
    fun price(value: Double): String = "$" + String.format(Locale.US, "%,.2f", value)

    /** "12.34%" */
    fun percent(value: Double, decimals: Int = 2): String = String.format(Locale.US, "%.${decimals}f%%", value)

    fun wholeNumber(value: Number): String = wholeNumber.format(value)

    /** Chart axis/readout number: grouped integer at 1,000 and above, otherwise 2 decimals. */
    fun chartNumber(value: Double): String =
        if (abs(value) >= 1000.0) wholeNumber.format(value.roundToLong()) else String.format(Locale.US, "%.2f", value)

    fun date(date: LocalDate): String = dateFormat.format(date)

    fun shortDate(date: LocalDate): String = shortDateFormat.format(date)

    /** "Using Mon, Dec 14; no SPY options expiring Dec 12" */
    fun substituteExpiration(symbol: String, requested: LocalDate, actual: LocalDate): String =
        "Using ${shortDate(actual)}; no $symbol options expiring ${monthDayFormat.format(requested)}"

    /** "10:42 AM" today, otherwise "Dec 6, 3:15 PM", in the phone's time zone. */
    fun timestamp(instant: Instant, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String {
        val time = instant.atZone(zone)
        return if (time.toLocalDate() == now.atZone(zone).toLocalDate()) timeFormat.format(time) else dateTimeFormat.format(time)
    }

    /** "just now", "45s ago", "3m ago", "2h 5m ago". */
    fun age(from: Instant, now: Instant): String {
        val seconds = Duration.between(from, now).seconds.coerceAtLeast(0)
        return when {
            seconds < 5 -> "just now"
            seconds < 60 -> "${seconds}s ago"
            seconds < 3600 -> "${seconds / 60}m ago"
            else -> "${seconds / 3600}h ${(seconds % 3600) / 60}m ago"
        }
    }

    /** Dollars and cents for an editable field: 0.5 -> "0.50", 1.125 -> "1.125". */
    fun money(value: Double): String =
        if (java.math.BigDecimal.valueOf(value).stripTrailingZeros().scale() <= 2) String.format(Locale.US, "%.2f", value) else editable(value)

    /** Plain decimal for an editable field: 0.5 -> "0.5", 50000.0 -> "50000". */
    fun editable(value: Double): String =
        java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
}
