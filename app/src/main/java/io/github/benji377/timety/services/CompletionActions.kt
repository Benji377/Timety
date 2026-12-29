package io.github.benji377.timety.services

import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.data.model.task.OccurrenceStatus
import io.github.benji377.timety.data.model.task.RecurringCompletionUndo
import io.github.benji377.timety.data.model.task.RecurringOccurrenceEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.TaskStatus
import io.github.benji377.timety.data.repository.HabitRepository
import io.github.benji377.timety.data.repository.RecurringTaskRepository
import io.github.benji377.timety.data.repository.TaskRepository
import io.github.benji377.timety.util.habit.HabitUtils
import io.github.benji377.timety.util.task.RecurrenceUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Duration
import java.time.LocalDate


/**
 * Completion side effects shared by every entry point that checks off a task or a recurring
 * task: the view models, the home-screen widget, and the focus auto-complete. Keeping one copy
 * means reminders and the task widget can't drift apart between them.
 */
class CompletionActions(
    private val reminders: Reminders,
    private val clock: Clock,
) {
    /**
     * Marks the task complete and unpins it, re-syncs its reminders and refreshes the task widget.
     * Reads the task from the DB rather than a UI snapshot, which may not have caught up yet.
     * Returns false, changing nothing, when the task is missing or already closed.
     */
    suspend fun completeTask(
        taskRepository: TaskRepository,
        taskId: String,
    ): Boolean {
        val task = taskRepository.getTaskById(taskId) ?: return false
        if (!task.isOpen) return false
        val updated = task.withStatus(TaskStatus.DONE, clock.instant())
        taskRepository.updateTask(updated)
        reminders.scheduleTask(updated)
        return true
    }

    /**
     * Logs a completed occurrence now, rolls the task's due date forward to the next occurrence,
     * reschedules its reminders and refreshes the task widget. The occurrence records how much of
     * the checklist was ticked, then the checklist is unticked for the next round. Reads the task
     * from the DB and returns null, changing nothing, when it is gone or its due date is no longer
     * the one in [task]: a second tap from a list that hasn't caught up yet must not complete it
     * twice.
     *
     * A completion also passes over the next round when it is closer than [autoSkip] (the user's
     * setting, see [RecurrenceUtils.nextDueDate]).
     *
     * With [status] SKIPPED the round is logged as skipped instead: the due date moves on to the
     * plain next round, the checklist is left as it is and nothing is recorded about it.
     */
    suspend fun completeRecurringOccurrence(
        recurringTaskRepository: RecurringTaskRepository,
        task: RecurringTaskEntity,
        status: OccurrenceStatus = OccurrenceStatus.COMPLETED,
        autoSkip: Duration = Duration.ZERO,
    ): RecurringCompletionUndo? {
        val now = clock.instant()
        // Skipping passes over exactly one round; only doing the work can count for the next.
        val window = if (status == OccurrenceStatus.COMPLETED) autoSkip else Duration.ZERO
        // The lock keeps a resync from arming the old round's reminders after these.
        val undo = recurringTaskRepository.completionMutex.withLock {
            recurringTaskRepository.logRound(task, status, now) { RecurrenceUtils.nextDueDate(it, now, autoSkip = window) }
                ?.also { rescheduleRecurring(it.advancedTask) }
        }
        return undo
    }

    /**
     * Removes a logged occurrence. When it is the completion that last advanced the task and the
     * task is still exactly where that completion left it, the due date goes back too; otherwise
     * (a backdated entry, an older completion, or a task edited since) only the log entry goes,
     * so the schedule never lands somewhere the user didn't set. "Exactly where it left it"
     * includes a round passed over by auto-skip, whatever that setting is now.
     */
    suspend fun uncheckRecurringOccurrence(
        recurringTaskRepository: RecurringTaskRepository,
        occurrence: RecurringOccurrenceEntity,
    ) {
        recurringTaskRepository.completionMutex.withLock {
            recurringTaskRepository.uncheckRound(occurrence) { task, previous ->
                task.dueDate in RecurrenceUtils.possibleNextDueDates(task.copy(dueDate = previous), occurrence.completedAt)
            }?.let { rescheduleRecurring(it) }
        }
    }

    /**
     * Checks [habitId] off for today unless it already is, as a finished focus session does.
     * Shares the completion lock with the in-app and widget toggles, which read, check and write
     * the same rows; without it, a concurrent tap could add a second completion.
     */
    suspend fun completeHabitToday(habits: HabitRepository, habitId: String) {
        val habit = habits.getHabitById(habitId) ?: return
        habits.completionMutex.withLock {
            val completions = habits.getCompletionsForHabit(habitId).first()
            if (HabitUtils.isCompletedOn(HabitWithCompletions(habit, completions), LocalDate.now(clock))) return
            habits.insertCompletion(HabitCompletionEntity(habitId = habitId, completionDate = clock.instant()))
        }
        reminders.refreshHabit(habitId)
    }

    private suspend fun rescheduleRecurring(task: RecurringTaskEntity) {
        reminders.cancelRecurring(task.id)
        reminders.scheduleRecurring(task)
    }
}
