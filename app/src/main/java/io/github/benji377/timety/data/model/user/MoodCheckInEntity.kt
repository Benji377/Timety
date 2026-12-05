package io.github.benji377.timety.data.model.user

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** One answer to how the user feels. A day can have several; its mood is their average. */
@Entity(tableName = "mood_checkins", indices = [Index("day")])
data class MoodCheckInEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    /** The day this belongs to, stored as its epoch day. */
    val day: LocalDate,
    /** A [DayRating.value]; stored as its Int so check-ins can be averaged. */
    val rating: Int,
    val createdAt: Instant,
)
