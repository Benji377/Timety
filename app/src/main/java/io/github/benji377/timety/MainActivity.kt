package io.github.benji377.timety

import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import io.github.benji377.timety.data.repository.ThemeMode
import io.github.benji377.timety.di.appContainer
import io.github.benji377.timety.ui.components.common.LocalSnackbars
import io.github.benji377.timety.ui.components.common.rememberSnackbars
import io.github.benji377.timety.ui.navigation.AppRoute
import io.github.benji377.timety.ui.navigation.BottomNavRoutes
import io.github.benji377.timety.ui.screens.MainScreen
import io.github.benji377.timety.ui.theme.TimetyTheme
import io.github.benji377.timety.ui.utils.DateFormatSettings
import io.github.benji377.timety.ui.utils.LocalClock
import io.github.benji377.timety.ui.utils.LocalDateFormatSettings
import io.github.benji377.timety.ui.utils.LocalTaskSkeleton
import io.github.benji377.timety.util.LocaleHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.Locale

/** Single-activity entry point that sets up localization, theme, and the Compose UI tree. */
class MainActivity : ComponentActivity() {
    // Locale code applied when this Activity's base context was attached. Used to
    // detect a language change and recreate the Activity so resources reload.
    private var appliedLocaleCode: String = "system"

    // One-shot navigation request carried by the launching intent (app shortcut or widget tap):
    // a nav route string that MainScreen consumes once and then clears.
    private val navTarget = MutableStateFlow<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        navTarget.value = intent.navTargetExtra()
    }

    override fun attachBaseContext(newBase: Context) {
        // The one wait for the settings: everything after reads them at once, so the first frame
        // already has the user's theme, language and inputs.
        val settings = newBase.appContainer.settingsRepository
        runBlocking { settings.awaitLoaded() }
        appliedLocaleCode = settings.appLocaleCode.value
        // Also the default for dates and numbers formatted without a context; back on the device's
        // language, that is the device's locale again.
        Locale.setDefault(LocaleHelper.localeOf(appliedLocaleCode) ?: Resources.getSystem().configuration.locales[0])
        super.attachBaseContext(LocaleHelper.wrap(newBase, appliedLocaleCode))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // targetSdk 35+ enforces edge-to-edge on Android 15; opting in explicitly keeps the
        // rendering identical on older OS versions.
        enableEdgeToEdge()

        val settings = appContainer.settingsRepository
        // Only a fresh launch carries a request; a rebuild (rotation, language change) would replay it.
        if (savedInstanceState == null) navTarget.value = intent?.navTargetExtra()

        // Before the first frame, so a capture or the recents preview can't catch the content.
        applyScreenCaptureBlock(settings.blockScreenCapture.value)
        lifecycleScope.launch {
            settings.blockScreenCapture.flow.collect { applyScreenCaptureBlock(it) }
        }

        // Recreate the Activity when the selected language changes.
        lifecycleScope.launch {
            settings.appLocaleCode.flow.collect { code ->
                if (code != appliedLocaleCode) recreate()
            }
        }

        setContent {
            val themePref by settings.themePref.flow.collectAsState(initial = settings.themePref.value)
            val darkTheme = when (themePref) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            val use24HourFormat by settings.use24HourFormat.flow.collectAsState(initial = settings.use24HourFormat.value)
            val dateFormatCode by settings.dateFormat.flow.collectAsState(initial = settings.dateFormat.value)
            val taskSkeleton by settings.taskSkeleton.flow.collectAsState(initial = settings.taskSkeleton.value)

            TimetyTheme(darkTheme = darkTheme) {
                val snackbars = rememberSnackbars()
                CompositionLocalProvider(
                    LocalDateFormatSettings provides DateFormatSettings(
                        use24HourFormat,
                        dateFormatCode
                    ),
                    LocalSnackbars provides snackbars,
                    LocalTaskSkeleton provides taskSkeleton,
                    LocalClock provides appContainer.clock,
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        val pendingNavTarget by navTarget.collectAsState()
                        MainScreen(
                            navTarget = pendingNavTarget,
                            onNavTargetConsumed = { navTarget.value = null }
                        )
                    }
                }
            }
        }
    }

    private fun applyScreenCaptureBlock(block: Boolean) {
        if (block) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    companion object {
        /**
         * Intent extra naming a navigation route (an [AppRoute][io.github.benji377.timety.ui.navigation.AppRoute]
         * or bottom-tab route string) to open once the UI is up. Set by the static app shortcuts
         * in `res/xml/shortcuts.xml` and by widget tap intents.
         */
        const val EXTRA_NAV_TARGET = "navTarget"

        // Shortcuts and widgets only open a tab or a single item; other routes from outside are ignored.
        private val EXTERNAL_DETAIL_ROUTES = setOf(
            AppRoute.TASK_DETAIL.route,
            AppRoute.RECURRING_TASK_DETAIL.route,
            AppRoute.HABIT_DETAIL.route,
        )

        private fun Intent.navTargetExtra(): String? =
            getStringExtra(EXTRA_NAV_TARGET)?.takeIf { route ->
                route in BottomNavRoutes || route.substringBefore('/') in EXTERNAL_DETAIL_ROUTES
            }
    }
}
