package io.github.benji377.timety.sweep

import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.goal.GoalWithEntries
import io.github.benji377.timety.data.model.habit.QuickHabitEntity
import io.github.benji377.timety.testutil.ReminderOp
import io.github.benji377.timety.testutil.SampleData
import io.github.benji377.timety.testutil.confirm
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.pickDate
import io.github.benji377.timety.ui.navigation.BottomNavItem
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** Walks 5 to 8: the habit list, the habit editor, quick habits and goals. */
class HabitsSweepTest : SweepTest() {
    private val zone = ZoneId.systemDefault()

    private fun openHabits(seed: Boolean = true) {
        launch(seed)
        openTab(BottomNavItem.Habits)
    }

    private fun habits() = drive { container.habitRepository.allHabits.first() }
    private fun goals(): List<GoalWithEntries> = drive { container.goalRepository.allGoalsWithEntries.first() }
    private fun quickHabit(name: String): QuickHabitEntity? =
        drive { container.quickHabitRepository.allQuickHabits.first() }.firstOrNull { it.name == name }

    @Test
    fun habitList_stacksSearchAndReorderMode() {
        openHabits()
        expect(SampleData.STACK.uppercase(), "the stack shows as a group")
        expect(SampleData.HABIT)
        expect(SampleData.HABIT_FLEXIBLE)

        typeInto(str(R.string.habitListSearchHint), "zzz")
        expect(str(R.string.habitListFilterNoMatch), "a search without results says so")
        typeInto("zzz", "")

        tapDesc(str(R.string.habitListReorderToggleTooltip))
        // While reordering, rows trade their buttons for drag handles.
        assertFalse(existsDesc(str(R.string.habitMarkPastCompletionTooltip)))
        tapDesc(str(R.string.habitListReorderToggleTooltip))
        expectDesc(str(R.string.habitMarkPastCompletionTooltip), "the buttons come back after reordering")
        expect(SampleData.HABIT)
    }

