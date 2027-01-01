package io.github.benji377.timety.util.habit

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitSchedule
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.data.model.habit.schedule
import io.github.benji377.timety.util.datetime.AppDateUtils
import io.github.benji377.timety.util.habit.QuickHabitScheduling.MINUTES_PER_DAY
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

/** Why a habit in an in-order stack can't be toggled right now. */
enum class StackLock {
    NONE,

    /** Not done, and the habit before it isn't either. */
    WAITING_FOR_PREVIOUS,

    /** Done, and the habit after it is done too: that one has to be unchecked first. */
    LATER_STEP_DONE,
}

/** Habit scheduling, completion, and stack-locking rules shared by the habit list and widgets. */
object HabitUtils {
    /** Parses a `"[1,3,5]"`-style stored weekday set back into ISO weekday numbers (1 = Monday). */
    fun parseWeekdays(raw: String?): Set<Int> {
        if (raw.isNullOrBlank()) return emptySet()
        return raw.removePrefix("[").removeSuffix("]")
            .split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filterTo(HashSet()) { it in 1..DayOfWeek.entries.size }
    }

    /** Serializes weekday numbers into the `"[1,3,5]"` format read by [parseWeekdays]. */
    fun serializeWeekdays(days: Set<Int>): String =
        days.sorted().joinToString(separator = ",", prefix = "[", postfix = "]")

    /** The most reminder times a single habit can have. */
    const val MAX_REMINDER_TIMES = 5

    /** The highest target of a weekly flexible habit: every day of the week. */
    const val MAX_TARGET_PER_WEEK = 7

    /** The highest target of a monthly flexible habit, reachable even in February. */
    const val MAX_TARGET_PER_MONTH = 28

    /** The most check-ins a day can ask for; more frequent nudges are what quick habits are for. */
    const val MAX_TIMES_PER_DAY = 10

