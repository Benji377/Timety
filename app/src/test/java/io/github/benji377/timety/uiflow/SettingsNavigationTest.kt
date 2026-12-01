package io.github.benji377.timety.uiflow

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.benji377.timety.MainActivity
import io.github.benji377.timety.R
import io.github.benji377.timety.TimetyApplication
import io.github.benji377.timety.data.model.focus.DailyFocusTarget
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.testutil.dismissExactAlarmPrompt
import io.github.benji377.timety.ui.screens.settings.SettingsPage
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import io.github.benji377.timety.util.reminder.MoodSchedule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalTime

/**
 * Walks the split settings screen: the landing page lists every [SettingsPage], each page opens
 * from it, a switch on a subpage really persists, and the Focus screen's goal badge lands
 * directly on the Focus page.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class SettingsNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val settings get() = (context.applicationContext as TimetyApplication).container.settingsRepository

    private fun str(resId: Int): String = context.getString(resId)

    @Before
    fun seedSettings() {
        runBlocking {
            settings.saveShowHomeGreeting(true)
            // The Focus screen only shows its goal badge on days with a target.
            settings.saveDailyGoalMins(30)
            settings.saveDailyGoalWeekdays(DailyFocusTarget.ALL_WEEKDAYS)
        }
        compose.dismissExactAlarmPrompt()
    }

    @After
    fun restoreSettings() {
        runBlocking {
            settings.saveShowHomeGreeting(true)
            settings.saveDailyGoalMins(DailyFocusTarget.DEFAULT_MINUTES)
            resetMood()
        }
    }

    @Test
    fun landingPage_listsAndOpensEveryPage() {
        openSettingsTab()

        SettingsPage.entries.forEach { page ->
            compose.onNodeWithText(str(page.summaryRes)).assertIsDisplayed()
        }

        SettingsPage.entries.forEach { page ->
            // By summary: the Focus and Tasks titles also label bottom tabs.
            compose.onNodeWithText(str(page.summaryRes)).performClick()
            compose.waitForIdle()
            // The summary only exists on the landing page, so its absence proves we navigated.
            assertTrue(
                "${page.name} should replace the landing page",
                compose.onAllNodesWithText(str(page.summaryRes)).fetchSemanticsNodes().isEmpty(),
            )
            compose.onNodeWithText(str(page.titleRes)).assertIsDisplayed()
            pressBack()
            compose.onNodeWithText(str(page.summaryRes)).assertIsDisplayed()
        }
    }

    @Test
    fun greetingSwitch_onGeneralPage_persists() {
        openSettingsTab()
        compose.onNodeWithText(str(SettingsPage.GENERAL.titleRes)).performClick()
        compose.waitForIdle()

        val greetingRow = compose.onNodeWithText(str(R.string.settingsLabelShowGreeting))
        greetingRow.assertIsOn()
        greetingRow.performClick()

        assertTrue(
            "turning the switch off should store the setting",
            awaitTrue { runBlocking { settings.showHomeGreetingFlow.first() } == false },
        )
        // The switch reflects the stored value, which lands after a DataStore write off the main thread.
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodes(hasText(str(R.string.settingsLabelShowGreeting)) and isOff())
                .fetchSemanticsNodes().isNotEmpty()
        }

        // Leaving and re-entering the page must show the stored value, not a reset default.
        pressBack()
        compose.onNodeWithText(str(SettingsPage.GENERAL.titleRes)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(str(R.string.settingsLabelShowGreeting)).assertIsOff()
    }

    @Test
    fun moodPage_editsTimesAndWeekdays_butKeepsTheLastOfEach() {
        openSettingsTab()
        compose.onNodeWithText(str(SettingsPage.MOOD.summaryRes)).performClick()
        compose.waitForIdle()
        awaitText(str(R.string.settingsMoodEndOfDay))
        compose.onNodeWithText(str(R.string.settingsMoodEndOfDay)).performClick()
        compose.onNodeWithText(str(R.string.settingsMoodSetTimes)).performClick()

        val use24HourFormat = runBlocking { settings.use24HourFormatFlow.first() }
        val labels = listOf(9, 13, 17).map { AppDateFormatUtils.formatTime(LocalTime.of(it, 0), use24HourFormat) }
        awaitText(labels.last())
        compose.onNodeWithText(labels[0]).performClick()
        compose.onNodeWithText(labels[1]).performClick()
        assertTrue(awaitTrue { mood().times == listOf(LocalTime.of(17, 0)) })

        runBlocking {
            settings.removeMoodTime(17 * 60)
            (1..7).forEach { settings.toggleMoodWeekday(it) }
        }
        assertEquals("the last time stays", listOf(LocalTime.of(17, 0)), mood().times)
        assertEquals("the last weekday stays", setOf(7), mood().weekdays)
    }

    @Test
    fun moodTimes_areSortedDistinct_andLimited() = runBlocking {
        (0 until MoodSchedule.MAX_TIMES + 2).forEach { settings.addMoodTime(it) }
        settings.addMoodTime(9 * 60)
        val times = mood().times
        assertEquals(MoodSchedule.MAX_TIMES, times.size)
        assertEquals(times.distinct().sorted(), times)
    }

    private fun mood(): MoodSchedule = runBlocking { settings.moodScheduleFlow.first() }

    private fun awaitText(text: String) = compose.waitUntil(timeoutMillis = 5_000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    /** The default set times on every weekday, asked once a day. */
    private suspend fun resetMood() {
        settings.saveMoodFrequency(MoodFrequency.END_OF_DAY)
        MoodSchedule.DEFAULT_TIMES.forEach { settings.addMoodTime(it) }
        val defaults = MoodSchedule.DEFAULT_TIMES
        mood().times.map { it.hour * 60 + it.minute }.filter { it !in defaults }
            .forEach { settings.removeMoodTime(it) }
        defaults.forEach { settings.addMoodTime(it) }
        ((1..7).toSet() - mood().weekdays).forEach { settings.toggleMoodWeekday(it) }
    }

    @Test
    fun focusGoalBadge_opensFocusSettingsPage_andBackReturnsToFocus() {
        compose.onNodeWithText(str(R.string.navigationFocus)).performClick()
        compose.waitForIdle()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("/ 30 m", substring = true).fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithText("/ 30 m", substring = true).performClick()
        compose.waitForIdle()

        compose.onNodeWithText(str(SettingsPage.FOCUS.titleRes)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.settingsLabelFocusGoal)).assertIsDisplayed()

        pressBack()
        assertEquals(
            "back should return to the Focus screen, not the settings landing page",
            1,
            compose.onAllNodesWithText("/ 30 m", substring = true).fetchSemanticsNodes().size,
        )
    }

    private fun openSettingsTab() {
        compose.onNodeWithText(str(R.string.settingsTitle)).performClick()
        compose.waitForIdle()
    }

    private fun pressBack() {
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }
}
