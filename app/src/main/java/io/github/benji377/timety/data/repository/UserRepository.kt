package io.github.benji377.timety.data.repository

import io.github.benji377.timety.data.local.dao.UserDao
import io.github.benji377.timety.data.model.user.UserProfileEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** Repository for the user profile, wrapping [UserDao] with IO dispatching. */
class UserRepository(
    private val userDao: UserDao,
    private val io: CoroutineDispatcher,
) {
    val userProfile: Flow<UserProfileEntity?> = userDao.getUserProfile()

    /** Creates a default user profile if one doesn't already exist. */
    suspend fun initializeIfNeeded() = withContext(io) {
        val current = userDao.getUserProfileSynchronous()
        if (current == null) {
            userDao.insertUserProfile(UserProfileEntity(name = UserProfileEntity.DEFAULT_NAME))
        }
    }

    suspend fun insertUserProfile(userProfile: UserProfileEntity) = withContext(io) {
        userDao.insertUserProfile(userProfile)
    }

    suspend fun updateUserProfile(userProfile: UserProfileEntity) = withContext(io) {
        userDao.updateUserProfile(userProfile)
    }
}
