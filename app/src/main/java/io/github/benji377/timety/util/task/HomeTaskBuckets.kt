package io.github.benji377.timety.util.task

import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import java.time.Instant
import java.time.ZoneId

/** One task in Home's or the task widget's due and upcoming lists. */
sealed interface HomeTaskItem<out T> {
    val sortKey: Instant

    /** A one-off task; [item] is whatever the caller listed it as. */
    data class OneOff<T>(val item: T, override val sortKey: Instant) : HomeTaskItem<T>

    data class Recurring(val task: RecurringTaskEntity, val status: RecurringStatus) : HomeTaskItem<Nothing> {
        override val sortKey: Instant get() = task.due.at
    }
}

/**
 * Open tasks split into the due list (due today or earlier) and the upcoming list (due within
 * the upcoming-task window after today). Each list holds one-off and recurring tasks in one
 * due-date order, so an overdue recurring task isn't listed after a one-off task due later today.
 */
data class HomeTaskBuckets<T>(val due: List<HomeTaskItem<T>>, val upcoming: List<HomeTaskItem<T>>) {
    companion object {
        /**
         * Buckets [oneOff], read through [task], and [recurring] at [now]. Closed tasks and tasks
         * without a due date are in neither list, and so are recurring tasks whose window is still
         * closed.
         */
        fun <T> of(
            oneOff: List<T>,
            task: (T) -> TaskEntity,
            recurring: List<RecurringTaskEntity>,
            now: Instant,
            horizonDays: Int,
            zone: ZoneId = ZoneId.systemDefault(),
        ): HomeTaskBuckets<T> {
            val today = now.atZone(zone).toLocalDate()
            val lastUpcomingDay = today.plusDays(horizonDays.toLong())
            val due = mutableListOf<HomeTaskItem<T>>()
            val upcoming = mutableListOf<HomeTaskItem<T>>()
            for (item in oneOff) {
                val entity = task(item)
                // Closed tasks are most of the history: skip them before building their due date.
                if (!entity.isOpen) continue
                val taskDue = entity.due ?: continue
                val day = taskDue.date(zone)
                when {
                    !day.isAfter(today) -> due += HomeTaskItem.OneOff(item, taskDue.at)
                    !day.isAfter(lastUpcomingDay) -> upcoming += HomeTaskItem.OneOff(item, taskDue.at)
                }
            }
            for (entity in recurring) {
                when (val status = RecurrenceUtils.statusOf(entity, now, horizonDays, zone)) {
                    RecurringStatus.OVERDUE, RecurringStatus.DUE_TODAY -> due += HomeTaskItem.Recurring(entity, status)
                    RecurringStatus.UPCOMING -> upcoming += HomeTaskItem.Recurring(entity, status)
                    RecurringStatus.SCHEDULED -> Unit
                }
            }
            return HomeTaskBuckets(due.sortedBy { it.sortKey }, upcoming.sortedBy { it.sortKey })
        }
    }
}
