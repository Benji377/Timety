package io.github.benji377.timety.services

import android.app.Application
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.task.OccurrenceStatus
import io.github.benji377.timety.data.model.task.RecurringCompletionUndo
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.TaskStatus
import io.github.benji377.timety.testutil.Fixtures
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.TestViewModels
import io.github.benji377.timety.testutil.armedReminder
import io.github.benji377.timety.testutil.armedReminderIds
import io.github.benji377.timety.testutil.armedReminders
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.get
import io.github.benji377.timety.testutil.idle
import io.github.benji377.timety.ui.viewmodel.RecurringTaskViewModel
import io.github.benji377.timety.ui.viewmodel.TaskViewModel
import io.github.benji377.timety.util.task.Due
import io.github.benji377.timety.util.task.RecurrenceUtils
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Task and recurring-task reminders as the system ends up holding them: one exact alarm per
 * reminder still ahead, gone once the task is done or deleted, moved when it is edited.
 */
@RunWith(RobolectricTestRunner::class)
class TaskReminderSchedulingTest {
    @get:Rule
    val appRule = TestApplicationRule(realReminders = true)
    private val clock get() = appRule.container.clock

    private val app get() = appRule.app
    private lateinit var viewModels: TestViewModels

    @Before
    fun setUp() {
        viewModels = TestViewModels(app as Application, appRule.container)
    }

    @After
    fun tearDown() = viewModels.clear()

    private fun scheduler() = drive { ReminderScheduler.create(app, appRule.container.clock) }

    private fun taskSlot(taskId: String, slot: Int) = taskId.hashCode() + slot

    private fun recurringSlot(taskId: String, slot: Int) =
        NotificationService.recurringTaskReminderBaseId(taskId) + slot

    @Test
    fun eachFutureReminder_getsItsOwnExactAlarm_andPastOnesAreSkipped() {
        val past = Fixtures.inHours(-1)
        val soon = Fixtures.inMinutes(30)
        val later = Fixtures.inHours(5)
        val task = Fixtures.task(title = "Dentist", dueDate = Fixtures.inHours(6), reminders = listOf(past, soon, later))

        scheduler().scheduleTaskReminders(task)

        val first = app.armedReminder(taskSlot(task.id, 0))
        val second = app.armedReminder(taskSlot(task.id, 1))
        assertNotNull(first)
        assertNotNull(second)
        assertEquals(soon, first!!.triggerAt)
        assertEquals(later, second!!.triggerAt)
        assertTrue(first.isExact)
        assertEquals(NotificationService.CHANNEL_TASKS, first.channelId)
        assertEquals(app.getString(R.string.taskReminderTitle, "Dentist"), first.title)
        assertNull("only two reminders are ahead", app.armedReminder(taskSlot(task.id, 2)))
    }

    @Test
    fun reminderBody_saysHowLongUntilDue_andQuotesTheDescription() {
        val due = Fixtures.inHours(3)
        val task = Fixtures.task(
            title = "Call mum",
            dueDate = due,
            reminders = listOf(due.minus(2, ChronoUnit.HOURS)),
            description = "\n  Ask about the trip  \nsecond line",
        )

        scheduler().scheduleTaskReminders(task)

        val body = app.armedReminder(taskSlot(task.id, 0))!!.body!!
        val hours = app.resources.getQuantityString(R.plurals.nTaskReminderPrefixHours, 2, 2)
        assertEquals(app.getString(R.string.taskReminderBody, hours, "Call mum") + "\nAsk about the trip", body)
    }

    @Test
    fun withoutReminders_aTimedTaskRingsAtItsDueTime() {
        val due = Fixtures.inHours(2)
        val task = Fixtures.task(title = "Bins", dueDate = due)

        scheduler().scheduleTaskReminders(task)

        val reminder = app.armedReminder(taskSlot(task.id, 0))!!
        assertEquals(due, reminder.triggerAt)
        assertEquals(app.getString(R.string.taskReminderBodyExact, "Bins"), reminder.body)
    }

