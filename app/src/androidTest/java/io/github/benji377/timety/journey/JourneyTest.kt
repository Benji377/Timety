package io.github.benji377.timety.journey

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import io.github.benji377.timety.MainActivity
import io.github.benji377.timety.TimetyApplication
import io.github.benji377.timety.di.AppContainer
import io.github.benji377.timety.services.FocusTimerManager
import io.github.benji377.timety.testutil.ScreenRobot
import io.github.benji377.timety.testutil.dismissExactAlarmPrompt
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Before
import org.junit.Rule
import org.junit.rules.RuleChain
import java.io.FileInputStream
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Base of the user journeys: the real [MainActivity] on the real application container, on a
 * device. Before and after each journey the app is wiped the way a restore of an empty backup
 * does it (every table, every setting, every alarm), so journeys never see each other's data.
 */
abstract class JourneyTest : ScreenRobot {
    override val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    protected val app get() = context.applicationContext as TimetyApplication
    protected val container: AppContainer get() = app.container
    protected val settings get() = container.settingsRepository

    private val permission: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
    override val compose: ComposeTestRule = createEmptyComposeRule()

    private var lastTap: Offset? = null
    private val failureCapture = FailureCapture({ lastTap }, { screenText() }, ::cleanUp)

    // The notification permission has to be in place before the activity starts, or its prompt
    // covers the screen and swallows the first taps. A failure is captured inside the compose
    // rule, while the screen is still there.
    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(permission).around(compose).around(failureCapture)

    private var scenario: ActivityScenario<MainActivity>? = null

    /** Settings a journey runs under, applied after the wipe and before the app starts. */
    protected open suspend fun configure() = Unit

    @Before
    fun startFresh() {
        setClock()
        FocusTimerManager.stopTimer(discard = true)
        wipe()
        runBlocking {
            // A new install's short forms, which the wipe alone doesn't bring back.
            settings.applyNewInstallFormPreset()
            // The location search must never reach a real server from a test.
            settings.saveLocationApiEndpoint(UNREACHABLE_ENDPOINT)
            configure()
        }
        launch()
    }

    // Run by failureCapture after each journey, pass or fail.
    private fun cleanUp() {
        scenario?.close()
        FocusTimerManager.stopTimer(discard = true)
        wipe()
        context.getSystemService(NotificationManager::class.java).cancelAll()
    }

    /** Clears every table, setting and alarm, as a restore of an empty backup does. */
    protected fun wipe() {
        runBlocking { container.backupService.importFromJson(JSONObject().put("payloadType", "user_data")) }
            .getOrThrow()
    }

    // Every journey starts at the same moment, on CI as here, so a run never depends on the hour:
    // a weekday morning with the day ahead. The test emulator is a debug build, which lets the
    // shell's root set the clock; the device stops correcting it from the network first.
    private fun setClock() {
        shell("settings put global auto_time 0")
        shell("su 0 date ${START.format(DATE_COMMAND)}")
        val now = LocalDateTime.now()
        check(Duration.between(START, now).abs() < Duration.ofMinutes(1)) { "The clock stayed at $now" }
    }

    private fun shell(command: String) {
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
            .use { output -> FileInputStream(output.fileDescriptor).use { val _ = it.readBytes() } }
    }

    private fun launch() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.dismissExactAlarmPrompt()
        compose.waitForIdle()
    }

    /** Closes the app and opens it again, as after swiping it away. */
    protected fun relaunch() {
        scenario?.close()
        launch()
    }

    override fun onTap(at: Offset) {
        lastTap = at
    }

    override fun pressBack() {
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private companion object {
        // Port 9 is "discard": nothing listens there, so a search fails at once.
        const val UNREACHABLE_ENDPOINT = "http://127.0.0.1:9/api"

        /** When every journey starts, in the device's time zone. */
        val START: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)

        // The shell's date command takes MMDDhhmmYYYY.ss.
        val DATE_COMMAND: DateTimeFormatter = DateTimeFormatter.ofPattern("MMddHHmmyyyy.ss")
    }
}
