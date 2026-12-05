package io.github.benji377.timety.data.repository

import io.github.benji377.timety.data.local.dao.TaskDao
import io.github.benji377.timety.data.model.task.SubtaskEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.model.task.TaskWithSubtasks
import io.github.benji377.timety.data.model.task.withSortedSubtasks
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Instant

/** Repository for tasks and subtasks, wrapping [TaskDao] with IO dispatching. */
class TaskRepository(
    private val taskDao: TaskDao,
    private val io: CoroutineDispatcher,
) {
    val allTasks: Flow<List<TaskWithSubtasks>> =
        taskDao.getAllTasks().map { tasks -> tasks.map { it.withSortedSubtasks() } }

    fun observeTask(id: String): Flow<TaskWithSubtasks?> =
        taskDao.observeTaskWithSubtasks(id).map { it?.withSortedSubtasks() }

    suspend fun getOpenTasksDueBefore(deadline: java.time.Instant): List<TaskEntity> =
        withContext(io) {
            taskDao.getOpenTasksDueBefore(deadline)
        }

    suspend fun getTaskById(id: String): TaskEntity? = withContext(io) {
        taskDao.getTaskById(id)
    }

    suspend fun insertTask(task: TaskEntity) = withContext(io) {
        taskDao.insertTask(task)
    }

    suspend fun updateTask(task: TaskEntity) = withContext(io) {
        taskDao.updateTask(task)
    }

    suspend fun deleteTask(task: TaskEntity) = withContext(io) {
        taskDao.deleteTask(task)
    }

    suspend fun clearAll() = withContext(io) {
        taskDao.clearAll()
    }

    suspend fun insertSubtask(subtask: SubtaskEntity) = withContext(io) {
        taskDao.insertSubtask(subtask)
    }

    suspend fun updateSubtask(subtask: SubtaskEntity) = withContext(io) {
        taskDao.updateSubtask(subtask)
    }

    suspend fun updateSubtasks(subtasks: List<SubtaskEntity>) = withContext(io) {
        taskDao.updateSubtasks(subtasks)
    }

    suspend fun deleteSubtask(subtask: SubtaskEntity) = withContext(io) {
        taskDao.deleteSubtask(subtask)
    }

    suspend fun setPinnedAt(id: String, pinnedAt: Instant?) = withContext(io) {
        taskDao.setPinnedAt(id, pinnedAt)
    }
}
