package io.github.benji377.timety.data.repository

import io.github.benji377.timety.data.local.dao.MoodCheckInDao
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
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

    /** Stores [checkIn], see [MoodCheckInDao.log]. */
    suspend fun log(checkIn: MoodCheckInEntity) = withContext(Dispatchers.IO) {
        moodCheckInDao.log(checkIn)
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        moodCheckInDao.delete(id)
    }
}
