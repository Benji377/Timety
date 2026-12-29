package io.github.benji377.timety.sweep

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.focus.DailyFocusTarget
import io.github.benji377.timety.data.model.task.TaskStatus
import io.github.benji377.timety.data.model.task.TaskWithSubtasks
import io.github.benji377.timety.testutil.SampleData
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.ui.navigation.BottomNavItem
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Walks 2 to 4: Home, the task list and the task editor. */
class HomeAndTasksSweepTest : SweepTest() {
    @Test
    fun home_sectionsLinksFocusCardAndGreeting() {
        drive {
            container.settingsRepository.saveDailyGoalMins(30)
            container.settingsRepository.saveDailyGoalWeekdays(DailyFocusTarget.ALL_WEEKDAYS)
        }
        launch()

        expect(str(R.string.homeSectionTasksDue, 3), "the due accordion counts overdue, today and the recurring task")
        expect(SampleData.TASK_OVERDUE)
        expect(SampleData.RECURRING)
        tap(str(R.string.homeSectionHabitsDue, 4))
        expect(SampleData.HABIT, "the habits accordion opens")
        expect(SampleData.STACK.uppercase(), "the stack shows as a group")
        tap(str(R.string.homeSectionTasksUpcoming, 1))
        expect(SampleData.TASK_UPCOMING, "the upcoming accordion opens")

        tapDesc(str(R.string.commonTooltipCalendar))
        expect(str(R.string.calendarTitle))
        pressBack()
        tapDesc(str(R.string.commonTooltipStats))
        expect(str(R.string.statsTitle))
        pressBack()
        tapDesc(str(R.string.commonLabelAdd))
        expect(str(R.string.taskDetailsTitleNew), "quick add opens a new task")
        pressBack()

        tap("/ 30 m", substring = true)
        expectDesc(str(R.string.focusActionStart), "the daily focus card opens Focus")

        openTab(BottomNavItem.Home)
        tapClickLabel(str(R.string.userEditNameTitle))
        expect(str(R.string.settingsLabelName), "tapping the greeting opens the name setting")
    }

    @Test
    fun taskList_sectionsSortTagFilterCheckOffAndSearch() {
        launch()
        openTab(BottomNavItem.Tasks)

        expect(str(R.string.taskListSectionOverdue), substring = true)
        expect(str(R.string.taskListSectionToday), substring = true)
        expect(str(R.string.taskListSectionUpcoming), substring = true)
        tap(str(R.string.taskListSectionDone), substring = true)
        expect(SampleData.TASK_DONE, "the done section opens")

        tapDesc(str(R.string.taskListTooltipSort))
        expect(str(R.string.taskListSortAlphabetical), "the sort menu opens")
        tap(str(R.string.taskListSortPriority))

        // The filter chip, not a task tile that shows the same tag.
        val tagChip = compose.onAllNodes(hasText(SampleData.TAG) and isSelectable()).onFirst()
        tagChip.performClick()
        expect(SampleData.TASK_TODAY)
        expectGone(SampleData.TASK_OVERDUE)
        expectGone(SampleData.TASK_UPCOMING)
        tagChip.performClick()
        expect(SampleData.TASK_OVERDUE, "clearing the tag filter brings the rest back")

        checkOff(SampleData.TASK_OVERDUE)
        expect(str(R.string.taskFocusLogTitle), "checking a task off offers to log focus")
        tap(str(R.string.taskFocusLogSkip))
        assertTrue(taskTitled(SampleData.TASK_OVERDUE)!!.task.isDone)

        typeInto(str(R.string.taskListSearchHint), "groceries")
        expect(SampleData.TASK_TODAY)
        expectGone(SampleData.TASK_UPCOMING)
        typeInto("groceries", "zzz")
        expect(str(R.string.taskListFilterNoMatch), "a search without results says so")
    }

