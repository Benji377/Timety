package io.github.benji377.timety.sweep

import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.focus.FocusSessionEntity
import io.github.benji377.timety.data.model.focus.FocusTargetType
import io.github.benji377.timety.services.FocusTimerManager
import io.github.benji377.timety.services.FocusTimerService
import io.github.benji377.timety.testutil.SampleData
import io.github.benji377.timety.testutil.confirm
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.ui.navigation.BottomNavItem
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController

/** Walks 11 and 12: the Focus tab with its modes, sheets and dialogs, and the session history. */
class FocusSweepTest : SweepTest() {
    private var service: ServiceController<FocusTimerService>? = null
    private var startId = 0

    @After
    fun stopTimer() {
        FocusTimerManager.stopTimer(discard = true)
        service?.destroy()
    }

    // Robolectric records service starts without running them; hand each to a real service.
    private fun runStartedServices() {
        val shadow = shadowOf(app)
        while (true) {
            val intent = shadow.nextStartedService ?: break
            if (intent.component?.className != FocusTimerService::class.java.name) continue
            val controller = service ?: Robolectric.buildService(FocusTimerService::class.java).create().also { service = it }
            controller.get().onStartCommand(intent, 0, ++startId)
        }
        compose.waitForIdle()
    }

    private fun tapControl(resId: Int) {
        tapDesc(str(resId))
        runStartedServices()
    }

    private fun openFocus() {
        launch()
        openTab(BottomNavItem.Focus)
        expectDesc(str(R.string.focusActionStart))
    }

    private fun sessions(): List<FocusSessionEntity> = drive { container.focusRepository.allSessions.first() }

    @Test
    fun focusTab_sheetsDialogsModesEditorAndAShortSession() {
        openFocus()

        tap(str(R.string.focusTargetEmpty))
        expect(str(R.string.targetSheetTitle), "the target sheet opens")
        expect(SampleData.TAG)
        // The sheet's tab, not the bottom bar's.
        tapLast(str(R.string.globalLabelTasks))
        expect(SampleData.TASK_TODAY)
        tapLast(str(R.string.globalLabelHabits))
        expect(SampleData.HABIT)
        tapLast(str(R.string.globalLabelGoals))
        expect(SampleData.GOAL)
        dismiss()

        tapDesc(str(R.string.commonTooltipTimeMachine))
        expect(str(R.string.dialogTimeMachineStartTime), "the log past session dialog opens")
        tap(str(R.string.dialogTimeMachineStartTime))
        expectPicker("the start time picker")
        dismiss()
        tap("25m")
        expectPicker("the duration picker")
        dismiss()
        tapLast(str(R.string.commonLabelCancel))

        tapDesc(str(R.string.commonLabelNext))
        expect(str(R.string.focusLabelSetTime).uppercase(), "the next mode is the flexible one")
        // The dial sets the time where it is touched.
        tap("25:00")
        expectGone("25:00")

        tapDesc(str(R.string.focusModesTitle))
        expect("Pomodoro Classic")
        tap(str(R.string.focusModeLabelNew))
        expect(str(R.string.focusModeLabelName), "the new mode editor opens")
        typeInto(str(R.string.focusModeLabelName), "Sprint")
        // A new mode starts as 25 minutes of focus and 5 of rest: shorten the one, drop the other,
        // then add a rest after the focus and take it out again.
        tap("25m")
        typeInto(str(R.string.focusPhaseLabelDuration), "1")
        confirm()
        tap("5m")
        tapLast(str(R.string.commonLabelDelete))
        tapDesc(str(R.string.focusPhasesTitleAdd))
        expect(str(R.string.focusPhaseLabelDuration), "the phase dialog opens")
        tap(str(R.string.focusLabelRest))
        confirm()
        tap("25m")
        tapLast(str(R.string.commonLabelDelete))
        expect("1m", "one phase of one minute is left")
        tap(str(R.string.commonLabelSave))
        assertTrue(drive { container.focusRepository.allModes.first() }.any { it.name == "Sprint" })
        pressBack()

        // The arrows go through the modes, whose names show in capitals; the new one comes after
        // the built-in ones.
        repeat(MODES_TO_TRY) { if (!exists("SPRINT")) tapDesc(str(R.string.commonLabelNext)) }
        expect("SPRINT", "the arrows reach the new mode")
        tap(str(R.string.focusTargetEmpty))
        tapLast(str(R.string.globalLabelTasks))
        tap(SampleData.TASK_TODAY)
        expect(SampleData.TASK_TODAY, "the picked target shows on the timer")

        val before = sessions().size
        tapControl(R.string.focusActionStart)
        assertTrue(FocusTimerManager.timerState.value.isSessionActive)
        tapControl(R.string.focusActionPause)
        assertTrue(FocusTimerManager.timerState.value.isPaused)
        tapControl(R.string.focusActionResume)
        assertFalse(FocusTimerManager.timerState.value.isPaused)

        tapDesc(str(R.string.commonTooltipDistractions))
        expect(str(R.string.distractionSheetTitle), "the distraction sheet opens during a session")
        dismiss()
        tapControl(R.string.focusActionReset)
        expect(str(R.string.focusDialogSessionResetTitle), "reset asks first")
        cancel()
        tapControl(R.string.focusActionStop)
        expect(str(R.string.focusDialogSessionStopTitle), "stop asks first")
        tapLast(str(R.string.commonLabelConfirm))
        runStartedServices()
        assertFalse(FocusTimerManager.timerState.value.isSessionActive)
        assertEquals("a session under the one-minute minimum isn't logged", before, sessions().size)
    }

