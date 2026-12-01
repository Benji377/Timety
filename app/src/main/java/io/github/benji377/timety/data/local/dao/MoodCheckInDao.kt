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

    /** Makes [checkIn] the only one of its day. */
    @Transaction
    fun replaceDay(checkIn: MoodCheckInEntity) {
        deleteDay(checkIn.dayKey)
        insert(checkIn)
    }

    @Query("DELETE FROM mood_checkins WHERE dayKey = :dayKey")
    fun deleteDay(dayKey: String): Int

    @Query("DELETE FROM mood_checkins")
    fun clearAll(): Int
}
