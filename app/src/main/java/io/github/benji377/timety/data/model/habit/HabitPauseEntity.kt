package io.github.benji377.timety.data.model.habit

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Ignore
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.benji377.timety.data.model.pause.DayPause
import java.time.LocalDate

/**
 * Days a habit is paused: not due, no reminders, and neither expected nor missed in its streak and
 * rate. Past pauses are kept, since they shape old streaks. A pause of one scope never overlaps
 * another of the same scope; [io.github.benji377.timety.util.pause.Pauses.merge] joins them.
 */
@Entity(
    tableName = "habit_pauses",
    foreignKeys = [
        ForeignKey(
            entity = HabitEntity::class,
            parentColumns = ["id"],
            childColumns = ["habitId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("habitId")],
)
data class HabitPauseEntity(
    @PrimaryKey
    override val id: String,
    /** The paused habit; null pauses every habit, including ones created during the pause. */
    val habitId: String?,
    override val firstDay: LocalDate,
    override val lastDay: LocalDate?,
) : DayPause<HabitPauseEntity> {
    @Ignore
    override val scopeId: String? = habitId

    override fun withDays(firstDay: LocalDate, lastDay: LocalDate?) = copy(firstDay = firstDay, lastDay = lastDay)
}
