package io.github.benji377.timety.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import io.github.benji377.timety.data.model.task.OccurrenceStatus
import io.github.benji377.timety.data.model.task.RecurringCompletionUndo
import io.github.benji377.timety.data.model.task.RecurringOccurrenceEntity
import io.github.benji377.timety.data.model.task.RecurringPauseEntity
import io.github.benji377.timety.data.model.task.RecurringSubtaskEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.RecurringTaskWithOccurrences
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/** Data access object for recurring tasks and their logged occurrences. */
@Dao
interface RecurringTaskDao {
    @Transaction
    @Query("SELECT * FROM recurring_tasks ORDER BY dueDate ASC")
    fun getAllWithOccurrences(): Flow<List<RecurringTaskWithOccurrences>>

    @Query("SELECT id FROM recurring_tasks")
    fun getAllIds(): List<String>

    @Query("SELECT * FROM recurring_tasks WHERE id = :id")
    fun getById(id: String): RecurringTaskEntity?

    @Query("SELECT * FROM recurring_tasks ORDER BY dueDate ASC")
    fun getAll(): List<RecurringTaskEntity>

    @Transaction
    @Query("SELECT * FROM recurring_tasks WHERE id = :id")
    fun observeWithOccurrences(id: String): Flow<RecurringTaskWithOccurrences?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(task: RecurringTaskEntity)

    @Update
    fun update(task: RecurringTaskEntity)

    @Delete
    fun delete(task: RecurringTaskEntity)

    @Query("DELETE FROM recurring_tasks")
    fun clearAll(): Int

    /** Archives the task (unpinning it) or, with null, brings it back. */
    @Query("UPDATE recurring_tasks SET archivedAt = :archivedAt, pinnedAt = NULL WHERE id = :id")
    fun setArchivedAt(id: String, archivedAt: Instant?)

    // Pauses
    @Query("SELECT * FROM recurring_pauses")
    fun getAllPauses(): Flow<List<RecurringPauseEntity>>

    @Query("SELECT * FROM recurring_pauses")
    fun getPauses(): List<RecurringPauseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertPause(pause: RecurringPauseEntity)

    @Query("DELETE FROM recurring_pauses WHERE id IN (:ids)")
    fun deletePauses(ids: List<String>)

    @Query("DELETE FROM recurring_pauses")
    fun clearPauses()

    /** Deletes [replaced] and inserts [pause], as one unit. */
    @Transaction
    fun replacePauses(replaced: List<String>, pause: RecurringPauseEntity?) {
        if (replaced.isNotEmpty()) deletePauses(replaced)
        pause?.let(::insertPause)
    }

    /** Sets or clears just the pin, so pinning never writes back a stale copy of the task. */
    @Query("UPDATE recurring_tasks SET pinnedAt = :pinnedAt WHERE id = :id")
    fun setPinnedAt(id: String, pinnedAt: Instant?)

    // Occurrences
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertOccurrence(occurrence: RecurringOccurrenceEntity): Long

    @Delete
    fun deleteOccurrence(occurrence: RecurringOccurrenceEntity)

    @Query("DELETE FROM recurring_occurrences WHERE id = :id")
    fun deleteOccurrenceById(id: Long)

    /** The newest occurrence that advanced the task's due date, or null if none did. */
    @Query(
        "SELECT MAX(id) FROM recurring_occurrences " +
                "WHERE recurringTaskId = :taskId AND previousDueDate IS NOT NULL"
    )
    fun getLatestAdvancingOccurrenceId(taskId: String): Long?

    // Checklist
    @Query("SELECT * FROM recurring_subtasks WHERE recurringTaskId = :taskId ORDER BY sortOrder ASC")
    fun getSubtasks(taskId: String): List<RecurringSubtaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertSubtask(subtask: RecurringSubtaskEntity)

    @Update
    fun updateSubtask(subtask: RecurringSubtaskEntity)

    @Update
    fun updateSubtasks(subtasks: List<RecurringSubtaskEntity>)

    @Delete
    fun deleteSubtask(subtask: RecurringSubtaskEntity)

    /** Unticks the whole checklist for the next round. */
    @Query("UPDATE recurring_subtasks SET isCompleted = 0 WHERE recurringTaskId = :taskId")
    fun resetSubtasks(taskId: String)

    /** A new recurring task and its checklist as one unit. */
    @Transaction
    fun insertWithSubtasks(task: RecurringTaskEntity, subtasks: List<RecurringSubtaskEntity>) {
        insert(task)
        subtasks.forEach(::insertSubtask)
    }

    /**
     * Logs a round of [task] with [status] and moves it on to [nextDueDate], as one unit. Null,
     * changing nothing, when the task is gone or no longer due when [task] says: a second tap from
     * a list that hasn't caught up must not log the round twice. A completed round records and
     * unticks the checklist. [current] turns the stored task into the one the lists show, with
     * its rounds moved past pauses.
     */
    @Transaction
    fun logRound(
        task: RecurringTaskEntity,
        status: OccurrenceStatus,
        now: Instant,
        current: (RecurringTaskEntity) -> RecurringTaskEntity,
        nextDueDate: (RecurringTaskEntity) -> Instant,
    ): RecurringCompletionUndo? {
        val stored = getById(task.id)?.let(current)?.takeIf { it.dueDate == task.dueDate } ?: return null
        val subtasks = if (status == OccurrenceStatus.COMPLETED) getSubtasks(stored.id) else emptyList()
        val occurrenceId = insertOccurrence(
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
        if (subtasks.any { it.isCompleted }) resetSubtasks(stored.id)
        val advanced = stored.copy(dueDate = nextDueDate(stored))
        update(advanced)
        return RecurringCompletionUndo(occurrenceId, stored.dueDate, advanced, subtasks)
    }

    /**
     * Deletes [occurrence], and moves its task back to the due date it had before when that round
     * was the last to move it and [isWhereItLeftIt] the task's current due date. Returns the task
     * moved back, or null.
     */
    @Transaction
    fun uncheckRound(
        occurrence: RecurringOccurrenceEntity,
        isWhereItLeftIt: (task: RecurringTaskEntity, previousDueDate: Instant) -> Boolean,
    ): RecurringTaskEntity? {
        val task = getById(occurrence.recurringTaskId)
        val previous = occurrence.previousDueDate
        val wasLastToMoveIt = task != null && getLatestAdvancingOccurrenceId(task.id) == occurrence.id
        val restored = if (wasLastToMoveIt && previous != null && isWhereItLeftIt(task, previous)) {
            task.copy(dueDate = previous)
        } else {
            null
        }
        deleteOccurrenceById(occurrence.id)
        restored?.let(::update)
        return restored
    }
}
