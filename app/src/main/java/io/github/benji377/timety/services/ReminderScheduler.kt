package io.github.benji377.timety.services

import android.content.Context
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.data.model.habit.QuickHabitEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.repository.SettingsRepository
import io.github.benji377.timety.util.LocaleHelper
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import io.github.benji377.timety.util.habit.HabitUtils
import io.github.benji377.timety.util.reminder.MoodSchedule
import io.github.benji377.timety.util.task.due
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/** Builds and cancels the reminder notifications for tasks, habits, and daily/evening check-ins. */
class ReminderScheduler private constructor(private val context: Context, private val clock: Clock) {
    private val notificationService = NotificationService(context, clock)

    // Tasks.

    /** Re-arms [task]'s reminders; one already showing stays, so a resync can't swallow it. */
    fun scheduleTaskReminders(task: TaskEntity) {
        if (task.isCompleted) {
            cancelTaskReminders(task.id)
            return
        }
        cancelTaskAlarms(task.id)

        val now = clock.instant()
        val baseId = task.id.hashCode()
        val anchor = task.due?.reminderAnchor()
        var slot = 0

        task.reminders.forEach { reminder ->
            if (reminder.isAfter(now) && slot < TASK_ID_SLOTS) {
                notificationService.scheduleTaskReminder(
                    notificationId = baseId + slot,
                    title = context.getString(R.string.taskReminderTitle, task.title),
                    body = buildReminderBody(
                        task.title,
                        task.description,
                        reminder,
                        dueDate = anchor
                    ),
                    scheduledTime = reminder,
                )
                slot++
            }
        }

        if (task.reminders.isEmpty() && anchor != null && anchor.isAfter(now)) {
            notificationService.scheduleTaskReminder(
                notificationId = baseId,
                title = context.getString(R.string.taskReminderTitle, task.title),
                body = buildReminderBody(
                    task.title,
                    task.description,
                    anchor,
                    exactDueDate = true
                ),
                scheduledTime = anchor,
            )
        }
    }

    fun cancelTaskReminders(taskId: String) {
        val baseId = taskId.hashCode()
        for (i in 0 until TASK_ID_SLOTS) notificationService.cancelNotification(baseId + i)
    }

    private fun cancelTaskAlarms(taskId: String) {
        val baseId = taskId.hashCode()
        for (i in 0 until TASK_ID_SLOTS) notificationService.cancelAlarm(baseId + i)
    }

    // Recurring tasks.

    /**
     * Schedules the reminders for a recurring task's *next* occurrence only; completing the
     * occurrence advances the due date and calls this again for the one after.
     */
    fun scheduleRecurringTaskReminders(task: RecurringTaskEntity) {
        cancelRecurringTaskAlarms(task.id)

        val now = clock.instant()
        val baseId = NotificationService.recurringTaskReminderBaseId(task.id)
        // No offsets configured = a single reminder at the due time, like plain tasks.
        val offsets = task.reminderOffsetsMinutes.ifEmpty { listOf(0) }.distinct().sorted()
        val anchor = task.due.reminderAnchor()
        var slot = 0

        offsets.forEach { minutesBefore ->
            val reminder = anchor.minus(minutesBefore.toLong(), ChronoUnit.MINUTES)
            if (reminder.isAfter(now) && slot < TASK_ID_SLOTS) {
                notificationService.scheduleTaskReminder(
                    notificationId = baseId + slot,
                    title = context.getString(R.string.taskReminderTitle, task.title),
                    body = buildReminderBody(
                        task.title,
                        task.description,
                        reminder,
                        dueDate = anchor,
                        exactDueDate = minutesBefore == 0,
                    ),
                    scheduledTime = reminder,
                )
                slot++
            }
        }
    }

    fun cancelRecurringTaskReminders(id: String) {
        val baseId = NotificationService.recurringTaskReminderBaseId(id)
        for (i in 0 until TASK_ID_SLOTS) notificationService.cancelNotification(baseId + i)
    }

    private fun cancelRecurringTaskAlarms(id: String) {
        val baseId = NotificationService.recurringTaskReminderBaseId(id)
        for (i in 0 until TASK_ID_SLOTS) notificationService.cancelAlarm(baseId + i)
    }

    private fun buildReminderBody(
        title: String,
        description: String,
        reminderTime: Instant,
        dueDate: Instant? = null,
        exactDueDate: Boolean = false,
    ): String {
        if (exactDueDate) {
            return context.getString(R.string.taskReminderBodyExact, title) + descriptionHint(
                description
            )
        }

        val reference = dueDate ?: reminderTime
        val minutesUntilDue = Duration.between(reminderTime, reference).toMinutes()
        val res = context.resources
        val prefix = when {
            minutesUntilDue <= 0 -> context.getString(R.string.taskReminderPrefixNow)
            minutesUntilDue < 60 -> {
                val m = minutesUntilDue.toInt()
                res.getQuantityString(R.plurals.nTaskReminderPrefixMinutes, m, m)
            }

            minutesUntilDue < 24 * 60 -> {
                val h = (minutesUntilDue / 60).toInt()
                res.getQuantityString(R.plurals.nTaskReminderPrefixHours, h, h)
            }

            else -> {
                val d = (minutesUntilDue / (24 * 60)).toInt()
                res.getQuantityString(R.plurals.nTaskReminderPrefixDays, d, d)
            }
        }
        return context.getString(R.string.taskReminderBody, prefix, title) + descriptionHint(
            description
        )
    }

