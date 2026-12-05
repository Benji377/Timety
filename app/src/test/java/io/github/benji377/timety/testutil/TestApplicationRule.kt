package io.github.benji377.timety.testutil

import android.Manifest
import androidx.test.core.app.ApplicationProvider
import io.github.benji377.timety.TimetyApplication
import io.github.benji377.timety.services.NotificationService
import io.github.benji377.timety.widget.keepWidgetsCurrent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.time.Clock

/**
 * Installs a [TestAppContainer] into the Robolectric [TimetyApplication], for code that reads the
 * application's container itself: receivers, the activity and the widget actions. Exact alarms
 * and notifications are allowed, like on a set-up phone. With [realReminders] the container arms
 * real alarms instead of recording the calls.
 *
 * Every coroutine of the app runs on [dispatcher], which is also Main; [idle] and [drive] run
 * them. [Fixtures] read the time from the container's clock.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TestApplicationRule(
    private val realReminders: Boolean = false,
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : ExternalResource() {
    val app: TimetyApplication = ApplicationProvider.getApplicationContext()
    lateinit var container: TestAppContainer
        private set

    override fun before() {
        Dispatchers.setMain(dispatcher)
        CurrentTestDispatcher.dispatcher = dispatcher
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        container = TestAppContainer(app, realReminders, dispatcher)
        app.container = container
        Fixtures.clock = container.clock
        NotificationService(app, container.clock).ensureChannels()
        // The app starts this in TimetyApplication, which tests skip.
        container.keepWidgetsCurrent()
    }

    override fun after() {
        container.close()
        CurrentTestDispatcher.dispatcher = null
        CurrentTestDispatcher.idler = null
        Fixtures.clock = Clock.systemDefaultZone()
        Dispatchers.resetMain()
    }
}
