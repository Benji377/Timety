package io.github.benji377.timety.util.stats

import io.github.benji377.timety.data.model.focus.DistractionEntity
import io.github.benji377.timety.data.model.focus.FocusSessionEntity
import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A part of the day, using the same hours as the app's time-of-day labels. */
enum class DayPart {
    MORNING,
    AFTERNOON,
    EVENING,
    NIGHT;

    companion object {
        /** The part of the day containing [hour] (0 to 23). */
        fun of(hour: Int): DayPart = when (hour) {
            in 5..11 -> MORNING
            in 12..16 -> AFTERNOON
            in 17..20 -> EVENING
            else -> NIGHT
        }
    }
}

/** The weekday and part of the day holding the most focus minutes. */
data class FocusPeak(val weekday: DayOfWeek, val dayPart: DayPart)

/** The weekdays with the best and the worst average mood. */
data class MoodWeekdays(val happiest: DayOfWeek, val lowest: DayOfWeek)

/**
 * The recurring patterns on the Patterns page, always over the last [WINDOW_WEEKS] weeks. Results
 * that would rest on too little data come back null, so the page never overstates a few days.
 */
object FocusPatterns {
    const val WINDOW_WEEKS = 12L
    const val HOURS_PER_SLOT = 4

    /** Fewer check-ins than this in the window say nothing about when habits get done. */
    const val MIN_CHECK_INS = 10

    private const val DAYS_PER_WEEK = 7L
    private const val HOURS_PER_DAY = 24
    private const val SECONDS_PER_MINUTE = 60L
    private const val MIN_SESSIONS = 20
    private const val MIN_COMPLETED_TASKS = 20
    private const val MIN_DISTRACTIONS = 10
    private const val MIN_RATED_DAYS = 14
    private const val MIN_DAYS_PER_MOOD = 3
    private const val MIN_MOODS_TO_COMPARE = 2
    private const val MIN_DAYS_PER_WEEKDAY = 3
    private const val MIN_CHECK_INS_PER_PART = 5

    /** The days the patterns cover, ending on [today]. */
    fun window(today: LocalDate): ClosedRange<LocalDate> =
        today.minusDays(WINDOW_WEEKS * DAYS_PER_WEEK - 1)..today

    /**
     * Focus minutes per weekday and [HOURS_PER_SLOT]-hour slot of the day, indexed
     * `[weekday.value - 1][slot]`. A session fills the clock from its start for as long as it focused.
     */
    fun weekdaySlots(
        sessions: List<FocusSessionEntity>,
        window: ClosedRange<LocalDate>,
        zone: ZoneId,
    ): List<List<Int>> = hourGrid(sessions, window, zone).map { hours ->
        hours.toList().chunked(HOURS_PER_SLOT) { it.sum() }
    }

    /** When focus peaks, or null below [MIN_SESSIONS] sessions in [window]. */
    fun focusPeak(
        sessions: List<FocusSessionEntity>,
        window: ClosedRange<LocalDate>,
        zone: ZoneId,
    ): FocusPeak? {
        val windowStart = window.start.atStartOfDay(zone).toInstant()
        val windowEnd = window.endInclusive.plusDays(1).atStartOfDay(zone).toInstant()
        val inWindow = sessions.count { !it.startTime.isBefore(windowStart) && it.startTime.isBefore(windowEnd) }
        if (inWindow < MIN_SESSIONS) return null

        val grid = hourGrid(sessions, window, zone)
        return DayOfWeek.entries.flatMap { weekday ->
            DayPart.entries.map { part ->
                val minutes = (0 until HOURS_PER_DAY)
                    .filter { DayPart.of(it) == part }
                    .sumOf { grid[weekday.value - 1][it] }
                FocusPeak(weekday, part) to minutes
            }
        }.maxByOrNull { it.second }?.takeIf { it.second > 0 }?.first
    }

    /**
     * Average focus minutes per weekday, starting from the first day with focus so a new user's
     * averages aren't diluted by weeks before they started. Empty without any focus in [window].
     */
    fun averageMinutesByWeekday(
        minutesByDay: Map<LocalDate, Int>,
        window: ClosedRange<LocalDate>,
    ): Map<DayOfWeek, Int> {
        val inWindow = minutesByDay.filterKeys { it in window }
        val firstDay = inWindow.keys.minOrNull() ?: return emptyMap()
        val days = generateSequence(firstDay) { it.plusDays(1) }
            .takeWhile { !it.isAfter(window.endInclusive) }
            .toList()
        return days.groupBy { it.dayOfWeek }.mapValues { (_, weekdays) ->
            weekdays.sumOf { inWindow[it] ?: 0 } / weekdays.size
        }
    }

    /** The weekday with the most [completions], or null below [MIN_COMPLETED_TASKS] in [window]. */
    fun busiestTaskWeekday(
        completions: List<Instant>,
        window: ClosedRange<LocalDate>,
        zone: ZoneId,
    ): DayOfWeek? {
        val days = completions.map { it.atZone(zone).toLocalDate() }.filter { it in window }
        if (days.size < MIN_COMPLETED_TASKS) return null
        return days.groupingBy { it.dayOfWeek }.eachCount().maxByOrNull { it.value }?.key
    }