    @Test
    fun withoutReminders_anAllDayTaskRingsAtTheDayReminderTime() {
        val zone = ZoneId.systemDefault()
        val task = Fixtures.task(dueDate = Fixtures.startOfDay(1), hasDueTime = false)

        scheduler().scheduleTaskReminders(task)

        val expected = LocalDate.now(clock).plusDays(1).atTime(Due.DATE_ONLY_REMINDER_TIME).atZone(zone).toInstant()
        assertEquals(expected, app.armedReminder(taskSlot(task.id, 0))!!.triggerAt)
    }

    @Test
    fun aTaskWithNothingAhead_armsNothing() {
        val noDue = Fixtures.task()
        val overdue = Fixtures.task(dueDate = Fixtures.inHours(-2))
        val done = Fixtures.task(dueDate = Fixtures.inHours(2), reminders = listOf(Fixtures.inHours(1)), status = TaskStatus.DONE)

        listOf(noDue, overdue, done).forEach { scheduler().scheduleTaskReminders(it) }

        val ids = app.armedReminderIds()
        listOf(noDue, overdue, done).forEach { assertTrue(taskSlot(it.id, 0) !in ids) }
    }

    @Test
    fun atMostElevenRemindersAreArmed() {
        val reminders = (1L..15L).map { Fixtures.inMinutes(it * 10) }
        val task = Fixtures.task(dueDate = Fixtures.inDays(1), reminders = reminders)

        scheduler().scheduleTaskReminders(task)

        val ids = app.armedReminderIds()
        assertTrue((0..10).all { taskSlot(task.id, it) in ids })
        assertTrue(taskSlot(task.id, 11) !in ids)
    }

    @Test
    fun savingCompletingAndDeletingATask_throughTheViewModel_keepItsAlarmsInStep() {
        val vm = viewModels.get<TaskViewModel>()
        val reminder = Fixtures.inHours(1)
        val task = Fixtures.task(dueDate = Fixtures.inHours(3), reminders = listOf(reminder))
        val first = taskSlot(task.id, 0)

        vm.addTask(task, emptyList())
        idle()
        assertTrue("saving arms the reminder", app.armedReminder(first)?.triggerAt == reminder)

        val moved = Fixtures.inHours(2)
        vm.updateTask(task.copy(reminders = listOf(moved)))
        idle()
        assertTrue("editing moves it", app.armedReminder(first)?.triggerAt == moved)

        vm.toggleTaskCompletion(task.copy(reminders = listOf(moved)))
        idle()
        assertTrue("checking it off cancels it", app.armedReminder(first) == null)

        vm.toggleTaskCompletion(task.copy(reminders = listOf(moved), status = TaskStatus.DONE))
        idle()
        assertTrue("unchecking brings it back", app.armedReminder(first)?.triggerAt == moved)

        val open = task.copy(reminders = listOf(moved))
        vm.setStatus(open, TaskStatus.WONT_DO)
        idle()
        assertTrue("closing it as Won't do cancels it", app.armedReminder(first) == null)
        assertTrue(
            "a Won't do task can't be completed from a notification",
            !drive { CompletionActions(appRule.container.reminders, appRule.container.clock).completeTask(appRule.container.taskRepository, task.id) },
        )

        // The snackbar's Undo writes the task back as it was.
        vm.updateTask(open)
        idle()
        assertTrue("undoing it brings it back", app.armedReminder(first)?.triggerAt == moved)

        vm.deleteTask(task)
        idle()
        assertTrue("deleting cancels it", app.armedReminder(first) == null)
    }

    @Test
    fun completingFromAWidgetOrFocus_cancelsTheReminders() {
        val task = Fixtures.task(dueDate = Fixtures.inHours(3), reminders = listOf(Fixtures.inHours(1)))
        val repository = appRule.container.taskRepository
        drive { repository.insertTask(task) }
        scheduler().scheduleTaskReminders(task)

        val completed = drive { CompletionActions(appRule.container.reminders, appRule.container.clock).completeTask(repository, task.id) }

        assertTrue(completed)
        assertNull(app.armedReminder(taskSlot(task.id, 0)))
        assertTrue(drive { repository.getTaskById(task.id)!!.isDone })
        assertTrue("a second completion changes nothing", !drive { CompletionActions(appRule.container.reminders, appRule.container.clock).completeTask(repository, task.id) })
    }