    /** Parses a stored `"[480,1200]"` list into at most [max] sorted, distinct minutes from midnight. */
    fun parseReminderTimes(raw: String?, max: Int = MAX_REMINDER_TIMES): List<Int> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.removePrefix("[").removeSuffix("]")
            .split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 0 until MINUTES_PER_DAY }
            .distinct()
            .sorted()
            .take(max)
    }

    /** Serializes reminder times into the format read by [parseReminderTimes]; null when empty. */
    fun serializeReminderTimes(times: Collection<Int>): String? =
        times.takeIf { it.isNotEmpty() }
            ?.sorted()
            ?.joinToString(separator = ",", prefix = "[", postfix = "]")

    /** How many times [hwc] was checked in on [date]. */
    fun countOn(hwc: HabitWithCompletions, date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Int =
        completionsOn(hwc.completions, date, zone).size

    /** Whether [hwc] reached its daily target on [date]. */
    fun isCompletedOn(hwc: HabitWithCompletions, date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Boolean =
        countOn(hwc, date, zone) >= hwc.habit.timesPerDay.coerceAtLeast(1)

    /**
     * The check-in a tap on [date] removes: that day's latest once the target is met. Null means
     * the tap adds one.
     */
    fun completionToRemoveOnTap(
        habit: HabitEntity,
        completions: List<HabitCompletionEntity>,
        date: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): HabitCompletionEntity? {
        val onDay = completionsOn(completions, date, zone)
        return if (onDay.size >= habit.timesPerDay.coerceAtLeast(1)) onDay.maxBy { it.completionDate } else null
    }

    // Compares instants against the day's bounds, computed once, rather than converting every
    // completion to a local date: these run per habit tile on every recomposition.
    private fun completionsOn(
        completions: List<HabitCompletionEntity>,
        date: LocalDate,
        zone: ZoneId,
    ): List<HabitCompletionEntity> {
        val start = date.atStartOfDay(zone).toInstant()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant()
        return completions.filter { !it.completionDate.isBefore(start) && it.completionDate.isBefore(end) }
    }

    /**
     * Counts completions in [today]'s period of [hwc]'s flexible target: the calendar month for
     * monthly habits, otherwise the Monday-based week. [includeToday] set to `false` excludes
     * today, which callers use when checking whether a flexible-frequency goal is still open.
     */
    fun getCompletionsThisPeriod(hwc: HabitWithCompletions, today: LocalDate, includeToday: Boolean = true): Int {
        val zone = ZoneId.systemDefault()
        val (firstDay, nextFirstDay) = if (hwc.habit.schedule is HabitSchedule.PerMonth) {
            today.withDayOfMonth(1).let { it to it.plusMonths(1) }
        } else {
            AppDateUtils.startOfWeekMonday(today).let { it to it.plusDays(7) }
        }
        val periodStart = firstDay.atStartOfDay(zone).toInstant()
        val periodEnd = nextFirstDay.atStartOfDay(zone).toInstant()
        val todayStart = today.atStartOfDay(zone).toInstant()
        val todayEnd = today.plusDays(1).atStartOfDay(zone).toInstant()
        return hwc.completions.count {
            val at = it.completionDate
            val isInPeriod = !at.isBefore(periodStart) && at.isBefore(periodEnd)
            val isToday = !at.isBefore(todayStart) && at.isBefore(todayEnd)
            isInPeriod && (includeToday || !isToday)
        }
    }

    /**
     * Whether [hwc] should appear in the habit list of [today]: daily habits always are, exact-weekday
     * habits check today against their target days, and weekly flexible habits are due as long as
     * this week's target count hasn't already been reached (excluding today's own completion).
     * Monthly flexible habits have no due days, so they never are: they stay off Home, the widget,
     * reminders, and the habit notifications, and are logged from the Habits screen. Nor is a habit
     * on a day it is paused.
     */
    fun isHabitDueToday(hwc: HabitWithCompletions, today: LocalDate): Boolean {
        if (hwc.isPausedOn(today)) return false
        return when (val schedule = hwc.habit.schedule) {
            HabitSchedule.Daily -> true
            is HabitSchedule.OnWeekdays -> today.dayOfWeek.value in schedule.days
            is HabitSchedule.PerWeek -> getCompletionsThisPeriod(hwc, today, includeToday = false) < schedule.target
            is HabitSchedule.PerMonth -> false
        }
    }

    /**
     * Whether a reminder for [hwc] should fire on [today]: the habit is on that day's list and not
     * yet done that day. A weekly flexible habit whose target is met drops off the list, so it stops
     * reminding without a separate check; a monthly one is never on it.
     */
    fun needsReminderToday(hwc: HabitWithCompletions, today: LocalDate): Boolean =
        isHabitDueToday(hwc, today) && !isCompletedOn(hwc, today)

    /**
     * When [hwc]'s next reminder should ring after [now], or null if it has none. A habit keeps a
     * single pending reminder: today's remaining times are skipped once it no longer needs one
     * today, later days ring on every day the habit can be due, and the receiver checks again when
     * one fires (a flexible habit's weekly target can be met in the meantime). Monthly flexible
     * habits never remind, nor does a habit on paused days: its next reminder is on the first day
     * after the pause, however far off, and none while a pause has no end.
     */
    fun nextReminderAt(hwc: HabitWithCompletions, now: ZonedDateTime): ZonedDateTime? {
        val schedule = hwc.habit.schedule
        if (schedule is HabitSchedule.PerMonth) return null
        val times = parseReminderTimes(hwc.habit.reminderTimes)
        if (times.isEmpty()) return null
        val today = now.toLocalDate()
        var day = today
        // Eight unpaused days, so a weekly habit whose only time today has passed finds next week's.
        var unpausedDays = 0
        while (unpausedDays < 8) {
            val covering = hwc.pauses.filter { it.covers(day) }
            if (covering.isNotEmpty()) {
                // Jump past the pause, or give up when one of them never ends.
                day = (covering.maxOf { it.lastDay ?: return null }).plusDays(1)
                continue
            }
            unpausedDays++
            val canBeDue = schedule !is HabitSchedule.OnWeekdays || day.dayOfWeek.value in schedule.days
            if (canBeDue && (day != today || needsReminderToday(hwc, today))) {
                // The earliest by instant, whatever the stored order or a DST gap does to the times.
                times.map { day.atTime(it / 60, it % 60).atZone(now.zone) }
                    .filter { it.isAfter(now) }
                    .minOrNull()
                    ?.let { return it }
            }
            day = day.plusDays(1)
        }
        return null
    }

    /** Whether a flexible-frequency habit already met its week's or month's target before [today]. */
    fun isPeriodGoalMet(hwc: HabitWithCompletions, today: LocalDate): Boolean {
        val target = when (val schedule = hwc.habit.schedule) {
            is HabitSchedule.PerWeek -> schedule.target
            is HabitSchedule.PerMonth -> schedule.target
            HabitSchedule.Daily, is HabitSchedule.OnWeekdays -> return false
        }
        return getCompletionsThisPeriod(hwc, today, includeToday = false) >= target
    }

    /** Localized subtitle describing a habit's schedule, e.g. "Daily" or "3/5 this week". */
    @Composable
    @ReadOnlyComposable
    fun buildHabitSubtitle(habit: HabitEntity, completionsThisPeriod: Int): String {
        val resources = LocalResources.current
        val schedule = scheduleText(resources, LocalLocale.current.platformLocale, habit, completionsThisPeriod)
        if (habit.timesPerDay <= 1) return schedule
        val times = pluralStringResource(R.plurals.habitTimesPerDay, habit.timesPerDay, habit.timesPerDay)
        return "$schedule | $times"
    }

    /**
     * When [habit] is due, in [resources]' language with weekday names of [locale], e.g. "Daily"
     * or "3/5 this week" with [completionsThisPeriod] done. For the app and the widget alike.
     */
    fun scheduleText(resources: Resources, locale: Locale, habit: HabitEntity, completionsThisPeriod: Int): String =
        when (val schedule = habit.schedule) {
            HabitSchedule.Daily -> resources.getString(R.string.habitFreqDaily)
            // All seven days reads better as one word than as a full list.
            is HabitSchedule.OnWeekdays -> if (schedule.days.size == DayOfWeek.entries.size) {
                resources.getString(R.string.habitFreqDaily)
            } else {
                val days = schedule.days.sorted().joinToString(", ") { AppDateUtils.weekdayToStringShort(locale, it) }
                resources.getString(R.string.habitFreqWeekly, days)
            }
            is HabitSchedule.PerWeek ->
                resources.getString(R.string.habitFreqFlexible, completionsThisPeriod, schedule.target)
            is HabitSchedule.PerMonth ->
                resources.getString(R.string.habitFreqFlexibleMonth, completionsThisPeriod, schedule.target)
        }

    /**
     * Names of the stacks in [habits] whose steps on [date] (due on it, or done on it anyway) are
     * all done; a stack with no steps that day counts as finished too.
     */
    fun finishedStacksOn(habits: List<HabitWithCompletions>, date: LocalDate): Set<String> =
        stacksByName(habits) { it.habit }
            .filterValues { members ->
                members.filter { isHabitDueToday(it, date) || isCompletedOn(it, date) }.all { isCompletedOn(it, date) }
            }
            .keys

    /**
     * The lock of each of a stack's [members] on [date], by habit id. Only the steps of that day
     * count (due on it, or done on it anyway), in stack order, so a habit off today's schedule
     * never blocks the rest, and a list that shows only some of the stack still locks correctly.
     */
    fun stackLocksOn(members: List<HabitWithCompletions>, date: LocalDate, inOrder: Boolean): Map<String, StackLock> {
        val steps = members
            .filter { isHabitDueToday(it, date) || isCompletedOn(it, date) }
            .sortedBy { it.habit.stackOrder ?: Int.MAX_VALUE }
        return steps.map { it.habit.id }.zip(stackLocks(steps, date, inOrder)).toMap()
    }

    /**
     * The lock of each habit in [ordered], one stack's habits in stack order, on [date]. In an
     * [inOrder] stack a habit can be checked once the one before it is done, and unchecked once the
     * one after it isn't; any other stack has no locks.
     */
    fun stackLocks(ordered: List<HabitWithCompletions>, date: LocalDate, inOrder: Boolean): List<StackLock> {
        if (!inOrder) return ordered.map { StackLock.NONE }
        val done = ordered.map { isCompletedOn(it, date) }
        return done.indices.map { i ->
            when {
                !done[i] && i > 0 && !done[i - 1] -> StackLock.WAITING_FOR_PREVIOUS
                done[i] && i < done.lastIndex && done[i + 1] -> StackLock.LATER_STEP_DONE
                else -> StackLock.NONE
            }
        }
    }

    fun isStackFullyCompleted(stackHabits: List<HabitWithCompletions>, date: LocalDate): Boolean {
        return stackHabits.isNotEmpty() && stackHabits.all { isCompletedOn(it, date) }
    }

    fun getStackCompletionCount(stackHabits: List<HabitWithCompletions>, date: LocalDate): Int =
        stackHabits.count { isCompletedOn(it, date) }

    /** Names of the stacks in [habits], ordered by each stack's lowest member sort order. */
    fun stackNamesInOrder(habits: List<HabitEntity>): List<String> =
        stacksByName(habits) { it }.entries
            .sortedBy { (_, members) -> members.minOf { it.sortOrder } }
            .map { it.key }

    /**
     * Applies a drag of whole stacks: [newVisibleOrder] is the new order of the stacks visible in
     * one list section, and any other stack keeps its place. Returns every stacked habit, with sort
     * orders renumbered so that each stack's members stay next to each other.
     */
    fun renumberStacks(habits: List<HabitEntity>, newVisibleOrder: List<String>): List<HabitEntity> {
        val stacks = stacksByName(habits) { it }
        var nextSortOrder = 0
        return spliceOrder(stackNamesInOrder(habits), { it }, newVisibleOrder)
            .flatMap { name -> stacks.getValue(name).sortedBy { it.stackOrder ?: Int.MAX_VALUE } }
            .map { it.copy(sortOrder = nextSortOrder++) }
    }

    /** The stacked ones among [items], by stack name, in first-seen order. Names are stored trimmed. */
    fun <T> stacksByName(items: List<T>, habit: (T) -> HabitEntity): Map<String, List<T>> =
        items.mapNotNull { item -> habit(item).stackName?.let { it to item } }.groupBy({ it.first }, { it.second })
}

/**
 * Replaces the subsequence of [fullOrdered] identified by [key] matching an item in
 * [newVisibleOrder] with [newVisibleOrder]'s order, leaving every other item's position
 * untouched. Used to commit a drag-reorder of a visible subset back into its full domain list.
 */
internal fun <T> spliceOrder(
    fullOrdered: List<T>,
    key: (T) -> String,
    newVisibleOrder: List<T>
): List<T> {
    val visibleIds = newVisibleOrder.map(key).toSet()
    val iterator = newVisibleOrder.iterator()
    return fullOrdered.map { if (key(it) in visibleIds) iterator.next() else it }
}

/** Whether [day] is paused for this habit, by its own pause or one of every habit. */
fun HabitWithCompletions.isPausedOn(day: LocalDate): Boolean = pauses.any { it.covers(day) }

/** Whether this habit was archived on or before [day]: from then on it is no longer expected. */
fun HabitWithCompletions.isArchivedBy(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Boolean =
    habit.archivedAt?.let { !it.atZone(zone).toLocalDate().isAfter(day) } == true
