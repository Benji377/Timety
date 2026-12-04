package io.github.benji377.timety.journey

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.focus.FocusSessionEntity
import io.github.benji377.timety.data.model.focus.FocusTargetType
import io.github.benji377.timety.data.model.goal.GoalEntity
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.services.FocusTimerManager
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.ui.navigation.BottomNavItem
import io.github.benji377.timety.ui.screens.settings.SettingsPage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Journey 6: focus. A mode of the user's own with a one-minute phase runs for real on a task, with
 * a pause, and checks the task off at the end; the session is then moved to a goal in history. A
 * session on a habit stopped before a minute isn't saved. The daily focus target goes off and on.
 */
@RunWith(AndroidJUnit4::class)
class FocusJourneyTest : JourneyTest() {
    override suspend fun configure() {
        settings.saveAutoCompleteFocus(true)
        val now = Instant.now()
        container.taskRepository.insertTask(TaskEntity(id = TASK_ID, title = TASK, createdAt = now))
        container.habitRepository.insertHabit(
            HabitEntity(id = "journey-habit", name = HABIT, frequency = HabitFrequency.DAILY, createdAt = now, colorValue = COLOR),
        )
        container.goalRepository.insertGoal(
            GoalEntity(
                id = GOAL_ID,
                name = GOAL,
                colorValue = COLOR,
                targetValue = 5,
                unitLabel = "chapters",
                targetDate = now.plus(30, ChronoUnit.DAYS),
                createdAt = now,
            ),
        )
    }

    private fun sessions(): List<FocusSessionEntity> = runBlocking { container.focusRepository.allSessions.first() }

    private fun task(): TaskEntity? = runBlocking { container.taskRepository.allTasks.first() }.firstOrNull { it.task.id == TASK_ID }?.task

    /** On the Focus tab: picks [item] on the target sheet's [tab]. */
    private fun pickTarget(tab: Int, item: String) {
        tap(str(R.string.focusTargetEmpty))
        expect(str(R.string.targetSheetTitle))
        // The sheet's tab, not the bottom bar's.
        tapLast(str(tab))
        tap(item)
    }

    @Test
    fun aMinuteOnATask_withAPause_checksItOff_andHistoryMovesItToAGoal() {
        openTab(BottomNavItem.Focus)
        tapDesc(str(R.string.focusModesTitle))
        tap(str(R.string.focusModeLabelNew))
        typeInto(str(R.string.focusModeLabelName), "Sprint")
        // A new mode starts as 25 minutes of focus and 5 of rest: shorten the one, drop the other,
        // then add a rest after the focus and take it out again.
        tap("25m")
        typeInto(str(R.string.focusPhaseLabelDuration), "1")
        confirm()
        tap("5m")
        tapLast(str(R.string.commonLabelDelete))
        tapDesc(str(R.string.focusPhasesTitleAdd))
        tap(str(R.string.focusLabelRest))
        confirm()
        tap("25m")
        tapLast(str(R.string.commonLabelDelete))
        expect("1m", "one phase of one minute is left")
        tap(str(R.string.commonLabelSave))
        assertTrue("the mode is saved", awaitTrue { runBlocking { container.focusRepository.allModes.first() }.any { it.name == "Sprint" } })
        pressBack()

        // The arrows go through the modes, whose names show in capitals; the new one comes after
        // the built-in three.
        repeat(MODES_TO_TRY) { if (!exists("SPRINT")) tapDesc(str(R.string.commonLabelNext)) }
        expect("SPRINT", "the arrows reach the new mode")
        pickTarget(R.string.globalLabelTasks, TASK)
        expect(TASK, "the picked target shows on the timer")

        tapDesc(str(R.string.focusActionStart))
        assertTrue(awaitTrue { FocusTimerManager.timerState.value.isRunning })
        tapDesc(str(R.string.focusActionPause))
        assertTrue(awaitTrue { FocusTimerManager.timerState.value.isPaused })
        tapDesc(str(R.string.focusActionResume))
        assertTrue(awaitTrue { FocusTimerManager.timerState.value.isRunning })

        // The phase runs its real minute.
        runCatching { compose.waitUntil(PHASE_TIMEOUT_MS) { sessions().isNotEmpty() } }.onFailure {
            throw AssertionError("No session after the phase: ${FocusTimerManager.timerState.value}\nOn screen: ${screenText()}", it)
        }
        assertTrue("the minute is saved on the task: ${sessions()}", awaitTrue {
            sessions().singleOrNull()?.let { it.targetType == FocusTargetType.TASK && it.targetId == TASK_ID && it.totalSecondsFocused >= 60 } == true
        })
        assertTrue("with auto-complete on, the task is checked off", awaitTrue { task()?.isCompleted == true })
        // A mode's last phase ends the session; what's left on screen is a fresh timer.
        assertTrue("the session is over: ${FocusTimerManager.timerState.value}", awaitTrue { !FocusTimerManager.timerState.value.isSessionActive })
        expectDesc(str(R.string.focusActionStart), "the timer is ready for the next session")

        tapDesc(str(R.string.focusHistoryTitle))
        tap(TASK)
        expect(str(R.string.focusSessionEditTitle))
        typeInto(str(R.string.checkInNoteLabel), "Outline done")
        tap(str(R.string.focusSessionEditorTarget))
        tapLast(str(R.string.globalLabelGoals))
        tap(GOAL)
        tapLast(str(R.string.commonLabelSave))
        assertTrue("the session now counts for the goal, with the note", awaitTrue {
            sessions().single().let { it.targetType == FocusTargetType.GOAL && it.targetId == GOAL_ID && it.note == "Outline done" }
        })
        assertTrue("focus time never adds to a goal's progress", runBlocking {
            container.goalRepository.allGoalsWithEntries.first()
        }.single().entries.isEmpty())
    }

