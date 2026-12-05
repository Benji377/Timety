package io.github.benji377.timety.uiflow

import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.sweep.SweepTest
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.ui.components.mood.labelRes
import io.github.benji377.timety.ui.navigation.BottomNavItem
import io.github.benji377.timety.ui.screens.settings.SettingsPage
import io.github.benji377.timety.ui.screens.stats.StatsPage
import io.github.benji377.timety.util.datetime.AppDateUtils
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Mood from Home to the Calendar and Stats: two ratings make the day's average, one can be
 * removed on the Mood page, and switching mood off hides it everywhere but keeps the check-ins.
 */
class MoodCalendarTest : SweepTest() {
    private val today get() = LocalDate.now(container.clock)

    private fun ratingsToday(): List<DayRating> =
        drive { container.moodCheckInRepository.getForDay(AppDateUtils.dayKey(today)) }
            .mapNotNull { DayRating.fromValue(it.rating) }.sorted()

    /** Moves the clock to [hour] today and back to Home, which reads the time when it opens. */
    private fun at(hour: Int) {
        container.clock.travelTo(today.atTime(LocalTime.of(hour, 0)).atZone(ZoneId.systemDefault()).toInstant())
        openTab(BottomNavItem.Focus)
        openTab(BottomNavItem.Home)
    }

    @Test
    fun twoRatingsAverageInTheCalendar_oneIsRemoved_andSwitchingOffHidesMoodButKeepsIt() {
        // The default set times are 9:00, 13:00 and 17:00.
        drive { container.settingsRepository.saveMoodFrequency(MoodFrequency.SET_TIMES) }
        launch(seed = false)
        at(10)

        expect(str(R.string.moodCheckInTitle), "a set time has passed, so Home asks")
        tap(str(DayRating.BAD.labelRes))
        assertEquals(listOf(DayRating.BAD), ratingsToday())
        expectGone(str(R.string.moodCheckInTitle))

        at(14)
        expect(str(R.string.moodCheckInTitle), "after the next set time Home asks again")
        tap(str(DayRating.GREAT.labelRes))
        assertEquals(listOf(DayRating.BAD, DayRating.GREAT).sorted(), ratingsToday())

        tapDesc(str(R.string.commonTooltipCalendar))
        expect("50%", "the calendar shows the day's average of bad and great", substring = true)
        pressBack()

        tapDesc(str(R.string.commonTooltipStats))
        tap(str(StatsPage.MOOD.titleRes))
        // Today's cell reads its percent; tapping it opens the day with its check-ins.
        tapDesc(": 50%", substring = true)
        tapDesc(str(R.string.commonLabelRemove))
        assertEquals("one check-in is removed", 1, ratingsToday().size)
        pressBack()
        pressBack()
        pressBack()

        at(18)
        expect(str(R.string.moodCheckInTitle))
        openTab(BottomNavItem.Settings)
        tap(str(SettingsPage.MOOD.summaryRes))
        tap(str(R.string.settingsLabelMoodCheckIns))
        assertFalse(drive { container.settingsRepository.moodScheduleFlow.first() }.enabled)
        pressBack()

        openTab(BottomNavItem.Home)
        expectGone(str(R.string.moodCheckInTitle))
        tapDesc(str(R.string.commonTooltipCalendar))
        expect(str(R.string.calendarTitle))
        assertFalse("the calendar's mood row is hidden", exists("%", substring = true))
        pressBack()
        tapDesc(str(R.string.commonTooltipStats))
        scrollThrough()
        assertFalse("the Stats mood row is hidden", exists(str(StatsPage.MOOD.titleRes)))
        assertEquals("the check-in is kept", 1, ratingsToday().size)
    }
}
