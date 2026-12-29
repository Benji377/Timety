package io.github.benji377.timety.workflow

import android.app.Application
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.model.task.TaskStatus
import io.github.benji377.timety.services.CompletionActions
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.TestViewModels
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.get
import io.github.benji377.timety.testutil.idle
import io.github.benji377.timety.ui.viewmodel.RecurringTaskViewModel
import io.github.benji377.timety.ui.viewmodel.TaskViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Closing a one-off task unpins it for good; a recurring task stays pinned across rounds. */
@RunWith(AndroidJUnit4::class)
class PinningTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val application = context.applicationContext as Application
    private val pinnedAt by lazy { clock.instant().minus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MILLIS) }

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

    private fun pinnedTask() = TaskEntity(id = "t1", title = "Call the bank", createdAt = clock.instant(), pinnedAt = pinnedAt)

    private fun storedTask() = drive { container.taskRepository.getTaskById("t1") }!!

    @Test
    fun checkingAPinnedTask_unpinsIt_andUncheckingDoesNotPinItAgain() = drive {
        container.taskRepository.insertTask(pinnedTask())
        val taskViewModel = viewModels.get<TaskViewModel>()

        taskViewModel.toggleTaskCompletion(storedTask())
        idle()
        assertTrue(storedTask().isDone)
        assertNull("a done task has nothing to stay on top for", storedTask().pinnedAt)

        taskViewModel.toggleTaskCompletion(storedTask())
        idle()
        assertTrue(!storedTask().isDone)
        assertNull("reopening the task leaves it unpinned", storedTask().pinnedAt)
    }

    @Test
    fun closingAsWontDo_unpinsIt_untilUndone() = drive {
        val before = pinnedTask()
        container.taskRepository.insertTask(before)
        val taskViewModel = viewModels.get<TaskViewModel>()

        taskViewModel.setStatus(before, TaskStatus.WONT_DO)
        idle()
        assertEquals(TaskStatus.WONT_DO, storedTask().status)
        assertEquals(clock.instant(), storedTask().completedAt)
        assertNull(storedTask().pinnedAt)

        taskViewModel.updateTask(before)
        idle()
        assertEquals(before, storedTask())

        // Reopening it later, from the list or its page, leaves it unpinned like a done task.
        taskViewModel.setStatus(storedTask(), TaskStatus.WONT_DO)
        idle()
        taskViewModel.toggleTaskCompletion(storedTask())
        idle()
        assertTrue(storedTask().isOpen)
        assertNull(storedTask().completedAt)
        assertNull(storedTask().pinnedAt)
    }

    @Test
    fun undoingTheCheck_bringsThePinBack() = drive {
        val before = pinnedTask()
        container.taskRepository.insertTask(before)
        val taskViewModel = viewModels.get<TaskViewModel>()

        taskViewModel.toggleTaskCompletion(before)
        idle()
        assertTrue(storedTask().isDone)
        // The snackbar's Undo writes back the task as it was before the check.
        taskViewModel.updateTask(before)

        idle()
        assertTrue(!storedTask().isDone)
        assertEquals(pinnedAt, storedTask().pinnedAt)
    }

    @Test
    fun completingFromTheWidgetOrANotification_unpinsToo() = drive {
        container.taskRepository.insertTask(pinnedTask())

        CompletionActions(container.reminders, container.clock).completeTask(container.taskRepository, "t1")

        assertTrue(storedTask().isDone)
        assertNull(storedTask().pinnedAt)
    }

    @Test
    fun completingARoundOfAPinnedRecurringTask_keepsThePin() = drive {
        val due = clock.instant().truncatedTo(ChronoUnit.MILLIS)
        val task = RecurringTaskEntity(
            id = "r1",
            title = "Water the plants",
            dueDate = due,
            unit = RecurrenceUnit.WEEK,
            createdAt = clock.instant(),
            pinnedAt = pinnedAt,
        )
        container.recurringTaskRepository.insertTask(task)

        viewModels.get<RecurringTaskViewModel>().completeOccurrence(task)

        idle()
        assertTrue(drive { container.recurringTaskRepository.getTaskById("r1") }!!.dueDate != due)
        assertEquals(pinnedAt, container.recurringTaskRepository.getTaskById("r1")!!.pinnedAt)
    }

    @Test
    fun pinningAndUnpinning_onlyTouchesThePin() = drive {
        container.taskRepository.insertTask(pinnedTask().copy(pinnedAt = null))
        val taskViewModel = viewModels.get<TaskViewModel>()

        taskViewModel.setPinned("t1", true)
        idle()
        assertTrue(storedTask().pinnedAt != null)
        assertEquals("Call the bank", storedTask().title)

        taskViewModel.setPinned("t1", false)
        idle()
        assertTrue(storedTask().pinnedAt == null)
    }
}
