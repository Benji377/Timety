package io.github.benji377.timety.util.task

import io.github.benji377.timety.data.model.pause.DayPause
import io.github.benji377.timety.data.model.task.MonthlyMode
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringPauseEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.TaskWindowUnit
import io.github.benji377.timety.util.datetime.AppDateUtils
import io.github.benji377.timety.util.habit.HabitUtils
import io.github.benji377.timety.util.pause.Pauses
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * How a recurring task's next occurrence relates to now: actionable states first, then
 * [SCHEDULED] while its task window is still closed (not yet worth surfacing or completing).
 */
enum class RecurringStatus {
    OVERDUE,
    DUE_TODAY,
    UPCOMING,
    SCHEDULED
}

/** Schedule-anchored recurrence math for recurring tasks. Pure and unit-testable. */
object RecurrenceUtils {
    /**
     * Buckets [task]'s next due date against [now]: past its deadline = [RecurringStatus.OVERDUE],
     * window still closed = [RecurringStatus.SCHEDULED], later today = [RecurringStatus.DUE_TODAY],
     * otherwise [RecurringStatus.UPCOMING]. [horizonDays] is the global window, used unless the
     * task has its own.
     */
    fun statusOf(
        task: RecurringTaskEntity,
        now: Instant,
        horizonDays: Int,
        zone: ZoneId = ZoneId.systemDefault(),
    ): RecurringStatus {
        val today = now.atZone(zone).toLocalDate()
        val dueDay = task.dueDate.atZone(zone).toLocalDate()
        return when {
            task.due.isOverdue(now, zone) -> RecurringStatus.OVERDUE
            !isWindowOpen(task, now, horizonDays, zone) -> RecurringStatus.SCHEDULED
            dueDay == today -> RecurringStatus.DUE_TODAY
            else -> RecurringStatus.UPCOMING
        }
    }

    /**
     * Whether [task] has entered its task window at [now]. Day-based windows open at the start of
     * the day, so a task is always open on its due day; an hour window counts from the due time.
     */
    private fun isWindowOpen(
        task: RecurringTaskEntity,
        now: Instant,
        horizonDays: Int,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        val amount = task.windowAmount?.toLong()
        val windowDays = when {
            amount == null -> horizonDays.toLong()
            task.windowUnit == TaskWindowUnit.HOUR && task.hasDueTime ->
                return !now.isBefore(task.dueDate.minus(Duration.ofHours(amount)))
            task.windowUnit == TaskWindowUnit.DAY -> amount
            task.windowUnit == TaskWindowUnit.WEEK -> amount * DAYS_PER_WEEK
            // No unit, or hours on a date-only task: the global window.
            else -> horizonDays.toLong()
        }
        val today = now.atZone(zone).toLocalDate()
        return !task.dueDate.atZone(zone).toLocalDate().isAfter(today.plusDays(windowDays))
    }

    /**
     * The next due date after [task]'s current one that isn't overdue at [now]: it walks the
     * task's occurrence dates forward and skips every past one, so completing a long-overdue task
     * jumps straight to the next real occurrence instead of firing every missed one. The time of
     * day is the task's stored one, else the current due date's; a date-only task stays date-only.
     *
     * With an [autoSkip] window, that next occurrence is passed over too when it starts sooner
     * than the window after [now] (see [autoSkips]): completing Saturday's task late, an hour
     * before the next Saturday's, does that one as well rather than making it due an hour later.
     */
    fun nextDueDate(
        task: RecurringTaskEntity,
        now: Instant,
        zone: ZoneId = ZoneId.systemDefault(),
        autoSkip: Duration = Duration.ZERO,
    ): Instant {
        val walk = Walk(task, zone)
        var previous = walk.anchor
        var date = walk.anchor
        var guard = 0
        while (guard < MAX_STEPS) {
            previous = date
            date = walk.after(date)
            if (!walk.due(date).isOverdue(now, zone)) break
            guard++
        }
        return if (autoSkips(walk, previous, date, now, autoSkip)) walk.due(walk.after(date)).at else walk.due(date).at
    }

