package io.github.benji377.timety.workflow

import android.app.Application
import io.github.benji377.timety.data.model.task.RecurringPauseEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.services.NotificationService
import io.github.benji377.timety.testutil.Fixtures
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.TestViewModels
import io.github.benji377.timety.testutil.armedReminder
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.get
import io.github.benji377.timety.testutil.idle
import io.github.benji377.timety.ui.viewmodel.HabitViewModel
import io.github.benji377.timety.ui.viewmodel.RecurringTaskViewModel
import io.github.benji377.timety.util.task.RecurrenceUtils
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Ending, pausing and archiving recurring tasks (#357), and archiving habits: what comes due,
 * what is logged, and which reminders the system holds.
 */
@RunWith(RobolectricTestRunner::class)
class RecurringEndPauseArchiveTest {
    @get:Rule
    val appRule = TestApplicationRule(realReminders = true)
    private val clock get() = appRule.container.clock
    private val app get() = appRule.app
    private val repository get() = appRule.container.recurringTaskRepository
    private val zone = ZoneId.systemDefault()
    private lateinit var viewModels: TestViewModels
    private val vm get() = viewModels.get<RecurringTaskViewModel>()

    @Before
    fun setUp() {
        viewModels = TestViewModels(app as Application, appRule.container)
    }

    @After
    fun tearDown() = viewModels.clear()

    private val today: LocalDate get() = LocalDate.now(clock)

    private fun stored(id: String): RecurringTaskEntity = drive { repository.getTaskById(id) }!!

    private fun ring(id: String): Instant? =
        app.armedReminder(NotificationService.recurringTaskReminderBaseId(id))?.triggerAt

    private fun dayOf(instant: Instant): LocalDate = instant.atZone(zone).toLocalDate()

    @Test
    fun theLastRound_endsAndArchivesTheTask_andRestoringStartsItAgain() {
        val task = Fixtures.recurring(dueDate = Fixtures.inHours(1)).copy(endDay = today)
        vm.addTask(task)
        idle()
        assertEquals(task.dueDate, ring(task.id))

        vm.completeOccurrence(task)
        idle()
        val ended = stored(task.id)
        assertTrue(ended.isEnded(zone))
        assertTrue(ended.isArchived(zone))
        assertNull("ended, not archived by hand", ended.archivedAt)
        assertNull(ring(task.id))

        vm.restore(task.id)
        idle()
        val back = stored(task.id)
        assertNull(back.endDay)
        assertFalse(back.isArchived(zone))
        assertEquals(ended.dueDate, back.dueDate)
        assertEquals(back.dueDate, ring(task.id))
    }

    @Test
    fun aDatedPause_movesTheRoundPastIt_withoutLoggingASkip_andEndingItPutsTheRoundBack() {
        val task = Fixtures.recurring(dueDate = Fixtures.inDays(1))
        vm.addTask(task)
        idle()
        val pause = RecurringPauseEntity("p", task.id, today.plusDays(1), today.plusDays(3))

        vm.savePause(pause)
        idle()
        val moved = stored(task.id)
        assertEquals(today.plusDays(4), dayOf(moved.dueDate))
        assertEquals(moved.dueDate, ring(task.id))
        assertTrue(drive { repository.observeTask(task.id).first() }!!.log.isEmpty())

        // It hadn't started yet, so ending it removes it.
        vm.endPause(pause)
        idle()
        assertEquals(task.dueDate, stored(task.id).dueDate)
        assertEquals(task.dueDate, ring(task.id))
        assertTrue(drive { repository.getAllPauses() }.isEmpty())
    }

    @Test
    fun aPauseOfEveryTaskWithoutAnEnd_holdsTheRound_hidesIt_andStopsItsReminders() {
        val task = Fixtures.recurring(dueDate = Fixtures.inHours(1))
        vm.addTask(task)
        idle()
        val pause = RecurringPauseEntity("all", null, today, null)

        vm.savePause(pause)
        idle()
        val held = stored(task.id)
        val pauses = drive { repository.getAllPauses() }
        assertEquals(task.dueDate, held.dueDate)
        assertFalse(RecurrenceUtils.isActiveOn(held, pauses, today, zone))
        assertFalse(RecurrenceUtils.showsDue(held, pauses, zone))
        assertNull(ring(task.id))

        vm.endPause(pause)
        idle()
        assertEquals(task.dueDate, ring(task.id))
    }

    @Test
    fun archiving_unpinsAndSilencesTheTask_andRestoringMovesAMissedRoundOn() {
        val task = Fixtures.recurring(dueDate = Fixtures.inHours(-30)).copy(pinnedAt = clock.instant())
        vm.addTask(task)
        idle()

        vm.archive(task.id)
        idle()
        val archived = stored(task.id)
        assertNotNull(archived.archivedAt)
        assertNull(archived.pinnedAt)
        assertTrue(archived.isArchived(zone))
        assertNull(ring(task.id))

        vm.restore(task.id)
        idle()
        val back = stored(task.id)
        assertNull(back.archivedAt)
        assertTrue("not overdue once back", back.dueDate.isAfter(clock.instant()))
        assertEquals(back.dueDate, ring(task.id))
    }

    @Test
    fun archivingAStackedHabit_takesItOutOfItsStack_silencesIt_andBlocksCheckIns() {
        val habits = appRule.container.habitRepository
        val time = LocalTime.now(clock).plusHours(1).truncatedTo(ChronoUnit.MINUTES)
        val water = Fixtures.habit(
            name = "Water",
            stackName = "Morning",
            stackOrder = 0,
            reminderMinutes = listOf(Fixtures.minuteOfDay(time)),
        )
        val stretch = Fixtures.habit(name = "Stretch", stackName = "Morning", stackOrder = 1)
        drive {
            habits.insertHabit(water)
            habits.insertHabit(stretch)
            appRule.container.reminders.refreshHabit(water.id)
        }
        val reminderId = NotificationService.habitReminderId(water.id)
        assertNotNull(app.armedReminder(reminderId))
        val habitVm = viewModels.get<HabitViewModel>()

        habitVm.archive(water.id)
        idle()
        val archived = drive { habits.getHabitById(water.id) }!!
        assertNotNull(archived.archivedAt)
        assertNull(archived.stackName)
        assertEquals("Morning", drive { habits.getHabitById(stretch.id) }!!.stackName)
        assertNull(app.armedReminder(reminderId))
        assertNull(drive { habits.tapCheckIn(water.id, clock.instant()) })

        habitVm.restore(water.id)
        idle()
        val back = drive { habits.getHabitById(water.id) }!!
        assertNull(back.archivedAt)
        assertNull("restored on its own, out of the stack", back.stackName)
        assertNotNull(app.armedReminder(reminderId))
    }
}
