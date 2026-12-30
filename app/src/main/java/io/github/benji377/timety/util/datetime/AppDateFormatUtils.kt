package io.github.benji377.timety.util.datetime

import android.content.res.Resources
import android.text.format.DateFormat
import io.github.benji377.timety.R
import io.github.benji377.timety.util.task.Due
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/** Locale- and user-preference-aware date/time formatting shared across the app's UI. */
object AppDateFormatUtils {
    /** Formats a duration as `mm:ss`, e.g. a focus timer's elapsed or remaining time. */
    fun formatDuration(totalSeconds: Int): String {
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return "%02d:%02d".format(minutes, seconds)
    }

    /** Compact human duration in [res]'s language: "45m", "2h", "2h 30m" in English. */
    fun formatMinutesCompact(res: Resources, minutes: Int): String {
        if (minutes < 60) return res.getString(R.string.commonDurationMinutes, minutes)
        val hours = minutes / 60
        val rem = minutes % 60
        return if (rem == 0) res.getString(R.string.commonDurationHours, hours)
        else res.getString(R.string.commonDurationHoursMinutes, hours, rem)
    }

    /**
     * Duration for cells too narrow for [formatMinutesCompact], at most four characters in English:
     * "45m" under an hour, tenths of an hour below ten hours ("5.3h", "2h"), whole hours above.
     */
    fun formatMinutesTiny(res: Resources, minutes: Int, locale: Locale = Locale.getDefault()): String {
        if (minutes < 60) return res.getString(R.string.commonDurationMinutes, minutes)
        val tenths = (minutes / 6.0).roundToInt()
        if (tenths >= 100) return res.getString(R.string.commonDurationHours, (minutes / 60.0).roundToInt())
        if (tenths % 10 == 0) return res.getString(R.string.commonDurationHours, tenths / 10)
        val separator = DecimalFormatSymbols.getInstance(locale).decimalSeparator
        return res.getString(R.string.commonDurationHoursDecimal, "${tenths / 10}$separator${tenths % 10}")
    }

    /** Parses "HH:mm" leniently; falls back to the given default and clamps to valid ranges. */
    fun parseHHmm(value: String, defaultHour: Int = 8, defaultMinute: Int = 0): Pair<Int, Int> {
        val parts = value.split(":")
        val hour = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: defaultHour
        val minute = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: defaultMinute
        return hour.coerceIn(0, 23) to minute.coerceIn(0, 59)
    }

    // Formatters are immutable and thread-safe but not cheap to build, and these run per
    // list row on every recomposition - cache them per (pattern, locale).
    private val formatterCache = ConcurrentHashMap<String, DateTimeFormatter>()

    private fun cached(key: String, create: () -> DateTimeFormatter): DateTimeFormatter =
        formatterCache.getOrPut(key, create)

    private fun dateFormatter(dateFormatCode: String, locale: Locale): DateTimeFormatter =
        cached("d|$dateFormatCode|$locale") {
            if (dateFormatCode == "System" || dateFormatCode.isBlank()) {
                DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale)
            } else {
                DateTimeFormatter.ofPattern(dateFormatCode, locale)
            }
        }

    private fun timeFormatter(use24Hour: Boolean, locale: Locale): DateTimeFormatter =
        cached("t|$use24Hour|$locale") {
            DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm a", locale)
        }

    fun formatDate(
        date: LocalDate,
        dateFormatCode: String,
        locale: Locale = Locale.getDefault()
    ): String = date.format(dateFormatter(dateFormatCode, locale))

    fun formatDate(
        instant: Instant,
        dateFormatCode: String,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault()
    ): String = formatDate(instant.atZone(zone).toLocalDate(), dateFormatCode, locale)

    fun formatTime(
        time: LocalTime,
        use24Hour: Boolean,
        locale: Locale = Locale.getDefault()
    ): String = time.format(timeFormatter(use24Hour, locale))

    fun formatTime(
        instant: Instant,
        use24Hour: Boolean,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault()
    ): String = formatTime(instant.atZone(zone).toLocalTime(), use24Hour, locale)

    fun formatTimeWithSeconds(
        instant: Instant,
        use24Hour: Boolean,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault()
    ): String = instant.atZone(zone).toLocalTime().format(
        cached("ts|$use24Hour|$locale") {
            DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm:ss" else "h:mm:ss a", locale)
        }
    )

    fun formatTimeOfDay(
        hour: Int,
        minute: Int,
        use24Hour: Boolean,
        locale: Locale = Locale.getDefault()
    ): String = formatTime(LocalTime.of(hour, minute), use24Hour, locale)

    fun formatTimeOfDay(
        hhmm: String,
        use24Hour: Boolean,
        locale: Locale = Locale.getDefault()
    ): String {
        val (hour, minute) = parseHHmm(hhmm)
        return formatTimeOfDay(hour, minute, use24Hour, locale)
    }

    /** The due date, with its time when it has one. */
    fun formatDue(
        due: Due,
        dateFormatCode: String,
        use24Hour: Boolean,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault()
    ): String =
        if (due.hasTime) formatDateTime(due.at, dateFormatCode, use24Hour, zone, locale)
        else formatDate(due.at, dateFormatCode, zone, locale)

    fun formatDateTime(
        instant: Instant,
        dateFormatCode: String,
        use24Hour: Boolean,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault()
    ): String {
        val ldt: LocalDateTime = instant.atZone(zone).toLocalDateTime()
        return "${ldt.toLocalDate().format(dateFormatter(dateFormatCode, locale))} " +
                ldt.toLocalTime().format(timeFormatter(use24Hour, locale))
    }

    /** "July 2026", in the order and grammar [locale] uses (standalone month, "2026年7月"). */
    fun formatMonthYear(
        date: LocalDate,
        locale: Locale = Locale.getDefault()
    ): String = date.format(localized("MMMMy", locale))

    /** "Jul 5", in the order [locale] uses ("5. Juli" in German). */
    fun formatShortDate(
        date: LocalDate,
        locale: Locale = Locale.getDefault()
    ): String = date.format(localized("MMMd", locale))

    /** "Sun 5", in the order [locale] uses. */
    fun formatWeekdayDay(
        date: LocalDate,
        locale: Locale = Locale.getDefault()
    ): String = date.format(localized("EEEd", locale))

    // A fixed pattern like "MMM d" puts the day after the month in every language, so ask Android
    // for each language's own pattern for these fields.
    private fun localized(skeleton: String, locale: Locale): DateTimeFormatter = cached("$skeleton|$locale") {
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
    }
}
