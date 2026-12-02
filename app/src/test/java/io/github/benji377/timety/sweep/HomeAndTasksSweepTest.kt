package io.github.benji377.timety.sweep

import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.hasText
import io.github.benji377.timety.R
import io.github.benji377.timety.testutil.SampleData
import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.ui.components.mood.labelRes
import io.github.benji377.timety.ui.navigation.BottomNavItem
import io.github.benji377.timety.util.datetime.AppDateUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Home, the task list and the task editor: every section, menu, picker and dialog opens. */
class HomeAndTasksSweepTest : SweepTest() {
    @Test
    fun home_showsEverySection_andItsTopBarLinks() {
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
    }

    @Test
    fun home_moodCardLogsTheMood_andTheFocusCardOpensFocus() {
        runBlocking {
            container.settingsRepository.saveMoodFrequency(MoodFrequency.SET_TIMES)
            container.settingsRepository.addMoodTime(0)
            container.settingsRepository.saveDailyGoalMins(30)
            container.settingsRepository.saveDailyGoalWeekdays((1..7).toSet())
        }
        launch()

        tap(str(DayRating.GREAT.labelRes))
        val today = AppDateUtils.dayKey(LocalDate.now())
        assertTrue(awaitTrue { runBlocking { container.moodCheckInRepository.getForDay(today) }.isNotEmpty() })
        assertEquals(DayRating.GREAT.value, runBlocking { container.moodCheckInRepository.getForDay(today) }.single().rating)

        tap("/ 30 m", substring = true)
        expectDesc(str(R.string.focusActionStart), "the daily focus card opens Focus")
    }

    @Test
    fun home_greetingOpensTheNameSetting() {
        launch()
        tapClickLabel(str(R.string.userEditNameTitle))
        expect(str(R.string.settingsLabelName), "tapping the greeting opens the name setting")
    }

    @Test
    fun home_withNothingToDo_saysSo() {
        launch(seed = false)
        expect(str(R.string.homeDailyGoalDone))
    }

    @Test
    fun taskList_searchSortAndSections() {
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

        typeInto(str(R.string.taskListSearchHint), "groceries")
        expect(SampleData.TASK_TODAY)
        expectGone(SampleData.TASK_OVERDUE)
        typeInto("groceries", "zzz")
        expect(str(R.string.taskListFilterNoMatch), "a search without results says so")
    }

    @Test
    fun taskList_tagFilter_narrowsTheList() {
        launch()
        openTab(BottomNavItem.Tasks)

        // The filter chip, not a task tile that shows the same tag.
        compose.onAllNodes(hasText(SampleData.TAG) and isSelectable()).onFirst().performClick()
        expect(SampleData.TASK_TODAY)
        expectGone(SampleData.TASK_OVERDUE)
        expectGone(SampleData.TASK_UPCOMING)
    }

    @Test
    fun taskList_emptyState() {
        launch(seed = false)
        openTab(BottomNavItem.Tasks)
        expect(str(R.string.taskListEmpty))
    }

    @Test
    fun taskDetail_viewModeShowsTheTask_andEditModeOpensEveryPicker() {
        launch()
        openTab(BottomNavItem.Tasks)
        tap(SampleData.TASK_TODAY)
        expect(str(R.string.taskDetailsTitleDetails), "a task opens in view mode")
        expect("For the week")
        expect(SampleData.SUBTASK)
        expect(SampleData.TAG)

        tapDesc(str(R.string.commonLabelEdit))
        expect(str(R.string.taskDetailsTitleEdit))

        tapDesc(str(R.string.taskDetailsLabelDueDate))
        expectPicker("the due date picker")
        cancel()
        tapDesc(str(R.string.taskDetailsLabelDueTime))
        expectPicker("the due time picker")
        cancel()

        tapDesc(str(R.string.reminderFieldLabel))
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
        pressBack()
    }

    @Test
    fun taskDetail_deleteAsksFirst_thenDeletes() {
        launch()
        openTab(BottomNavItem.Tasks)
        tap(SampleData.TASK_OVERDUE)
        tapDesc(str(R.string.commonLabelDelete))
        expect(str(R.string.taskDeleteTitle), "deleting asks first")
        tap(str(R.string.commonLabelDelete))

        assertTrue(awaitTrue { taskTitled(SampleData.TASK_OVERDUE) == null })
    }

    @Test
    fun taskDetail_newTask_needsATitle_thenSavesWithASubtask() {
        launch()
        tapDesc(str(R.string.commonLabelAdd))
        expect(str(R.string.taskDetailsTitleNew))

        tapDesc(str(R.string.commonLabelSave))
        expect(str(R.string.taskDetailsSnackbarTitleRequired), "saving without a title is refused")

        typeInto(str(R.string.taskDetailsLabelTitle), "Pack bags")
        typeInto(str(R.string.taskDetailsLabelSubtaskHint), "Socks")
        tapDesc(str(R.string.commonLabelAdd))
        tapDesc(str(R.string.commonLabelSave))

        assertTrue(awaitTrue { taskTitled("Pack bags") != null })
        assertTrue(awaitTrue { taskTitled("Pack bags")!!.subtasks.map { it.title } == listOf("Socks") })
    }

    @Test
    fun checkingOffATask_asksToLogFocus() {
        launch()
        openTab(BottomNavItem.Tasks)
        checkOff(SampleData.TASK_OVERDUE)
        expect(str(R.string.taskFocusLogTitle), "checking a task off offers to log focus")
        tap(str(R.string.taskFocusLogSkip))
        assertTrue(awaitTrue { taskTitled(SampleData.TASK_OVERDUE)?.task?.isCompleted == true })
    }

    private fun taskTitled(title: String) =
        runBlocking { container.taskRepository.allTasks.first() }.firstOrNull { it.task.title == title }
}
