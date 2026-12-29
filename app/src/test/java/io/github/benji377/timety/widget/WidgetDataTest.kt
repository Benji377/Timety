package io.github.benji377.timety.widget

import androidx.glance.GlanceId
import androidx.glance.action.actionParametersOf
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.data.model.task.Priority
import io.github.benji377.timety.data.model.task.TaskStatus
import io.github.benji377.timety.services.NotificationService
import io.github.benji377.timety.testutil.Fixtures
import io.github.benji377.timety.testutil.ReminderCall
import io.github.benji377.timety.testutil.ReminderOp
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.armedReminder
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.idle
import io.github.benji377.timety.testutil.value
import io.github.benji377.timety.ui.theme.ErrorColor
import io.github.benji377.timety.ui.theme.TaskColor
import io.github.benji377.timety.ui.theme.WarningColor
import io.github.benji377.timety.util.habit.StackLock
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
    private val clock get() = appRule.container.clock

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
        val done = Fixtures.task(title = "Done", dueDate = Fixtures.startOfDay(0), status = TaskStatus.DONE)
        val dropped = Fixtures.task(title = "Dropped", dueDate = Fixtures.inDays(-1), status = TaskStatus.WONT_DO)
        val undated = Fixtures.task(title = "Undated")
        val recurringToday = Fixtures.recurring(title = "Plants", dueDate = Fixtures.startOfDay(0), hasDueTime = false)
        val recurringLater = Fixtures.recurring(title = "Rent", dueDate = Fixtures.startOfDay(5), hasDueTime = false)
        drive {
            listOf(overdue, today, soon, far, done, dropped, undated).forEach { container.taskRepository.insertTask(it) }
            container.recurringTaskRepository.insertTask(recurringToday)
            container.recurringTaskRepository.insertTask(recurringLater)
        }

        val rows = drive { loadTaskWidgetRows(container) }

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
        val laterToday = LocalTime.now(clock).plusMinutes(5).truncatedTo(ChronoUnit.MINUTES)
        val timedToday = Fixtures.task(
            title = "Timed",
            dueDate = LocalDate.now(clock).atTime(laterToday).atZone(java.time.ZoneId.systemDefault()).toInstant(),
        )
        drive {
            container.taskRepository.insertTask(inTwoDays)
            container.taskRepository.insertTask(timedToday)
            container.settingsRepository.saveUpcomingTasksHorizon(1)
            container.settingsRepository.saveUse24HourFormat(true)
        }

        val rows = drive { loadTaskWidgetRows(container) }

        assertTrue("outside a one-day window", rows.upcoming.none { it.title == "Two days" })
        val timed = (rows.due + rows.upcoming).singleOrNull { it.title == "Timed" }
        if (laterToday.isAfter(LocalTime.now(clock))) {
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
            targetWeekdays = setOf(LocalDate.now(clock).plusDays(1).dayOfWeek.value),
        )
        drive {
            listOf(water, first, second, notToday).forEach { container.habitRepository.insertHabit(it) }
            container.habitRepository.insertCompletion(HabitCompletionEntity(habitId = water.id, completionDate = clock.instant()))
        }

        val content = drive { loadHabitWidgetContent(app, container) }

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
    fun checkingATaskOnTheWidget_completesIt_andResyncsItsReminders() {
        val task = Fixtures.task(dueDate = Fixtures.inHours(3), reminders = listOf(Fixtures.inHours(1)))
        drive { container.taskRepository.insertTask(task) }
        val refreshesBefore = container.recordedWidgets.taskRefreshes

        drive { CompleteTaskAction().onAction(app, glanceId, actionParametersOf(TaskIdKey to task.id)) }

        assertTrue(drive { container.taskRepository.getTaskById(task.id) }!!.isDone)
        assertEquals(listOf(ReminderCall(ReminderOp.SCHEDULE_TASK, task.id)), container.recordedReminders.calls)
        assertEquals(refreshesBefore + 1, container.recordedWidgets.taskRefreshes)
        drive { CompleteTaskAction().onAction(app, glanceId, actionParametersOf()) }
    }

    @Test
    fun checkingARecurringTaskOnTheWidget_advancesIt() {
        val task = Fixtures.recurring(dueDate = Fixtures.inHours(2))
        drive { container.recurringTaskRepository.insertTask(task) }

        drive { CompleteRecurringTaskAction().onAction(app, glanceId, actionParametersOf(RecurringTaskIdKey to task.id)) }

        val stored = drive { container.recurringTaskRepository.getTaskById(task.id) }!!
        assertTrue(stored.dueDate.isAfter(task.dueDate))
        assertEquals(1, container.recurringTaskRepository.observeTask(task.id).value()!!.log.size)
    }

    @Test
    fun tappingAHabitOnTheWidget_checksItIn_andRefreshesItsReminder() {
        val habit = Fixtures.habit(reminderMinutes = listOf(9 * 60))
        drive { container.habitRepository.insertHabit(habit) }
        val refreshesBefore = container.recordedWidgets.habitRefreshes

        drive { ToggleHabitCompletionAction().onAction(app, glanceId, actionParametersOf(HabitIdKey to habit.id)) }

        assertEquals(1, drive { container.habitRepository.getCompletionsSince(Instant.EPOCH) }.size)
        assertEquals(listOf(ReminderCall(ReminderOp.REFRESH_HABIT, habit.id)), container.recordedReminders.calls)
        assertEquals(refreshesBefore + 1, container.recordedWidgets.habitRefreshes)
    }

    @Test
    fun aBurstOfWrites_redrawsTheTaskWidgetOnce_andHabitsLeaveIt() {
        idle()
        val tasksBefore = container.recordedWidgets.taskRefreshes
        drive {
            repeat(3) { container.taskRepository.insertTask(Fixtures.task()) }
            container.habitRepository.insertHabit(Fixtures.habit())
        }

        assertEquals(tasksBefore + 1, container.recordedWidgets.taskRefreshes)
    }
}
