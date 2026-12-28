package io.github.benji377.timety.sweep

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sun.net.httpserver.HttpServer
import io.github.benji377.timety.MainActivity
import io.github.benji377.timety.testutil.CurrentTestDispatcher
import io.github.benji377.timety.testutil.SampleData
import io.github.benji377.timety.testutil.ScreenRobot
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.ui.screens.settings.SettingsPage
import org.junit.After
import org.junit.Rule
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.net.InetSocketAddress

/**
 * Base of the sweep: the real [MainActivity] on top of a [TestApplicationRule] container seeded
 * with [SampleData], so every screen, dialog, sheet and picker can be opened once on the JVM.
 *
 * Taps go through [ScreenRobot], which clicks a node's center like a finger: a field whose overlay
 * swallows taps (#299) fails here instead of on a phone.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
abstract class SweepTest : ScreenRobot {
    protected val appRule = TestApplicationRule()

    // Compose runs its effects on the app's dispatcher, so waiting for the screen to settle also
    // runs the app's pending work: no test polls.
    override val compose: ComposeTestRule = createEmptyComposeRule(ComposeUiTestConfig(effectContext = appRule.dispatcher))

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(appRule).around(compose)

    protected val app get() = appRule.app
    override val context: Context get() = appRule.app
    protected val container get() = appRule.container
    protected lateinit var data: SampleData
    private var scenario: ActivityScenario<MainActivity>? = null

    // Location searches go to this stub on 127.0.0.1, never to the public server.
    private val locationServer: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/api/") { exchange ->
            val bytes = STUB_LOCATION_RESPONSE.toByteArray()
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        start()
    }

    /** Seeds [SampleData] and starts the app on Home. */
    protected fun launch(seed: Boolean = true) {
        data = drive {
            container.settingsRepository.saveLocationApiEndpoint("http://127.0.0.1:${locationServer.address.port}/api")
            if (seed) SampleData.seed(container) else SampleData.empty()
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        CurrentTestDispatcher.idler = compose::waitForIdle
        compose.waitForIdle()
    }

    @After
    fun closeApp() {
        scenario?.close()
        locationServer.stop(0)
    }

    protected fun scenario(block: (MainActivity) -> Unit) {
        scenario!!.onActivity(block)
    }

    /** The activity the app started last: launchers start from the activity, plain links from either. */
    protected fun nextActivity(): Intent? {
        var intent: Intent? = null
        scenario { intent = shadowOf(it).nextStartedActivity }
        return intent ?: shadowOf(app).nextStartedActivity
    }

    /**
     * Opens a settings page from the landing page, by its summary: some titles also label bottom
     * tabs. A page that isn't on the landing list opens from the top bar button named after it.
     */
    protected fun openSettingsPage(page: SettingsPage) {
        if (page.onLanding) tap(str(page.summaryRes)) else tapDesc(str(page.titleRes))
        expect(str(page.titleRes))
    }

    override fun pressBack() {
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    protected companion object {
        const val STUB_PLACE = "Café Central"
        const val STUB_LOCATION_RESPONSE = """{"features":[{"properties":{"name":"$STUB_PLACE","city":"Vienna",
            "country":"Austria","osm_value":"cafe"},"geometry":{"coordinates":[16.36,48.21]}}]}"""
    }
}
