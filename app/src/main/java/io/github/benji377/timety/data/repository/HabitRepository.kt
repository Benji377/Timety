package io.github.benji377.timety.data.repository

import io.github.benji377.timety.data.local.dao.HabitDao
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitPauseEntity
import io.github.benji377.timety.data.model.habit.HabitStackEntity
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.util.habit.HabitPlacement
import io.github.benji377.timety.util.habit.HabitUtils
import io.github.benji377.timety.util.pause.Pauses
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What one check-in tap changed: the row it added or removed, and the day's count after it. */
sealed interface CheckInChange {
    val completion: HabitCompletionEntity
    val countAfter: Int

    data class Added(override val completion: HabitCompletionEntity, override val countAfter: Int) : CheckInChange
    data class Removed(override val completion: HabitCompletionEntity, override val countAfter: Int) : CheckInChange
}

/** What renaming a stack in its settings pop-up did. */
enum class StackRenameResult {
    SAVED,
    NAME_EMPTY,

    /** Another stack already has the name; stacks are never merged. */
    NAME_TAKEN,
}

/**
 * Repository for habits, their completions and stack settings, wrapping [HabitDao] with IO
 * dispatching. Every habit write re-syncs the stack rows, so a stack has a row exactly while it has
 * habits.
 */
class HabitRepository(
    private val habitDao: HabitDao,
    private val io: CoroutineDispatcher,
) {
    val allHabits: Flow<List<HabitEntity>> = habitDao.getAllHabits()
    val allCompletions: Flow<List<HabitCompletionEntity>> = habitDao.getAllCompletions()
    val allStacks: Flow<List<HabitStackEntity>> = habitDao.getAllStacks()
    val allPauses: Flow<List<HabitPauseEntity>> = habitDao.getAllPauses()

    // Serializes every read-check-write on completions ([tapCheckIn], backfill, focus logging).
    // This repository is a process-wide singleton (see AppContainer), so the lock also covers
    // app-vs-widget taps; two unsynchronized taps could both read the same count and overshoot.
    val completionMutex = Mutex()

    suspend fun getHabitById(id: String): HabitEntity? = withContext(io) {
        habitDao.getHabitById(id)
    }

    suspend fun getCompletionsSince(cutoff: Instant): List<HabitCompletionEntity> =
        withContext(io) {
            habitDao.getCompletionsSince(cutoff)
        }

    suspend fun insertHabit(habit: HabitEntity) = withContext(io) {
        habitDao.insertHabitAndSyncStacks(habit.normalized())
    }

    suspend fun updateHabit(habit: HabitEntity) = updateHabits(listOf(habit))

    suspend fun updateHabits(habits: List<HabitEntity>) = withContext(io) {
        habitDao.updateHabitsAndSyncStacks(habits.map { it.normalized() })
    }

    /**
     * Archives [habitId] at [now]: it leaves its stack, going last among the habits without one,
     * and is unpinned.
     */
    suspend fun archiveHabit(habitId: String, now: Instant) {
        val habit = getHabitById(habitId) ?: return
        val placement = HabitPlacement.of(habit, null, allHabits.first())
        updateHabit(
            habit.copy(
                archivedAt = now,
                pinnedAt = null,
                stackName = null,
                stackOrder = placement.stackOrder,
                sortOrder = placement.sortOrder,
            )
        )
    }

    /** Brings [habitId] back from the archive. */
    suspend fun restoreHabit(habitId: String) {
        val habit = getHabitById(habitId) ?: return
        updateHabit(habit.copy(archivedAt = null))
    }

    suspend fun deleteHabit(habit: HabitEntity) = withContext(io) {
        habitDao.deleteHabitAndSyncStacks(habit)
    }

    suspend fun clearAll() = withContext(io) {
        habitDao.clearAllAndSyncStacks()
    }

    // A stack name is stored trimmed, and a blank one as no stack, so readers compare names as they are.
    private fun HabitEntity.normalized() = copy(stackName = stackName?.trim()?.ifEmpty { null })

    suspend fun getStacks(): List<HabitStackEntity> = withContext(io) {
        habitDao.getStacks()
    }

    /** Renames stack [oldName] to [newName] (trimmed) and sets whether it is done in order. */
    suspend fun saveStack(oldName: String, newName: String, inOrder: Boolean): StackRenameResult =
        withContext(io) {
            val name = newName.trim()
            when {
                name.isEmpty() -> StackRenameResult.NAME_EMPTY
                name != oldName && habitDao.getStacks().any { it.name == name } -> StackRenameResult.NAME_TAKEN
                else -> {
                    habitDao.renameStack(oldName, name, inOrder)
                    StackRenameResult.SAVED
                }
            }
        }

    // Completions
    fun getCompletionsForHabit(habitId: String): Flow<List<HabitCompletionEntity>> =
        habitDao.getCompletionsForHabit(habitId)

    suspend fun insertCompletion(completion: HabitCompletionEntity) = withContext(io) {
        habitDao.insertCompletion(completion)
    }

    suspend fun deleteCompletion(completion: HabitCompletionEntity) = withContext(io) {
        habitDao.deleteCompletion(completion)
    }

    /** Sets the note on one check-in; a blank note clears it. */
    suspend fun setCompletionNote(id: Long, note: String) = withContext(io) {
        habitDao.setCompletionNote(id, note.trim())
    }

    /**
     * One check-in tap on [habitId] at [now]: below the day's target it adds one, at the target it
     * removes the latest. Null when the habit no longer exists, is archived or is paused today.
     */
    suspend fun tapCheckIn(habitId: String, now: Instant): CheckInChange? {
        val habit = getHabitById(habitId)?.takeIf { it.archivedAt == null } ?: return null
        val today = now.atZone(ZoneId.systemDefault()).toLocalDate()
        if (getPausesFor(habitId).any { it.covers(today) }) return null
        return completionMutex.withLock {
            val completions = getCompletionsForHabit(habitId).first()
            val count = HabitUtils.countOn(HabitWithCompletions(habit, completions), today)
            val toRemove = HabitUtils.completionToRemoveOnTap(habit, completions, today)
            if (toRemove != null) {
                deleteCompletion(toRemove)
                CheckInChange.Removed(toRemove, count - 1)
            } else {
                val added = HabitCompletionEntity(habitId = habitId, completionDate = now)
                CheckInChange.Added(added.copy(id = insertCompletion(added)), count + 1)
            }
        }
    }

    /** Reverts [change]: deletes the row it added or puts back the one it removed. */
    suspend fun undoCheckIn(change: CheckInChange) = completionMutex.withLock {
        when (change) {
            is CheckInChange.Added -> deleteCompletion(change.completion)
            is CheckInChange.Removed -> insertCompletion(change.completion)
        }
    }

    // Pauses

    /** The pauses that apply to [habitId]: its own and those of every habit. */
    suspend fun getPausesFor(habitId: String): List<HabitPauseEntity> = withContext(io) {
        habitDao.getPausesFor(habitId)
    }

    suspend fun getAllPauses(): List<HabitPauseEntity> = withContext(io) {
        habitDao.getPauses()
    }

    /** Adds or edits [pause], joined with the pauses of its scope it overlaps or touches. */
    suspend fun savePause(pause: HabitPauseEntity) = withContext(io) {
        pauseMutex.withLock {
            val (replaced, merged) = Pauses.merge(pause, habitDao.getPauses())
            habitDao.replacePauses(replaced, merged)
        }
    }

    /** Ends [pause] so [today] is a normal day; a pause that hadn't started before today is removed. */
    suspend fun endPause(pause: HabitPauseEntity, today: LocalDate) = withContext(io) {
        pauseMutex.withLock {
            habitDao.replacePauses(listOf(pause.id), Pauses.endedBefore(pause, today))
        }
    }

    // Saving reads the other pauses to join them, so two saves at once could both miss each other.
    private val pauseMutex = Mutex()

    suspend fun setPinnedAt(id: String, pinnedAt: Instant?) = withContext(io) {
        habitDao.setPinnedAt(id, pinnedAt)
    }
}
