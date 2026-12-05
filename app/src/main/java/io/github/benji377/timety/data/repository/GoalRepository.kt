package io.github.benji377.timety.data.repository

import io.github.benji377.timety.data.local.dao.GoalDao
import io.github.benji377.timety.data.model.goal.GoalEntity
import io.github.benji377.timety.data.model.goal.GoalEntryEntity
import io.github.benji377.timety.data.model.goal.GoalWithEntries
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** Repository for goals and their progress entries, wrapping [GoalDao] with IO dispatching. */
class GoalRepository(
    private val goalDao: GoalDao,
    private val io: CoroutineDispatcher,
) {
    val allGoalsWithEntries: Flow<List<GoalWithEntries>> = goalDao.getAllGoalsWithEntries()

    suspend fun getGoalWithEntriesById(id: String): GoalWithEntries? =
        withContext(io) {
            goalDao.getGoalWithEntriesById(id)
        }

    suspend fun insertGoal(goal: GoalEntity) = withContext(io) {
        goalDao.insertGoal(goal)
    }

    suspend fun updateGoal(goal: GoalEntity) = withContext(io) {
        goalDao.updateGoal(goal)
    }

    suspend fun deleteGoal(goal: GoalEntity) = withContext(io) {
        goalDao.deleteGoal(goal)
    }

    // Entries
    suspend fun insertEntry(entry: GoalEntryEntity) = withContext(io) {
        goalDao.insertEntry(entry)
    }

    suspend fun deleteEntry(entry: GoalEntryEntity) = withContext(io) {
        goalDao.deleteEntry(entry)
    }
}
