package io.github.benji377.timety.sweep

import io.github.benji377.timety.testutil.ScreenRobot
import io.github.benji377.timety.R
import io.github.benji377.timety.testutil.SampleData
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.ui.navigation.BottomNavItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/** Habits with their stacks, quick habits and goals: lists, editors, pickers and dialogs. */
class HabitsSweepTest : SweepTest() {
    private fun openHabits(seed: Boolean = true) {
        launch(seed)
        openTab(BottomNavItem.Habits)
    }

    private fun habits() = runBlocking { container.habitRepository.allHabits.first() }
    private fun completions() = runBlocking { container.habitRepository.allCompletions.first() }
    private fun goals() = runBlocking { container.goalRepository.allGoalsWithEntries.first() }
    private fun quickHabits() = runBlocking { container.quickHabitRepository.allQuickHabits.first() }

    @Test
    fun list_showsStacksAndHabits_searchAndReorderMode() {
        openHabits()
        expect(SampleData.STACK.uppercase(), "the stack shows as a group")
        expect(SampleData.HABIT)
        expect(SampleData.HABIT_FLEXIBLE)

        typeInto(str(R.string.habitListSearchHint), "zzz")
        expect(str(R.string.habitListFilterNoMatch), "a search without results says so")
        typeInto("zzz", "")

        tapDesc(str(R.string.habitListReorderToggleTooltip))
        // While reordering, rows trade their buttons for drag handles.
        compose.waitUntil(ScreenRobot.TIMEOUT_MS) { !existsDesc(str(R.string.habitMarkPastCompletionTooltip)) }
        tapDesc(str(R.string.habitListReorderToggleTooltip))
        expectDesc(str(R.string.habitMarkPastCompletionTooltip), "the buttons come back after reordering")
        expect(SampleData.HABIT)
    }

    @Test
    fun list_checkIn_marksTheHabitDone() {
        openHabits()
        val before = completions().size
        checkOff(SampleData.HABIT)
        assertTrue(awaitTrue { completions().size == before + 1 })
    }

    @Test
    fun list_emptyState() {
        openHabits(seed = false)
        expect(str(R.string.habitScreenEmpty))
    }

    @Test
    fun detail_viewMode_thenEditOpensEveryPicker() {
        openHabits()
        tap(SampleData.HABIT)
        expect(str(R.string.habitDetailTitleView))

        tapDesc(str(R.string.commonLabelEdit))
        expect(str(R.string.habitDetailTitleEdit))

        tapDesc(str(R.string.detailLabelIcon))
        expect(str(R.string.habitDetailLabelIcon), "the icon picker opens")
        cancel()
        tapDesc(str(R.string.habitDetailLabelColor))
        expect(str(R.string.habitDetailLabelColorPicker), "the color picker opens")
        dismiss()

        tap(str(R.string.habitDetailLabelFrequencyExact))
        tap(str(R.string.habitDetailLabelFrequencyFlexible))
        expect(str(R.string.habitDetailLabelPeriodWeek), "flexible habits ask for a period")
        tap(str(R.string.habitDetailLabelFrequencyDaily))

        tapDesc(str(R.string.reminderFieldLabel))
        tap(str(R.string.habitDetailReminderAddTime))
        expectPicker("the reminder time picker")
        cancel()
        if (exists(str(R.string.commonLabelClose))) tap(str(R.string.commonLabelClose))

        tapDesc(str(R.string.habitStackNew))
        expect(str(R.string.habitStackName), "the new stack dialog opens")
        cancel()

        tapDesc(str(R.string.tagPickerChoose))
        expect(str(R.string.focusTagsLabelAdd), "the tag picker opens")
        dismiss()
    }

    @Test
    fun detail_newHabit_needsAName_thenSaves() {
        openHabits()
        tapDesc(str(R.string.commonLabelAdd))
        expect(str(R.string.habitDetailTitleNew))
        tapDesc(str(R.string.commonLabelSave))
        expect(str(R.string.habitDetailLabelNameRequest), "saving without a name is refused")

        typeInto(str(R.string.habitDetailLabelName), "Journal")
        tapDesc(str(R.string.commonLabelSave))
        assertTrue(awaitTrue { habits().any { it.name == "Journal" } })
    }

