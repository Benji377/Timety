package io.github.benji377.timety.data.repository

import io.github.benji377.timety.data.local.dao.HabitDao
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitStackEntity
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.util.habit.HabitUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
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
    private val habitDao: HabitDao
) {
    val allHabits: Flow<List<HabitEntity>> = habitDao.getAllHabits()
    val allCompletions: Flow<List<HabitCompletionEntity>> = habitDao.getAllCompletions()
    val allStacks: Flow<List<HabitStackEntity>> = habitDao.getAllStacks()

    // Serializes every read-check-write on completions ([tapCheckIn], backfill, focus logging).
    // This repository is a process-wide singleton (see AppContainer), so the lock also covers
    // app-vs-widget taps; two unsynchronized taps could both read the same count and overshoot.
    val completionMutex = Mutex()

    suspend fun getHabitById(id: String): HabitEntity? = withContext(Dispatchers.IO) {
        habitDao.getHabitById(id)
    }

    suspend fun getCompletionsSince(cutoff: java.time.Instant): List<HabitCompletionEntity> =
        withContext(Dispatchers.IO) {
            habitDao.getCompletionsSince(cutoff)
        }

    suspend fun insertHabit(habit: HabitEntity) = withContext(Dispatchers.IO) {
        habitDao.insertHabit(habit)
        habitDao.syncStacks()
    }

    suspend fun updateHabit(habit: HabitEntity) = withContext(Dispatchers.IO) {
        habitDao.updateHabit(habit)
        habitDao.syncStacks()
    }

    suspend fun updateHabits(habits: List<HabitEntity>) = withContext(Dispatchers.IO) {
        habitDao.updateHabits(habits)
        habitDao.syncStacks()
    }

    suspend fun deleteHabit(habit: HabitEntity) = withContext(Dispatchers.IO) {
        habitDao.deleteHabit(habit)
        habitDao.syncStacks()
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        habitDao.clearAll()
        habitDao.syncStacks()
    }

    suspend fun getStacks(): List<HabitStackEntity> = withContext(Dispatchers.IO) {
        habitDao.getStacks()
    }

    /** Renames stack [oldName] to [newName] (trimmed) and sets whether it is done in order. */
    suspend fun saveStack(oldName: String, newName: String, inOrder: Boolean): StackRenameResult =
        withContext(Dispatchers.IO) {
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

    suspend fun insertCompletion(completion: HabitCompletionEntity) = withContext(Dispatchers.IO) {
        habitDao.insertCompletion(completion)
    }

    suspend fun deleteCompletion(completion: HabitCompletionEntity) = withContext(Dispatchers.IO) {
        habitDao.deleteCompletion(completion)
    }

    /** Sets the note on one check-in; a blank note clears it. */
    suspend fun setCompletionNote(id: Long, note: String) = withContext(Dispatchers.IO) {
        habitDao.setCompletionNote(id, note.trim())
    }

    /**
     * One check-in tap on [habitId] at [now]: below the day's target it adds one, at the target it
     * removes the latest. Null when the habit no longer exists.
     */
    suspend fun tapCheckIn(habitId: String, now: Instant = Instant.now()): CheckInChange? {
        val habit = getHabitById(habitId) ?: return null
        return completionMutex.withLock {
            val completions = getCompletionsForHabit(habitId).first()
            val today = now.atZone(ZoneId.systemDefault()).toLocalDate()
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

    suspend fun setPinnedAt(id: String, pinnedAt: Instant?) = withContext(Dispatchers.IO) {
        habitDao.setPinnedAt(id, pinnedAt)
    }
}