    /**
     * The median minutes into a session at which a distraction was logged, or null below
     * [MIN_DISTRACTIONS] in [window].
     */
    fun medianDistractionMinute(
        distractions: List<Pair<FocusSessionEntity, DistractionEntity>>,
        window: ClosedRange<LocalDate>,
        zone: ZoneId,
    ): Int? {
        val minutes = distractions
            .filter { (_, distraction) -> distraction.time.atZone(zone).toLocalDate() in window }
            .map { (session, distraction) ->
                Duration.between(session.startTime, distraction.time).toMinutes().toInt().coerceAtLeast(0)
            }
            .sorted()
        if (minutes.size < MIN_DISTRACTIONS) return null
        return minutes[minutes.size / 2]
    }

    /**
     * The average of [amountByDay] (focus minutes, completed tasks) on the days rated each mood. Moods
     * with fewer than [MIN_DAYS_PER_MOOD] days are left out. Null below [MIN_RATED_DAYS] rated days or
     * with nothing left to compare.
     */
    fun averageByMood(
        moodsByDay: Map<LocalDate, DayRating>,
        amountByDay: Map<LocalDate, Int>,
        window: ClosedRange<LocalDate>,
    ): Map<DayRating, Double>? {
        val rated = moodsByDay.filterKeys { it in window }
        if (rated.size < MIN_RATED_DAYS) return null
        val averages = rated.entries.groupBy({ it.value }, { it.key })
            .filterValues { it.size >= MIN_DAYS_PER_MOOD }
            .mapValues { (_, days) -> days.map { amountByDay[it] ?: 0 }.average() }
        return averages.takeIf { it.size >= MIN_MOODS_TO_COMPARE && it.values.any { average -> average > 0 } }
    }

    /**
     * The weekdays with the best and the worst average mood. Weekdays with fewer than
     * [MIN_DAYS_PER_WEEKDAY] rated days are left out. Null below [MIN_RATED_DAYS] rated days or when
     * no weekday stands out.
     */
    fun moodWeekdays(percentByDay: Map<LocalDate, Int>, window: ClosedRange<LocalDate>): MoodWeekdays? {
        val rated = percentByDay.filterKeys { it in window }
        if (rated.size < MIN_RATED_DAYS) return null
        val averages = rated.entries.groupBy({ it.key.dayOfWeek }, { it.value })
            .filterValues { it.size >= MIN_DAYS_PER_WEEKDAY }
            .mapValues { (_, percents) -> percents.average() }
        val happiest = averages.maxByOrNull { it.value } ?: return null
        val lowest = averages.minBy { it.value }
        return MoodWeekdays(happiest.key, lowest.key).takeIf { happiest.value > lowest.value }
    }

    /**
     * The part of the day with the best average check-in. Only days with several check-ins count, as a
     * single one rates the whole day, and only check-ins made on the day they rate, as one added later
     * says nothing about the time. Null unless at least two parts with [MIN_CHECK_INS_PER_PART]
     * check-ins differ.
     */
    fun bestMoodDayPart(
        checkIns: List<MoodCheckInEntity>,
        window: ClosedRange<LocalDate>,
        zone: ZoneId,
    ): DayPart? {
        val averages = checkIns
            .map { it to it.createdAt.atZone(zone) }
            .filter { (checkIn, time) ->
                time.toLocalDate() in window && checkIn.day == time.toLocalDate()
            }
            .groupBy { (checkIn, _) -> checkIn.day }
            .values
            .filter { it.size > 1 }
            .flatten()
            .groupBy({ (_, time) -> DayPart.of(time.hour) }, { (checkIn, _) -> checkIn.rating })
            .filterValues { it.size >= MIN_CHECK_INS_PER_PART }
            .mapValues { (_, ratings) -> ratings.average() }
        val best = averages.maxByOrNull { it.value } ?: return null
        return best.key.takeIf { averages.values.any { it < best.value } }
    }

    /** How many [completions] fall in each part of the day within [window]. */
    fun completionsByDayPart(
        completions: List<Instant>,
        window: ClosedRange<LocalDate>,
        zone: ZoneId,
    ): Map<DayPart, Int> = completions
        .map { it.atZone(zone) }
        .filter { it.toLocalDate() in window }
        .groupingBy { DayPart.of(it.hour) }
        .eachCount()

    private fun hourGrid(
        sessions: List<FocusSessionEntity>,
        window: ClosedRange<LocalDate>,
        zone: ZoneId,
    ): List<IntArray> {
        val grid = List(DayOfWeek.entries.size) { IntArray(HOURS_PER_DAY) }
        val windowStart = window.start.atStartOfDay(zone).toInstant()
        val windowEnd = window.endInclusive.plusDays(1).atStartOfDay(zone).toInstant()
        sessions.forEach { session ->
            // Only a session whose focused time reaches into the window can add to it: walking the
            // rest of the history hour by hour would add nothing.
            val focusEnd = session.startTime.plusSeconds(session.totalSecondsFocused.toLong())
            if (!session.startTime.isBefore(windowEnd) || !focusEnd.isAfter(windowStart)) return@forEach
            var cursor = session.startTime.atZone(zone)
            var secondsLeft = session.totalSecondsFocused.toLong()
            while (secondsLeft > 0) {
                val nextHour = cursor.plusHours(1).withMinute(0).withSecond(0).withNano(0)
                val seconds = minOf(secondsLeft, Duration.between(cursor, nextHour).seconds)
                if (cursor.toLocalDate() in window) {
                    grid[cursor.dayOfWeek.value - 1][cursor.hour] += (seconds / SECONDS_PER_MINUTE).toInt()
                }
                cursor = nextHour
                secondsLeft -= seconds
            }
        }
        return grid
    }
}
