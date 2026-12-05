package io.github.benji377.timety.workflow

import android.app.Application
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.testutil.TestViewModels
import io.github.benji377.timety.testutil.get
import io.github.benji377.timety.ui.viewmodel.RecurringTaskViewModel
import io.github.benji377.timety.util.task.RecurrenceUtils
import io.github.benji377.timety.util.task.RecurringStatus
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.value
import io.github.benji377.timety.testutil.TestApplicationRule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Completing a recurring task has to do three things at once: log an occurrence, roll the due date
 * forward, and leave the data the task widget reads in a state where the task is no longer due
 * today.
 */
@RunWith(AndroidJUnit4::class)
class RecurringTaskCompletionTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val application = context.applicationContext as Application
    private val zone: ZoneId = ZoneId.systemDefault()

    @get:Rule
    val appRule = TestApplicationRule()
    private val clock get() = appRule.container.clock

    private val container get() = appRule.container
    private lateinit var viewModels: TestViewModels

    @Before
    fun setUp() {
        viewModels = TestViewModels(application, container)
    }

    @After
    fun tearDown() {
        viewModels.clear()
    }

    @Test
    fun completingAnOccurrence_logsIt_advancesTheDueDate_andClearsItFromToday() {
        val dueToday = LocalDate.now(clock).atStartOfDay(zone).plusHours(9).toInstant()
        val task = RecurringTaskEntity(
            id = "recurring-1",
            title = "Water the plants",
            dueDate = dueToday,
            unit = RecurrenceUnit.WEEK,
            interval = 1,
            createdAt = clock.instant(),
        )
        drive { container.recurringTaskRepository.insertTask(task) }

        assertEquals(
            "precondition: the task should start out due today",
            RecurringStatus.DUE_TODAY,
            RecurrenceUtils.statusOf(task, dueToday.minusSeconds(60), 7, zone),
        )

        viewModels.get<RecurringTaskViewModel>().completeOccurrence(task)

        val stored = drive { container.recurringTaskRepository.getTaskById(task.id) }!!
        assertEquals(
            "the new due date should be the next weekly occurrence",
            RecurrenceUtils.nextDueDate(task, dueToday),
            stored.dueDate,
        )
        assertNotEquals(
            "after completing today's occurrence the task must not still read as due today",
            RecurringStatus.DUE_TODAY,
            RecurrenceUtils.statusOf(stored, clock.instant(), 7, zone),
        )
        assertEquals(
            "completing should log exactly one occurrence",
            1,
            container.recurringTaskRepository.allRecurringTasks.value().single().log.size,
        )
    }
}
