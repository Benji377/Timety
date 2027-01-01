package io.github.benji377.timety.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import io.github.benji377.timety.data.local.dao.FocusDao
import io.github.benji377.timety.data.local.dao.GoalDao
import io.github.benji377.timety.data.local.dao.HabitDao
import io.github.benji377.timety.data.local.dao.MoodCheckInDao
import io.github.benji377.timety.data.local.dao.QuickHabitDao
import io.github.benji377.timety.data.local.dao.RecurringTaskDao
import io.github.benji377.timety.data.local.dao.TagDao
import io.github.benji377.timety.data.local.dao.TaskDao
import io.github.benji377.timety.data.local.dao.UserDao
import io.github.benji377.timety.data.model.focus.DistractionEntity
import io.github.benji377.timety.data.model.focus.FocusModeEntity
import io.github.benji377.timety.data.model.focus.FocusSessionEntity
import io.github.benji377.timety.data.model.focus.SessionPhaseEntity
import io.github.benji377.timety.data.model.goal.GoalEntity
import io.github.benji377.timety.data.model.goal.GoalEntryEntity
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitPauseEntity
import io.github.benji377.timety.data.model.habit.HabitStackEntity
import io.github.benji377.timety.data.model.habit.QuickHabitEntity
import io.github.benji377.timety.data.model.tag.GoalTagEntity
import io.github.benji377.timety.data.model.tag.HabitTagEntity
import io.github.benji377.timety.data.model.tag.RecurringTaskTagEntity
import io.github.benji377.timety.data.model.tag.SessionTagEntity
import io.github.benji377.timety.data.model.tag.TagEntity
import io.github.benji377.timety.data.model.tag.TaskTagEntity
import io.github.benji377.timety.data.model.task.RecurringOccurrenceEntity
import io.github.benji377.timety.data.model.task.RecurringPauseEntity
import io.github.benji377.timety.data.model.task.RecurringSubtaskEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.SubtaskEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.data.model.user.UserProfileEntity

@Database(
    entities = [
        TaskEntity::class,
        SubtaskEntity::class,
        RecurringTaskEntity::class,
        RecurringOccurrenceEntity::class,
        RecurringSubtaskEntity::class,
        RecurringPauseEntity::class,
        FocusModeEntity::class,
        SessionPhaseEntity::class,
        FocusSessionEntity::class,
        DistractionEntity::class,
        HabitEntity::class,
        HabitCompletionEntity::class,
        HabitStackEntity::class,
        HabitPauseEntity::class,
        QuickHabitEntity::class,
        GoalEntity::class,
        GoalEntryEntity::class,
        UserProfileEntity::class,
        MoodCheckInEntity::class,
        TagEntity::class,
        TaskTagEntity::class,
        RecurringTaskTagEntity::class,
        HabitTagEntity::class,
        GoalTagEntity::class,
        SessionTagEntity::class
    ],
    version = 11,
    exportSchema = true
)
/** Room database for Timety, exposing DAOs for tasks, habits, focus sessions, and the user profile. */
@TypeConverters(Converters::class)
abstract class TimetyDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao
    abstract fun recurringTaskDao(): RecurringTaskDao
    abstract fun habitDao(): HabitDao
    abstract fun quickHabitDao(): QuickHabitDao
    abstract fun goalDao(): GoalDao
    abstract fun focusDao(): FocusDao
    abstract fun userDao(): UserDao
    abstract fun moodCheckInDao(): MoodCheckInDao
    abstract fun tagDao(): TagDao
}
