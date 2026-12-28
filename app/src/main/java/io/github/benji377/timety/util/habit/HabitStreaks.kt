package io.github.benji377.timety.util.habit

import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitPauseEntity
import io.github.benji377.timety.data.model.habit.HabitSchedule
import io.github.benji377.timety.data.model.habit.schedule
import io.github.benji377.timety.util.datetime.AppDateUtils
import io.github.benji377.timety.util.stats.StreakCalculator
import java.time.LocalDate

/**
 * Per-habit streaks, counted in the steps the habit's frequency is scheduled in: days for daily
 * habits, scheduled days for exact-weekday habits, and weeks or months whose target was met for
 * flexible habits. Steps are numbered consecutively so [StreakCalculator]'s never-miss-twice rule applies
 * unchanged: a Monday/Friday habit done every Monday and Friday never shows a gap. History is
 * numbered under the habit's current schedule, so changing it re-reads past completions.
 *
 * Paused steps that weren't met are taken out of the numbering, as if they didn't exist: the steps
 * around a pause then sit next to each other, so a pause never breaks a streak. A week or month with
 * paused days counts when its target was met anyway, and is taken out otherwise.
 */
object HabitStreaks {
    /** The current and best streak of [habit] given its [completions] and [pauses], as of [today]. */
    fun streaks(
        habit: HabitEntity,
        completions: List<LocalDate>,
        today: LocalDate,
        pauses: List<HabitPauseEntity> = emptyList(),
    ): Pair<Int, Int> {
        val met = metSteps(habit, completions)
        val skipped = pausedSteps(habit, pauses, today).filterNot { it in met }.sorted()
        // Each step moves down by the skipped steps before it; a skipped current step lands on the
        // next real one, which isn't met, so the walk starts at the last step before the pause.
        fun compact(step: Long): Long {
            val index = skipped.binarySearch(step)
            return step - if (index >= 0) index else -index - 1
        }
        val compacted = met.mapTo(mutableSetOf(), ::compact)
        return StreakCalculator.currentStreak(compacted, compact(currentStep(habit, today))) to
            StreakCalculator.bestStreak(compacted)
    }

    /** The steps of [habit] up to [today] with at least one paused day, numbered like [metSteps]. */
    internal fun pausedSteps(habit: HabitEntity, pauses: List<HabitPauseEntity>, today: LocalDate): Set<Long> {
        val schedule = habit.schedule
        val steps = mutableSetOf<Long>()
        pauses.forEach { pause ->
            val last = minOf(pause.lastDay ?: today, today)
            var day = pause.firstDay
            while (!day.isAfter(last)) {
                stepOf(schedule, day)?.let(steps::add)
                day = day.plusDays(1)
            }
        }
        return steps
    }

    // The step [day] belongs to, or null for a day a specific-days habit isn't scheduled on.
    private fun stepOf(schedule: HabitSchedule, day: LocalDate): Long? = when (schedule) {
        HabitSchedule.Daily -> day.toEpochDay()
        is HabitSchedule.OnWeekdays -> stepDays(schedule).let { days ->
            days.indexOf(day.dayOfWeek.value).takeIf { it >= 0 }?.let { weekIndex(day) * days.size + it }
        }
        is HabitSchedule.PerWeek -> weekIndex(day)
        is HabitSchedule.PerMonth -> monthIndex(day)
    }

    /** The steps [habit] met, numbered as described on [HabitStreaks]. */
    internal fun metSteps(habit: HabitEntity, completions: List<LocalDate>): Set<Long> {
        return when (val schedule = habit.schedule) {
            HabitSchedule.Daily -> completions.mapTo(mutableSetOf()) { it.toEpochDay() }
            // Completions on unscheduled days don't count towards the streak.
            is HabitSchedule.OnWeekdays -> {
                val weekdays = stepDays(schedule)
                completions
                    .filter { it.dayOfWeek.value in weekdays }
                    .mapTo(mutableSetOf()) { weekIndex(it) * weekdays.size + weekdays.indexOf(it.dayOfWeek.value) }
            }
            is HabitSchedule.PerWeek -> periodsMet(completions, schedule.target) { weekIndex(it) }
            is HabitSchedule.PerMonth -> periodsMet(completions, schedule.target) { monthIndex(it) }
        }
    }

    /**
     * The step [today] falls in, which is still in progress and so never counts as a miss. For an
     * exact-weekday habit on an unscheduled day it's the next scheduled day, so the last scheduled
     * day before it already counts.
     */
    internal fun currentStep(habit: HabitEntity, today: LocalDate): Long {
        return when (val schedule = habit.schedule) {
            HabitSchedule.Daily -> today.toEpochDay()
            is HabitSchedule.OnWeekdays -> stepDays(schedule).let { days ->
                weekIndex(today) * days.size + days.count { it < today.dayOfWeek.value }
            }
            is HabitSchedule.PerWeek -> weekIndex(today)
            is HabitSchedule.PerMonth -> monthIndex(today)
        }
    }

    // A specific-days habit always has a day; all seven keeps a broken row from dividing the weeks
    // into zero steps.
    private fun stepDays(schedule: HabitSchedule.OnWeekdays): List<Int> =
        schedule.days.sorted().ifEmpty { (1..7).toList() }

    private fun periodsMet(
        completions: List<LocalDate>,
        target: Int,
        periodOf: (LocalDate) -> Long,
    ): Set<Long> {
        return completions.groupingBy(periodOf).eachCount().filterValues { it >= target }.keys
    }

    // Mondays are seven epoch days apart, so this numbers Monday-based weeks consecutively.
    private fun weekIndex(date: LocalDate): Long =
        Math.floorDiv(AppDateUtils.startOfWeekMonday(date).toEpochDay(), 7L)

    private fun monthIndex(date: LocalDate): Long = date.year * 12L + date.monthValue - 1
}
