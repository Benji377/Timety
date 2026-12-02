package io.github.benji377.timety.sweep

import io.github.benji377.timety.R
import io.github.benji377.timety.testutil.SampleData
import io.github.benji377.timety.services.FocusTimerManager
import io.github.benji377.timety.services.FocusTimerService
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.testutil.settle
import io.github.benji377.timety.ui.navigation.BottomNavItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController

/** The Focus tab with its sheets and dialogs, the session history and the mode editor. */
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

    private fun openFocus(seed: Boolean = true) {
        launch(seed)
        openTab(BottomNavItem.Focus)
        expectDesc(str(R.string.focusActionStart))
    }

    private fun sessions() = runBlocking { container.focusRepository.allSessions.first() }

    @Test
    fun focus_everySheetAndDialogOpens() {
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
    }

    @Test
    fun focus_startPauseDistractionAndStop() {
        openFocus()
        val before = sessions().size
        tapControl(R.string.focusActionStart)
        assertTrue(awaitTrue { FocusTimerManager.timerState.value.isSessionActive })

        tapControl(R.string.focusActionPause)
        assertTrue(awaitTrue { FocusTimerManager.timerState.value.isPaused })
        tapControl(R.string.focusActionResume)
        assertTrue(awaitTrue { !FocusTimerManager.timerState.value.isPaused })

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
        assertTrue(awaitTrue { !FocusTimerManager.timerState.value.isSessionActive })
        settle()
        assertEquals("a session under the one-minute minimum isn't logged", before, sessions().size)
    }

    @Test
    fun history_filtersSortAndSearch() {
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

        typeInto(str(R.string.focusHistorySearchHint), "zzz")
        expect(str(R.string.focusHistoryNoResults), "a search without results says so")
    }

    @Test
    fun history_aSessionOpensItsEditor_andDeleteAsksFirst() {
        openFocus()
        tapDesc(str(R.string.focusHistoryTitle))
        tap(SampleData.SESSION_NOTE, substring = true)
        expect(str(R.string.focusSessionEditTitle), "a session opens its editor")
        tap(str(R.string.commonLabelDelete))
        expect(str(R.string.focusSessionDeleteTitle), "deleting asks first")
        tapLast(str(R.string.commonLabelDelete))
        assertTrue(awaitTrue { sessions().none { it.note == SampleData.SESSION_NOTE } })
    }

    @Test
    fun history_emptyState() {
        openFocus(seed = false)
        tapDesc(str(R.string.focusHistoryTitle))
        expect(str(R.string.focusHistoryEmpty))
    }

    @Test
    fun modes_newModeEditorWithPhases() {
        openFocus()
        tapDesc(str(R.string.focusModesTitle))
        expect("Pomodoro Classic")

        tap(str(R.string.focusModeLabelNew))
        expect(str(R.string.focusModeLabelName), "the new mode editor opens")
        typeInto(str(R.string.focusModeLabelName), "Deep")
        tapDesc(str(R.string.focusPhasesTitleAdd))
        expect(str(R.string.focusPhaseLabelDuration), "the phase dialog opens")
        tapLast(str(R.string.commonLabelSave))
        tap(str(R.string.commonLabelSave))
        assertTrue(awaitTrue { runBlocking { container.focusRepository.allModes.first() }.any { it.name == "Deep" } })
    }
}
