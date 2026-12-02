package io.github.benji377.timety.widget

import androidx.glance.GlanceId
import androidx.glance.action.actionParametersOf
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.data.model.task.Priority
import io.github.benji377.timety.services.NotificationService
import io.github.benji377.timety.testutil.Fixtures
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.armedReminder
import io.github.benji377.timety.testutil.value
import io.github.benji377.timety.ui.theme.ErrorColor
import io.github.benji377.timety.ui.theme.TaskColor
import io.github.benji377.timety.ui.theme.WarningColor
import io.github.benji377.timety.util.habit.StackLock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** What the two home-screen widgets list, and what tapping a widget checkbox does. */
@RunWith(RobolectricTestRunner::class)
class WidgetDataTest {
    @get:Rule
    val appRule = TestApplicationRule()

    private val app get() = appRule.app
    private val container get() = appRule.container
    private val glanceId = object : GlanceId {}

    @Test
    fun taskWidget_listsDueAndUpcomingTasks_inDueOrder() {
        val overdue = Fixtures.task(title = "Overdue", dueDate = Fixtures.inDays(-2))
            .copy(priority = Priority.HIGH)
        val today = Fixtures.task(title = "Today", dueDate = Fixtures.startOfDay(0), hasDueTime = false)
        val soon = Fixtures.task(title = "Soon", dueDate = Fixtures.startOfDay(3), hasDueTime = false)
        val far = Fixtures.task(title = "Far", dueDate = Fixtures.inDays(30))
        val done = Fixtures.task(title = "Done", dueDate = Fixtures.startOfDay(0), isCompleted = true)
        val undated = Fixtures.task(title = "Undated")
        val recurringToday = Fixtures.recurring(title = "Plants", dueDate = Fixtures.startOfDay(0), hasDueTime = false)
        val recurringLater = Fixtures.recurring(title = "Rent", dueDate = Fixtures.startOfDay(5), hasDueTime = false)
        runBlocking {
            listOf(overdue, today, soon, far, done, undated).forEach { container.taskRepository.insertTask(it) }
            container.recurringTaskRepository.insertTask(recurringToday)
            container.recurringTaskRepository.insertTask(recurringLater)
        }

        val rows = runBlocking { loadTaskWidgetRows(container) }

        assertEquals(listOf("Overdue", "Today", "Plants"), rows.due.map { it.title })
        assertEquals(listOf("Soon", "Rent"), rows.upcoming.map { it.title })
        val first = rows.due.first()
        assertTrue(first.isOverdue)
        assertEquals(ErrorColor, first.statusColor)
        assertEquals(ErrorColor, first.priorityColor)
        assertEquals("", rows.due.single { it.title == "Today" }.dueLabel)
        assertEquals(WarningColor, rows.due.single { it.title == "Today" }.statusColor)
        assertTrue(rows.due.single { it.title == "Plants" }.isRecurring)
        assertEquals(TaskColor, rows.upcoming.first().statusColor)
    }

    @Test
    fun taskWidget_followsTheHorizonSetting_andTheTimeFormat() {
        val inTwoDays = Fixtures.task(title = "Two days", dueDate = Fixtures.startOfDay(2), hasDueTime = false)
        val laterToday = LocalTime.now().plusMinutes(5).truncatedTo(ChronoUnit.MINUTES)
        val timedToday = Fixtures.task(
            title = "Timed",
            dueDate = LocalDate.now().atTime(laterToday).atZone(java.time.ZoneId.systemDefault()).toInstant(),
        )
        runBlocking {
            container.taskRepository.insertTask(inTwoDays)
            container.taskRepository.insertTask(timedToday)
            container.settingsRepository.saveUpcomingTasksHorizon(1)
            container.settingsRepository.saveUse24HourFormat(true)
        }

        val rows = runBlocking { loadTaskWidgetRows(container) }

        assertTrue("outside a one-day window", rows.upcoming.none { it.title == "Two days" })
        val timed = (rows.due + rows.upcoming).singleOrNull { it.title == "Timed" }
        if (laterToday.isAfter(LocalTime.now())) {
            assertEquals("%02d:%02d".format(laterToday.hour, laterToday.minute), timed!!.dueLabel)
        }
    }

