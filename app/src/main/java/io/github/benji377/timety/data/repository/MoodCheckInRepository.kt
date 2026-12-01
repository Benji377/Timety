package io.github.benji377.timety.data.repository

import io.github.benji377.timety.data.local.dao.MoodCheckInDao
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.data.model.user.MoodFrequency
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** Repository for mood check-ins, wrapping [MoodCheckInDao] with IO dispatching. */
class MoodCheckInRepository(
    private val moodCheckInDao: MoodCheckInDao
) {
    val allCheckIns: Flow<List<MoodCheckInEntity>> = moodCheckInDao.getAll()

    suspend fun getForDay(dayKey: String): List<MoodCheckInEntity> = withContext(Dispatchers.IO) {
        moodCheckInDao.getForDay(dayKey)
    }

    /**
     * Stores [checkIn]. Asked once a day, rating a day again changes its answer; with periodic
     * check-ins every answer counts.
     */
    suspend fun log(checkIn: MoodCheckInEntity, frequency: MoodFrequency) = withContext(Dispatchers.IO) {
        if (frequency.isPeriodic) moodCheckInDao.insert(checkIn) else moodCheckInDao.replaceOnly(checkIn)
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        moodCheckInDao.delete(id)
    }
}
