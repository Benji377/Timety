package io.github.benji377.timety.services

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.value
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * Auto-DND: on during a focus phase, off again with the user's own filter restored, lifted in
 * breaks when asked to, and never touched without notification policy access.
 */
@RunWith(RobolectricTestRunner::class)
class FocusDndControllerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val manager = context.getSystemService(NotificationManager::class.java)
    @get:Rule
    val appRule = TestApplicationRule()

    private val container get() = appRule.container
    private val settings get() = container.settingsRepository
    private lateinit var dnd: FocusDndController

    @Before
    fun setUp() {
        dnd = FocusDndController(context, settings)
        shadowOf(manager).setNotificationPolicyAccessGranted(true)
        manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        drive { settings.saveAutoDndEnabled(true) }
    }


    private fun sync(active: Boolean, rest: Boolean = false) = drive { dnd.syncForSessionState(active, rest) }

    @Test
    fun aFocusPhase_turnsDndOn_andTheEndRestoresTheUsersFilter() {
        manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)

        sync(active = true)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_PRIORITY, manager.currentInterruptionFilter)
        sync(active = true)
        assertEquals("a second sync keeps the original", NotificationManager.INTERRUPTION_FILTER_ALARMS, settings.storedInterruptionFilter.flow.value())

        sync(active = false)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALARMS, manager.currentInterruptionFilter)
        assertNull(settings.storedInterruptionFilter.flow.value())
    }

    @Test
    fun breaks_liftDnd_onlyWhenAskedTo() {
        sync(active = true, rest = true)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_PRIORITY, manager.currentInterruptionFilter)

        drive { settings.saveAutoDndLiftDuringBreaks(true) }
        sync(active = true, rest = true)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, manager.currentInterruptionFilter)
    }

    @Test
    fun autoDndOff_orNoPolicyAccess_leavesTheFilterAlone() {
        drive { settings.saveAutoDndEnabled(false) }
        sync(active = true)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, manager.currentInterruptionFilter)

        drive { settings.saveAutoDndEnabled(true) }
        shadowOf(manager).setNotificationPolicyAccessGranted(false)
        sync(active = true)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, manager.currentInterruptionFilter)
        assertNull(settings.storedInterruptionFilter.flow.value())
    }

    @Test
    fun aKilledSession_isRestoredAtTheNextStart_evenWithAccessRevoked() {
        sync(active = true)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_PRIORITY, manager.currentInterruptionFilter)

        // A new process: a new controller, the stored filter still there.
        drive { FocusDndController(context, settings).restoreIfOwned() }
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, manager.currentInterruptionFilter)

        sync(active = true)
        shadowOf(manager).setNotificationPolicyAccessGranted(false)
        drive { dnd.restoreIfOwned() }
        assertNull("a stale filter is never applied later", settings.storedInterruptionFilter.flow.value())
    }
}
