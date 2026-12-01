package io.github.benji377.timety.data.model.user

import androidx.room.Entity
import androidx.room.PrimaryKey

/** The single local user profile: the name the app greets the user with. */
@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey
    val id: Int = 1, // Singleton profile.
    val name: String,
) {
    companion object {
        const val DEFAULT_NAME = "Bobert"
    }
}
