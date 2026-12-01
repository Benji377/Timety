package io.github.benji377.timety.util.stats

import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class MoodStatsTest {
    private fun row(key: String, value: Int) = MoodCheckInEntity(dayKey = key, rating = value, createdAt = Instant.EPOCH)

    @Test
    fun percent_isNullWithoutCheckIns() {
        assertNull(MoodStats.percent(emptyList()))
    }

    @Test
    fun percent_ofASingleCheckIn_keepsItsFace() {
        val expected = mapOf(DayRating.BAD to 0, DayRating.OK to 50, DayRating.GREAT to 100)
        expected.forEach { (rating, percent) ->
            assertEquals(percent, MoodStats.percent(listOf(rating)))
            assertEquals(rating, MoodStats.band(percent))
        }
    }

    @Test
    fun percent_ofAMixedDay_isTheRoundedAverage() {
        assertEquals(50, MoodStats.percent(listOf(DayRating.BAD, DayRating.GREAT)))
        assertEquals(67, MoodStats.percent(listOf(DayRating.OK, DayRating.OK, DayRating.GREAT)))
        assertEquals(33, MoodStats.percent(listOf(DayRating.BAD, DayRating.OK, DayRating.OK)))
    }

    @Test
    fun average_roundsToTheNearestPercent() {
        assertNull(MoodStats.average(emptyList()))
        assertEquals(67, MoodStats.average(listOf(100, 50, 50)))
    }

    @Test
    fun band_boundaries() {
        val expected = mapOf(
            0 to DayRating.BAD, 33 to DayRating.BAD,
            34 to DayRating.OK, 66 to DayRating.OK,
            67 to DayRating.GREAT, 100 to DayRating.GREAT,
        )
        assertEquals(expected, expected.keys.associateWith(MoodStats::band))
    }

    @Test
    fun byDay_averagesEachDay_andSkipsBrokenRows() {
        val moods = MoodStats.byDay(
            listOf(
                row("2026-10-01", 3), row("2026-10-02", 1), row("2026-10-02", 3),
                row("not-a-day", 2), row("2026-10-03", 9),
            )
        )
        assertEquals(
            mapOf(LocalDate.of(2026, 10, 1) to 100, LocalDate.of(2026, 10, 2) to 50),
            moods,
        )
    }

    @Test
    fun percentages_emptyWhenNothingRated() {
        assertEquals(emptyMap<DayRating, Int>(), MoodStats.percentages(emptyList()))
    }

    @Test
    fun percentages_alwaysAddUpTo100() {
        val thirds = MoodStats.percentages(listOf(DayRating.BAD, DayRating.OK, DayRating.GREAT))
        assertEquals(100, thirds.values.sum())
        // The leftover point goes to the better mood on a tie.
        assertEquals(34, thirds[DayRating.GREAT])

        val sevenths = MoodStats.percentages(List(4) { DayRating.GREAT } + List(2) { DayRating.OK } + DayRating.BAD)
        assertEquals(mapOf(DayRating.GREAT to 57, DayRating.OK to 29, DayRating.BAD to 14), sevenths)
    }

    @Test
    fun percentages_unratedMoodsAreZero() {
        assertEquals(
            mapOf(DayRating.BAD to 0, DayRating.OK to 0, DayRating.GREAT to 100),
            MoodStats.percentages(listOf(DayRating.GREAT, DayRating.GREAT)),
        )
    }

    @Test
    fun shouldPromptToday_onlyFromTheCheckupTime_untilRated() {
        val checkup = LocalTime.of(20, 0)
        assertFalse(MoodStats.shouldPromptToday(false, LocalTime.of(19, 59), checkup))
        assertTrue(MoodStats.shouldPromptToday(false, LocalTime.of(20, 0), checkup))
        assertFalse(MoodStats.shouldPromptToday(true, LocalTime.of(22, 0), checkup))
    }
}
