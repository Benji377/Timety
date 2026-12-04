package io.github.benji377.timety.services

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.benji377.timety.testutil.TestAppContainer
import io.github.benji377.timety.testutil.value
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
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
    private lateinit var container: TestAppContainer
    private val settings get() = container.settingsRepository
    private lateinit var dnd: FocusDndController

    @Before
    fun setUp() {
        container = TestAppContainer(context)
        dnd = FocusDndController(context, settings)
        shadowOf(manager).setNotificationPolicyAccessGranted(true)
        manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        runBlocking { settings.saveAutoDndEnabled(true) }
    }

    @After
    fun tearDown() = container.close()

    private fun sync(active: Boolean, rest: Boolean = false) = runBlocking { dnd.syncForSessionState(active, rest) }

    @Test
    fun aFocusPhase_turnsDndOn_andTheEndRestoresTheUsersFilter() {
        manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)

        sync(active = true)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_PRIORITY, manager.currentInterruptionFilter)
        sync(active = true)
        assertEquals("a second sync keeps the original", NotificationManager.INTERRUPTION_FILTER_ALARMS, settings.storedInterruptionFilterFlow.value())

        sync(active = false)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALARMS, manager.currentInterruptionFilter)
        assertNull(settings.storedInterruptionFilterFlow.value())
    }

    @Test
    fun breaks_liftDnd_onlyWhenAskedTo() {
        sync(active = true, rest = true)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_PRIORITY, manager.currentInterruptionFilter)

        runBlocking { settings.saveAutoDndLiftDuringBreaks(true) }
        sync(active = true, rest = true)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, manager.currentInterruptionFilter)
    }

    @Test
    fun autoDndOff_orNoPolicyAccess_leavesTheFilterAlone() {
        runBlocking { settings.saveAutoDndEnabled(false) }
        sync(active = true)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, manager.currentInterruptionFilter)

        runBlocking { settings.saveAutoDndEnabled(true) }
        shadowOf(manager).setNotificationPolicyAccessGranted(false)
        sync(active = true)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, manager.currentInterruptionFilter)
        assertNull(settings.storedInterruptionFilterFlow.value())
    }

    @Test
    fun aKilledSession_isRestoredAtTheNextStart_evenWithAccessRevoked() {
        sync(active = true)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_PRIORITY, manager.currentInterruptionFilter)

        // A new process: a new controller, the stored filter still there.
        runBlocking { FocusDndController(context, settings).restoreIfOwned() }
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, manager.currentInterruptionFilter)

        sync(active = true)
        shadowOf(manager).setNotificationPolicyAccessGranted(false)
        runBlocking { dnd.restoreIfOwned() }
        assertNull("a stale filter is never applied later", settings.storedInterruptionFilterFlow.value())
    }
}
