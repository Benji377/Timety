package io.github.benji377.timety

import android.app.Application
import android.util.Log
import io.github.benji377.timety.di.AppContainer
import io.github.benji377.timety.di.DefaultAppContainer
import io.github.benji377.timety.services.FocusDndController
import io.github.benji377.timety.services.NotificationService
import io.github.benji377.timety.services.ReminderScheduler
import io.github.benji377.timety.util.deleteLegacyAvatar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application entry point that builds the DI container and resyncs reminder alarms on process start.
 */
class TimetyApplication : Application() {
    lateinit var container: AppContainer

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = DefaultAppContainer(this)
        NotificationService(this).ensureChannels()

        applicationScope.launch { deleteLegacyAvatar(filesDir) }

        applicationScope.launch {
            // Self-heal all reminder alarms on process start: a force-stop wipes them, and on
            // a fresh install nothing else arms the daily notifications until a reboot.
            try {
                ReminderScheduler.resyncAll(this@TimetyApplication)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to resync reminder alarms on start", e)
            }
        }

        applicationScope.launch {
            // FocusTimerManager's state always starts idle on a fresh process, so a stored
            // interruption filter at this point can only be orphaned - the process that owned it
            // was killed (e.g. by the OS) before FocusTimerService could restore DND on its own.
            try {
                FocusDndController(this@TimetyApplication, container.settingsRepository)
                    .restoreIfOwned()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to restore orphaned DND filter", e)
            }
        }
    }

    private companion object {
        const val TAG = "TimetyApplication"
    }
}
