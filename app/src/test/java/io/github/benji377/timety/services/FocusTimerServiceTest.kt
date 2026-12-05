package io.github.benji377.timety.services

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.allAlarms
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.idle
import io.github.benji377.timety.testutil.intent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController

/**
 * Lifecycle of [FocusTimerService]: it stops when a session ends, never on the idle state it sees
 * before the first start command, which on slow phones crashed the app (#272).
 */
@RunWith(RobolectricTestRunner::class)
class FocusTimerServiceTest {
    @get:Rule
    val appRule = TestApplicationRule()

    private lateinit var controller: ServiceController<FocusTimerService>

    @Before
    fun setUp() {
        FocusTimerManager.stopTimer(discard = true)
        controller = Robolectric.buildService(FocusTimerService::class.java)
    }

    @After
    fun tearDown() {
        FocusTimerManager.stopTimer(discard = true)
        controller.destroy()
    }

    @Test
    fun idleStateBeforeTheFirstStart_doesNotStopTheService() {
        // The crash: the state collector runs between onCreate and onStartCommand and sees "idle".
        controller.create()
        idle()

        assertFalse(isStoppedBySelf())
    }

    @Test
    fun startAfterTheCollectorSawIdle_runsInTheForeground() {
        controller.create()
        idle()

        startCommand(Intent().setAction(FocusTimerService.ACTION_START), 1)
        idle()

        assertFalse(isStoppedBySelf())
        assertNotNull(shadowOf(controller.get()).lastForegroundNotification)
        assertTrue(FocusTimerManager.timerState.value.isSessionActive)
    }

    @Test
    fun sessionEnding_stopsTheService() {
        controller.create()
        startCommand(Intent().setAction(FocusTimerService.ACTION_START), 1)
        idle()

        startCommand(Intent().setAction(FocusTimerService.ACTION_DISCARD), 2)
        idle()

        assertTrue(isStoppedBySelf())
    }

    @Test
    fun aNotificationActionAfterTheSessionEnded_stopsTheService() {
        controller.create()
        startCommand(Intent().setAction(FocusTimerService.ACTION_PAUSE), 1)
        idle()

        assertTrue(isStoppedBySelf())
    }

    @Test
    fun aCountdown_armsItsPhaseEndChime_andPausingCancelsIt() {
        FocusTimerManager.setMode(totalPhaseSeconds = 25 * 60, isRestPhase = false)
        controller.create()
        startCommand(Intent().setAction(FocusTimerService.ACTION_START), 1)
        idle()

        val chime = chimeAlarm()
        assertNotNull("the phase end rings", chime)
        assertEquals(appRule.container.clock.millis() + 25 * 60_000L, chime!!.triggerAtMs)
        assertNotNull(shadowOf(controller.get()).lastForegroundNotification)

        startCommand(Intent().setAction(FocusTimerService.ACTION_PAUSE), 2)
        idle()
        assertTrue(FocusTimerManager.timerState.value.isPaused)
        assertNull("a paused phase doesn't ring", chimeAlarm())
    }

    @Test
    fun swipingTheAppAway_endsTheSession_withoutLoggingIt() {
        FocusTimerManager.setMode(totalPhaseSeconds = 60, isRestPhase = false)
        controller.create()
        startCommand(Intent().setAction(FocusTimerService.ACTION_START), 1)
        idle()

        controller.get().onTaskRemoved(null)
        idle()

        assertFalse(FocusTimerManager.timerState.value.isSessionActive)
        assertNull(chimeAlarm())
        assertTrue(isStoppedBySelf())
    }

    @Test
    fun aStopFromTheNotification_endsTheSession() {
        FocusTimerManager.setMode(totalPhaseSeconds = 60, isRestPhase = false)
        controller.create()
        startCommand(Intent().setAction(FocusTimerService.ACTION_START), 1)
        idle()

        startCommand(Intent().setAction(FocusTimerService.ACTION_STOP), 2)
        idle()

        assertFalse(FocusTimerManager.timerState.value.isSessionActive)
        assertTrue(isStoppedBySelf())
    }

    @Test
    fun theNotificationsActions_areInTheAppsLanguage() {
        drive { appRule.container.settingsRepository.saveAppLocaleCode("de") }
        // Built after the change: the service takes the language when it is created.
        controller.destroy()
        controller = Robolectric.buildService(FocusTimerService::class.java)
        FocusTimerManager.setMode(totalPhaseSeconds = 60, isRestPhase = false)
        controller.create()
        startCommand(Intent().setAction(FocusTimerService.ACTION_START), 1)
        idle()

        val actions = shadowOf(controller.get()).lastForegroundNotification.actions.map { it.title.toString() }
        assertEquals(listOf("Pausieren", "Stoppen"), actions)
    }

    private fun chimeAlarm() = ApplicationProvider.getApplicationContext<android.content.Context>().allAlarms()
        .firstOrNull { it.intent.component?.className == TimerSoundReceiver::class.java.name }

    private fun startCommand(intent: Intent?, startId: Int) {
        controller.get().onStartCommand(intent, 0, startId)
    }

    private fun isStoppedBySelf(): Boolean = shadowOf(controller.get()).isStoppedBySelf
}
