package io.github.benji377.timety.testutil

import androidx.compose.ui.graphics.toArgb
import io.github.benji377.timety.data.model.goal.GoalEntity
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.data.model.habit.QuickHabitEntity
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.model.task.TaskStatus
import io.github.benji377.timety.ui.theme.HabitColor
import io.github.benji377.timety.util.task.Due
import io.github.benji377.timety.util.task.withDue
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

/** Test entities with every field a test doesn't care about filled in. */
object Fixtures {
    /** Where "now" comes from: the test's clock on the JVM, set by TestApplicationRule; the device's own on a device. */
    var clock: Clock = Clock.systemDefaultZone()

    fun id(): String = UUID.randomUUID().toString()

    fun task(
        title: String = "Task",
        dueDate: Instant? = null,
        hasDueTime: Boolean = true,
        reminders: List<Instant> = emptyList(),
        status: TaskStatus = TaskStatus.OPEN,
        description: String = "",
    ) = TaskEntity(
        id = id(),
        title = title,
        description = description,
        reminders = reminders,
        status = status,
        completedAt = if (status == TaskStatus.OPEN) null else clock.instant(),
        createdAt = clock.instant(),
    ).withDue(dueDate?.let { Due(it, hasDueTime) })

    fun recurring(
        title: String = "Recurring",
        dueDate: Instant = inHours(1),
        unit: RecurrenceUnit = RecurrenceUnit.DAY,
        interval: Int = 1,
        hasDueTime: Boolean = true,
        reminderOffsetsMinutes: List<Int> = emptyList(),
    ) = RecurringTaskEntity(
        id = id(),
        title = title,
        dueDate = dueDate,
        hasDueTime = hasDueTime,
        unit = unit,
        interval = interval,
        reminderOffsetsMinutes = reminderOffsetsMinutes,
        createdAt = clock.instant(),
    )

    fun habit(
        name: String = "Habit",
        frequency: HabitFrequency = HabitFrequency.DAILY,
        reminderMinutes: List<Int> = emptyList(),
        targetWeekdays: Set<Int>? = null,
        targetCount: Int? = null,
        timesPerDay: Int = 1,
        stackName: String? = null,
        stackOrder: Int? = null,
    ) = HabitEntity(
        id = id(),
        name = name,
        frequency = frequency,
        targetCount = targetCount,
        targetWeekdays = targetWeekdays,
        timesPerDay = timesPerDay,
        reminderTimes = reminderMinutes.takeIf { it.isNotEmpty() }?.joinToString(",", "[", "]"),
        createdAt = clock.instant().minus(Duration.ofDays(30)),
        colorValue = HabitColor.toArgb(),
        stackName = stackName,
        stackOrder = stackOrder,
    )

    fun quickHabit(
        name: String = "Drink water",
        intervalMinutes: Int = 60,
        start: Int? = null,
        end: Int? = null,
        weekdays: Set<Int>? = null,
        enabled: Boolean = true,
    ) = QuickHabitEntity(
        id = id(),
        name = name,
        intervalMinutes = intervalMinutes,
        startMinuteOfDay = start,
        endMinuteOfDay = end,
        targetWeekdays = weekdays,
        isEnabled = enabled,
        createdAt = clock.instant(),
    )

    fun goal(name: String = "Read", target: Int = 10, unit: String = "books", deadline: LocalDate = inDays(30).atZone(ZoneId.systemDefault()).toLocalDate()) =
        GoalEntity(
            id = id(),
            name = name,
            colorValue = HabitColor.toArgb(),
            targetValue = target,
            unitLabel = unit,
            targetDate = deadline,
            createdAt = clock.instant(),
        )

    /** Now plus [hours], to the second. */
    fun inHours(hours: Long): Instant = clock.instant().plus(Duration.ofHours(hours)).withoutNanos()

    fun inMinutes(minutes: Long): Instant = clock.instant().plus(Duration.ofMinutes(minutes)).withoutNanos()

    fun inDays(days: Long): Instant = clock.instant().plus(Duration.ofDays(days)).withoutNanos()

    /** The local start of the day [days] from today, as an all-day due date is stored. */
    fun startOfDay(days: Long, zone: ZoneId = ZoneId.systemDefault()): Instant =
        LocalDate.now(clock.withZone(zone)).plusDays(days).atStartOfDay(zone).toInstant()

    /** The next time the clock shows [time] after [after]. */
    fun nextAt(time: LocalTime, after: ZonedDateTime = ZonedDateTime.now(clock)): ZonedDateTime {
        val today = after.toLocalDate().atTime(time).atZone(after.zone)
        return if (today.isAfter(after)) today else today.plusDays(1)
    }

    /** Minutes after midnight of [time]. */
    fun minuteOfDay(time: LocalTime): Int = time.hour * 60 + time.minute

    private fun Instant.withoutNanos(): Instant = Instant.ofEpochSecond(epochSecond)
}
