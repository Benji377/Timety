package io.github.benji377.timety.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.benji377.timety.data.model.tag.TaggedItemType
import io.github.benji377.timety.data.model.task.SubtaskEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.model.task.TaskStatus
import io.github.benji377.timety.data.model.task.TaskWithSubtasks
import io.github.benji377.timety.data.repository.TagRepository
import io.github.benji377.timety.data.repository.TaskRepository
import io.github.benji377.timety.services.Reminders
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock

/** Exposes tasks and subtasks, and applies reminder/widget side effects for changes to them. */
class TaskViewModel(
    private val taskRepository: TaskRepository,
    private val tagRepository: TagRepository,
    private val reminders: Reminders,
    private val clock: Clock,
) : ViewModel() {
    val allTasks: StateFlow<List<TaskWithSubtasks>> = taskRepository.allTasks
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    /** The task being viewed in the editor, without loading every other task. */
    fun observeTask(id: String): Flow<TaskWithSubtasks?> = taskRepository.observeTask(id)

    fun addTask(task: TaskEntity, subtasks: List<SubtaskEntity>, tagIds: Set<String> = emptySet()) {
        launchToCompletion {
            taskRepository.insertWithSubtasks(task, subtasks)
            tagRepository.setItemTags(TaggedItemType.TASK, task.id, tagIds)
            reminders.scheduleTask(task)
        }
    }

    /** Saves an edited task; null [tagIds] leaves its tags as they are. */
    fun updateTask(task: TaskEntity, tagIds: Set<String>? = null) {
        launchToCompletion {
            taskRepository.updateTask(task)
            tagIds?.let { tagRepository.setItemTags(TaggedItemType.TASK, task.id, it) }
            reminders.scheduleTask(task)
        }
    }

    fun deleteTask(task: TaskEntity) {
        launchToCompletion {
            taskRepository.deleteTask(task)
            reminders.cancelTask(task.id)
        }
    }

    /** Checks an open task off; a done or "Won't do" one opens again. */
    fun toggleTaskCompletion(task: TaskEntity) =
        setStatus(task, if (task.isOpen) TaskStatus.DONE else TaskStatus.OPEN)

    /** Moves [task] to [status] and re-syncs its reminders; see [TaskEntity.withStatus]. */
    fun setStatus(task: TaskEntity, status: TaskStatus) {
        viewModelScope.launch {
            val updatedTask = task.withStatus(status, clock.instant())
            taskRepository.updateTask(updatedTask)
            reminders.scheduleTask(updatedTask)
        }
    }

    /** Pins the task to the top of Home and the Tasks list, or unpins it. */
    fun setPinned(taskId: String, pinned: Boolean) {
        viewModelScope.launch {
            taskRepository.setPinnedAt(taskId, if (pinned) clock.instant() else null)
        }
    }

    fun addSubtask(subtask: SubtaskEntity) {
        viewModelScope.launch {
            taskRepository.insertSubtask(subtask)
        }
    }

    fun updateSubtask(subtask: SubtaskEntity) {
        viewModelScope.launch {
            taskRepository.updateSubtask(subtask)
        }
    }

    fun updateSubtasks(subtasks: List<SubtaskEntity>) {
        viewModelScope.launch {
            taskRepository.updateSubtasks(subtasks)
        }
    }

    fun deleteSubtask(subtask: SubtaskEntity) {
        viewModelScope.launch {
            taskRepository.deleteSubtask(subtask)
        }
    }
}
