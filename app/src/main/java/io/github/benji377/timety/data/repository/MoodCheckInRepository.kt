package io.github.benji377.timety.data.repository

import io.github.benji377.timety.data.local.dao.MoodCheckInDao
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.data.model.user.MoodFrequency
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Repository for mood check-ins, wrapping [MoodCheckInDao] with IO dispatching. */
class MoodCheckInRepository(
    private val moodCheckInDao: MoodCheckInDao,
    private val io: CoroutineDispatcher,
) {
    val allCheckIns: Flow<List<MoodCheckInEntity>> = moodCheckInDao.getAll()

    suspend fun getForDay(day: LocalDate): List<MoodCheckInEntity> = withContext(io) {
        moodCheckInDao.getForDay(day)
    }

    /**
     * Stores [checkIn]. Asked once a day, rating a day again changes its answer; with set times
     * every answer counts.
     */
    suspend fun log(checkIn: MoodCheckInEntity, frequency: MoodFrequency) = withContext(io) {
        when (frequency) {
            MoodFrequency.END_OF_DAY -> moodCheckInDao.replaceOnly(checkIn)
            MoodFrequency.SET_TIMES -> moodCheckInDao.insert(checkIn)
        }
    }

    suspend fun delete(id: String) = withContext(io) {
        moodCheckInDao.delete(id)
    }
}