    @Test
    fun detail_deleteAsksFirst() {
        openHabits()
        tap(SampleData.HABIT_FLEXIBLE)
        tapDesc(str(R.string.commonLabelDelete))
        expect(str(R.string.habitDeleteTitle))
        tap(str(R.string.commonLabelRemove))
        assertTrue(awaitTrue { habits().none { it.name == SampleData.HABIT_FLEXIBLE } })
    }

    @Test
    fun quickHabits_listAddEditAndDelete() {
        openHabits()
        tapDesc(str(R.string.quickHabitsTitle))
        expect(SampleData.QUICK_HABIT)

        tap(str(R.string.quickHabitAddLabel))
        expect(str(R.string.quickHabitNameLabel), "the add dialog opens")
        typeInto(str(R.string.quickHabitNameLabel), "Look away")
        expect("Look away", "the name is typed")
        tap(str(R.string.quickHabitStartLabel))
        expectPicker("the start time picker")
        dismiss()
        tap(str(R.string.quickHabitSpecificDays))
        tapDesc(java.time.DayOfWeek.MONDAY.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()))
        tapLast(str(R.string.quickHabitAddLabel))
        assertTrue(awaitTrue { quickHabits().any { it.name == "Look away" && it.targetWeekdays == "[1]" } })

        tapDesc(str(R.string.quickHabitEditTitle))
        expect(str(R.string.quickHabitEditTitle), "the edit dialog opens")
        cancel()

        tapDesc(str(R.string.commonLabelDelete))
        expect(str(R.string.quickHabitDeleteTitle), "deleting asks first")
        tap(str(R.string.commonLabelDelete))
        assertTrue(awaitTrue { quickHabits().size == 1 })
    }

    @Test
    fun quickHabits_emptyState() {
        openHabits(seed = false)
        tapDesc(str(R.string.quickHabitsTitle))
        expect(str(R.string.quickHabitsScreenEmpty))
    }

    @Test
    fun goals_logProgress_andTheEditorOpensEveryPicker() {
        openHabits()
        tapDesc(str(R.string.goalsTitle))
        expect(SampleData.GOAL)

        tapDesc(str(R.string.goalsLabelLogProgress))
        expect(str(R.string.goalEntryDialogTitle), "the log progress dialog opens")
        typeInto(str(R.string.goalEntryDialogLabelValue), "2")
        tap(str(R.string.commonLabelConfirm))
        assertTrue(awaitTrue { goals().single().entries.sumOf { it.value } == 5 })

        tap(SampleData.GOAL)
        expect(str(R.string.goalDetailTitleView))
        expect(str(R.string.goalDetailEntriesTitle).uppercase(), "the progress log shows")
        tapDesc(str(R.string.commonLabelEdit))
        tapDesc(str(R.string.goalDetailLabelDeadline))
        expectPicker("the deadline picker")
        cancel()
        tapDesc(str(R.string.detailLabelIcon))
        expect(str(R.string.goalDetailLabelIcon), "the icon picker opens")
        cancel()
    }

    @Test
    fun goals_newGoal_needsAName_thenSaves() {
        openHabits()
        tapDesc(str(R.string.goalsTitle))
        tapDesc(str(R.string.goalsLabelAdd))
        expect(str(R.string.goalDetailTitleNew))
        tapDesc(str(R.string.commonLabelSave))
        expect(str(R.string.goalDetailLabelNameRequest), "saving without a name is refused")

        typeInto(str(R.string.goalDetailLabelName), "Run 100 km")
        typeInto(str(R.string.goalDetailLabelTarget), "100")
        typeInto(str(R.string.goalDetailLabelUnit), "km")
        tapDesc(str(R.string.commonLabelSave))
        assertTrue(awaitTrue { goals().any { it.goal.name == "Run 100 km" && it.goal.targetValue == 100 } })
    }

    @Test
    fun goals_emptyState() {
        openHabits(seed = false)
        tapDesc(str(R.string.goalsTitle))
        expect(str(R.string.goalsEmpty))
    }
}
