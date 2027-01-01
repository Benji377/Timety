package io.github.benji377.timety.data.repository

import io.github.benji377.timety.data.local.dao.RecurringTaskDao
import io.github.benji377.timety.data.model.task.OccurrenceStatus
import io.github.benji377.timety.data.model.task.RecurringCompletionUndo
import io.github.benji377.timety.data.model.task.RecurringOccurrenceEntity
import io.github.benji377.timety.data.model.task.RecurringPauseEntity
import io.github.benji377.timety.data.model.task.RecurringSubtaskEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.RecurringTaskWithOccurrences
import io.github.benji377.timety.data.model.task.withSortedSubtasks
import io.github.benji377.timety.util.pause.Pauses
import io.github.benji377.timety.util.task.RecurrenceUtils
import io.github.benji377.timety.util.task.due
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Repository for recurring tasks, their occurrences and pauses, wrapping [RecurringTaskDao] with IO
 * dispatching. Every task it returns has its next round moved past its pauses (see
 * [RecurrenceUtils.afterPauses]), so lists, reminders and widgets agree on when it is due.
 */
class RecurringTaskRepository(
    private val recurringTaskDao: RecurringTaskDao,
    private val io: CoroutineDispatcher,
) {
    val allPauses: Flow<List<RecurringPauseEntity>> = recurringTaskDao.getAllPauses()

    val allRecurringTasks: Flow<List<RecurringTaskWithOccurrences>> =
        combine(recurringTaskDao.getAllWithOccurrences(), allPauses) { tasks, pauses ->
            tasks.map { it.withSortedSubtasks().copy(task = current(it.task, pauses)) }.sortedBy { it.task.dueDate }
        }

    /** [task] as the lists show it: its next round moved past the pauses that apply to it. */
    private fun current(task: RecurringTaskEntity, pauses: List<RecurringPauseEntity>): RecurringTaskEntity =
        RecurrenceUtils.afterPauses(task, Pauses.applyingTo(pauses, task.id))

    // Orders the reminders armed after a round is logged or unchecked against a resync, so the
    // older due date's can't land last. The writes themselves are transactions in the DAO.
    val completionMutex = Mutex()

    fun observeTask(id: String): Flow<RecurringTaskWithOccurrences?> =
        combine(recurringTaskDao.observeWithOccurrences(id), allPauses) { task, pauses ->
            task?.withSortedSubtasks()?.let { it.copy(task = current(it.task, pauses)) }
        }

    /** Every recurring task without its occurrence log, for callers that only need the schedule. */
    suspend fun getAllTasks(): List<RecurringTaskEntity> = withContext(io) {
        val pauses = recurringTaskDao.getPauses()
        recurringTaskDao.getAll().map { current(it, pauses) }.sortedBy { it.dueDate }
    }

    suspend fun getTaskById(id: String): RecurringTaskEntity? = withContext(io) {
        recurringTaskDao.getById(id)?.let { current(it, recurringTaskDao.getPauses()) }
    }

    /**
     * [task] as it should be reminded of, or null when it gets no reminders: archived or ended,
     * or its next round is in a pause without an end.
     */
    suspend fun remindable(task: RecurringTaskEntity, zone: ZoneId = ZoneId.systemDefault()): RecurringTaskEntity? =
        withContext(io) {
            val pauses = Pauses.applyingTo(recurringTaskDao.getPauses(), task.id)
            val shown = RecurrenceUtils.afterPauses(task, pauses, zone)
            val dueDay = shown.dueDate.atZone(zone).toLocalDate()
            shown.takeUnless { it.isArchived(zone) || pauses.any { p -> p.lastDay == null && p.covers(dueDay) } }
        }

    suspend fun insertTask(task: RecurringTaskEntity) = withContext(io) {
        recurringTaskDao.insert(task)
    }

    suspend fun insertWithSubtasks(task: RecurringTaskEntity, subtasks: List<RecurringSubtaskEntity>) =
        withContext(io) { recurringTaskDao.insertWithSubtasks(task, subtasks) }

    suspend fun updateTask(task: RecurringTaskEntity) = withContext(io) {
        recurringTaskDao.update(task)
    }

    suspend fun deleteTask(task: RecurringTaskEntity) = withContext(io) {
        recurringTaskDao.delete(task)
    }

    suspend fun insertOccurrence(occurrence: RecurringOccurrenceEntity): Long =
        withContext(io) {
            recurringTaskDao.insertOccurrence(occurrence)
        }

    suspend fun deleteOccurrence(occurrence: RecurringOccurrenceEntity) =
        withContext(io) {
            recurringTaskDao.deleteOccurrence(occurrence)
        }

    suspend fun deleteOccurrenceById(id: Long) = withContext(io) {
        recurringTaskDao.deleteOccurrenceById(id)
    }

    suspend fun getSubtasks(taskId: String): List<RecurringSubtaskEntity> = withContext(io) {
        recurringTaskDao.getSubtasks(taskId)
    }

    suspend fun insertSubtask(subtask: RecurringSubtaskEntity) = withContext(io) {
        recurringTaskDao.insertSubtask(subtask)
    }

    suspend fun updateSubtask(subtask: RecurringSubtaskEntity) = withContext(io) {
        recurringTaskDao.updateSubtask(subtask)
    }

    suspend fun updateSubtasks(subtasks: List<RecurringSubtaskEntity>) = withContext(io) {
        recurringTaskDao.updateSubtasks(subtasks)
    }

    suspend fun deleteSubtask(subtask: RecurringSubtaskEntity) = withContext(io) {
        recurringTaskDao.deleteSubtask(subtask)
    }

    /** See [RecurringTaskDao.logRound]; the advanced task in the result has its round moved past pauses. */
    suspend fun logRound(
        task: RecurringTaskEntity,
        status: OccurrenceStatus,
        now: Instant,
        nextDueDate: (RecurringTaskEntity) -> Instant,
    ): RecurringCompletionUndo? = withContext(io) {
        val pauses = recurringTaskDao.getPauses()
        recurringTaskDao.logRound(task, status, now, { current(it, pauses) }, nextDueDate)
            ?.let { it.copy(advancedTask = current(it.advancedTask, pauses)) }
    }

    /** See [RecurringTaskDao.uncheckRound]; the task moved back has its round moved past pauses. */
    suspend fun uncheckRound(
        occurrence: RecurringOccurrenceEntity,
        isWhereItLeftIt: (task: RecurringTaskEntity, previousDueDate: Instant) -> Boolean,
    ): RecurringTaskEntity? = withContext(io) {
        recurringTaskDao.uncheckRound(occurrence, isWhereItLeftIt)?.let { current(it, recurringTaskDao.getPauses()) }
    }

    /** Archives [id] at [now], unpinning it. */
    suspend fun archive(id: String, now: Instant) = withContext(io) {
        recurringTaskDao.setArchivedAt(id, now)
    }

    /**
     * Brings [id] back from the archive, an ended task included by clearing its end date. A round
     * missed while it was away moves on to the next one at [now], so it doesn't return overdue.
     * Returns the restored task.
     */
    suspend fun restore(id: String, now: Instant, zone: ZoneId = ZoneId.systemDefault()): RecurringTaskEntity? =
        withContext(io) {
            val stored = recurringTaskDao.getById(id) ?: return@withContext null
            val cleared = stored.copy(archivedAt = null, endDay = stored.endDay.takeUnless { stored.isEnded(zone) })
            val restored = if (cleared.due.isOverdue(now, zone)) {
                cleared.copy(dueDate = RecurrenceUtils.nextDueDate(cleared, now, zone))
            } else {
                cleared
            }
            recurringTaskDao.update(restored)
            current(restored, recurringTaskDao.getPauses())
        }

    /** Adds or edits [pause], joined with the pauses of its scope it overlaps or touches. */
    suspend fun savePause(pause: RecurringPauseEntity) = withContext(io) {
        pauseMutex.withLock {
            val (replaced, merged) = Pauses.merge(pause, recurringTaskDao.getPauses())
            recurringTaskDao.replacePauses(replaced, merged)
        }
    }

    /** Ends [pause] so [today] is a normal day; a pause that hadn't started before today is removed. */
    suspend fun endPause(pause: RecurringPauseEntity, today: LocalDate) = withContext(io) {
        pauseMutex.withLock {
            recurringTaskDao.replacePauses(listOf(pause.id), Pauses.endedBefore(pause, today))
        }
    }

    suspend fun getAllPauses(): List<RecurringPauseEntity> = withContext(io) {
        recurringTaskDao.getPauses()
    }

    // Saving reads the other pauses to join them, so two saves at once could both miss each other.
    private val pauseMutex = Mutex()

    suspend fun setPinnedAt(id: String, pinnedAt: Instant?) = withContext(io) {
        recurringTaskDao.setPinnedAt(id, pinnedAt)
    }
}
