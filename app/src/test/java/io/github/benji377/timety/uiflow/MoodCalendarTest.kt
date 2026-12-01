package io.github.benji377.timety.uiflow

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.benji377.timety.MainActivity
import io.github.benji377.timety.R
import io.github.benji377.timety.TimetyApplication
import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.testutil.dismissExactAlarmPrompt
import io.github.benji377.timety.util.datetime.AppDateUtils
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Rates today from the Home card, then removes the rating again on the Mood page, checking the
 * stored rating and the card at each step. Mood check-ins can also be switched off.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class MoodCalendarTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as TimetyApplication).container

    private fun str(resId: Int): String = context.getString(resId)

    private fun todaysRating(): DayRating? = runBlocking {
        container.moodCheckInRepository.getForDay(AppDateUtils.dayKey(LocalDate.now()))
    }.singleOrNull()?.let { DayRating.fromValue(it.rating) }

    private fun cardShown(shown: Boolean) = compose.waitUntil(timeoutMillis = 5_000) {
        compose.onAllNodesWithText(str(R.string.moodCheckInTitle)).fetchSemanticsNodes().isNotEmpty() == shown
    }

    @Before
    fun askAtAnyTime() {
        // A midnight checkup makes the card show at any time of day.
        runBlocking {
            container.settingsRepository.saveEndOfDayCheckupTime("00:00")
            container.settingsRepository.saveMoodCheckIns(true)
        }
        compose.dismissExactAlarmPrompt()
    }

    /** The settings outlive the test, so later ones would start with them. */
    @After
    fun restoreSettings() {
        runBlocking {
            container.settingsRepository.saveEndOfDayCheckupTime("20:00")
            container.settingsRepository.saveMoodCheckIns(true)
        }
    }

    @Test
    fun ratingToday_onHome_thenRemovingIt_onTheMoodPage() {
        cardShown(true)
        compose.onNodeWithText(str(R.string.moodCheckInTitle)).assertIsDisplayed()

        compose.onNodeWithText(str(R.string.dayRatingGreat)).performClick()
        assertTrue("tapping a face should store today's mood", awaitTrue { todaysRating() == DayRating.GREAT })
        cardShown(false)

        compose.onNodeWithContentDescription(str(R.string.commonTooltipStats)).performClick()
        compose.waitForIdle()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(str(R.string.statsPageMood)))
        compose.onNodeWithText(str(R.string.statsPageMood)).performClick()
        compose.waitForIdle()

        // Today's cell reads its percent; tapping it opens the day with its check-in.
        compose.onNodeWithContentDescription(": 100%", substring = true).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(str(R.string.commonLabelRemove)).performClick()
        assertTrue("removing should delete today's mood", awaitTrue { todaysRating() == null })
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText(str(R.string.moodEmpty)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun switchedOff_hidesTheCardAndTheStatsRow() {
        cardShown(true)
        runBlocking { container.settingsRepository.saveMoodCheckIns(false) }
        cardShown(false)

        compose.onNodeWithContentDescription(str(R.string.commonTooltipStats)).performClick()
        compose.waitForIdle()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(str(R.string.statsPagePatterns)))
        assertTrue(compose.onAllNodesWithText(str(R.string.statsPageMood)).fetchSemanticsNodes().isEmpty())
    }
}
