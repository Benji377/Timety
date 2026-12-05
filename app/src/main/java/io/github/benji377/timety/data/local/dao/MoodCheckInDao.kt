package io.github.benji377.timety.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/** Data access object for mood check-ins. */
@Dao
interface MoodCheckInDao {
    @Query("SELECT * FROM mood_checkins ORDER BY day ASC, createdAt ASC")
    fun getAll(): Flow<List<MoodCheckInEntity>>

    @Query("SELECT * FROM mood_checkins WHERE day = :day ORDER BY createdAt ASC")
    fun getForDay(day: LocalDate): List<MoodCheckInEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(checkIn: MoodCheckInEntity)

    /** Stores [checkIn] in place of its day's only check-in; a day that has several gets one more. */
    @Transaction
    fun replaceOnly(checkIn: MoodCheckInEntity) {
        if (getForDay(checkIn.day).size == 1) deleteDay(checkIn.day)
        insert(checkIn)
    }

    @Query("DELETE FROM mood_checkins WHERE id = :id")
    fun delete(id: String): Int

    @Query("DELETE FROM mood_checkins WHERE day = :day")
    fun deleteDay(day: LocalDate): Int

    @Query("DELETE FROM mood_checkins")
    fun clearAll(): Int
}
