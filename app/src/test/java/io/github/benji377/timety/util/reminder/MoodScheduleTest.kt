package io.github.benji377.timety.util.reminder

import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.data.model.user.MoodFrequency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** When mood prompts fire, when they are skipped, and when Home keeps asking. */
class MoodScheduleTest {
    private val zone = ZoneId.of("Europe/Rome")
    private val today = LocalDate.of(2026, 12, 1)

    private fun at(hour: Int, minute: Int = 0, day: LocalDate = today): ZonedDateTime =
        day.atTime(hour, minute).atZone(zone)

    private fun checkIn(hour: Int, minute: Int = 0) =
        MoodCheckInEntity(dayKey = today.toString(), rating = 2, createdAt = at(hour, minute).toInstant())

    private fun schedule(
        frequency: MoodFrequency = MoodFrequency.EVERY_2_HOURS,
        first: LocalTime = LocalTime.of(9, 0),
        checkup: LocalTime = LocalTime.of(20, 0),
        enabled: Boolean = true,
    ) = MoodSchedule(enabled, frequency, first, checkup)

    @Test
    fun nextPrompt_walksTheDay_andRollsOverAtTheCheckup() {
        val times = generateSequence(schedule().nextPrompt(at(0))) { schedule().nextPrompt(it) }
            .takeWhile { it.toLocalDate() == today }.map { it.hour }.toList()
        assertEquals(listOf(9, 11, 13, 15, 17, 19), times)
        assertEquals(at(9, day = today.plusDays(1)), schedule().nextPrompt(at(19)))
    }

    @Test
    fun nextPrompt_neverTakesTheCheckupsTime() {
        val fourHours = schedule(MoodFrequency.EVERY_4_HOURS, first = LocalTime.of(12, 0))
        assertEquals(at(16), fourHours.nextPrompt(at(12)))
        assertEquals("20:00 is the checkup", at(12, day = today.plusDays(1)), fourHours.nextPrompt(at(16)))
    }

    @Test
    fun nextPrompt_isNull_whenOff_onceADay_orStartingAfterTheCheckup() {
        assertNull(schedule(enabled = false).nextPrompt(at(8)))
        assertNull(schedule(MoodFrequency.END_OF_DAY).nextPrompt(at(8)))
        assertNull(schedule(first = LocalTime.of(20, 0)).nextPrompt(at(8)))
        assertNull(schedule(first = LocalTime.of(23, 0), checkup = LocalTime.of(22, 0)).nextPrompt(at(8)))
    }

    @Test
    fun nextPrompt_upToMidnight_doesNotWrap() {
        val late = schedule(first = LocalTime.of(22, 30), checkup = LocalTime.of(23, 59))
        assertEquals(at(22, 30, today.plusDays(1)), late.nextPrompt(at(22, 30)))
    }

    @Test
    fun nextPrompt_keepsTheWallClock_acrossDaylightSaving() {
        val before = LocalDate.of(2027, 3, 27)
        assertEquals(at(9, day = before.plusDays(1)), schedule().nextPrompt(at(19, 30, before)))
    }

    @Test
    fun prompt_isSkipped_afterACheckInWithinHalfAnInterval() {
        assertTrue(schedule().promptsAt(at(11), emptyList()))
        assertFalse(schedule().promptsAt(at(11), listOf(checkIn(10, 0))))
        assertTrue(schedule().promptsAt(at(11), listOf(checkIn(9, 59))))
    }

    @Test
    fun prompt_firingLate_staysOutOfTheNightAndTheCheckup() {
        assertFalse(schedule().promptsAt(at(0, 10), emptyList()))
        assertFalse(schedule().promptsAt(at(20), emptyList()))
        assertTrue(schedule().promptsAt(at(19, 59), emptyList()))
    }

    @Test
    fun home_asksWhileTheLatestPromptIsUnanswered() {
        assertFalse("before the first prompt", schedule().isUnanswered(at(8, 59), emptyList()))
        assertTrue(schedule().isUnanswered(at(9), emptyList()))
        assertFalse("answered", schedule().isUnanswered(at(10, 59), listOf(checkIn(9, 5))))
        assertTrue("the next prompt asks again", schedule().isUnanswered(at(11), listOf(checkIn(9, 5))))
        assertFalse("a skipped prompt doesn't", schedule().isUnanswered(at(11), listOf(checkIn(10, 30))))
        assertFalse(schedule(enabled = false).isUnanswered(at(21), emptyList()))
    }

    @Test
    fun home_onceADay_asksFromTheCheckupUntilRated() {
        val once = schedule(MoodFrequency.END_OF_DAY)
        assertFalse(once.isUnanswered(at(19, 59), emptyList()))
        assertTrue(once.isUnanswered(at(20), emptyList()))
        assertFalse("any check-in of the day counts", once.isUnanswered(at(22), listOf(checkIn(7))))
    }

    @Test
    fun checkup_asksAgain_unlessJustAnswered() {
        val now = at(20).toInstant()
        assertTrue(schedule().checkupAsks(now, listOf(checkIn(15))))
        assertFalse(schedule().checkupAsks(now, listOf(checkIn(19, 5))))
        assertFalse(schedule(MoodFrequency.END_OF_DAY).checkupAsks(now, listOf(checkIn(7))))
        assertFalse(schedule(enabled = false).checkupAsks(now, emptyList()))
    }
}
