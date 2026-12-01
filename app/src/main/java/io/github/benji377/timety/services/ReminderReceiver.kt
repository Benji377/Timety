package io.github.benji377.timety.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import io.github.benji377.timety.R
import io.github.benji377.timety.TimetyApplication
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.util.LocaleHelper
import io.github.benji377.timety.util.datetime.AppDateUtils
import io.github.benji377.timety.util.habit.HabitUtils
import io.github.benji377.timety.util.reminder.EveningSummary
import io.github.benji377.timety.util.reminder.EveningSummaryBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.time.Instant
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
        val notificationService = NotificationService(appContext)

        // The daily alarms re-arm before reading the database, so a failed read still leaves
        // tomorrow's alarm in place.
        if (channelId == NotificationService.CHANNEL_MOTIVATION) {
            notificationService.rescheduleIfRepeating(intent)
            launchAsync {
                val finalBody = motivationBody(appContext, fallback = body)
                notificationService.showNotification(notificationId, channelId, title, finalBody)
            }
            return
        }

        if (channelId == NotificationService.CHANNEL_EVENING) {
            notificationService.rescheduleIfRepeating(intent)
            launchAsync {
                showEvening(appContext, notificationService, notificationId, title, body)
            }
            return
        }

        if (channelId == NotificationService.CHANNEL_MOOD) {
            launchAsync { showMoodPrompt(appContext, notificationService, title, body) }
            return
        }

        val quickHabitId = intent.getStringExtra(NotificationService.EXTRA_QUICK_HABIT_ID)
        if (channelId == NotificationService.CHANNEL_QUICK_HABITS && quickHabitId != null) {
            launchAsync {
                // A deleted or disabled quick habit ends its alarm chain here.
                if (!quickHabitIsActive(appContext, quickHabitId)) return@launchAsync
                notificationService.showNotification(notificationId, channelId, title, body)
                notificationService.rescheduleIfRepeating(intent)
            }
            return
        }

        val habitId = intent.getStringExtra(NotificationService.EXTRA_HABIT_ID)
        if (channelId == NotificationService.CHANNEL_HABITS && habitId != null) {
            launchAsync {
                // Null means the habit was deleted, so its alarm chain ends here.
                val hwc = storedHabit(appContext, habitId) ?: return@launchAsync
                showHabit(appContext, notificationService, notificationId, title, body, hwc)
            }
            return
        }

        notificationService.showNotification(notificationId, channelId, title, body)
        notificationService.rescheduleIfRepeating(intent)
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
        fallbackBody: String,
    ) {
        val localized = localizedContext(context)
        val summary = eveningSummary(context)
        val preview = summary?.takeUnless { it.isAllDone }?.preview(EVENING_MAX_LINES)
        val body = when {
            summary == null -> fallbackBody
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
        if (HabitUtils.needsReminderToday(hwc)) {
            notificationService.showNotification(notificationId, NotificationService.CHANNEL_HABITS, title, body)
        }
        // The habit's only pending reminder just fired; arm the next one.
        ReminderScheduler.create(context).scheduleHabitReminder(hwc)
    }

    /** Arms the next mood prompt, then asks now unless the user checked in recently. */
    private suspend fun showMoodPrompt(
        context: Context,
        notificationService: NotificationService,
        title: String,
        body: String,
    ) {
        val app = context.applicationContext as? TimetyApplication ?: return
        val schedule = app.container.settingsRepository.moodScheduleFlow.first()
        val now = ZonedDateTime.now()
        // Looks a little ahead, so a clock nudged back can't arm the same prompt again.
        ReminderScheduler.create(app).scheduleMoodPrompt(schedule, now.plusMinutes(1))
        if (schedule.promptsAt(now, todaysCheckIns(app))) {
            notificationService.showMoodPrompt(title, body, localizedContext(app))
        }
    }

    private suspend fun todaysCheckIns(app: TimetyApplication): List<MoodCheckInEntity> =
        app.container.moodCheckInRepository.getForDay(AppDateUtils.dayKey(LocalDate.now()))

    /** Whether the quick habit still exists and is enabled; a failed read keeps the chain going. */
    private suspend fun quickHabitIsActive(context: Context, id: String): Boolean {
        val app = context.applicationContext as? TimetyApplication ?: return true
        return try {
            app.container.quickHabitRepository.allQuickHabits.first()
                .any { it.id == id && it.isEnabled }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Couldn't read quick habit $id; keeping its reminders", e)
            true
        }
    }

    /** [habitId] with its completions, or null if the habit no longer exists. */
    private suspend fun storedHabit(context: Context, habitId: String): HabitWithCompletions? {
        val app = context.applicationContext as TimetyApplication
        val repository = app.container.habitRepository
        val habit = repository.getHabitById(habitId) ?: return null
        return HabitWithCompletions(habit, repository.getCompletionsForHabit(habitId).first())
    }

    private suspend fun asksForMood(context: Context): Boolean {
        val app = context.applicationContext as? TimetyApplication ?: return true
        return app.container.settingsRepository.moodScheduleFlow.first()
            .checkupAsks(ZonedDateTime.now(), todaysCheckIns(app))
    }

    /** What is still open today, or null when the app container isn't available. */
    private suspend fun eveningSummary(context: Context): EveningSummary? {
        val app = context.applicationContext as? TimetyApplication ?: return null
        val container = app.container
        val completionsByHabit = container.habitRepository.allCompletions.first()
            .groupBy { it.habitId }
        return EveningSummaryBuilder.build(
            habits = container.habitRepository.allHabits.first()
                .map { HabitWithCompletions(it, completionsByHabit[it.id].orEmpty()) },
            tasks = container.taskRepository.allTasks.first().map { it.task },
            recurringTasks = container.recurringTaskRepository.allRecurringTasks.first()
                .map { it.task },
            now = Instant.now(),
        )
    }

    /** [context] wrapped in the user's chosen app locale; the plain context if unavailable. */
    private suspend fun localizedContext(context: Context): Context {
        val app = context.applicationContext as? TimetyApplication ?: return context
        return LocaleHelper.wrap(
            app,
            app.container.settingsRepository.appLocaleCodeFlow.first()
        )
    }

    private suspend fun motivationBody(context: Context, fallback: String): String {
        val app = context.applicationContext as? TimetyApplication ?: return fallback
        val localized = localizedContext(app)
        val quotes = listOf(
            localized.getString(R.string.notificationQuote1),
            localized.getString(R.string.notificationQuote2),
            localized.getString(R.string.notificationQuote3),
        )
        val quote = quotes[LocalDate.now().dayOfMonth % quotes.size]
        return quote + todaysHabitsSuffix(app, localized)
    }

    private suspend fun todaysHabitsSuffix(app: TimetyApplication, context: Context): String {
        val habits = app.container.habitRepository.allHabits.first()
        if (habits.isEmpty()) return ""
        val completions = app.container.habitRepository.allCompletions.first()
        val completionsByHabit = completions.groupBy { it.habitId }

        val todaysHabits = habits
            .map { HabitWithCompletions(it, completionsByHabit[it.id].orEmpty()) }
            .filter { HabitUtils.needsReminderToday(it) }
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
        const val TAG = "ReminderReceiver"

        /** InboxStyle shows at most five lines; the rest collapse into a "+N more" footer. */
        const val EVENING_MAX_LINES = 5
    }
}
