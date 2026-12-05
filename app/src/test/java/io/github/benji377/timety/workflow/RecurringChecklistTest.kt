package io.github.benji377.timety.workflow

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringOccurrenceEntity
import io.github.benji377.timety.data.model.task.RecurringSubtaskEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.services.CompletionActions
import kotlinx.coroutines.flow.first
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.TestApplicationRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * A recurring task's checklist: completing a round records how much was ticked, then unticks
 * everything for the next round; the undo data holds the ticks so they can be put back.
 */
@RunWith(AndroidJUnit4::class)
class RecurringChecklistTest {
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
            id = "recurring-c",
            title = "Clean the flat",
            dueDate = due,
            unit = RecurrenceUnit.WEEK,
            createdAt = due,
        )
    }
    private val subtasks by lazy {
        listOf("Kitchen", "Bathroom", "Floors").mapIndexed { index, title ->
            RecurringSubtaskEntity(id = "s$index", recurringTaskId = task.id, title = title, sortOrder = index)
        }
    }

    @Before
    fun setUp() {
        drive { repository.insertTask(task) }
    }


    private fun addChecklist(ticked: Int) = drive {
        subtasks.forEachIndexed { index, subtask ->
            repository.insertSubtask(subtask.copy(isCompleted = index < ticked))
        }
    }

    private fun complete() = drive {
        completion.completeRecurringOccurrence(repository, repository.getTaskById(task.id)!!)
    }

    private fun latestOccurrence(): RecurringOccurrenceEntity =
        drive { repository.observeTask(task.id).first() }!!.log.maxBy { it.id }

    private fun checklist(): List<RecurringSubtaskEntity> =
        drive { repository.observeTask(task.id).first() }!!.subtasks

    @Test
    fun completing_recordsTheTickedShare_andUnticksTheChecklist() {
        addChecklist(ticked = 2)

        complete()

        assertEquals(2, latestOccurrence().subtasksDone)
        assertEquals(3, latestOccurrence().subtasksTotal)
        assertTrue("the next round starts unticked", checklist().none { it.isCompleted })
    }

    @Test
    fun completingWithoutTicking_recordsNoneDone() {
        addChecklist(ticked = 0)

        complete()

        assertEquals(0, latestOccurrence().subtasksDone)
        assertEquals(3, latestOccurrence().subtasksTotal)
    }

    @Test
    fun withoutAChecklist_nothingIsRecorded() {
        complete()

        assertNull(latestOccurrence().subtasksDone)
        assertNull(latestOccurrence().subtasksTotal)
    }

    @Test
    fun theUndoData_holdsTheTicksFromBeforeTheReset() {
        addChecklist(ticked = 1)

        val undo = complete()!!
        drive { repository.updateSubtasks(undo.subtasksBefore) }

        assertEquals(listOf(true, false, false), checklist().map { it.isCompleted })
    }

    @Test
    fun theChecklist_comesBackInItsOwnOrder() {
        drive { subtasks.reversed().forEach { repository.insertSubtask(it) } }

        assertEquals(listOf("Kitchen", "Bathroom", "Floors"), checklist().map { it.title })
    }

    @Test
    fun deletingTheTask_deletesItsChecklist() {
        addChecklist(ticked = 0)

        drive { repository.deleteTask(task) }

        assertTrue(drive { repository.getSubtasks(task.id) }.isEmpty())
    }
}