    @Test
    fun history_filtersSortEditorDeleteAndSearch() {
        openFocus()
        tapDesc(str(R.string.focusHistoryTitle))
        expect(SampleData.SESSION_NOTE, substring = true)

        tap(str(R.string.focusHistoryChipMode))
        expect("Stopwatch", "the mode filter opens")
        dismiss()
        tap(str(R.string.focusHistoryChipTags))
        expect(SampleData.TAG, "the tag filter opens")
        dismiss()
        tap(str(R.string.focusHistoryChipTarget))
        expect(SampleData.TASK_TODAY, "the target filter opens")
        dismiss()
        tap(str(R.string.focusHistoryDateAllTime))
        expect(str(R.string.focusHistoryDateApply), "the date range sheet opens")
        dismiss()

        tapDesc(str(R.string.focusHistorySortTitle))
        expect(str(R.string.focusHistorySortLongest), "the sort menu opens")
        tap(str(R.string.focusHistorySortOldest))

        fun goal() = drive { container.goalRepository.allGoalsWithEntries.first() }.single { it.goal.name == SampleData.GOAL }
        val entriesBefore = goal().entries.size
        tap(SampleData.SESSION_NOTE, substring = true)
        expect(str(R.string.focusSessionEditTitle), "a session opens its editor")
        typeInto(SampleData.SESSION_NOTE, RETARGETED_NOTE)
        tap(str(R.string.focusSessionEditorTarget))
        tapLast(str(R.string.globalLabelGoals))
        tap(SampleData.GOAL)
        tapLast(str(R.string.commonLabelSave))
        sessions().single { it.note == RETARGETED_NOTE }.let {
            assertEquals("the editor moves the session to the goal", FocusTargetType.GOAL, it.targetType)
            assertEquals(goal().goal.id, it.targetId)
        }
        assertEquals("focus time never adds to a goal's progress", entriesBefore, goal().entries.size)

        tap(RETARGETED_NOTE, substring = true)
        tap(str(R.string.commonLabelDelete))
        expect(str(R.string.focusSessionDeleteTitle), "deleting asks first")
        tapLast(str(R.string.commonLabelDelete))
        assertTrue(sessions().none { it.note == RETARGETED_NOTE })

        typeInto(str(R.string.focusHistorySearchHint), "zzz")
        expect(str(R.string.focusHistoryNoResults), "a search without results says so")
    }

    private companion object {
        const val MODES_TO_TRY = 5
        const val RETARGETED_NOTE = "Outline done"
    }
}
