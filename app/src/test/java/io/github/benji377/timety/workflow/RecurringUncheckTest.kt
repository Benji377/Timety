package io.github.benji377.timety.workflow

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringOccurrenceEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.services.CompletionActions
import io.github.benji377.timety.util.task.RecurrenceUtils
import kotlinx.coroutines.flow.first
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.TestApplicationRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Completing and unchecking a recurring task: a repeated tap must not log twice, and unchecking may
 * only move the due date back when nothing has moved it since.
 */
@RunWith(AndroidJUnit4::class)
class RecurringUncheckTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    @get:Rule
    val appRule = TestApplicationRule()
    private val clock get() = appRule.container.clock

    private val container get() = appRule.container
    private val repository get() = container.recurringTaskRepository
    private val completion get() = CompletionActions(container.reminders, container.widgets, container.clock)

    private val due by lazy { clock.instant().truncatedTo(ChronoUnit.MINUTES).minus(1, ChronoUnit.HOURS) }
    private val task by lazy {
        RecurringTaskEntity(
            id = "recurring-u",
            title = "Water the plants",
            dueDate = due,
            unit = RecurrenceUnit.DAY,
            createdAt = due,
        )
    }

    @Before
    fun setUp() {
        drive { repository.insertTask(task) }
    }


    private fun stored(): RecurringTaskEntity = drive { repository.getTaskById(task.id) }!!

    private fun occurrences(): List<RecurringOccurrenceEntity> =
        drive { repository.observeTask(task.id).first() }!!.log.sortedBy { it.id }

    private fun complete(snapshot: RecurringTaskEntity) =
        drive { completion.completeRecurringOccurrence(repository, snapshot) }

    private fun uncheck(occurrence: RecurringOccurrenceEntity) =
        drive { completion.uncheckRecurringOccurrence(repository, occurrence) }

    @Test
    fun aSecondTapWithTheSameSnapshot_isIgnored() {
        assertNotNull(complete(task))
        assertNull("the due date already moved", complete(task))
        assertEquals(1, occurrences().size)
    }

    @Test
    fun uncheckingTheLatestCompletion_restoresTheDueDate() {
        complete(task)
        uncheck(occurrences().single())
        assertEquals(due, stored().dueDate)
        assertEquals(0, occurrences().size)
    }

    @Test
    fun uncheckingAnOlderCompletion_onlyRemovesTheEntry() {
        complete(task)
        complete(stored())
        val afterSecond = stored().dueDate
        uncheck(occurrences().first())
        assertEquals(afterSecond, stored().dueDate)
        assertEquals(1, occurrences().size)
    }

    @Test
    fun uncheckingAfterAnEdit_keepsTheEditedDueDate() {
        complete(task)
        val edited = stored().copy(dueDate = due.plus(5, ChronoUnit.DAYS))
        drive { repository.updateTask(edited) }
        uncheck(occurrences().single())
        assertEquals(edited.dueDate, stored().dueDate)
        assertEquals(0, occurrences().size)
    }

    @Test
    fun uncheckingABackdatedEntry_leavesTheDueDate() {
        drive {
            repository.insertOccurrence(
                RecurringOccurrenceEntity(recurringTaskId = task.id, completedAt = due.minus(2, ChronoUnit.DAYS))
            )
        }
        uncheck(occurrences().single())
        assertEquals(due, stored().dueDate)
        assertEquals(0, occurrences().size)
    }

    @Test
    fun uncheckingTwice_changesNothingTheSecondTime() {
        complete(task)
        val occurrence = occurrences().single()
        uncheck(occurrence)
        uncheck(occurrence)
        assertEquals(due, stored().dueDate)
    }

    @Test
    fun uncheckingACompletionThatAutoSkipped_stillRestoresTheDueDate() {
        // Daily, due 23 hours ago: the next round is an hour away, so completing passes over it.
        val lateDaily = task.copy(dueDate = clock.instant().truncatedTo(ChronoUnit.MINUTES).minus(23, ChronoUnit.HOURS))
        drive { repository.updateTask(lateDaily) }
        val plainNext = RecurrenceUtils.nextDueDate(lateDaily, clock.instant())

        drive { completion.completeRecurringOccurrence(repository, lateDaily, autoSkip = Duration.ofHours(24)) }
        assertEquals("the near round was passed over", plainNext.plus(1, ChronoUnit.DAYS), stored().dueDate)

        uncheck(occurrences().single())
        assertEquals(lateDaily.dueDate, stored().dueDate)
    }
}

