package io.github.benji377.timety.journey

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.services.FocusTimerManager
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.testutil.pickDate
import io.github.benji377.timety.testutil.pickTime
import io.github.benji377.timety.testutil.save
import io.github.benji377.timety.testutil.startNewTask
import io.github.benji377.timety.ui.navigation.BottomNavItem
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
 * Journey 10: the user swipes the app away in the middle of things. A task with a reminder, a
 * habit check-in and a running focus timer are all still there, and armed, when it opens again.
 */
@RunWith(AndroidJUnit4::class)
class RestartJourneyTest : JourneyTest() {
    override suspend fun configure() {
        container.habitRepository.insertHabit(
            HabitEntity(id = "journey-habit", name = HABIT, frequency = HabitFrequency.DAILY, createdAt = Instant.now(), colorValue = COLOR),
        )
    }

    @Test
    fun aTaskACheckInAndARunningTimer_surviveClosingTheApp() {
        val tomorrow = LocalDate.now().plusDays(1)
        val due = tomorrow.atTime(LocalTime.of(10, 0)).atZone(ZoneId.systemDefault()).toInstant()

        openTab(BottomNavItem.Tasks)
        startNewTask(TASK)
        tapDesc(str(R.string.taskDetailsLabelDueDateSet))
        pickDate(tomorrow)
        tapDesc(str(R.string.taskDetailsLabelDueTime))
        pickTime(LocalTime.of(10, 0), use24Hour = true)
        tap(str(R.string.reminderFieldAdd))
        tap(str(R.string.taskDetailsReminderOptionOnce))
        if (exists(str(R.string.commonLabelClose))) tap(str(R.string.commonLabelClose))
        save()
        assertTrue("the reminder is armed", awaitTrue { DeviceAlarms.hasReminderAt(due) })

        openTab(BottomNavItem.Habits)
        checkOff(HABIT)
        assertTrue(awaitTrue { runBlocking { container.habitRepository.allCompletions.first() }.size == 1 })

        openTab(BottomNavItem.Focus)
        tapDesc(str(R.string.focusActionStart))
        assertTrue(awaitTrue { FocusTimerManager.timerState.value.isRunning })

        relaunch()

        assertTrue("the timer kept running", FocusTimerManager.timerState.value.isRunning)
        openTab(BottomNavItem.Focus)
        expectDesc(str(R.string.focusActionPause), "the Focus tab shows the running session")
        openTab(BottomNavItem.Tasks)
        expect(TASK, "the task is still on the list")
        assertTrue("its reminder is still armed", DeviceAlarms.hasReminderAt(due))
        assertEquals("the check-in is still stored", 1, runBlocking { container.habitRepository.allCompletions.first() }.size)
        openTab(BottomNavItem.Habits)
        expect("${str(R.string.commonTimeDone)} (1)", "the habit is still under Done")
    }

    private companion object {
        const val TASK = "Book the dentist"
        const val HABIT = "Floss"
        const val COLOR = 0xFF5C6BC0.toInt()
    }
}
