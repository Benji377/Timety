package io.github.benji377.timety

import android.app.Application
import android.util.Log
import io.github.benji377.timety.di.AppContainer
import io.github.benji377.timety.di.DefaultAppContainer
import io.github.benji377.timety.services.FocusDndController
import io.github.benji377.timety.services.NotificationService
import io.github.benji377.timety.util.deleteLegacyAvatar
import io.github.benji377.timety.util.inAppLanguage
import io.github.benji377.timety.widget.keepWidgetsCurrent
import kotlinx.coroutines.flow.withIndex
import kotlinx.coroutines.launch

/**
 * Application entry point that builds the DI container and resyncs reminder alarms on process start.
 * Open so the JVM tests can run it without its startup work.
 */
open class TimetyApplication : Application() {
    lateinit var container: AppContainer

    override fun onCreate() {
        super.onCreate()
        startUp()
    }

    protected open fun createContainer(): AppContainer = DefaultAppContainer(this)

    /** Builds the container, then heals what a killed process may have left behind. */
    open fun startUp() {
        container = createContainer()
        NotificationService(this, container.clock).ensureChannels()
        val applicationScope = container.applicationScope

        applicationScope.launch { deleteLegacyAvatar(filesDir) }
        container.keepWidgetsCurrent()

        // Channel names and widgets carry text in the app's language: name the channels in it once
        // the setting is read, and redo both whenever it changes.
        applicationScope.launch {
            container.settingsRepository.appLocaleCode.flow.withIndex().collect { (index, _) ->
                NotificationService(inAppLanguage(), container.clock).ensureChannels()
                if (index > 0) container.widgets.refreshAll()
            }
        }

        applicationScope.launch {
            // Self-heal all reminder alarms on process start: a force-stop wipes them, and on
            // a fresh install nothing else arms the daily notifications until a reboot.
            try {
                container.reminders.resyncAll()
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
