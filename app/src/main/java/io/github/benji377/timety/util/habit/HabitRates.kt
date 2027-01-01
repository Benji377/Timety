package io.github.benji377.timety.util.habit

import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitPauseEntity
import io.github.benji377.timety.data.model.habit.HabitSchedule
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.data.model.habit.schedule
import io.github.benji377.timety.util.datetime.AppDateUtils
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Check-ins made against those expected. [percent] is null when none were expected yet. */
data class HabitRate(val done: Int, val expected: Int) {
    val percent: Int? get() = if (expected == 0) null else (done * 100.0 / expected).roundToInt()
}

/**
 * How well habits kept to their schedule in a date range. Only days up to today and from the
 * habit's first day count, so a running period or a new habit isn't judged on days it never had.
 * Paused days aren't expected either, unless the habit was checked in on them anyway.
 */
object HabitRates {
    private const val DAYS_PER_WEEK = 7
    private const val ROUNDING_TOLERANCE = 1e-9

    /**
     * One instant per day each habit reached its target: the check-in that reached it. Totals and
     * charts count these, so a day short of its target counts nothing.
     */
    fun metCheckIns(habits: List<HabitWithCompletions>, zone: ZoneId): List<Instant> =
        habits.flatMap { item ->
            val target = item.habit.timesPerDay.coerceAtLeast(1)
            item.completions
                .groupBy { it.completionDate.atZone(zone).toLocalDate() }
                .values
                .mapNotNull { day -> day.map { it.completionDate }.sorted().getOrNull(target - 1) }
        }

    /** The days [item] reached its daily target on, once each. */
    fun completionDays(item: HabitWithCompletions, zone: ZoneId): List<LocalDate> {
        val target = item.habit.timesPerDay.coerceAtLeast(1)
        return item.completions
            .groupingBy { it.completionDate.atZone(zone).toLocalDate() }
            .eachCount()
            .filterValues { it >= target }
            .keys
            .sorted()
    }

    /** The combined rate of [habits] in [range]. */
    fun total(
        habits: List<HabitWithCompletions>,
        range: ClosedRange<LocalDate>,
        today: LocalDate,
        zone: ZoneId,
    ): HabitRate = total(habits.map { of(it.habit, completionDays(it, zone), range, today, zone, it.pauses) })

    /** The rate of [habit] in [range], given the days in [completions] and the [pauses] that apply to it. */
    fun of(
        habit: HabitEntity,
        completions: List<LocalDate>,
        range: ClosedRange<LocalDate>,
        today: LocalDate,
        zone: ZoneId,
        pauses: List<HabitPauseEntity> = emptyList(),
    ): HabitRate {
        val createdOn = habit.createdAt.atZone(zone).toLocalDate()
        val firstDay = minOf(createdOn, completions.minOrNull() ?: createdOn)
        val from = maxOf(range.start, firstDay)
        val to = minOf(range.endInclusive, today)
        if (from.isAfter(to)) return HabitRate(0, 0)

        val doneDays = completions.filterTo(HashSet()) { it in from..to }
        // From the day it was archived on, nothing is expected, like a pause that never ends.
        val archivedOn = habit.archivedAt?.atZone(zone)?.toLocalDate()
        // A day checked in on anyway counts as a normal day.
        val paused: (LocalDate) -> Boolean = { day ->
            day !in doneDays && (pauses.any { it.covers(day) } || archivedOn?.isAfter(day) == false)
        }
        return when (val schedule = habit.schedule) {
            HabitSchedule.Daily -> HabitRate(doneDays.size, daysIn(from, to).count { !paused(it) })
            // All seven days for a broken row without any, so it expects something.
            is HabitSchedule.OnWeekdays ->
                exactWeekdays(schedule.days.ifEmpty { (1..DAYS_PER_WEEK).toSet() }, doneDays, from, to, paused)
            is HabitSchedule.PerWeek -> flexible(
                schedule.target, doneDays, from, to, paused,
                periodStart = AppDateUtils::startOfWeekMonday,
                periodEnd = { it.plusDays(DAYS_PER_WEEK - 1L) },
            )

            is HabitSchedule.PerMonth -> flexible(
                schedule.target, doneDays, from, to, paused,
                periodStart = { it.withDayOfMonth(1) },
                periodEnd = { it.plusMonths(1).minusDays(1) },
            )
        }
    }

    /**
     * The rate of [habits] in the [AFTER_PAUSE_DAYS] days after each of their pauses that ended in
     * [window], all combined; null when no pause ended there at least that long before [today].
     * A pause of every habit counts once for each habit.
     */
    fun afterPauses(
        habits: List<HabitWithCompletions>,
        window: ClosedRange<LocalDate>,
        today: LocalDate,
        zone: ZoneId,
    ): HabitRate? {
        val rates = habits.flatMap { item ->
            val days by lazy { completionDays(item, zone) }
            item.pauses
                .mapNotNull { it.lastDay }
                .filter { it in window && !it.plusDays(AFTER_PAUSE_DAYS).isAfter(today) }
                .map { end -> of(item.habit, days, end.plusDays(1)..end.plusDays(AFTER_PAUSE_DAYS), today, zone, item.pauses) }
        }
        return rates.takeIf { it.isNotEmpty() }?.let(::total)
    }

    /** The days after a pause that tell whether a habit was picked up again. */
    const val AFTER_PAUSE_DAYS = 7L

    /** All [rates] taken together, weighing each check-in equally. */
    fun total(rates: Collection<HabitRate>): HabitRate =
        HabitRate(rates.sumOf { it.done }, rates.sumOf { it.expected })

    private fun exactWeekdays(
        weekdays: Set<Int>,
        doneDays: Set<LocalDate>,
        from: LocalDate,
        to: LocalDate,
        paused: (LocalDate) -> Boolean,
    ): HabitRate {
        val expected = daysIn(from, to).count { it.dayOfWeek.value in weekdays && !paused(it) }
        return HabitRate(doneDays.count { it.dayOfWeek.value in weekdays }, expected)
    }

    // Each week or month expects its target in proportion to the days of it in the range that
    // aren't paused, which also covers a week split by a month's edge. Early check-ins never read
    // above 100%.
    private fun flexible(
        target: Int,
        doneDays: Set<LocalDate>,
        from: LocalDate,
        to: LocalDate,
        paused: (LocalDate) -> Boolean,
        periodStart: (LocalDate) -> LocalDate,
        periodEnd: (LocalDate) -> LocalDate,
    ): HabitRate {
        var expected = 0.0
        var done = 0
        var start = periodStart(from)
        while (!start.isAfter(to)) {
            val end = periodEnd(start)
            val overlapFrom = maxOf(start, from)
            val overlapTo = minOf(end, to)
            val activeDays = daysIn(overlapFrom, overlapTo).count { !paused(it) }
            expected += target.toDouble() * activeDays / daysBetween(start, end)
            done += minOf(doneDays.count { it in overlapFrom..overlapTo }, target)
            start = end.plusDays(1)
        }
        return HabitRate(done, maxOf(ceil(expected - ROUNDING_TOLERANCE).toInt(), done))
    }

    private fun daysIn(from: LocalDate, to: LocalDate): Sequence<LocalDate> =
        generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }

    private fun daysBetween(from: LocalDate, to: LocalDate): Int =
        ChronoUnit.DAYS.between(from, to).toInt() + 1
}
