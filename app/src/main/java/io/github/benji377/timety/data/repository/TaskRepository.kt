package io.github.benji377.timety.data.repository

import io.github.benji377.timety.data.local.dao.TaskDao
import io.github.benji377.timety.data.model.task.SubtaskEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.model.task.TaskWithSubtasks
import io.github.benji377.timety.data.model.task.withSortedSubtasks
import io.github.benji377.timety.util.task.due
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

/** Repository for tasks and subtasks, wrapping [TaskDao] with IO dispatching. */
class TaskRepository(
    private val taskDao: TaskDao,
    private val io: CoroutineDispatcher,
) {
    val allTasks: Flow<List<TaskWithSubtasks>> =
        taskDao.getAllTasks().map { tasks -> tasks.map { it.withSortedSubtasks() } }

    fun observeTask(id: String): Flow<TaskWithSubtasks?> =
        taskDao.observeTaskWithSubtasks(id).map { it?.withSortedSubtasks() }

    /** Open tasks due before [deadline], a date-only one from the start of its day; soonest first. */
    suspend fun getOpenTasksDueBefore(deadline: Instant, zone: ZoneId = ZoneId.systemDefault()): List<TaskEntity> =
        withContext(io) {
            val deadlineDay = deadline.atZone(zone).toLocalDate()
            // The first day starting at or after the deadline: every day before it starts in time.
            val beforeDay = if (deadlineDay.atStartOfDay(zone).toInstant() < deadline) deadlineDay.plusDays(1) else deadlineDay
            taskDao.getOpenTasksDueBefore(deadline, beforeDay).sortedBy { it.due?.at }
        }

    suspend fun getTaskById(id: String): TaskEntity? = withContext(io) {
        taskDao.getTaskById(id)
    }

    suspend fun insertTask(task: TaskEntity) = withContext(io) {
        taskDao.insertTask(task)
    }

    suspend fun insertWithSubtasks(task: TaskEntity, subtasks: List<SubtaskEntity>) = withContext(io) {
        taskDao.insertWithSubtasks(task, subtasks)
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