    @Test
    fun wontDo_fromThePageWithUndo_fromTheDeletePopUp_thenReopenedFromDone() {
        launch()
        openTab(BottomNavItem.Tasks)
        tap(SampleData.TASK_UPCOMING)
        tap(str(R.string.taskWontDo))
        expect(str(R.string.taskWontDoSnackbar, SampleData.TASK_UPCOMING), "closing it offers Undo")
        assertEquals(TaskStatus.WONT_DO, taskTitled(SampleData.TASK_UPCOMING)!!.task.status)
        expect(str(R.string.taskReopen), "the page says it's closed")
        tap(str(R.string.commonLabelUndo))
        assertTrue(taskTitled(SampleData.TASK_UPCOMING)!!.task.isOpen)
        pressBack()

        tap(SampleData.TASK_TODAY)
        tapDesc(str(R.string.commonLabelDelete))
        tap(str(R.string.taskWontDoInstead))
        assertEquals("the task is kept", TaskStatus.WONT_DO, taskTitled(SampleData.TASK_TODAY)!!.task.status)
        expect(str(R.string.taskReopen))
        pressBack()

        tap(str(R.string.taskListSectionDone), substring = true)
        tapDesc(str(R.string.taskReopenDescription, SampleData.TASK_TODAY))
        assertTrue("its mark in Done reopens it", taskTitled(SampleData.TASK_TODAY)!!.task.isOpen)
    }

    @Test
    fun taskDetail_titleRequiredDeleteEveryPickerAndLocation() {
        launch()
        tapDesc(str(R.string.commonLabelAdd))
        expect(str(R.string.taskDetailsTitleNew))
        tapDesc(str(R.string.commonLabelSave))
        expect(str(R.string.taskDetailsSnackbarTitleRequired), "saving without a title is refused")
        typeInto(str(R.string.taskDetailsLabelTitle), "Pack bags")
        typeInto(str(R.string.taskDetailsLabelSubtaskHint), "Socks")
        tapDesc(str(R.string.commonLabelAdd))
        tapDesc(str(R.string.commonLabelSave))
        assertEquals(listOf("Socks"), taskTitled("Pack bags")!!.subtasks.map { it.title })

        openTab(BottomNavItem.Tasks)
        tap(SampleData.TASK_OVERDUE)
        tapDesc(str(R.string.commonLabelDelete))
        expect(str(R.string.taskDeleteTitle), "deleting asks first")
        tap(str(R.string.commonLabelDelete))
        assertNull(taskTitled(SampleData.TASK_OVERDUE))

        tap(SampleData.TASK_TODAY)
        expect(str(R.string.taskDetailsTitleDetails), "a task opens in view mode")
        expect("For the week")
        expect(SampleData.SUBTASK)
        expect(SampleData.TAG)

        tapDesc(str(R.string.commonLabelEdit))
        expect(str(R.string.taskDetailsTitleEdit))
        tap(str(R.string.taskDetailsLabelDueDate))
        expectPicker("the due date picker")
        cancel()
        tap(str(R.string.taskDetailsLabelDueTime))
        expectPicker("the due time picker")
        cancel()
        tap(str(R.string.reminderFieldLabel))
        expect(str(R.string.taskDetailsReminderOptionCustom), "the reminder sheet opens")
        tap(str(R.string.taskDetailsReminderOptionCustom))
        expectPicker("the custom reminder picker")
        cancel()
        if (exists(str(R.string.commonLabelClose))) tap(str(R.string.commonLabelClose))
        tapDesc(str(R.string.tagPickerChoose))
        expect(str(R.string.focusTagsLabelAdd), "the tag picker opens")
        dismiss()

        tapDesc(str(R.string.locationPickerTitle))
        expect(str(R.string.locationPickerStartTyping), "the location picker opens")
        typeInto(str(R.string.locationPickerHint), "Bolzano")
        // The search waits for typing to pause.
        compose.mainClock.advanceTimeBy(LOCATION_DEBOUNCE_MS)
        expect(STUB_PLACE, "the search lists what the server found")
        tap(STUB_PLACE)
        expect(str(R.string.taskDetailsTitleEdit), "picking a place returns to the task")
        expect(STUB_PLACE, "the task shows the picked place", substring = true)
    }

    private fun taskTitled(title: String): TaskWithSubtasks? =
        drive { container.taskRepository.allTasks.first() }.firstOrNull { it.task.title == title }

    private companion object {
        const val LOCATION_DEBOUNCE_MS = 1_000L
    }
}
