package io.github.benji377.timety.sweep

import io.github.benji377.timety.R
import io.github.benji377.timety.testutil.SampleData
import io.github.benji377.timety.data.model.task.OccurrenceStatus
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.ui.navigation.BottomNavItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/** The recurring task list and editor: complete, skip, history, repeat rule, window and reminders. */
class RecurringSweepTest : SweepTest() {
    private fun openList() {
        launch()
        openTab(BottomNavItem.Tasks)
        tapDesc(str(R.string.recurringTasksTitle))
        expect(SampleData.RECURRING)
    }

    private fun occurrences() = runBlocking {
        val task = container.recurringTaskRepository.allRecurringTasks.first().single { it.task.title == SampleData.RECURRING }
        task.log
    }

    @Test
    fun list_completeNow_logsAnOccurrence() {
        openList()
        tapDesc(str(R.string.recurringTaskCompleteNow))
        assertTrue(awaitTrue { occurrences().count { it.status == OccurrenceStatus.COMPLETED } == 2 })
    }

    @Test
    fun list_skip_logsASkippedOccurrence() {
        openList()
        tapDesc(str(R.string.recurringTaskSkipDescription))
        assertTrue(awaitTrue { occurrences().any { it.status == OccurrenceStatus.SKIPPED } })
    }

    @Test
    fun list_emptyState() {
        launch(seed = false)
        openTab(BottomNavItem.Tasks)
        tapDesc(str(R.string.recurringTasksTitle))
        expect(str(R.string.recurringTasksEmpty))
    }

    @Test
    fun detail_viewShowsHistory_andEditOpensEveryPicker() {
        openList()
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
        expect(str(R.string.recurringTaskMonthlyOnDay, java.time.LocalDate.now().dayOfMonth), "monthly asks which day")
        tap(str(R.string.recurringTaskWindowCustom))
        expect(str(R.string.recurringTaskWindowAmount), "a custom window asks how long before")

        tap(str(R.string.reminderFieldAdd))
        expect(str(R.string.reminderSheetEveryOccurrence), "the reminder sheet opens")
        dismiss()
    }

    @Test
    fun detail_newRecurringTask_needsATitle_thenSaves() {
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
        assertTrue(awaitTrue {
            runBlocking { container.recurringTaskRepository.allRecurringTasks.first() }.any { it.task.title == "Pay rent" }
        })
    }

    @Test
    fun detail_deleteAsksFirst() {
        openList()
        tap(SampleData.RECURRING)
        tapDesc(str(R.string.commonLabelDelete))
        expect(str(R.string.recurringTaskDeleteTitle))
        tap(str(R.string.commonLabelDelete))
        assertTrue(awaitTrue {
            runBlocking { container.recurringTaskRepository.allRecurringTasks.first() }.isEmpty()
        })
    }
}
