package io.github.benji377.timety.util.datetime

import org.junit.Assert.assertEquals
import org.junit.Test
import io.github.benji377.timety.util.task.Due
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

class AppDateFormatUtilsTest {
    @Test
    fun testFormatDuration() {
        assertEquals("00:00", AppDateFormatUtils.formatDuration(0))
        assertEquals("00:59", AppDateFormatUtils.formatDuration(59))
        assertEquals("01:00", AppDateFormatUtils.formatDuration(60))
        assertEquals("25:00", AppDateFormatUtils.formatDuration(25 * 60))
        // Durations over an hour stay in minutes, matching the gauge display.
        assertEquals("90:00", AppDateFormatUtils.formatDuration(90 * 60))
    }

    @Test
    fun testFormatMinutesTinyStaysWithinFourCharacters() {
        assertEquals("0m", AppDateFormatUtils.formatMinutesTiny(0, Locale.US))
        assertEquals("59m", AppDateFormatUtils.formatMinutesTiny(59, Locale.US))
        assertEquals("1h", AppDateFormatUtils.formatMinutesTiny(60, Locale.US))
        assertEquals("5.3h", AppDateFormatUtils.formatMinutesTiny(320, Locale.US))
        assertEquals("5,3h", AppDateFormatUtils.formatMinutesTiny(320, Locale.GERMANY))
        // 9h 57m rounds to ten tenths-of-hours, so it switches to whole hours instead of "10.0h".
        assertEquals("10h", AppDateFormatUtils.formatMinutesTiny(597, Locale.US))
        assertEquals("12h", AppDateFormatUtils.formatMinutesTiny(12 * 60 + 20, Locale.US))
        assertEquals("100h", AppDateFormatUtils.formatMinutesTiny(100 * 60, Locale.US))
    }

    @Test
    fun testFormatTimeOfDay24Hour() {
        assertEquals("00:00", AppDateFormatUtils.formatTimeOfDay(0, 0, use24Hour = true, locale = Locale.US))
        assertEquals("13:05", AppDateFormatUtils.formatTimeOfDay(13, 5, use24Hour = true, locale = Locale.US))
        assertEquals("23:59", AppDateFormatUtils.formatTimeOfDay(23, 59, use24Hour = true, locale = Locale.US))
    }

    @Test
    fun testFormatDateWithExplicitPattern() {
        val date = LocalDate.of(2026, 7, 5)
        assertEquals("05/07/2026", AppDateFormatUtils.formatDate(date, "dd/MM/yyyy", Locale.US))
        assertEquals("2026-07-05", AppDateFormatUtils.formatDate(date, "yyyy-MM-dd", Locale.US))
    }

    @Test
    fun timesFollowThe12Or24HourSetting() {
        val instant = LocalDate.of(2026, 7, 5).atTime(15, 4, 9).atZone(ZoneOffset.UTC).toInstant()
        assertEquals("15:04:09", AppDateFormatUtils.formatTimeWithSeconds(instant, true, ZoneOffset.UTC, Locale.US))
        assertEquals("3:04:09 PM", AppDateFormatUtils.formatTimeWithSeconds(instant, false, ZoneOffset.UTC, Locale.US))
        assertEquals("3:04 PM", AppDateFormatUtils.formatTime(instant, false, ZoneOffset.UTC, Locale.US))
        assertEquals("07:30", AppDateFormatUtils.formatTimeOfDay("07:30", use24Hour = true, locale = Locale.US))
        assertEquals("7:30 AM", AppDateFormatUtils.formatTimeOfDay("07:30", use24Hour = false, locale = Locale.US))
    }

    @Test
    fun dueDates_showTheirTimeOnlyWhenTheyHaveOne() {
        val day = LocalDate.of(2026, 7, 5)
        val timed = Due(day.atTime(9, 15).atZone(ZoneOffset.UTC).toInstant(), hasTime = true)
        val allDay = Due(day.atStartOfDay(ZoneOffset.UTC).toInstant(), hasTime = false)

        assertEquals("05.07.2026 09:15", AppDateFormatUtils.formatDue(timed, "dd.MM.yyyy", true, ZoneOffset.UTC, Locale.US))
        assertEquals("05.07.2026", AppDateFormatUtils.formatDue(allDay, "dd.MM.yyyy", true, ZoneOffset.UTC, Locale.US))
        assertEquals("7/5/26 9:15 AM", AppDateFormatUtils.formatDateTime(timed.at, "System", false, ZoneOffset.UTC, Locale.US))
    }

    @Test
    fun testFormatShortDateAndMonthYear() {
        val date = LocalDate.of(2026, 7, 5)
        assertEquals("Jul 5", AppDateFormatUtils.formatShortDate(date, Locale.US))
        assertEquals("July 2026", AppDateFormatUtils.formatMonthYear(date, Locale.US))
    }
}
