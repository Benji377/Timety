package io.github.benji377.timety.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.benji377.timety.data.model.tag.TaggedItemType
import io.github.benji377.timety.data.model.task.OccurrenceStatus
import io.github.benji377.timety.data.model.task.RecurringCompletionUndo
import io.github.benji377.timety.data.model.task.RecurringOccurrenceEntity
import io.github.benji377.timety.data.model.task.RecurringPauseEntity
import io.github.benji377.timety.data.model.task.RecurringSubtaskEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.RecurringTaskWithOccurrences
import io.github.benji377.timety.data.repository.RecurringTaskRepository
import io.github.benji377.timety.data.repository.SettingsRepository
import io.github.benji377.timety.data.repository.TagRepository
import io.github.benji377.timety.services.CompletionActions
import io.github.benji377.timety.services.Reminders
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

/** Exposes recurring tasks with their occurrence logs, and applies reminder side effects. */
class RecurringTaskViewModel(
    private val recurringTaskRepository: RecurringTaskRepository,
    private val tagRepository: TagRepository,
    private val settingsRepository: SettingsRepository,
    private val reminders: Reminders,
    private val clock: Clock,
) : ViewModel() {
    private val completionActions = CompletionActions(reminders, clock)

    val allRecurringTasks: StateFlow<List<RecurringTaskWithOccurrences>> =
        recurringTaskRepository.allRecurringTasks
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyList()
            )

    /** Every pause, of one task or of all of them. */
    val pauses: StateFlow<List<RecurringPauseEntity>> = recurringTaskRepository.allPauses
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    /** Adds or edits [pause], then re-arms the reminders of the tasks it applies to. */
    fun savePause(pause: RecurringPauseEntity) {
        launchToCompletion {
            recurringTaskRepository.savePause(pause)
            refreshRemindersOf(pause.recurringTaskId)
        }
    }

    /** Ends [pause] so today is a normal day again, or removes it if it hadn't started. */
    fun endPause(pause: RecurringPauseEntity) {
        launchToCompletion {
            recurringTaskRepository.endPause(pause, LocalDate.now(clock))
            refreshRemindersOf(pause.recurringTaskId)
        }
    }

    // A pause of every task (null) touches each one's reminders.
    private suspend fun refreshRemindersOf(taskId: String?) {
        val tasks = taskId?.let { id -> listOfNotNull(recurringTaskRepository.getTaskById(id)) }
            ?: recurringTaskRepository.getAllTasks()
        tasks.forEach { reminders.scheduleRecurring(it) }
    }

    /** Archives [taskId]: out of every list, unpinned, reminders off, its history kept. */
    fun archive(taskId: String) {
        launchToCompletion {
            recurringTaskRepository.archive(taskId, clock.instant())
            reminders.cancelRecurring(taskId)
        }
    }

    /**
     * Brings [taskId] back from the archive, or an ended task by clearing its end date; see
     * [RecurringTaskRepository.restore].
     */
    fun restore(taskId: String) {
        launchToCompletion {
            recurringTaskRepository.restore(taskId, clock.instant())?.let { reminders.scheduleRecurring(it) }
        }
    }

    /** The recurring task being viewed in the editor, without loading every other one. */
    fun observeTask(id: String): Flow<RecurringTaskWithOccurrences?> =
        recurringTaskRepository.observeTask(id)

    fun addTask(
        task: RecurringTaskEntity,
        subtasks: List<RecurringSubtaskEntity> = emptyList(),
        tagIds: Set<String> = emptySet(),
    ) {
        launchToCompletion {
            recurringTaskRepository.insertWithSubtasks(task, subtasks)
            tagRepository.setItemTags(TaggedItemType.RECURRING_TASK, task.id, tagIds)
            reminders.scheduleRecurring(task)
        }
    }

    /** Saves an edited task; null [tagIds] leaves its tags as they are. */
    fun updateTask(task: RecurringTaskEntity, tagIds: Set<String>? = null) {
        launchToCompletion {
            recurringTaskRepository.updateTask(task)
            tagIds?.let { tagRepository.setItemTags(TaggedItemType.RECURRING_TASK, task.id, it) }
            reminders.scheduleRecurring(task)
        }
    }

    fun deleteTask(task: RecurringTaskEntity) {
        launchToCompletion {
            recurringTaskRepository.deleteTask(task)
            reminders.cancelRecurring(task.id)
        }
    }

    /**
     * Logs a completed occurrence now, rolls the task's due date forward to the next occurrence,
     * and reschedules its reminders; with [status] SKIPPED the round is logged as skipped.
     * [onCompleted] receives the data needed to offer an Undo action (see [undoCompleteOccurrence]);
     * it isn't called when a repeated tap is ignored.
     */
    fun completeOccurrence(
        task: RecurringTaskEntity,
        status: OccurrenceStatus = OccurrenceStatus.COMPLETED,
        onCompleted: (RecurringCompletionUndo) -> Unit = {},
    ) {
        viewModelScope.launch {
            completionActions.completeRecurringOccurrence(
                recurringTaskRepository,
                task,
                status,
                settingsRepository.recurringAutoSkipWindow(),
            )?.let(onCompleted)
        }
    }

    /**
     * Reverts a completion or a skip: removes its occurrence, restores the due date and re-ticks the
     * checklist.
     */
    fun undoCompleteOccurrence(undo: RecurringCompletionUndo) {
        viewModelScope.launch {
            recurringTaskRepository.deleteOccurrenceById(undo.occurrenceId)
            val restored = undo.advancedTask.copy(dueDate = undo.previousDueDate)
            recurringTaskRepository.updateTask(restored)
            // Items deleted since are skipped: an update of a missing row changes nothing.
            recurringTaskRepository.updateSubtasks(undo.subtasksBefore)
            reminders.scheduleRecurring(restored)
        }
    }

    /** Logs a manually backdated occurrence; the due date is left untouched. */
    fun addPastOccurrence(taskId: String, completedAt: Instant) {
        viewModelScope.launch {
            recurringTaskRepository.insertOccurrence(
                RecurringOccurrenceEntity(recurringTaskId = taskId, completedAt = completedAt)
            )
        }
    }

    /**
     * Unchecks a completion shown as done, putting the due date back when it is safe to; see
     * [CompletionActions.uncheckRecurringOccurrence].
     */
    fun uncheckOccurrence(occurrence: RecurringOccurrenceEntity) {
        viewModelScope.launch {
            completionActions.uncheckRecurringOccurrence(recurringTaskRepository, occurrence)
        }
    }

    /** Removes a logged occurrence from the history; the due date is left untouched. */
    fun deleteOccurrence(occurrence: RecurringOccurrenceEntity) {
        viewModelScope.launch {
            recurringTaskRepository.deleteOccurrence(occurrence)
        }
    }

    /** Pins the task to the top of Home and the Recurring tasks page, or unpins it. */
    fun setPinned(taskId: String, pinned: Boolean) {
        viewModelScope.launch {
            recurringTaskRepository.setPinnedAt(taskId, if (pinned) clock.instant() else null)
        }
    }

    fun addSubtask(subtask: RecurringSubtaskEntity) {
        viewModelScope.launch {
            recurringTaskRepository.insertSubtask(subtask)
        }
    }

    fun updateSubtask(subtask: RecurringSubtaskEntity) {
        viewModelScope.launch {
            recurringTaskRepository.updateSubtask(subtask)
        }
    }

    fun updateSubtasks(subtasks: List<RecurringSubtaskEntity>) {
        viewModelScope.launch {
            recurringTaskRepository.updateSubtasks(subtasks)
        }
    }

    fun deleteSubtask(subtask: RecurringSubtaskEntity) {
        viewModelScope.launch {
            recurringTaskRepository.deleteSubtask(subtask)
        }
    }
}
