package io.github.benji377.timety.services

import android.content.Context
import android.util.Log
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.data.model.habit.QuickHabitEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.repository.HabitRepository
import io.github.benji377.timety.data.repository.QuickHabitRepository
import io.github.benji377.timety.data.repository.RecurringTaskRepository
import io.github.benji377.timety.data.repository.SettingsRepository
import io.github.benji377.timety.data.repository.TaskRepository
import io.github.benji377.timety.util.datetime.AppDateUtils
import io.github.benji377.timety.util.habit.HabitUtils
import io.github.benji377.timety.util.pause.Pauses
import io.github.benji377.timety.util.reminder.MoodSchedule
import io.github.benji377.timety.util.task.due
import io.github.benji377.timety.widget.MidnightWidgetRefresh
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** [Reminders] armed as real system alarms through [ReminderScheduler]. */
class SystemReminders(
    private val context: Context,
    private val settings: SettingsRepository,
    private val taskRepository: TaskRepository,
    private val recurringTaskRepository: RecurringTaskRepository,
    private val habitRepository: HabitRepository,
    private val quickHabitRepository: QuickHabitRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
) : Reminders {
    private suspend fun scheduler() = ReminderScheduler.create(context, clock)

    override suspend fun scheduleTask(task: TaskEntity) = scheduler().scheduleTaskReminders(task)

    override suspend fun cancelTask(taskId: String) = scheduler().cancelTaskReminders(taskId)

    // Archived, ended and open-ended paused tasks get none; a dated pause has moved the round already.
    override suspend fun scheduleRecurring(task: RecurringTaskEntity) {
        val remindable = recurringTaskRepository.remindable(task)
        if (remindable == null) cancelRecurring(task.id) else scheduler().scheduleRecurringTaskReminders(remindable)
    }

    override suspend fun cancelRecurring(id: String) = scheduler().cancelRecurringTaskReminders(id)

    override suspend fun refreshHabit(habitId: String) {
        val habit = habitRepository.getHabitById(habitId) ?: return
        if (habit.archivedAt != null) {
            cancelHabit(habitId)
            scheduler().dismissHabitNotifications(habitId)
            return
        }
        val hwc = HabitWithCompletions(
            habit,
            habitRepository.getCompletionsForHabit(habitId).first(),
            habitRepository.getPausesFor(habitId),
        )
        val scheduler = scheduler()
        // A showing reminder goes once there's nothing left to do today, done or paused.
        if (!HabitUtils.needsReminderToday(hwc, LocalDate.now(clock))) scheduler.dismissHabitNotifications(habitId)
        scheduler.scheduleHabitReminder(hwc)
    }

    override suspend fun scheduleHabit(hwc: HabitWithCompletions) = scheduler().scheduleHabitReminder(hwc)

    override suspend fun cancelHabit(habitId: String) = scheduler().cancelHabitReminder(habitId)

    override suspend fun scheduleQuickHabit(quickHabit: QuickHabitEntity) =
        scheduler().scheduleQuickHabit(quickHabit)

    override suspend fun cancelQuickHabit(id: String) = scheduler().cancelQuickHabit(id)

    override suspend fun scheduleMoodPrompt(schedule: MoodSchedule, now: ZonedDateTime) =
        scheduler().scheduleMoodPrompt(schedule, now)

    override suspend fun scheduleDailyMotivation(time: String) = scheduler().scheduleDailyMotivation(time)

    override suspend fun scheduleEndOfDayCheckup(time: String) = scheduler().scheduleEndOfDayCheckup(time)

    override suspend fun resyncAll() {
        val scheduler = scheduler()

        // Android caps an app's pending alarms (500). The few app-wide alarms go first, so if a
        // huge number of reminders ever reaches the cap, the ones left out are item reminders.
        armSafely("daily motivation") {
            scheduler.scheduleDailyMotivation(settings.dailyMotivationTime.get())
        }
        armSafely("evening check-in") {
            scheduler.scheduleEndOfDayCheckup(settings.endOfDayCheckupTime.get())
        }
        armSafely("mood prompt") {
            scheduler.scheduleMoodPrompt(settings.moodSchedule.get(), ZonedDateTime.now(clock))
        }
        armSafely("midnight widget refresh") { MidnightWidgetRefresh.schedule(context, clock) }

        val now = clock.instant()
        // Only items with something ahead: closed or past ones were cancelled when they
        // changed, and re-cancelling each of them costs a dozen system calls on every start.
        fun hasReminderAhead(task: TaskEntity) = task.isOpen &&
            (task.reminders.any { it.isAfter(now) } || task.due?.at?.isAfter(now) == true)
        taskRepository.allTasks.first()
            .map { it.task }
            .filter(::hasReminderAhead)
            .forEach { snapshot ->
                armSafely("task ${snapshot.id}") {
                    // Re-read right before arming: the list above is a snapshot, and a task
                    // completed or edited since (say, from a reminder on a cold start) must
                    // not get its old reminders back.
                    taskRepository.getTaskById(snapshot.id)
                        ?.takeIf(::hasReminderAhead)
                        ?.let(scheduler::scheduleTaskReminders)
                }
            }
        recurringTaskRepository.getAllTasks().forEach { snapshot ->
            armSafely("recurring task ${snapshot.id}") {
                // Under the completion lock, so a completion can't advance it in between.
                recurringTaskRepository.completionMutex.withLock {
                    recurringTaskRepository.getTaskById(snapshot.id)
                        ?.let { recurringTaskRepository.remindable(it) }
                        ?.let(scheduler::scheduleRecurringTaskReminders)
                }
            }
        }
        // Whether a habit still needs a reminder today depends only on this week's completions.
        val weekStart = AppDateUtils.startOfWeekMonday(LocalDate.now(clock))
            .atStartOfDay(ZoneId.systemDefault()).toInstant()
        val recentCompletions = habitRepository.getCompletionsSince(weekStart).groupBy { it.habitId }
        val habits = habitRepository.allHabits.first()
        val pauses = habitRepository.getAllPauses()
        if (!settings.isLegacyHabitAlarmsCleared()) {
            habits.forEach { scheduler.cancelLegacyHabitReminders(it.id) }
            settings.saveLegacyHabitAlarmsCleared()
        }
        // Habit and quick-habit reminders check their item again when they fire, so a stale
        // snapshot here can't show a reminder that no longer applies.
        habits
            .filter { it.archivedAt == null && HabitUtils.parseReminderTimes(it.reminderTimes).isNotEmpty() }
            .forEach { habit ->
                armSafely("habit ${habit.id}") {
                    scheduler.scheduleHabitReminder(
                        HabitWithCompletions(
                            habit,
                            recentCompletions[habit.id].orEmpty(),
                            Pauses.applyingTo(pauses, habit.id),
                        )
                    )
                }
            }
        quickHabitRepository.allQuickHabits.first()
            .filter { it.isEnabled }
            .forEach { armSafely("quick habit ${it.id}") { scheduler.scheduleQuickHabit(it) } }
    }

    /** Runs one item's re-arm, logging a failure so it can't stop the items after it. */
    private suspend fun armSafely(what: String, arm: suspend () -> Unit) {
        try {
            arm()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Couldn't re-arm $what", e)
        }
    }

    private companion object {
        const val TAG = "SystemReminders"
    }
}
