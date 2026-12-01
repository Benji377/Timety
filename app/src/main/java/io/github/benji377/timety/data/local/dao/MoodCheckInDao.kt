package io.github.benji377.timety.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import kotlinx.coroutines.flow.Flow

/** Data access object for mood check-ins. */
@Dao
interface MoodCheckInDao {
    @Query("SELECT * FROM mood_checkins ORDER BY dayKey ASC, createdAt ASC")
    fun getAll(): Flow<List<MoodCheckInEntity>>

    @Query("SELECT * FROM mood_checkins WHERE dayKey = :dayKey ORDER BY createdAt ASC")
    fun getForDay(dayKey: String): List<MoodCheckInEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(checkIn: MoodCheckInEntity)

    /**
     * Stores [checkIn]. A day's only check-in is replaced, so re-rating a day changes its answer; a
     * day that already has several (from periodic check-ins) gets one more.
     */
    @Transaction
    fun log(checkIn: MoodCheckInEntity) {
        if (getForDay(checkIn.dayKey).size == 1) deleteDay(checkIn.dayKey)
        insert(checkIn)
    }

    @Query("DELETE FROM mood_checkins WHERE id = :id")
    fun delete(id: String): Int

    @Query("DELETE FROM mood_checkins WHERE dayKey = :dayKey")
    fun deleteDay(dayKey: String): Int

    @Query("DELETE FROM mood_checkins")
    fun clearAll(): Int
}
