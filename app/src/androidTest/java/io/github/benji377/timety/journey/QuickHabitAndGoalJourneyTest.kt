package io.github.benji377.timety.journey

import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.goal.GoalWithEntries
import io.github.benji377.timety.data.model.habit.QuickHabitEntity
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.ui.navigation.BottomNavItem
import io.github.benji377.timety.ui.screens.stats.StatsPage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Journeys 4 and 5: a quick habit whose alarm follows it through switching off and deleting, and a
 * goal from creation to its target, seen in Stats.
 */
@RunWith(AndroidJUnit4::class)
class QuickHabitAndGoalJourneyTest : JourneyTest() {
    private val zone = ZoneId.systemDefault()

    private fun quickHabit(): QuickHabitEntity? = runBlocking { container.quickHabitRepository.allQuickHabits.first() }.firstOrNull()
    private fun goal(): GoalWithEntries? = runBlocking { container.goalRepository.allGoalsWithEntries.first() }.firstOrNull()

    @Test
    fun quickHabit_createSwitchOffAndDelete_alarmsFollow() {
        val armedBefore = DeviceAlarms.reminders()
        openTab(BottomNavItem.Habits)
        tapDesc(str(R.string.quickHabitsTitle))
        tap(str(R.string.quickHabitAddLabel))
        typeInto(str(R.string.quickHabitNameLabel), "Stand up")
        // The interval field is the second; its label sits above it.
        typeIntoField(1, "2")
        tap(str(R.string.quickHabitUnitHours))
        // The switch next to "All day"; the words alone don't toggle it.
        compose.onAllNodes(isToggleable() and hasAnySibling(hasText(str(R.string.quickHabitAllDayLabel)))).onFirst().performClick()
        tapLast(str(R.string.quickHabitAddLabel))

        assertTrue("the quick habit is saved", awaitTrue { quickHabit() != null })
        val saved = quickHabit()!!
        assertEquals(120, saved.intervalMinutes)
        assertEquals("all day has no window", null, saved.startMinuteOfDay)
        assertTrue("its next reminder is armed: ${DeviceAlarms.describe()}", awaitTrue { DeviceAlarms.remindersSince(armedBefore).isNotEmpty() })
        val ring = DeviceAlarms.remindersSince(armedBefore).first()
        assertTrue("within two hours", ring.isBefore(Instant.now().plusSeconds(2 * 3600L + 60)))

        compose.onAllNodes(isToggleable()).onFirst().performClick()
        assertTrue(awaitTrue { quickHabit()?.isEnabled == false })
        assertTrue("switched off, it doesn't ring", awaitTrue { DeviceAlarms.remindersSince(armedBefore).isEmpty() })

        compose.onAllNodes(isToggleable()).onFirst().performClick()
        assertTrue("switched on again, it rings again", awaitTrue { DeviceAlarms.remindersSince(armedBefore).isNotEmpty() })

        tapDesc(str(R.string.commonLabelDelete))
        confirm(str(R.string.commonLabelDelete))
        assertTrue(awaitTrue { quickHabit() == null })
        assertTrue("deleted, it doesn't ring", awaitTrue { DeviceAlarms.remindersSince(armedBefore).isEmpty() })
        expect(str(R.string.quickHabitsScreenEmpty))
    }

    @Test
    fun quickHabit_withActiveHours_keepsItsWindow() {
        val armedBefore = DeviceAlarms.reminders()
        openTab(BottomNavItem.Habits)
        tapDesc(str(R.string.quickHabitsTitle))
        tap(str(R.string.quickHabitAddLabel))
        typeInto(str(R.string.quickHabitNameLabel), "Drink water")
        typeIntoField(1, "45")
        // The unit starts at hours, and 45 hours don't fit the day's active hours.
        expect(str(R.string.quickHabitIntervalTooLong), "an interval longer than the window is pointed out")
        tap(str(R.string.quickHabitUnitMinutes))
        expectGone(str(R.string.quickHabitIntervalTooLong))
        tapLast(str(R.string.quickHabitAddLabel))
        assertTrue("the quick habit is saved: ${screenText()}", awaitTrue { quickHabit() != null })
        val saved = quickHabit()!!
        assertEquals(45, saved.intervalMinutes)
        assertEquals("the default window, eight to eight", 8 * 60 to 20 * 60, saved.startMinuteOfDay to saved.endMinuteOfDay)
        assertTrue("its next reminder falls inside the window: ${DeviceAlarms.describe()}", awaitTrue {
            DeviceAlarms.remindersSince(armedBefore).any {
                val time = it.atZone(ZoneId.systemDefault()).toLocalTime()
                !time.isBefore(LocalTime.of(8, 0)) && !time.isAfter(LocalTime.of(20, 0))
            }
        })
    }

    @Test
    fun goal_createLogProgressReachTheTarget_andSeeItInStats() {
        val deadline = LocalDate.now().plusDays(20)
        val yesterday = LocalDate.now().minusDays(1)
        openTab(BottomNavItem.Habits)
        tapDesc(str(R.string.goalsTitle))
        tapDesc(str(R.string.goalsLabelAdd))
        typeInto(str(R.string.goalDetailLabelName), "Read 10 books")
        typeInto(str(R.string.goalDetailLabelTarget), "10")
        typeInto(str(R.string.goalDetailLabelUnit), "books")
        tapDesc(str(R.string.goalDetailLabelDeadline))
        pickDate(deadline)
        save()
        assertTrue("the goal is saved", awaitTrue { goal() != null })
        assertEquals(deadline, goal()!!.goal.targetDate.atZone(zone).toLocalDate())

        tapDesc(str(R.string.goalsLabelLogProgress))
        typeInto(str(R.string.goalEntryDialogLabelValue), "4")
        tap(str(R.string.goalEntryDialogLabelDate))
        pickDate(yesterday)
        if (exists(str(R.string.commonLabelConfirm))) tapLast(str(R.string.commonLabelConfirm))
        confirm(str(R.string.commonLabelConfirm))
        assertTrue("progress is logged for yesterday", awaitTrue {
            goal()?.entries?.singleOrNull()?.let { it.value == 4 && it.timestamp.atZone(zone).toLocalDate() == yesterday } == true
        })

        tap("Read 10 books")
        expect(str(R.string.goalDetailEntriesTitle).uppercase())
        tapDesc(str(R.string.commonLabelRemove))
        confirm(str(R.string.commonLabelRemove))
        assertTrue("the entry is removed", awaitTrue { goal()?.entries?.isEmpty() == true })
        pressBack()

        tapDesc(str(R.string.goalsLabelLogProgress))
        typeInto(str(R.string.goalEntryDialogLabelValue), "10")
        confirm(str(R.string.commonLabelConfirm))
        assertTrue("reaching the target completes the goal", awaitTrue { goal()?.goal?.completedAt != null })
        expect(str(R.string.goalsSectionCompleted), substring = true)

        pressBack()
        openTab(BottomNavItem.Home)
        tapDesc(str(R.string.commonTooltipStats))
        tap(str(StatsPage.GOALS.titleRes))
        expect("Read 10 books", "Stats lists the goal")
    }
}
