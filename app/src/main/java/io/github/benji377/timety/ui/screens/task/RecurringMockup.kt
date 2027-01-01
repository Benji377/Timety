package io.github.benji377.timety.ui.screens.task

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import java.time.LocalDate
import java.time.ZoneId

/**
 * MOCKUP ONLY (#357): an in-memory stand-in for recurring task end dates and pauses, so the new UI
 * can be tried before the data layer exists. Everything here is lost when the app is closed and
 * has no effect on due dates, reminders or Home. Delete once the real data is in.
 */
internal data class MockPause(val firstDay: LocalDate, val lastDay: LocalDate?) {
    fun covers(day: LocalDate): Boolean = !day.isBefore(firstDay) && (lastDay == null || !day.isAfter(lastDay))

    /** Running today or still to come. */
    fun isCurrentOrNext(today: LocalDate): Boolean = lastDay == null || !lastDay.isBefore(today)
}

internal object RecurringMockup {
    /** The last day a task repeats on, by task id. */
    val endDays = mutableStateMapOf<String, LocalDate>()

    /** Each task's own pause, by task id. */
    val pauses = mutableStateMapOf<String, MockPause>()

    /** The pause of every recurring task. */
    var allPause by mutableStateOf<MockPause?>(null)

    fun ownPause(taskId: String, today: LocalDate): MockPause? = pauses[taskId]?.takeIf { it.isCurrentOrNext(today) }

    fun allPauseFor(today: LocalDate): MockPause? = allPause?.takeIf { it.isCurrentOrNext(today) }

    fun isPausedOn(taskId: String, today: LocalDate): Boolean =
        pauses[taskId]?.covers(today) == true || allPause?.covers(today) == true

    /** The day each task was archived by hand, by task id. */
    val archivedOn = mutableStateMapOf<String, LocalDate>()

    /** Ended: the next round would fall after its last day, so it won't come back. */
    fun isEnded(task: RecurringTaskEntity, zone: ZoneId): Boolean {
        val end = endDays[task.id] ?: return false
        return task.dueDate.atZone(zone).toLocalDate().isAfter(end)
    }

    /** Archived by hand, or ended, which archives it by itself. */
    fun isArchived(task: RecurringTaskEntity, zone: ZoneId): Boolean = task.id in archivedOn || isEnded(task, zone)
}

/** MOCKUP ONLY (#357): archived habits, by id, with the day they were archived. */
internal object HabitMockup {
    val archivedOn = mutableStateMapOf<String, LocalDate>()
}
