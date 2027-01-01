package io.github.benji377.timety.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import io.github.benji377.timety.data.model.task.SubtaskEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.model.task.TaskWithSubtasks
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

/** Data access object for tasks and subtasks. */
@Dao
interface TaskDao {
    @Transaction
    @Query("SELECT * FROM tasks ORDER BY createdAt DESC")
    fun getAllTasks(): Flow<List<TaskWithSubtasks>>

    @Query("SELECT id FROM tasks")
    fun getAllIds(): List<String>

    @Query("SELECT * FROM tasks")
    fun getAll(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id")
    fun getTaskById(id: String): TaskEntity?

    @Transaction
    @Query("SELECT * FROM tasks WHERE id = :id")
    fun observeTaskWithSubtasks(id: String): Flow<TaskWithSubtasks?>

    /** Open tasks due before [deadline], or on a day before [beforeDay] for date-only ones. */
    @Query("SELECT * FROM tasks WHERE status = 'OPEN' AND (dueAt < :deadline OR dueDay < :beforeDay)")
    fun getOpenTasksDueBefore(deadline: Instant, beforeDay: LocalDate): List<TaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertTask(task: TaskEntity)

    @Update
    fun updateTask(task: TaskEntity)

    @Delete
    fun deleteTask(task: TaskEntity)

    @Query("DELETE FROM tasks")
    fun clearAll(): Int

    /** Sets or clears just the pin, so pinning never writes back a stale copy of the task. */
    @Query("UPDATE tasks SET pinnedAt = :pinnedAt WHERE id = :id")
    fun setPinnedAt(id: String, pinnedAt: Instant?)

    // Subtasks
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertSubtask(subtask: SubtaskEntity)

    @Update
    fun updateSubtask(subtask: SubtaskEntity)

    @Update
    fun updateSubtasks(subtasks: List<SubtaskEntity>)

    @Delete
    fun deleteSubtask(subtask: SubtaskEntity)

    /** A new task and its checklist as one unit, so no reader sees the task without its subtasks. */
    @Transaction
    fun insertWithSubtasks(task: TaskEntity, subtasks: List<SubtaskEntity>) {
        insertTask(task)
        subtasks.forEach(::insertSubtask)
    }
}
