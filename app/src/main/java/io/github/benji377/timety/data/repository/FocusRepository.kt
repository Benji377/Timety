package io.github.benji377.timety.data.repository

import io.github.benji377.timety.data.local.dao.FocusDao
import io.github.benji377.timety.data.model.focus.DistractionEntity
import io.github.benji377.timety.data.model.focus.FocusModeEntity
import io.github.benji377.timety.data.model.focus.FocusModeWithPhases
import io.github.benji377.timety.data.model.focus.FocusSessionEntity
import io.github.benji377.timety.data.model.focus.SessionPhaseEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** Repository for focus modes, sessions, phases, tags, and distractions, wrapping [FocusDao] with IO dispatching. */
class FocusRepository(
    private val focusDao: FocusDao,
    private val io: CoroutineDispatcher,
) {
    val allModes: Flow<List<FocusModeEntity>> = focusDao.getAllModes()
    val allModesWithPhases: Flow<List<FocusModeWithPhases>> = focusDao.getAllModesWithPhases()
    val allSessions: Flow<List<FocusSessionEntity>> = focusDao.getAllSessions()
    val allDistractions: Flow<List<DistractionEntity>> = focusDao.getAllDistractions()

    suspend fun insertModeWithPhases(mode: FocusModeEntity, phases: List<SessionPhaseEntity>) =
        withContext(io) { focusDao.saveModeWithPhases(mode, phases) }

    suspend fun deleteMode(mode: FocusModeEntity) = withContext(io) {
        focusDao.deleteMode(mode)
    }

    suspend fun modeHasSessions(modeId: String): Boolean = withContext(io) {
        focusDao.countSessionsForMode(modeId) > 0
    }

    suspend fun insertSession(session: FocusSessionEntity) = withContext(io) {
        focusDao.insertSession(session)
    }

    suspend fun updateSession(session: FocusSessionEntity) = withContext(io) {
        focusDao.updateSession(session)
    }

    suspend fun deleteSession(session: FocusSessionEntity) = withContext(io) {
        focusDao.deleteSession(session)
    }

    suspend fun insertDistraction(distraction: DistractionEntity) = withContext(io) {
        focusDao.insertDistraction(distraction)
    }

    suspend fun insertSessionWithDistractions(session: FocusSessionEntity, distractions: List<DistractionEntity>) =
        withContext(io) { focusDao.insertSessionWithDistractions(session, distractions) }

    suspend fun clearAll() = withContext(io) {
        focusDao.clearAllSessions()
        focusDao.clearAllModes()
    }
}
