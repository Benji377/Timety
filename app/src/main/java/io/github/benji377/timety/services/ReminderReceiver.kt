package io.github.benji377.timety.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.di.AppContainer
import io.github.benji377.timety.di.appContainer
import io.github.benji377.timety.util.habit.HabitUtils
import io.github.benji377.timety.util.inAppLanguage
import io.github.benji377.timety.util.pause.Pauses
import io.github.benji377.timety.util.reminder.EveningSummary
import io.github.benji377.timety.util.reminder.EveningSummaryBuilder
import io.github.benji377.timety.util.task.RecurrenceUtils
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZonedDateTime

/** Handles a fired reminder alarm by showing its notification and re-arming it if it repeats. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val notificationId = intent.getIntExtra(NotificationService.EXTRA_NOTIFICATION_ID, -1)
        if (notificationId == -1) return

        val title = intent.getStringExtra(NotificationService.EXTRA_TITLE) ?: return
        val body = intent.getStringExtra(NotificationService.EXTRA_BODY) ?: ""
        val channelId = intent.getStringExtra(NotificationService.EXTRA_CHANNEL_ID)
            ?: NotificationService.CHANNEL_TASKS

        val appContext = context.applicationContext
        val notificationService = NotificationService(appContext, appContext.appContainer.clock)

        // The daily alarms re-arm before reading the database, so a failed read still leaves
        // tomorrow's alarm in place.
        if (channelId == NotificationService.CHANNEL_MOTIVATION) {
            notificationService.rescheduleIfRepeating(intent)
            launchAsync(appContext) {
                val finalBody = motivationBody(appContext)
                notificationService.showNotification(notificationId, channelId, title, finalBody)
            }
            return
        }

        if (channelId == NotificationService.CHANNEL_EVENING) {
            notificationService.rescheduleIfRepeating(intent)
            launchAsync(appContext) {
                showEvening(appContext, notificationService, notificationId, title)
            }
            return
        }

        if (channelId == NotificationService.CHANNEL_MOOD) {
            launchAsync(appContext) { showMoodPrompt(appContext, notificationService, title, body) }
            return
        }

        val quickHabitId = intent.getStringExtra(NotificationService.EXTRA_QUICK_HABIT_ID)
        if (channelId == NotificationService.CHANNEL_QUICK_HABITS && quickHabitId != null) {
            launchAsync(appContext) {
                showQuickHabit(appContext, notificationService, notificationId, title, body, quickHabitId)
            }
            return
        }

        val habitId = intent.getStringExtra(NotificationService.EXTRA_HABIT_ID)
        if (channelId == NotificationService.CHANNEL_HABITS && habitId != null) {
            launchAsync(appContext) {
                // Null means the habit was deleted, so its alarm chain ends here.
                val hwc = storedHabit(appContext, habitId) ?: return@launchAsync
                showHabit(appContext, notificationService, notificationId, title, body, hwc)
            }
            return
        }

        notificationService.showNotification(notificationId, channelId, title, body)
        notificationService.rescheduleIfRepeating(intent)
    }

    /** Shows a quick habit's reminder and arms its next one; a deleted or disabled one ends its chain here. */
    private suspend fun showQuickHabit(
        context: Context,
        notificationService: NotificationService,
        notificationId: Int,
        title: String,
        body: String,
        quickHabitId: String,
    ) {
        val container = context.appContainer
        val quickHabit = container.quickHabitRepository.allQuickHabits.first()
            .find { it.id == quickHabitId && it.isEnabled } ?: return
        notificationService.showNotification(notificationId, NotificationService.CHANNEL_QUICK_HABITS, title, body)
        container.reminders.scheduleQuickHabit(quickHabit)
    }

    /**
     * The evening check-in: what is still open today, with rating buttons while there is a
     * mood to ask for.
     */
    private suspend fun showEvening(
        context: Context,
        notificationService: NotificationService,
        notificationId: Int,
        title: String,
    ) {
        val localized = context.inAppLanguage()
        val summary = eveningSummary(context)
        val preview = summary.takeUnless { it.isAllDone }?.preview(EVENING_MAX_LINES)
        val body = when {
            summary.isAllDone -> localized.getString(R.string.notificationEveningAllDone)
            else -> localized.resources.getQuantityString(
                R.plurals.nNotificationEveningOpen, summary.total, summary.total,
            )
        }
        notificationService.showEndOfDayNotification(
            notificationId,
            title,
            body,
            localized,
            lines = preview?.items.orEmpty().map {
                localized.getString(
                    if (it.isTask) R.string.notificationEveningLineTask else R.string.notificationEveningLineHabit,
                    it.name,
                )
            },
            overflowText = preview?.hiddenCount?.takeIf { it > 0 }?.let {
                localized.getString(R.string.notificationEveningMore, it)
            },
            withRatingActions = asksForMood(context),
        )
    }

    /** Reminds of [hwc] if it is still due today, then arms its next reminder. */
    private suspend fun showHabit(
        context: Context,
        notificationService: NotificationService,
        notificationId: Int,
        title: String,
        body: String,
        hwc: HabitWithCompletions,
    ) {
        if (HabitUtils.needsReminderToday(hwc, LocalDate.now(context.appContainer.clock))) {
            notificationService.showNotification(notificationId, NotificationService.CHANNEL_HABITS, title, body)
        }
        // The habit's only pending reminder just fired; arm the next one.
        context.appContainer.reminders.scheduleHabit(hwc)
    }

    /** Arms the next mood prompt, then asks now unless the user checked in recently. */
    private suspend fun showMoodPrompt(
        context: Context,
        notificationService: NotificationService,
        title: String,
        body: String,
    ) {
        val container = context.appContainer
        val schedule = container.settingsRepository.moodSchedule.get()
        val now = ZonedDateTime.now(container.clock)
        // Looks a little ahead, so a clock nudged back can't arm the same prompt again.
        container.reminders.scheduleMoodPrompt(schedule, now.plusMinutes(1))
        if (schedule.promptsAt(now, todaysCheckIns(container))) {
            notificationService.showMoodPrompt(title, body, context.inAppLanguage())
        }
    }

    private suspend fun todaysCheckIns(container: AppContainer): List<MoodCheckInEntity> =
        container.moodCheckInRepository.getForDay(LocalDate.now(container.clock))

    /** [habitId] with its completions and pauses, or null if the habit no longer exists or is archived. */
    private suspend fun storedHabit(context: Context, habitId: String): HabitWithCompletions? {
        val repository = context.appContainer.habitRepository
        val habit = repository.getHabitById(habitId)?.takeIf { it.archivedAt == null } ?: return null
        return HabitWithCompletions(habit, repository.getCompletionsForHabit(habitId).first(), repository.getPausesFor(habitId))
    }

    /** Every habit in use, not archived, with its completions and pauses. */
    private suspend fun storedHabits(container: AppContainer): List<HabitWithCompletions> {
        val repository = container.habitRepository
        val completionsByHabit = repository.allCompletions.first().groupBy { it.habitId }
        val pauses = repository.getAllPauses()
        return repository.allHabits.first().filter { it.archivedAt == null }.map {
            HabitWithCompletions(it, completionsByHabit[it.id].orEmpty(), Pauses.applyingTo(pauses, it.id))
        }
    }

    private suspend fun asksForMood(context: Context): Boolean {
        val container = context.appContainer
        return container.settingsRepository.moodSchedule.get()
            .checkupAsks(ZonedDateTime.now(container.clock), todaysCheckIns(container))
    }

    /** What is still open today. */
    private suspend fun eveningSummary(context: Context): EveningSummary {
        val container = context.appContainer
        return EveningSummaryBuilder.build(
            habits = storedHabits(container),
            tasks = container.taskRepository.allTasks.first().map { it.task },
            recurringTasks = activeRecurringTasks(container),
            now = container.clock.instant(),
        )
    }

    /** The recurring tasks that can come due today: not archived, ended or paused. */
    private suspend fun activeRecurringTasks(container: AppContainer): List<RecurringTaskEntity> {
        val repository = container.recurringTaskRepository
        val pauses = repository.getAllPauses()
        val today = LocalDate.now(container.clock)
        return repository.getAllTasks().filter { RecurrenceUtils.isActiveOn(it, pauses, today) }
    }

    private suspend fun motivationBody(context: Context): String {
        val localized = context.inAppLanguage()
        val quotes = listOf(
            localized.getString(R.string.notificationQuote1),
            localized.getString(R.string.notificationQuote2),
            localized.getString(R.string.notificationQuote3),
        )
        val quote = quotes[LocalDate.now(context.appContainer.clock).dayOfMonth % quotes.size]
        return quote + todaysHabitsSuffix(context.appContainer, localized)
    }

    private suspend fun todaysHabitsSuffix(container: AppContainer, context: Context): String {
        val habits = storedHabits(container)
        if (habits.isEmpty()) return ""

        val todaysHabits = habits
            .filter { HabitUtils.needsReminderToday(it, LocalDate.now(container.clock)) }
            .map { it.habit.name }
        if (todaysHabits.isEmpty()) return ""

        // List up to two habit names, appending an "and more" suffix if there are additional ones.
        var habitList = todaysHabits.take(2).joinToString(", ")
        if (todaysHabits.size > 2) {
            habitList += context.getString(R.string.notificationHabitListSuffix)
        }
        return context.getString(R.string.notificationHabitReminder, habitList)
    }

    private companion object {
        /** InboxStyle shows at most five lines; the rest collapse into a "+N more" footer. */
        const val EVENING_MAX_LINES = 5
    }
}
