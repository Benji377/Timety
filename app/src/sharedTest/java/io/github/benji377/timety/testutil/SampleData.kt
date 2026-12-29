package io.github.benji377.timety.testutil

import io.github.benji377.timety.data.model.focus.FocusModeEntity
import io.github.benji377.timety.data.model.focus.FocusModeType
import io.github.benji377.timety.data.model.focus.FocusSessionEntity
import io.github.benji377.timety.data.model.focus.FocusTargetType
import io.github.benji377.timety.data.model.focus.PhaseType
import io.github.benji377.timety.data.model.focus.SessionPhaseEntity
import io.github.benji377.timety.data.model.goal.GoalEntryEntity
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.data.model.tag.TagEntity
import io.github.benji377.timety.data.model.tag.TaggedItemType
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringOccurrenceEntity
import io.github.benji377.timety.data.model.task.SubtaskEntity
import io.github.benji377.timety.data.model.task.TaskStatus
import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.di.AppContainer
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * A small fixed data set with one of everything a screen shows a row, chart or dialog for: what
 * the sweep opens screens on and what a backup journey takes through export and import. Names are
 * what the tests look for.
 */
data class SampleData(val tag: TagEntity?) {
    companion object {
        const val TAG = "Errands"
        const val TASK_TODAY = "Buy groceries"
        const val TASK_OVERDUE = "File taxes"
        const val TASK_UPCOMING = "Book flights"
        const val TASK_DONE = "Water plants"
        const val SUBTASK = "Milk"
        const val RECURRING = "Take out bins"
        const val HABIT = "Meditate"
        const val HABIT_FLEXIBLE = "Go running"
        const val STACK = "Morning"
        const val STACKED_FIRST = "Drink water"
        const val STACKED_SECOND = "Stretch"
        const val QUICK_HABIT = "Posture check"
        const val GOAL = "Read books"
        const val SESSION_NOTE = "Deep work"
        private val LATE_TODAY = LocalTime.of(23, 59)

        fun empty() = SampleData(tag = null)

        suspend fun seed(container: AppContainer): SampleData {
            val tag = container.tagRepository.getOrCreateTag(TagEntity(Fixtures.id(), TAG, 0xFF1E88E5.toInt()))

            // Late today and early today, so "today" holds at whatever hour the tests run.
            val lateToday = LocalDate.now(container.clock).atTime(LATE_TODAY).atZone(ZoneId.systemDefault()).toInstant()
            val earlyToday = maxOf(Fixtures.startOfDay(0).plus(Duration.ofMinutes(1)), container.clock.instant().minus(Duration.ofHours(1)))
            val today = Fixtures.task(
                TASK_TODAY,
                dueDate = lateToday,
                reminders = listOf(lateToday.minus(Duration.ofMinutes(30))),
                description = "For the week",
            )
            listOf(
                today,
                Fixtures.task(TASK_OVERDUE, dueDate = Fixtures.inDays(-2)),
                Fixtures.task(TASK_UPCOMING, dueDate = Fixtures.startOfDay(3), hasDueTime = false),
                Fixtures.task(TASK_DONE, dueDate = Fixtures.inDays(-1), status = TaskStatus.DONE),
            ).forEach { container.taskRepository.insertTask(it) }
            container.taskRepository.insertSubtask(SubtaskEntity(Fixtures.id(), today.id, SUBTASK))
            container.tagRepository.setItemTags(TaggedItemType.TASK, today.id, setOf(tag.id))

            val recurring = Fixtures.recurring(RECURRING, dueDate = Fixtures.startOfDay(0), hasDueTime = false, unit = RecurrenceUnit.WEEK)
            container.recurringTaskRepository.insertTask(recurring)
            container.recurringTaskRepository.insertOccurrence(
                RecurringOccurrenceEntity(
                    recurringTaskId = recurring.id,
                    completedAt = container.clock.instant().minus(Duration.ofDays(7)),
                ),
            )

            val habit = Fixtures.habit(HABIT, reminderMinutes = listOf(8 * 60))
            val flexible = Fixtures.habit(HABIT_FLEXIBLE, frequency = HabitFrequency.WEEKLY_FLEXIBLE, targetCount = 3)
            val first = Fixtures.habit(STACKED_FIRST, stackName = STACK, stackOrder = 0)
            val second = Fixtures.habit(STACKED_SECOND, stackName = STACK, stackOrder = 1)
            listOf(habit, flexible, first, second).forEach { container.habitRepository.insertHabit(it) }
            (1L..6L).forEach { daysAgo ->
                container.habitRepository.insertCompletion(
                    HabitCompletionEntity(habitId = habit.id, completionDate = container.clock.instant().minus(Duration.ofDays(daysAgo))),
                )
            }
            container.tagRepository.setItemTags(TaggedItemType.HABIT, habit.id, setOf(tag.id))
            container.quickHabitRepository.insert(Fixtures.quickHabit(QUICK_HABIT, intervalMinutes = 90, start = 9 * 60, end = 18 * 60))

            val goal = Fixtures.goal(GOAL, target = 12)
            container.goalRepository.insertGoal(goal.copy(createdAt = container.clock.instant().minus(Duration.ofDays(20))))
            container.goalRepository.insertEntry(GoalEntryEntity(goalId = goal.id, value = 3, timestamp = container.clock.instant().minus(Duration.ofDays(3))))

            container.focusRepository.insertModeWithPhases(
                FocusModeEntity(FocusModeEntity.SYSTEM_STOPWATCH_ID, "Stopwatch", FocusModeType.STOPWATCH, isSystem = true),
                listOf(SessionPhaseEntity(modeId = FocusModeEntity.SYSTEM_STOPWATCH_ID, type = PhaseType.FOCUS, durationMinutes = 0, orderIndex = 0)),
            )
            (0L..4L).forEach { daysAgo ->
                val start = earlyToday.minus(Duration.ofDays(daysAgo))
                val session = FocusSessionEntity(
                    id = Fixtures.id(),
                    modeId = FocusModeEntity.SYSTEM_STOPWATCH_ID,
                    startTime = start,
                    endTime = start.plus(Duration.ofMinutes(45)),
                    totalSecondsFocused = 45 * 60,
                    isCompleted = true,
                    // No linked item is a null target since v9.
                    targetType = if (daysAgo == 0L) FocusTargetType.TASK else null,
                    targetId = if (daysAgo == 0L) today.id else null,
                    targetLabel = if (daysAgo == 0L) TASK_TODAY else null,
                    note = if (daysAgo == 0L) SESSION_NOTE else "",
                )
                container.focusRepository.insertSession(session)
                if (daysAgo > 0) container.tagRepository.setItemTags(TaggedItemType.SESSION, session.id, setOf(tag.id))
            }

            (1L..5L).forEach { daysAgo ->
                container.moodCheckInRepository.log(
                    MoodCheckInEntity(
                        day = LocalDate.now(container.clock).minusDays(daysAgo),
                        rating = DayRating.entries[(daysAgo % 3).toInt()].value,
                        createdAt = container.clock.instant().minus(Duration.ofDays(daysAgo)),
                    ),
                    MoodFrequency.END_OF_DAY,
                )
            }
            return SampleData(tag)
        }
    }
}