    @Test
    fun habitWidget_listsTodaysHabits_stacksFirst_withLocksAndCounts() {
        val water = Fixtures.habit(name = "Water", timesPerDay = 3)
        val first = Fixtures.habit(name = "Wake", stackName = "Morning", stackOrder = 0)
        val second = Fixtures.habit(name = "Stretch", stackName = "Morning", stackOrder = 1)
        val notToday = Fixtures.habit(
            name = "Not today",
            frequency = HabitFrequency.WEEKLY_EXACT,
            targetWeekdays = setOf(LocalDate.now().plusDays(1).dayOfWeek.value),
        )
        runBlocking {
            listOf(water, first, second, notToday).forEach { container.habitRepository.insertHabit(it) }
            container.habitRepository.insertCompletion(HabitCompletionEntity(habitId = water.id, completionDate = Instant.now()))
        }

        val content = runBlocking { loadHabitWidgetContent(app, container) }

        assertEquals(3, content.dueCount)
        val rows = content.rows
        assertEquals(HabitWidgetRow.StackHeader("Morning", 0, 2), rows[0])
        val wake = rows[1] as HabitWidgetRow.Habit
        val stretch = rows[2] as HabitWidgetRow.Habit
        assertEquals("Wake", wake.name)
        assertEquals(StackLock.NONE, wake.lock)
        assertEquals("the second waits for the first", StackLock.WAITING_FOR_PREVIOUS, stretch.lock)
        assertEquals(HabitWidgetRow.StackFooter, rows[3])
        val waterRow = rows[4] as HabitWidgetRow.Habit
        assertEquals("1/3", waterRow.subtitle)
        assertFalse(waterRow.isDone)
        assertEquals(app.getString(R.string.habitFreqDaily), wake.subtitle)
        assertEquals(5, rows.size)
    }

    @Test
    fun checkingATaskOnTheWidget_completesIt_andCancelsItsReminder() {
        val task = Fixtures.task(dueDate = Fixtures.inHours(3), reminders = listOf(Fixtures.inHours(1)))
        runBlocking {
            container.taskRepository.insertTask(task)
            io.github.benji377.timety.services.ReminderScheduler.create(app).scheduleTaskReminders(task)
        }

        runBlocking { CompleteTaskAction().onAction(app, glanceId, actionParametersOf(TaskIdKey to task.id)) }

        assertTrue(runBlocking { container.taskRepository.getTaskById(task.id) }!!.isCompleted)
        assertNull(app.armedReminder(task.id.hashCode()))
        runBlocking { CompleteTaskAction().onAction(app, glanceId, actionParametersOf()) }
    }

    @Test
    fun checkingARecurringTaskOnTheWidget_advancesIt() {
        val task = Fixtures.recurring(dueDate = Fixtures.inHours(2))
        runBlocking { container.recurringTaskRepository.insertTask(task) }

        runBlocking { CompleteRecurringTaskAction().onAction(app, glanceId, actionParametersOf(RecurringTaskIdKey to task.id)) }

        val stored = runBlocking { container.recurringTaskRepository.getTaskById(task.id) }!!
        assertTrue(stored.dueDate.isAfter(task.dueDate))
        assertEquals(1, container.recurringTaskRepository.observeTask(task.id).value()!!.log.size)
    }

    @Test
    fun tappingAHabitOnTheWidget_checksItIn_andMovesItsReminder() {
        val time = LocalTime.now().plusHours(1).truncatedTo(ChronoUnit.MINUTES)
        val habit = Fixtures.habit(reminderMinutes = listOf(Fixtures.minuteOfDay(time)))
        runBlocking { container.habitRepository.insertHabit(habit) }

        runBlocking { ToggleHabitCompletionAction().onAction(app, glanceId, actionParametersOf(HabitIdKey to habit.id)) }

        assertEquals(1, runBlocking { container.habitRepository.getCompletionsSince(Instant.EPOCH) }.size)
        val ring = app.armedReminder(NotificationService.habitReminderId(habit.id))!!.triggerAt
        assertEquals(LocalDate.now().plusDays(1), ring.atZone(java.time.ZoneId.systemDefault()).toLocalDate())
    }
}
