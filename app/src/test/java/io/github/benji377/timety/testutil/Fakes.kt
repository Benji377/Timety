package io.github.benji377.timety.testutil

import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.data.model.habit.QuickHabitEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.services.Reminders
import io.github.benji377.timety.util.reminder.MoodSchedule
import io.github.benji377.timety.widget.WidgetRefresher
import java.time.ZonedDateTime

/** What a [Reminders] call did. */
enum class ReminderOp {
    SCHEDULE_TASK,
    CANCEL_TASK,
    SCHEDULE_RECURRING,
    CANCEL_RECURRING,
    REFRESH_HABIT,
    SCHEDULE_HABIT,
    CANCEL_HABIT,
    SCHEDULE_QUICK_HABIT,
    CANCEL_QUICK_HABIT,
    SCHEDULE_MOOD_PROMPT,
    SCHEDULE_DAILY_MOTIVATION,
    SCHEDULE_END_OF_DAY_CHECKUP,
    RESYNC_ALL,
}

/** One [Reminders] call: what it did and to which item, if any. */
data class ReminderCall(val op: ReminderOp, val id: String? = null)

/** [Reminders] that arms nothing and records every call, in order. */
open class RecordingReminders : Reminders {
    private val recorded = mutableListOf<ReminderCall>()
    val calls: List<ReminderCall> get() = recorded.toList()

    /** The ids [op] was called with, in order. */
    fun idsOf(op: ReminderOp): List<String?> = calls.filter { it.op == op }.map { it.id }

    fun clear() = recorded.clear()

    private fun record(op: ReminderOp, id: String? = null) {
        recorded += ReminderCall(op, id)
    }

    override suspend fun scheduleTask(task: TaskEntity) = record(ReminderOp.SCHEDULE_TASK, task.id)
    override suspend fun cancelTask(taskId: String) = record(ReminderOp.CANCEL_TASK, taskId)
    override suspend fun scheduleRecurring(task: RecurringTaskEntity) = record(ReminderOp.SCHEDULE_RECURRING, task.id)
    override suspend fun cancelRecurring(id: String) = record(ReminderOp.CANCEL_RECURRING, id)
    override suspend fun refreshHabit(habitId: String) = record(ReminderOp.REFRESH_HABIT, habitId)
    override suspend fun scheduleHabit(hwc: HabitWithCompletions) = record(ReminderOp.SCHEDULE_HABIT, hwc.habit.id)
    override suspend fun cancelHabit(habitId: String) = record(ReminderOp.CANCEL_HABIT, habitId)
    override suspend fun scheduleQuickHabit(quickHabit: QuickHabitEntity) =
        record(ReminderOp.SCHEDULE_QUICK_HABIT, quickHabit.id)
    override suspend fun cancelQuickHabit(id: String) = record(ReminderOp.CANCEL_QUICK_HABIT, id)
    override suspend fun scheduleMoodPrompt(schedule: MoodSchedule, now: ZonedDateTime) =
        record(ReminderOp.SCHEDULE_MOOD_PROMPT)
    override suspend fun scheduleDailyMotivation(time: String) = record(ReminderOp.SCHEDULE_DAILY_MOTIVATION, time)
    override suspend fun scheduleEndOfDayCheckup(time: String) = record(ReminderOp.SCHEDULE_END_OF_DAY_CHECKUP, time)
    override suspend fun resyncAll() = record(ReminderOp.RESYNC_ALL)
}

/** [WidgetRefresher] that redraws nothing and counts the refreshes. */
class RecordingWidgets : WidgetRefresher {
    var taskRefreshes = 0
        private set
    var habitRefreshes = 0
        private set

    override suspend fun refreshTasks() {
        taskRefreshes++
    }

    override suspend fun refreshHabits() {
        habitRefreshes++
    }
}
