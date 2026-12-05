package io.github.benji377.timety.services

import io.github.benji377.timety.data.model.task.OccurrenceStatus
import io.github.benji377.timety.data.model.task.RecurringOccurrenceEntity
import io.github.benji377.timety.data.model.task.RecurringSubtaskEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.repository.RecurringTaskRepository
import io.github.benji377.timety.data.repository.TaskRepository
import io.github.benji377.timety.util.task.RecurrenceUtils
import io.github.benji377.timety.widget.WidgetRefresher
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Duration
import java.time.Instant

/** What [CompletionActions.completeRecurringOccurrence] changed, so an Undo action can revert it. */
data class RecurringCompletionUndo(
    val occurrenceId: Long,
    val previousDueDate: Instant,
    /** The task as stored after completion, i.e. with the advanced due date. */
    val advancedTask: RecurringTaskEntity,
    /** The checklist as it was before completion unticked it, so Undo can tick it back. */
    val subtasksBefore: List<RecurringSubtaskEntity> = emptyList(),
)

/**
 * Completion side effects shared by every entry point that checks off a task or a recurring
 * task: the view models, the home-screen widget, and the focus auto-complete. Keeping one copy
 * means reminders and the task widget can't drift apart between them.
 */
class CompletionActions(
    private val reminders: Reminders,
    private val widgets: WidgetRefresher,
    private val clock: Clock,
) {
    /**
     * Marks the task complete and unpins it, re-syncs its reminders and refreshes the task widget.
     * Reads the task from the DB rather than a UI snapshot, which may not have caught up yet.
     * Returns false, changing nothing, when the task is missing or already complete.
     */
    suspend fun completeTask(
        taskRepository: TaskRepository,
        taskId: String,
    ): Boolean {
        val task = taskRepository.getTaskById(taskId) ?: return false
        if (task.isCompleted) return false
        val updated = task.copy(isCompleted = true, completedAt = clock.instant(), pinnedAt = null)
        taskRepository.updateTask(updated)
        reminders.scheduleTask(updated)
        widgets.refreshTasks()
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
        val undo = recurringTaskRepository.completionMutex.withLock {
            val stored = recurringTaskRepository.getTaskById(task.id) ?: return null
            if (stored.dueDate != task.dueDate) return null
            val now = clock.instant()
            val subtasks = if (status == OccurrenceStatus.COMPLETED) {
                recurringTaskRepository.getSubtasks(stored.id)
            } else {
                emptyList()
            }
            val occurrenceId = recurringTaskRepository.insertOccurrence(
                RecurringOccurrenceEntity(
                    recurringTaskId = stored.id,
                    completedAt = now,
                    status = status,
                    previousDueDate = stored.dueDate,
                    // Nothing to report without a checklist, rather than "0/0".
                    subtasksDone = subtasks.takeIf { it.isNotEmpty() }?.count { it.isCompleted },
                    subtasksTotal = subtasks.size.takeIf { it > 0 },
                )
            )
            if (subtasks.any { it.isCompleted }) recurringTaskRepository.resetSubtasks(stored.id)
            // Skipping passes over exactly one round; only doing the work can count for the next.
            val window = if (status == OccurrenceStatus.COMPLETED) autoSkip else Duration.ZERO
            val advanced = stored.copy(dueDate = RecurrenceUtils.nextDueDate(stored, now, autoSkip = window))
            recurringTaskRepository.updateTask(advanced)
            RecurringCompletionUndo(occurrenceId, stored.dueDate, advanced, subtasks)
        }
        rescheduleRecurring(undo.advancedTask)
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
        val restored = recurringTaskRepository.completionMutex.withLock {
            val task = recurringTaskRepository.getTaskById(occurrence.recurringTaskId)
            val previous = occurrence.previousDueDate
            val restorable = task != null && previous != null &&
                recurringTaskRepository.getLatestAdvancingOccurrenceId(task.id) == occurrence.id &&
                task.dueDate in RecurrenceUtils.possibleNextDueDates(task.copy(dueDate = previous), occurrence.completedAt)
            recurringTaskRepository.deleteOccurrenceById(occurrence.id)
            if (restorable) task.copy(dueDate = previous).also { recurringTaskRepository.updateTask(it) } else null
        }
        if (restored != null) rescheduleRecurring(restored) else widgets.refreshTasks()
    }

    private suspend fun rescheduleRecurring(task: RecurringTaskEntity) {
        reminders.cancelRecurring(task.id)
        reminders.scheduleRecurring(task)
        widgets.refreshTasks()
    }
}