    /** The description's first non-empty line, appended on its own line so `BigTextStyle` surfaces the "why". */
    private fun descriptionHint(description: String): String {
        val hint = description.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        return if (hint.isEmpty()) "" else "\n" + hint.take(100)
    }

    // Habits.

    /**
     * Arms [hwc]'s next reminder, its only pending one. Today's remaining times are skipped once
     * it no longer needs a reminder today; with no reminder left the habit's alarm is cancelled.
     */
    fun scheduleHabitReminder(hwc: HabitWithCompletions) {
        val habit = hwc.habit
        val next = HabitUtils.nextReminderAt(hwc, ZonedDateTime.now(clock))
        if (next == null) {
            notificationService.cancelHabitReminder(habit.id)
            return
        }
        notificationService.scheduleHabitReminder(
            habitId = habit.id,
            title = context.getString(R.string.notificationHabitTitle),
            body = context.getString(R.string.notificationHabitBody, habit.name),
            triggerAtMillis = next.toInstant().toEpochMilli(),
        )
    }

    fun cancelHabitReminder(habitId: String) = notificationService.cancelHabitReminder(habitId)

    // Quick habits (interval reminders).

    /** Schedules (or reschedules) a quick habit's interval alarm; disabled quick habits are only cancelled. */
    fun scheduleQuickHabit(quickHabit: QuickHabitEntity) {
        if (!quickHabit.isEnabled) {
            notificationService.cancelQuickHabit(quickHabit.id)
            return
        }
        notificationService.scheduleQuickHabit(
            id = quickHabit.id,
            title = context.getString(R.string.quickHabitNotificationTitle),
            body = quickHabit.name,
            intervalMinutes = quickHabit.intervalMinutes,
            startMinuteOfDay = quickHabit.startMinuteOfDay,
            endMinuteOfDay = quickHabit.endMinuteOfDay,
            allowedWeekdays = HabitUtils.parseWeekdays(quickHabit.targetWeekdays),
        )
    }

    fun cancelQuickHabit(id: String) = notificationService.cancelQuickHabit(id)

    // Daily motivation / evening checkup.

    fun scheduleDailyMotivation(time: String) {
        val (hour, minute) = AppDateFormatUtils.parseHHmm(time, defaultHour = 0, defaultMinute = 0)
        val quotes = listOf(
            context.getString(R.string.notificationQuote1),
            context.getString(R.string.notificationQuote2),
            context.getString(R.string.notificationQuote3),
        )
        notificationService.scheduleDailyMotivation(
            hour = hour,
            minute = minute,
            title = context.getString(R.string.notificationGoodMorning),
            body = quotes[LocalDate.now(clock).dayOfMonth % quotes.size],
        )
    }

    fun scheduleEndOfDayCheckup(time: String) {
        val (hour, minute) = AppDateFormatUtils.parseHHmm(time, defaultHour = 0, defaultMinute = 0)
        notificationService.scheduleEndOfDayCheckup(
            hour = hour,
            minute = minute,
            title = context.getString(R.string.notificationEveningTitle),
            body = context.getString(R.string.notificationEveningBody),
        )
    }

    /**
     * Arms the next mood prompt after [now], replacing the one armed before. Without one (mood
     * check-ins off, or only asked in the evening) the pending prompt and a showing one go away.
     */
    fun scheduleMoodPrompt(schedule: MoodSchedule, now: ZonedDateTime) {
        val next = schedule.nextPrompt(now)
        if (next == null) {
            notificationService.cancelMoodPromptAlarm()
            notificationService.dismissMoodPrompt()
            return
        }
        notificationService.scheduleMoodPrompt(
            title = context.getString(R.string.moodCheckInTitle),
            body = context.getString(R.string.notificationMoodBody),
            triggerAt = next.toInstant(),
        )
    }

    /** Clears the habit's showing reminder, once it is done for the day. */
    fun dismissHabitNotifications(habitId: String) = notificationService.dismissHabitNotifications(habitId)

    /** Cancels the per-weekday alarms legacy app versions armed for a habit. */
    fun cancelLegacyHabitReminders(habitId: String) = notificationService.cancelLegacyHabitReminders(habitId)

    companion object {
        private const val TASK_ID_SLOTS = 11

        /** Builds a scheduler whose string resources are resolved in the app's configured locale. */
        suspend fun create(context: Context, settings: SettingsRepository, clock: Clock): ReminderScheduler {
            val appContext = context.applicationContext
            val code = settings.appLocaleCodeFlow.first()
            return ReminderScheduler(LocaleHelper.wrap(appContext, code), clock)
        }
    }
}
