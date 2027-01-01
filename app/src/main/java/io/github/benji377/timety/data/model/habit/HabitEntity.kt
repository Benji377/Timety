package io.github.benji377.timety.data.model.habit

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Ignore
import androidx.room.PrimaryKey
import androidx.room.Relation
import java.time.Instant

/** How often a habit is expected to be completed. */
enum class HabitFrequency(val value: Int) {
    DAILY(0),
    WEEKLY_EXACT(1),
    WEEKLY_FLEXIBLE(2),
    MONTHLY_FLEXIBLE(3);

    /** Whether the habit has a target count per week or month instead of fixed days. */
    val isFlexible: Boolean get() = this == WEEKLY_FLEXIBLE || this == MONTHLY_FLEXIBLE

    /** Whether a day can ask for more than one check-in; flexible targets count days instead. */
    val allowsTimesPerDay: Boolean get() = !isFlexible
}

/** A user-defined habit with its recurrence rule, display, and optional stack placement. */
@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val frequency: HabitFrequency,
    // Days per week or month for flexible habits; the column keeps its original weekly-only name.
    @ColumnInfo(name = "targetDaysPerWeek")
    val targetCount: Int? = null,
    /** ISO weekdays (1 = Monday) of a specific-days habit, else null; stored as text, e.g. "[1,3,5]". */
    val targetWeekdays: Set<Int>? = null,
    // Check-ins a day needs to count as done; above 1 only for daily and specific-day habits.
    val timesPerDay: Int = 1,
    val reminderTimes: String? = null, // Minutes from midnight as a JSON string, e.g. "[480,1200]".
    val createdAt: Instant,
    val colorValue: Int,
    val notes: String? = null,
    val iconCodePoint: Int? = null,
    val stackName: String? = null,
    val stackOrder: Int? = null,
    val sortOrder: Int = 0,
    /**
     * When the user pinned it, to show it first among Home's habits on days it is due; null = not
     * pinned. A habit in a stack is never pinned. Several pinned habits show oldest pin first.
     */
    val pinnedAt: Instant? = null,
    /**
     * When the user archived it; null = in use. An archived habit can't be changed or checked in,
     * has no reminders, and shows only in the Archived section and in stats. It is never pinned
     * or stacked.
     */
    val archivedAt: Instant? = null,
)

/**
 * When a habit is due: [HabitEntity.frequency] with the one field that goes with it. Read it with
 * [HabitEntity.schedule] and set it with [HabitEntity.withSchedule], so the fields can't disagree.
 */
sealed interface HabitSchedule {
    data object Daily : HabitSchedule

    /** On these ISO weekdays (1 = Monday). */
    data class OnWeekdays(val days: Set<Int>) : HabitSchedule

    /** On any [target] days of a Monday-based week. */
    data class PerWeek(val target: Int) : HabitSchedule

    /** On any [target] days of a calendar month; such a habit has no due days or reminders. */
    data class PerMonth(val target: Int) : HabitSchedule
}

/** When the habit is due. */
val HabitEntity.schedule: HabitSchedule
    get() = when (frequency) {
        HabitFrequency.DAILY -> HabitSchedule.Daily
        HabitFrequency.WEEKLY_EXACT -> HabitSchedule.OnWeekdays(targetWeekdays.orEmpty())
        HabitFrequency.WEEKLY_FLEXIBLE -> HabitSchedule.PerWeek(targetCount ?: 1)
        HabitFrequency.MONTHLY_FLEXIBLE -> HabitSchedule.PerMonth(targetCount ?: 1)
    }

/** [this] due on [schedule]; the fields of other schedules are cleared. */
fun HabitEntity.withSchedule(schedule: HabitSchedule): HabitEntity = when (schedule) {
    HabitSchedule.Daily -> copy(frequency = HabitFrequency.DAILY, targetCount = null, targetWeekdays = null)
    is HabitSchedule.OnWeekdays ->
        copy(frequency = HabitFrequency.WEEKLY_EXACT, targetCount = null, targetWeekdays = schedule.days)
    is HabitSchedule.PerWeek ->
        copy(frequency = HabitFrequency.WEEKLY_FLEXIBLE, targetCount = schedule.target, targetWeekdays = null)
    is HabitSchedule.PerMonth ->
        copy(frequency = HabitFrequency.MONTHLY_FLEXIBLE, targetCount = schedule.target, targetWeekdays = null)
}

/**
 * A habit with all of its completion records and the pauses that apply to it: its own and those of
 * every habit.
 */
data class HabitWithCompletions(
    @Embedded
    val habit: HabitEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "habitId"
    )
    val completions: List<HabitCompletionEntity>,
    @Ignore
    val pauses: List<HabitPauseEntity> = emptyList(),
)

/**
 * Settings of one habit stack. A stack is the [HabitEntity.stackName] its member habits share, so
 * this row is keyed by that name; it exists while the stack has members.
 */
@Entity(tableName = "habit_stacks")
data class HabitStackEntity(
    @PrimaryKey
    val name: String,
    /** True = each habit unlocks once the one before it is done, and unchecking goes in reverse. */
    val inOrder: Boolean = true,
)