    /**
     * Whether [task] is in use on [day]: not archived or ended, and not paused by itself or with
     * every recurring task. Only such tasks show in lists and count as due. [pauses] may be every
     * pause; the ones that apply are picked here.
     */
    fun isActiveOn(
        task: RecurringTaskEntity,
        pauses: List<RecurringPauseEntity>,
        day: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean = !task.isArchived(zone) && Pauses.applyingTo(pauses, task.id).none { it.covers(day) }

    /**
     * Whether [task]'s next due date counts as due, on the calendar and in its summaries: not
     * archived or ended, and not on a day a pause covers. A dated pause has already moved the
     * round past it, so this only hides rounds held by a pause without an end.
     */
    fun showsDue(
        task: RecurringTaskEntity,
        pauses: List<RecurringPauseEntity>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        val dueDay = task.dueDate.atZone(zone).toLocalDate()
        return !task.isArchived(zone) && Pauses.applyingTo(pauses, task.id).none { it.covers(dueDay) }
    }

    /**
     * [task] with its next round moved past [pauses], the ones that apply to it: a round on a day a
     * dated pause covers moves to the first round after that pause, again if that one is paused
     * too. A pause without an end leaves the round where it is, since there is no day after it yet.
     */
    fun afterPauses(
        task: RecurringTaskEntity,
        pauses: List<DayPause<*>>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): RecurringTaskEntity {
        if (pauses.isEmpty()) return task
        val walk = Walk(task, zone)
        var date = walk.anchor
        var guard = 0
        while (guard < MAX_STEPS) {
            val covering = pauses.filter { it.covers(date) }
            if (covering.isEmpty() || covering.any { it.lastDay == null }) break
            val pauseEnd = covering.mapNotNull { it.lastDay }.max()
            while (!date.isAfter(pauseEnd)) date = walk.after(date)
            guard++
        }
        return if (date == walk.anchor) task else task.copy(dueDate = walk.due(date).at)
    }

    /**
     * Every due date a completion at [completedAt] may have left [task] on: the plain next one,
     * and the one after it when auto-skip passed over it. Lets unchecking a completion recognise
     * its own work whatever the auto-skip setting is now.
     */
    fun possibleNextDueDates(
        task: RecurringTaskEntity,
        completedAt: Instant,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Set<Instant> {
        val walk = Walk(task, zone)
        val next = nextDueDate(task, completedAt, zone)
        return setOf(next, walk.due(walk.after(next.atZone(zone).toLocalDate())).at)
    }

    /**
     * Whether [next] comes so soon after [now] that completing now should count for it too. The
     * window is [setting], but never more than a quarter of the gap from the [previous]
     * occurrence: with half, a daily 08:00 task done at 22:00 would pass over the next morning's
     * round although it was plainly that day's. A date-only task counts whole days, so its
     * occurrence today is passed over and tomorrow's is not.
     */
    private fun autoSkips(walk: Walk, previous: LocalDate, next: LocalDate, now: Instant, setting: Duration): Boolean {
        if (setting <= Duration.ZERO) return false
        val nextDue = walk.due(next)
        val gap: Duration
        val lead: Duration
        if (nextDue.hasTime) {
            gap = Duration.between(walk.due(previous).at, nextDue.at)
            lead = Duration.between(now, nextDue.at)
        } else {
            gap = Duration.ofDays(ChronoUnit.DAYS.between(previous, next))
            lead = Duration.ofDays(ChronoUnit.DAYS.between(now.atZone(walk.zone).toLocalDate(), next))
        }
        return lead < minOf(setting, gap.dividedBy(MAX_AUTO_SKIP_SHARE_OF_GAP))
    }

    /** One task's occurrence dates, aligned to its current due date, and their due times. */
    private class Walk(private val task: RecurringTaskEntity, val zone: ZoneId) {
        private val zonedDue = task.dueDate.atZone(zone)
        val anchor: LocalDate = zonedDue.toLocalDate()

        // The stored time keeps a due time inside a DST gap (02:30 resolved to 03:30 on the
        // spring-forward day) from sticking at the shifted time on every later occurrence.
        private val timeMinutes: Int? = if (task.hasDueTime) {
            val time = task.timeOfDayMinutes?.let { LocalTime.of(it / 60, it % 60) } ?: zonedDue.toLocalTime()
            time.hour * 60 + time.minute
        } else {
            null
        }

        fun after(date: LocalDate): LocalDate = nextOccurrenceDate(date, task, anchor)

        fun due(date: LocalDate): Due = Due.of(date, timeMinutes, zone)
    }

    /** The first occurrence date strictly after [after], with week/month cycles aligned to [anchor]. */
    private fun nextOccurrenceDate(
        after: LocalDate,
        task: RecurringTaskEntity,
        anchor: LocalDate,
    ): LocalDate {
        val interval = task.interval.coerceAtLeast(1)
        return when (task.unit) {
            RecurrenceUnit.DAY -> after.plusDays(interval.toLong())
            RecurrenceUnit.WEEK -> nextWeekly(after, task, anchor, interval)
            RecurrenceUnit.MONTH -> nextMonthly(after, task, anchor, interval)
            RecurrenceUnit.YEAR -> nextYearly(after, task, interval)
        }
    }

    /**
     * The same date [interval] years on. plusYears clamps Feb 29 to Feb 28 in non-leap years, so
     * the stored day puts it back to the 29th once a leap year comes round again.
     */
    private fun nextYearly(after: LocalDate, task: RecurringTaskEntity, interval: Int): LocalDate {
        val date = after.plusYears(interval.toLong())
        val day = task.monthlyDay ?: return date
        return date.withDayOfMonth(day.coerceIn(1, date.lengthOfMonth()))
    }

    private fun nextWeekly(
        after: LocalDate,
        task: RecurringTaskEntity,
        anchor: LocalDate,
        interval: Int,
    ): LocalDate {
        val days = HabitUtils.parseWeekdays(task.daysOfWeek)
            .ifEmpty { setOf(anchor.dayOfWeek.value) }
        val anchorWeek = AppDateUtils.startOfWeekMonday(anchor)
        var date = after.plusDays(1)
        // Every aligned week contains at least one selected day, so one interval-cycle plus the
        // partial current week is enough to find a match.
        repeat(7 * (interval + 1)) {
            val weeksFromAnchor =
                ChronoUnit.WEEKS.between(anchorWeek, AppDateUtils.startOfWeekMonday(date))
            if (date.dayOfWeek.value in days && weeksFromAnchor % interval == 0L) return date
            date = date.plusDays(1)
        }
        return date
    }

    private fun nextMonthly(
        after: LocalDate,
        task: RecurringTaskEntity,
        anchor: LocalDate,
        interval: Int,
    ): LocalDate {
        val anchorMonth = YearMonth.from(anchor)
        var month = YearMonth.from(after)
        // An aligned month comes up every [interval] months and at most one of them can have its
        // occurrence not-after [after], so two cycles always contain a match.
        repeat(2 * interval + 2) {
            if (ChronoUnit.MONTHS.between(anchorMonth, month) % interval == 0L) {
                val date = occurrenceInMonth(month, task, anchor)
                if (date.isAfter(after)) return date
            }
            month = month.plusMonths(1)
        }
        return occurrenceInMonth(month, task, anchor)
    }

    /** The occurrence date the task's monthly rule lands on inside [month]. */
    private fun occurrenceInMonth(
        month: YearMonth,
        task: RecurringTaskEntity,
        anchor: LocalDate,
    ): LocalDate = when (task.monthlyMode) {
        MonthlyMode.DAY_OF_MONTH -> {
            val day = (task.monthlyDay ?: anchor.dayOfMonth).coerceIn(1, month.lengthOfMonth())
            month.atDay(day)
        }

        MonthlyMode.NTH_WEEKDAY -> {
            val weekday = DayOfWeek.of(task.monthlyWeekday ?: anchor.dayOfWeek.value)
            val ordinal = task.monthlyOrdinal ?: ordinalInMonth(anchor)
            if (ordinal == RecurringTaskEntity.LAST_ORDINAL) {
                month.atEndOfMonth().with(TemporalAdjusters.previousOrSame(weekday))
            } else {
                val date = month.atDay(1)
                    .with(TemporalAdjusters.nextOrSame(weekday))
                    .plusWeeks((ordinal - 1).toLong())
                // A 5th occurrence doesn't exist in every month; clamp to the last one.
                if (YearMonth.from(date) == month) date
                else month.atEndOfMonth().with(TemporalAdjusters.previousOrSame(weekday))
            }
        }
    }

    /** Which occurrence of its weekday [date] is within its month: the 14th is always the 2nd. */
    fun ordinalInMonth(date: LocalDate): Int = (date.dayOfMonth - 1) / 7 + 1

    /** Whether [date] is the last occurrence of its weekday within its month. */
    fun isLastWeekdayOfMonth(date: LocalDate): Boolean =
        date.plusWeeks(1).month != date.month

    private const val MAX_STEPS = 100_000
    private const val MAX_AUTO_SKIP_SHARE_OF_GAP = 4L
    private const val DAYS_PER_WEEK = 7L
}