    @Test
    fun aSessionOnAHabitStoppedBeforeAMinute_isNotSaved() {
        openTab(BottomNavItem.Focus)
        pickTarget(R.string.globalLabelHabits, HABIT)
        tapDesc(str(R.string.focusActionStart))
        assertTrue(awaitTrue { FocusTimerManager.timerState.value.isRunning })
        tapDesc(str(R.string.focusActionStop))
        expect(str(R.string.focusDialogSessionStopTitle), "stopping asks first")
        tapLast(str(R.string.commonLabelConfirm))
        assertTrue(awaitTrue { !FocusTimerManager.timerState.value.isSessionActive })
        Thread.sleep(SETTLE_MS)
        assertTrue("an accidental start isn't saved", sessions().isEmpty())
        val habitDoneToday = runBlocking { container.habitRepository.allCompletions.first() }.isNotEmpty()
        assertFalse("a stopped session doesn't check the habit in", habitDoneToday)
    }

    @Test
    fun theDailyFocusTarget_offHidesItOnHome_andOnShowsIt() {
        openTab(BottomNavItem.Home)
        expect(str(R.string.homeFocusToday).uppercase(), "a new install has a daily target")

        openTab(BottomNavItem.Settings)
        tap(str(SettingsPage.FOCUS.summaryRes))
        tap(str(R.string.settingsLabelFocusGoal))
        // The dialog's hour and minute fields.
        typeIntoField(0, "0")
        typeIntoField(1, "0")
        confirm()
        assertTrue(awaitTrue { runBlocking { settings.dailyFocusTargetFlow.first() }.minutes == 0 })
        pressBack()
        openTab(BottomNavItem.Home)
        expectGone(str(R.string.homeFocusToday).uppercase())

        openTab(BottomNavItem.Settings)
        tap(str(SettingsPage.FOCUS.summaryRes))
        tap(str(R.string.settingsLabelFocusGoal))
        typeIntoField(0, "1")
        typeIntoField(1, "15")
        confirm()
        pressBack()
        openTab(BottomNavItem.Home)
        expect(str(R.string.homeFocusToday).uppercase(), "switched on again, it's back")
        expect("0 / 75 m", "with the new target", substring = true)
    }

    private companion object {
        const val TASK = "Write the report"
        const val TASK_ID = "journey-task"
        const val HABIT = "Meditate"
        const val GOAL = "Finish the book"
        const val GOAL_ID = "journey-goal"
        const val COLOR = 0xFF26A69A.toInt()
        const val MODES_TO_TRY = 5
        const val PHASE_TIMEOUT_MS = 90_000L
        const val SETTLE_MS = 1_000L
    }
}
