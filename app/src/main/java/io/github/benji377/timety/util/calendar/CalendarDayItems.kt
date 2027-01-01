package io.github.benji377.timety.util.calendar

import io.github.benji377.timety.data.model.focus.FocusSessionEntity
import io.github.benji377.timety.data.model.habit.HabitSchedule
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.data.model.habit.schedule
import io.github.benji377.timety.data.model.task.RecurringOccurrenceEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.RecurringTaskWithOccurrences
import io.github.benji377.timety.data.model.task.TaskStatus
import io.github.benji377.timety.data.model.task.TaskWithSubtasks
import io.github.benji377.timety.util.habit.HabitUtils
import io.github.benji377.timety.util.habit.isArchivedBy
import io.github.benji377.timety.util.habit.isPausedOn
import io.github.benji377.timety.util.task.due
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What the calendar lists under one selected day. */
data class CalendarDayItems(
    /** Tasks due that day, highest priority first. */
    val tasks: List<TaskWithSubtasks>,
    /**
     * Recurring tasks whose next due date is that day. Completing one advances its due date, so
     * it moves on to the next cycle while [recurringDone] keeps the day marked.
     */
    val recurringDue: List<RecurringTaskEntity>,
    /** Recurring occurrences completed that day, in completion order. */
    val recurringDone: List<Pair<RecurringTaskEntity, RecurringOccurrenceEntity>>,
    /** Habits scheduled that day, then any others completed on it. */
    val habits: List<HabitWithCompletions>,
    /** Focus sessions started that day, in start order. */
    val sessions: List<FocusSessionEntity>,
) {
    companion object {
        fun of(
            day: LocalDate,
            tasks: List<TaskWithSubtasks>,
            recurring: List<RecurringTaskWithOccurrences>,
            habits: List<HabitWithCompletions>,
            sessions: List<FocusSessionEntity>,
            zone: ZoneId,
            // Whether a recurring task's next due date counts; see RecurrenceUtils.showsDue.
            showsDue: (RecurringTaskEntity) -> Boolean = { true },
        ): CalendarDayItems {
            fun Instant.isOnDay() = atZone(zone).toLocalDate() == day
            return CalendarDayItems(
                // A task closed as "Won't do" was neither done nor is it still due.
                tasks = tasks.filter { it.task.status != TaskStatus.WONT_DO && it.task.due?.date(zone) == day }
                    .sortedByDescending { it.task.priority.ordinal },
                recurringDue = recurring.map { it.task }
                    .filter { it.dueDate.isOnDay() && showsDue(it) }
                    .sortedBy { it.dueDate },
                recurringDone = recurring.flatMap { item ->
                    item.completed.filter { it.completedAt.isOnDay() }.map { item.task to it }
                }.sortedBy { it.second.completedAt },
                habits = (habits.filter { isScheduledOn(it, day) } + habits.filter { HabitUtils.isCompletedOn(it, day) })
                    .distinctBy { it.habit.id },
                sessions = sessions.filter { it.startTime.isOnDay() }.sortedBy { it.startTime },
            )
        }

        /**
         * Monthly flexible habits have no due days, so they show only on days they were done; so
         * does any habit on a day it was paused or from the day it was archived.
         */
        private fun isScheduledOn(hwc: HabitWithCompletions, date: LocalDate): Boolean =
            !hwc.isPausedOn(date) && !hwc.isArchivedBy(date) && when (val schedule = hwc.habit.schedule) {
                HabitSchedule.Daily, is HabitSchedule.PerWeek -> true
                is HabitSchedule.OnWeekdays -> date.dayOfWeek.value in schedule.days
                is HabitSchedule.PerMonth -> false
            }
    }
}
