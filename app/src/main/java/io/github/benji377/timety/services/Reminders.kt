package io.github.benji377.timety.services

import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.data.model.habit.QuickHabitEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.util.reminder.MoodSchedule
import java.time.ZonedDateTime

/**
 * Arms and cancels every reminder the app shows. [SystemReminders] does it with real alarms;
 * tests swap in a recording fake.
 */
interface Reminders {
    /** Re-arms [task]'s reminders; a completed task's are cancelled. */
    suspend fun scheduleTask(task: TaskEntity)
    suspend fun cancelTask(taskId: String)

    /** Arms the reminders of [task]'s next round only. */
    suspend fun scheduleRecurring(task: RecurringTaskEntity)
    suspend fun cancelRecurring(id: String)

    /** Re-arms the habit's reminder from its stored state; a showing one goes once it is done today. */
    suspend fun refreshHabit(habitId: String)
    suspend fun scheduleHabit(hwc: HabitWithCompletions)
    suspend fun cancelHabit(habitId: String)

    /** Arms a quick habit's interval alarm; a disabled one is only cancelled. */
    suspend fun scheduleQuickHabit(quickHabit: QuickHabitEntity)
    suspend fun cancelQuickHabit(id: String)

    /** Arms the next mood prompt after [now]; without one the pending and showing prompts go. */
    suspend fun scheduleMoodPrompt(schedule: MoodSchedule, now: ZonedDateTime)
    suspend fun scheduleDailyMotivation(time: String)
    suspend fun scheduleEndOfDayCheckup(time: String)

    /** Re-arms every pending reminder and the midnight widget refresh. */
    suspend fun resyncAll()
}
