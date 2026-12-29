package io.github.benji377.timety.util.calendar

import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.data.model.task.OccurrenceStatus
import io.github.benji377.timety.data.model.task.Priority
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringOccurrenceEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.RecurringTaskWithOccurrences
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.model.task.TaskStatus
import io.github.benji377.timety.data.model.task.TaskWithSubtasks
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class CalendarDayItemsTest {
    private val zone = ZoneOffset.UTC
    private val monday = LocalDate.of(2026, 10, 26)
    private fun noonOf(day: LocalDate): Instant = day.atTime(12, 0).toInstant(zone)

    private fun habit(id: String, frequency: HabitFrequency, weekdays: Set<Int>? = null, doneOn: LocalDate? = null) =
        HabitWithCompletions(
            HabitEntity(
                id = id, name = id, frequency = frequency, targetWeekdays = weekdays,
                createdAt = Instant.EPOCH, colorValue = 0,
            ),
            listOfNotNull(doneOn?.let { HabitCompletionEntity(habitId = id, completionDate = noonOf(it)) }),
        )

    private fun task(id: String, due: LocalDate, priority: Priority) = TaskWithSubtasks(
        TaskEntity(id = id, title = id, dueAt = noonOf(due), priority = priority, createdAt = Instant.EPOCH),
        emptyList(),
    )

    /** A weekly task next due on [due], with rounds logged on the given days. */
    private fun recurring(id: String, due: LocalDate, vararg log: Pair<LocalDate, OccurrenceStatus>) =
        RecurringTaskWithOccurrences(
            RecurringTaskEntity(id = id, title = id, dueDate = noonOf(due), unit = RecurrenceUnit.WEEK, createdAt = Instant.EPOCH),
            log.map { (day, status) -> RecurringOccurrenceEntity(recurringTaskId = id, completedAt = noonOf(day), status = status) },
        )

    private fun itemsOn(
        day: LocalDate,
        tasks: List<TaskWithSubtasks> = emptyList(),
        recurring: List<RecurringTaskWithOccurrences> = emptyList(),
        habits: List<HabitWithCompletions> = emptyList(),
    ) = CalendarDayItems.of(day, tasks, recurring, habits, emptyList(), zone)

    @Test
    fun tasks_dueThatDay_highestPriorityFirst_leavingOutWontDo() {
        val dropped = task("dropped", monday, Priority.VERY_HIGH)
        val items = itemsOn(
            monday,
            tasks = listOf(
                task("low", monday, Priority.LOW),
                task("tomorrow", monday.plusDays(1), Priority.VERY_HIGH),
                task("high", monday, Priority.HIGH),
                dropped.copy(task = dropped.task.copy(status = TaskStatus.WONT_DO)),
            ),
        )
        assertEquals(listOf("high", "low"), items.tasks.map { it.task.id })
    }

    @Test
    fun habits_scheduledFirst_thenOthersDoneThatDay() {
        val habits = listOf(
            habit("monthlyDone", HabitFrequency.MONTHLY_FLEXIBLE, doneOn = monday),
            habit("monthly", HabitFrequency.MONTHLY_FLEXIBLE),
            habit("mondays", HabitFrequency.WEEKLY_EXACT, weekdays = setOf(1)),
            habit("tuesdays", HabitFrequency.WEEKLY_EXACT, weekdays = setOf(2)),
            habit("daily", HabitFrequency.DAILY, doneOn = monday),
        )
        assertEquals(
            listOf("mondays", "daily", "monthlyDone"),
            itemsOn(monday, habits = habits).habits.map { it.habit.id },
        )
    }

    @Test
    fun recurring_dueThatDay_andRoundsDoneThatDay_butNotSkipped() {
        val items = itemsOn(
            monday,
            recurring = listOf(
                recurring("dueMonday", monday),
                recurring("dueTuesday", monday.plusDays(1)),
                // Done on Monday, so its due date moved on to next week; the day keeps it.
                recurring("doneMonday", monday.plusWeeks(1), monday to OccurrenceStatus.COMPLETED),
                recurring("skippedMonday", monday.plusWeeks(1), monday to OccurrenceStatus.SKIPPED),
            ),
        )
        assertEquals(listOf("dueMonday"), items.recurringDue.map { it.id })
        assertEquals(listOf("doneMonday"), items.recurringDone.map { it.first.id })
    }
}
