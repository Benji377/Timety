package io.github.benji377.timety.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitPauseEntity
import io.github.benji377.timety.data.model.habit.HabitStackEntity
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/** Data access object for habits and their completion records. */
@Dao
interface HabitDao {
    @Query("SELECT * FROM habits ORDER BY sortOrder ASC, createdAt DESC")
    fun getAllHabits(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habit_completions")
    fun getAllCompletions(): Flow<List<HabitCompletionEntity>>

    @Query("SELECT * FROM habits WHERE id = :id")
    fun getHabitById(id: String): HabitEntity?

    @Query("SELECT * FROM habit_completions WHERE completionDate >= :cutoff")
    fun getCompletionsSince(cutoff: java.time.Instant): List<HabitCompletionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertHabit(habit: HabitEntity)

    @Update
    fun updateHabit(habit: HabitEntity)

    @Update
    fun updateHabits(habits: List<HabitEntity>)

    @Delete
    fun deleteHabit(habit: HabitEntity)

    @Query("DELETE FROM habits")
    fun clearAll(): Int

    // Completions
    @Query("SELECT * FROM habit_completions WHERE habitId = :habitId")
    fun getCompletionsForHabit(habitId: String): Flow<List<HabitCompletionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertCompletion(completion: HabitCompletionEntity): Long

    @Delete
    fun deleteCompletion(completion: HabitCompletionEntity)

    @Query("UPDATE habit_completions SET note = :note WHERE id = :id")
    fun setCompletionNote(id: Long, note: String)

    /** Sets or clears just the pin, so pinning never writes back a stale copy of the habit. */
    @Query("UPDATE habits SET pinnedAt = :pinnedAt WHERE id = :id")
    fun setPinnedAt(id: String, pinnedAt: Instant?)

    // Stacks
    @Query("SELECT * FROM habit_stacks")
    fun getAllStacks(): Flow<List<HabitStackEntity>>

    @Query("SELECT * FROM habit_stacks")
    fun getStacks(): List<HabitStackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertStack(stack: HabitStackEntity)

    @Query("DELETE FROM habit_stacks WHERE name = :name")
    fun deleteStack(name: String)

    @Query("UPDATE habits SET stackName = :newName WHERE stackName = :oldName")
    fun moveStackMembers(oldName: String, newName: String)

    // A stack without a row is in order, so a new stack gets that row here.
    @Query(
        "INSERT OR IGNORE INTO habit_stacks (name, inOrder) " +
                "SELECT DISTINCT stackName, 1 FROM habits WHERE stackName IS NOT NULL"
    )
    fun insertMissingStacks()

    @Query("DELETE FROM habit_stacks WHERE name NOT IN (SELECT stackName FROM habits WHERE stackName IS NOT NULL)")
    fun deleteEmptyStacks()

    /** Gives every stack a row and drops rows whose stack has no habits left. */
    // Habit writes and the stack rows they imply, each as one unit, so no reader sees a stack
    // without members or a member without its stack.
    @Transaction
    fun insertHabitAndSyncStacks(habit: HabitEntity) {
        insertHabit(habit)
        syncStacks()
    }

    @Transaction
    fun updateHabitsAndSyncStacks(habits: List<HabitEntity>) {
        updateHabits(habits)
        syncStacks()
    }

    @Transaction
    fun deleteHabitAndSyncStacks(habit: HabitEntity) {
        deleteHabit(habit)
        syncStacks()
    }

    @Transaction
    fun clearAllAndSyncStacks() {
        clearAll()
        syncStacks()
    }

    @Transaction
    fun syncStacks() {
        insertMissingStacks()
        deleteEmptyStacks()
    }

    // Pauses
    @Query("SELECT * FROM habit_pauses")
    fun getAllPauses(): Flow<List<HabitPauseEntity>>

    @Query("SELECT * FROM habit_pauses")
    fun getPauses(): List<HabitPauseEntity>

    /** The pauses that apply to [habitId]: its own and those of every habit. */
    @Query("SELECT * FROM habit_pauses WHERE habitId = :habitId OR habitId IS NULL")
    fun getPausesFor(habitId: String): List<HabitPauseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertPause(pause: HabitPauseEntity)

    @Query("DELETE FROM habit_pauses WHERE id IN (:ids)")
    fun deletePauses(ids: List<String>)

    @Query("DELETE FROM habit_pauses")
    fun clearPauses()

    /** Deletes [replaced] and inserts [pause], as one unit. */
    @Transaction
    fun replacePauses(replaced: List<String>, pause: HabitPauseEntity?) {
        if (replaced.isNotEmpty()) deletePauses(replaced)
        pause?.let(::insertPause)
    }

    /** Renames [oldName] to [newName] on the row and every member habit, and sets [inOrder]. */
    @Transaction
    fun renameStack(oldName: String, newName: String, inOrder: Boolean) {
        upsertStack(HabitStackEntity(newName, inOrder))
        if (newName != oldName) {
            moveStackMembers(oldName, newName)
            deleteStack(oldName)
        }
    }
}
