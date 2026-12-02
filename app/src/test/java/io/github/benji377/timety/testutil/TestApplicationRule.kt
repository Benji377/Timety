package io.github.benji377.timety.testutil

import android.Manifest
import android.app.AlarmManager
import androidx.test.core.app.ApplicationProvider
import io.github.benji377.timety.TimetyApplication
import io.github.benji377.timety.di.AppContainer
import io.github.benji377.timety.widget.MidnightWidgetRefresh
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager

/**
 * Puts a [TestAppContainer] into the Robolectric [TimetyApplication], for code that reads the
 * application's container itself: receivers, [ReminderScheduler][io.github.benji377.timety.services.ReminderScheduler]
 * and the widget actions. Exact alarms and notifications are allowed, like on a set-up phone.
 *
 * It first waits for the resync `TimetyApplication.onCreate` starts, so that one can't arm alarms
 * from the real container in the middle of a test.
 */
class TestApplicationRule : ExternalResource() {
    val app: TimetyApplication = ApplicationProvider.getApplicationContext()
    lateinit var container: TestAppContainer
        private set
    private lateinit var original: AppContainer

    override fun before() {
        loadSettingsStore(app)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        // The midnight refresh is the last alarm the startup resync arms before the item reminders.
        awaitTrue(STARTUP_TIMEOUT_MS) { isMidnightRefreshArmed() }
        settle()
        original = app.container
        container = TestAppContainer(app)
        app.container = container
    }

    override fun after() {
        app.container = original
        container.close()
    }

    private fun isMidnightRefreshArmed(): Boolean =
        shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.any {
            shadowOf(it.operation ?: return@any false).savedIntent.action == MidnightWidgetRefresh.ACTION
        }

    private companion object {
        const val STARTUP_TIMEOUT_MS = 10_000L
    }
}
