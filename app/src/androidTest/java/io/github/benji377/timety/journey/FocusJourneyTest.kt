package io.github.benji377.timety.journey

import android.app.NotificationManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.focus.FocusModeEntity
import io.github.benji377.timety.data.model.focus.FocusModeType
import io.github.benji377.timety.data.model.focus.FocusSessionEntity
import io.github.benji377.timety.data.model.focus.FocusTargetType
import io.github.benji377.timety.data.model.focus.PhaseType
import io.github.benji377.timety.data.model.focus.SessionPhaseEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.services.FocusTimerManager
import io.github.benji377.timety.services.FocusTimerService
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.ui.navigation.BottomNavItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/**
 * Journey E: a real minute of focus on a task through the real foreground service. The service
 * shows its ongoing notification, the phase ends when the minute is up, and the session is saved
 * on the task. The phase end on the real service is what #272 broke, so the minute stays real.
 */
@RunWith(AndroidJUnit4::class)
class FocusJourneyTest : JourneyTest() {
    override suspend fun configure() {
        container.focusRepository.insertModeWithPhases(
            FocusModeEntity(MODE_ID, MODE, FocusModeType.CUSTOM),
            listOf(SessionPhaseEntity(modeId = MODE_ID, type = PhaseType.FOCUS, durationMinutes = 1, orderIndex = 0)),
        )
        container.taskRepository.insertTask(TaskEntity(id = TASK_ID, title = TASK, createdAt = Instant.now()))
    }

    private fun sessions(): List<FocusSessionEntity> = runBlocking { container.focusRepository.allSessions.first() }

    private fun ongoingNotificationShows() = context.getSystemService(NotificationManager::class.java)
        .activeNotifications.any { it.id == FocusTimerService.NOTIFICATION_ID }

    @Test
    fun aRealMinuteOnATask_runsInTheService_andIsSavedOnTheTask() {
        openTab(BottomNavItem.Focus)
        // The arrows go through the modes, whose names show in capitals; the new one comes after
        // the built-in ones.
        repeat(MODES_TO_TRY) { if (!exists(MODE.uppercase())) tapDesc(str(R.string.commonLabelNext)) }
        expect(MODE.uppercase(), "the arrows reach the one-minute mode")
        tap(str(R.string.focusTargetEmpty))
        // The sheet's tab, not the bottom bar's.
        tapLast(str(R.string.globalLabelTasks))
        tap(TASK)
        expect(TASK, "the picked target shows on the timer")

        tapDesc(str(R.string.focusActionStart))
        assertTrue("the timer runs", awaitTrue { FocusTimerManager.timerState.value.isRunning })
        assertTrue("the service shows its ongoing notification", awaitTrue { ongoingNotificationShows() })

        runCatching { compose.waitUntil(PHASE_TIMEOUT_MS) { sessions().isNotEmpty() } }.onFailure {
            throw AssertionError("No session after the phase: ${FocusTimerManager.timerState.value}\nOn screen: ${screenText()}", it)
        }
        assertTrue("the minute is saved on the task: ${sessions()}", awaitTrue {
            sessions().singleOrNull()?.let {
                it.targetType == FocusTargetType.TASK && it.targetId == TASK_ID && it.totalSecondsFocused >= 60
            } == true
        })
        assertTrue("the last phase ends the session", awaitTrue { !FocusTimerManager.timerState.value.isSessionActive })
        assertTrue("and the service goes with it", awaitTrue { !ongoingNotificationShows() })
    }

    private companion object {
        const val MODE = "Sprint"
        const val MODE_ID = "journey-mode"
        const val TASK = "Write the report"
        const val TASK_ID = "journey-task"
        const val MODES_TO_TRY = 5
        const val PHASE_TIMEOUT_MS = 90_000L
    }
}