    @Test
    fun habitDetail_nameRequiredDeleteAndEveryPicker() {
        openHabits()
        tapDesc(str(R.string.commonLabelAdd))
        expect(str(R.string.habitDetailTitleNew))
        tapDesc(str(R.string.commonLabelSave))
        expect(str(R.string.habitDetailLabelNameRequest), "saving without a name is refused")
        typeInto(str(R.string.habitDetailLabelName), "Journal")
        tapDesc(str(R.string.commonLabelSave))
        assertTrue(habits().any { it.name == "Journal" })

        tap(SampleData.HABIT_FLEXIBLE)
        tapDesc(str(R.string.commonLabelDelete))
        expect(str(R.string.habitDeleteTitle), "deleting asks first")
        tap(str(R.string.commonLabelRemove))
        assertTrue(habits().none { it.name == SampleData.HABIT_FLEXIBLE })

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
    fun quickHabits_addEditDelete_andTheirIntervalsAndWindows() {
        openHabits()
        tapDesc(str(R.string.quickHabitsTitle))
        expect(SampleData.QUICK_HABIT)

        tap(str(R.string.quickHabitAddLabel))
        expect(str(R.string.quickHabitNameLabel), "the add dialog opens")
        typeInto(str(R.string.quickHabitNameLabel), "Stand up")
        // The interval field is the second; its label sits above it.
        typeIntoField(1, "2")
        tap(str(R.string.quickHabitUnitHours))
        // The switch next to "All day"; the words alone don't toggle it.
        compose.onAllNodes(isToggleable() and hasAnySibling(hasText(str(R.string.quickHabitAllDayLabel))))
            .onFirst().performClick()
        tapLast(str(R.string.quickHabitAddLabel))
        val standUp = quickHabit("Stand up")!!
        assertEquals(120, standUp.intervalMinutes)
        assertNull("all day has no window", standUp.startMinuteOfDay)
        assertTrue("it is armed", standUp.id in container.recordedReminders.idsOf(ReminderOp.SCHEDULE_QUICK_HABIT))

        tap(str(R.string.quickHabitAddLabel))
        typeInto(str(R.string.quickHabitNameLabel), "Drink water")
        typeIntoField(1, "45")
        // The unit starts at hours, and 45 hours don't fit the day's active hours.
        expect(str(R.string.quickHabitIntervalTooLong), "an interval longer than the window is pointed out")
        tap(str(R.string.quickHabitUnitMinutes))
        expectGone(str(R.string.quickHabitIntervalTooLong))
        tapLast(str(R.string.quickHabitAddLabel))
        val water = quickHabit("Drink water")!!
        assertEquals(45, water.intervalMinutes)
        assertEquals("the default window, eight to eight", 8 * 60 to 20 * 60, water.startMinuteOfDay to water.endMinuteOfDay)

        tap(str(R.string.quickHabitAddLabel))
        typeInto(str(R.string.quickHabitNameLabel), "Look away")
        tap(str(R.string.quickHabitStartLabel))
        expectPicker("the start time picker")
        dismiss()
        tap(str(R.string.quickHabitSpecificDays))
        tapDesc(DayOfWeek.MONDAY.getDisplayName(TextStyle.SHORT, Locale.getDefault()))
        tapLast(str(R.string.quickHabitAddLabel))
        assertEquals("[1]", quickHabit("Look away")!!.targetWeekdays)

        tapDesc(str(R.string.quickHabitEditTitle))
        expect(str(R.string.quickHabitEditTitle), "the edit dialog opens")
        cancel()

        val before = drive { container.quickHabitRepository.allQuickHabits.first() }.size
        tapDesc(str(R.string.commonLabelDelete))
        expect(str(R.string.quickHabitDeleteTitle), "deleting asks first")
        tap(str(R.string.commonLabelDelete))
        assertEquals(before - 1, drive { container.quickHabitRepository.allQuickHabits.first() }.size)
    }

    @Test
    fun goals_newGoalProgressOnAPastDayRemovalCompletionAndEditor() {
        val deadline = LocalDate.now(container.clock).plusDays(20)
        val yesterday = LocalDate.now(container.clock).minusDays(1)
        openHabits(seed = false)
        tapDesc(str(R.string.goalsTitle))
        tapDesc(str(R.string.goalsLabelAdd))
        expect(str(R.string.goalDetailTitleNew))
        tapDesc(str(R.string.commonLabelSave))
        expect(str(R.string.goalDetailLabelNameRequest), "saving without a name is refused")

        typeInto(str(R.string.goalDetailLabelName), "Read 10 books")
        typeInto(str(R.string.goalDetailLabelTarget), "10")
        typeInto(str(R.string.goalDetailLabelUnit), "books")
        tapDesc(str(R.string.goalDetailLabelDeadline))
        pickDate(deadline)
        tapDesc(str(R.string.commonLabelSave))
        val saved = goals().single().goal
        assertEquals(10, saved.targetValue)
        assertEquals(deadline, saved.targetDate.atZone(zone).toLocalDate())

        tapDesc(str(R.string.goalsLabelLogProgress))
        expect(str(R.string.goalEntryDialogTitle), "the log progress dialog opens")
        typeInto(str(R.string.goalEntryDialogLabelValue), "4")
        tap(str(R.string.goalEntryDialogLabelDate))
        pickDate(yesterday)
        if (exists(str(R.string.commonLabelConfirm))) tapLast(str(R.string.commonLabelConfirm))
        confirm(str(R.string.commonLabelConfirm))
        val entry = goals().single().entries.single()
        assertEquals(4, entry.value)
        assertEquals("logged for yesterday", yesterday, entry.timestamp.atZone(zone).toLocalDate())

        tap("Read 10 books")
        expect(str(R.string.goalDetailEntriesTitle).uppercase(), "the progress log shows")
        tapDesc(str(R.string.commonLabelRemove))
        confirm(str(R.string.commonLabelRemove))
        assertTrue("the entry is removed", goals().single().entries.isEmpty())
        pressBack()

        tapDesc(str(R.string.goalsLabelLogProgress))
        typeInto(str(R.string.goalEntryDialogLabelValue), "10")
        confirm(str(R.string.commonLabelConfirm))
        assertNotNull("reaching the target completes the goal", goals().single().goal.completedAt)
        tap(str(R.string.goalsSectionCompleted), substring = true)
        tap("Read 10 books")
        expect(str(R.string.goalDetailTitleView))
        tapDesc(str(R.string.commonLabelEdit))
        tapDesc(str(R.string.goalDetailLabelDeadline))
        expectPicker("the deadline picker")
        cancel()
        tapDesc(str(R.string.detailLabelIcon))
        expect(str(R.string.goalDetailLabelIcon), "the icon picker opens")
        cancel()
    }
}
