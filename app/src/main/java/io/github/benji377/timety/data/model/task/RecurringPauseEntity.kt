package io.github.benji377.timety.data.model.task

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Ignore
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.benji377.timety.data.model.pause.DayPause
import java.time.LocalDate

/**
 * Days a recurring task is paused: a round that falls in them moves to the first round after, and
 * nothing is logged as skipped. A pause of one scope never overlaps another of the same scope;
 * [io.github.benji377.timety.util.pause.Pauses.merge] joins them.
 */
@Entity(
    tableName = "recurring_pauses",
    foreignKeys = [
        ForeignKey(
            entity = RecurringTaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["recurringTaskId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("recurringTaskId")],
)
data class RecurringPauseEntity(
    @PrimaryKey
    override val id: String,
    /** The paused task; null pauses every recurring task, including ones created during the pause. */
    val recurringTaskId: String?,
    override val firstDay: LocalDate,
    override val lastDay: LocalDate?,
) : DayPause<RecurringPauseEntity> {
    @Ignore
    override val scopeId: String? = recurringTaskId

    override fun withDays(firstDay: LocalDate, lastDay: LocalDate?) = copy(firstDay = firstDay, lastDay = lastDay)
}
