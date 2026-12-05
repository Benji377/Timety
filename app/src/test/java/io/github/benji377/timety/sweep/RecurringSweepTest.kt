package io.github.benji377.timety.sweep

import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.task.OccurrenceStatus
import io.github.benji377.timety.data.model.task.RecurringTaskWithOccurrences
import io.github.benji377.timety.testutil.SampleData
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.ui.navigation.BottomNavItem
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Walks 9 and 10: the recurring task list and editor. */
class RecurringSweepTest : SweepTest() {
    private fun openList() {
        launch()
        openTab(BottomNavItem.Tasks)
        tapDesc(str(R.string.recurringTasksTitle))
        expect(SampleData.RECURRING)
    }

    private fun recurring(): List<RecurringTaskWithOccurrences> =
        drive { container.recurringTaskRepository.allRecurringTasks.first() }

    private fun statuses() = recurring().single { it.task.title == SampleData.RECURRING }.log.map { it.status }

    @Test
    fun recurringList_completeThenSkip() {
        openList()
        tapDesc(str(R.string.recurringTaskCompleteNow))
        assertEquals(2, statuses().count { it == OccurrenceStatus.COMPLETED })
        tapDesc(str(R.string.recurringTaskSkipDescription))
        assertTrue(OccurrenceStatus.SKIPPED in statuses())
    }

    @Test
    fun recurringDetail_requiredFieldsDeleteHistoryAndEveryPicker() {
        openList()
        tapDesc(str(R.string.commonLabelAdd))
        expect(str(R.string.recurringTaskTitleNew))
        tapDesc(str(R.string.commonLabelSave))
        expect(str(R.string.taskDetailsSnackbarTitleRequired), "saving without a title is refused")
        typeInto(str(R.string.taskDetailsLabelTitle), "Pay rent")
        tapDesc(str(R.string.commonLabelSave))
        expect(str(R.string.recurringTaskSnackbarDueRequired), "saving without a due date is refused")
        tapDesc(str(R.string.recurringTaskLabelNextDue), substring = true)
        tap(str(R.string.commonLabelConfirm))
        tapDesc(str(R.string.commonLabelSave))
        assertTrue(recurring().any { it.task.title == "Pay rent" })

        tap("Pay rent")
        tapDesc(str(R.string.commonLabelDelete))
        expect(str(R.string.recurringTaskDeleteTitle), "deleting asks first")
        tap(str(R.string.commonLabelDelete))
        assertTrue(recurring().none { it.task.title == "Pay rent" })

        tap(SampleData.RECURRING)
        expect(str(R.string.recurringTaskTitleView))
        expect(str(R.string.recurringTaskHistoryTitle).uppercase(), "the history section shows")
        tap(str(R.string.recurringTaskHistoryAddPast))
        expectPicker("the past occurrence picker")
        cancel()

        tapDesc(str(R.string.commonLabelEdit))
        expect(str(R.string.recurringTaskTitleEdit))
        tapDesc(str(R.string.recurringTaskLabelNextDue), substring = true)
        expectPicker("the next due date picker")
        cancel()
        tapDesc(str(R.string.taskDetailsLabelDueTime))
        expectPicker("the due time picker")
        cancel()
        tap(str(R.string.recurrenceMonthly))
        expect(str(R.string.recurringTaskMonthlyOnDay, LocalDate.now(container.clock).dayOfMonth), "monthly asks which day")
        tap(str(R.string.recurringTaskWindowCustom))
        expect(str(R.string.recurringTaskWindowAmount), "a custom window asks how long before")
        tap(str(R.string.reminderFieldAdd))
        expect(str(R.string.reminderSheetEveryOccurrence), "the reminder sheet opens")
        dismiss()
    }
}