    @Test
    fun scheduleThenCancel_leavesNoAlarm_forTasksAndRecurringTasks() {
        val reminders = appRule.container.reminders
        val task = Fixtures.task(dueDate = Fixtures.inHours(5), reminders = listOf(Fixtures.inHours(1), Fixtures.inHours(2)))
        val recurring = Fixtures.recurring(dueDate = Fixtures.inHours(5))
        drive {
            reminders.scheduleTask(task)
            reminders.scheduleRecurring(recurring)
        }
        assertEquals(3, app.armedReminders().size)

        drive {
            reminders.cancelTask(task.id)
            reminders.cancelRecurring(recurring.id)
        }

        assertTrue(app.armedReminders().isEmpty())
    }

    @Test
    fun recurringTask_remindsOnlyForTheNextRound_atEachOffset() {
        val due = Fixtures.inHours(4)
        val task = Fixtures.recurring(dueDate = due, reminderOffsetsMinutes = listOf(60, 0, 60, 120))

        scheduler().scheduleRecurringTaskReminders(task)

        val armed = (0..3).mapNotNull { app.armedReminder(recurringSlot(task.id, it))?.triggerAt }
        assertEquals(
            "offsets are de-duplicated and sorted",
            listOf(due, due.minus(60, ChronoUnit.MINUTES), due.minus(120, ChronoUnit.MINUTES)),
            armed,
        )
    }

    @Test
    fun recurringTask_withoutOffsets_ringsAtTheDueTime_andAllDayAtTheDayReminderTime() {
        val due = Fixtures.inHours(2)
        val timed = Fixtures.recurring(dueDate = due)
        val zone = ZoneId.systemDefault()
        val allDay = Fixtures.recurring(dueDate = Fixtures.startOfDay(2), hasDueTime = false)

        scheduler().scheduleRecurringTaskReminders(timed)
        scheduler().scheduleRecurringTaskReminders(allDay)

        assertEquals(due, app.armedReminder(recurringSlot(timed.id, 0))!!.triggerAt)
        assertEquals(
            LocalDate.now(clock).plusDays(2).atTime(Due.DATE_ONLY_REMINDER_TIME).atZone(zone).toInstant(),
            app.armedReminder(recurringSlot(allDay.id, 0))!!.triggerAt,
        )
    }

    @Test
    fun completingOrSkippingARound_movesTheReminderToTheNextRound() {
        val vm = viewModels.get<RecurringTaskViewModel>()
        val task = Fixtures.recurring(dueDate = Fixtures.inHours(1))
        val slot = recurringSlot(task.id, 0)
        vm.addTask(task)
        idle()
        assertTrue(app.armedReminder(slot)?.triggerAt == task.dueDate)

        vm.completeOccurrence(task)
        val afterComplete = stored(task.id)
        assertEquals(RecurrenceUtils.nextDueDate(task, clock.instant()), afterComplete.dueDate)
        idle()
        assertTrue(app.armedReminder(slot)?.triggerAt == afterComplete.dueDate)

        vm.completeOccurrence(afterComplete, OccurrenceStatus.SKIPPED)
        val afterSkip = stored(task.id)
        assertTrue(afterSkip.dueDate.isAfter(afterComplete.dueDate))
        idle()
        assertTrue(app.armedReminder(slot)?.triggerAt == afterSkip.dueDate)

        vm.deleteTask(afterSkip)
        idle()
        assertTrue(app.armedReminder(slot) == null)
    }

    @Test
    fun undoingACompletion_putsTheReminderBack() {
        val vm = viewModels.get<RecurringTaskViewModel>()
        val task = Fixtures.recurring(dueDate = Fixtures.inHours(1))
        val slot = recurringSlot(task.id, 0)
        vm.addTask(task)
        idle()
        assertTrue(app.armedReminder(slot) != null)

        var undo: RecurringCompletionUndo? = null
        vm.completeOccurrence(task) { undo = it }
        idle()
        assertTrue(undo != null)
        vm.undoCompleteOccurrence(undo!!)

        idle()
        assertTrue(app.armedReminder(slot)?.triggerAt == task.dueDate)
        assertEquals(task.dueDate, stored(task.id).dueDate)
    }

    private fun stored(id: String): RecurringTaskEntity =
        drive { appRule.container.recurringTaskRepository.getTaskById(id) }!!
}
