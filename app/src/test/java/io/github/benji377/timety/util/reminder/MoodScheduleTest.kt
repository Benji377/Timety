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
        frequency: MoodFrequency = MoodFrequency.SET_TIMES,
        times: List<LocalTime> = listOf(9, 13, 17).map { LocalTime.of(it, 0) },
        weekdays: Set<Int> = (1..7).toSet(),
        checkup: LocalTime = LocalTime.of(20, 0),
        enabled: Boolean = true,
    ) = MoodSchedule(enabled, frequency, times, weekdays, checkup)

    // 1 December 2026 is a Tuesday.
    private val notTuesday = (1..7).toSet() - 2

    @Test
    fun nextPrompt_walksTheDay_andRollsOver() {
        val times = generateSequence(schedule().nextPrompt(at(0))) { schedule().nextPrompt(it) }
            .takeWhile { it.toLocalDate() == today }.map { it.hour }.toList()
        assertEquals(listOf(9, 13, 17), times)
        assertEquals(at(9, day = today.plusDays(1)), schedule().nextPrompt(at(17)))
    }

    @Test
    fun nextPrompt_skipsTimesFromTheCheckupOn() {
        val late = schedule(times = listOf(LocalTime.of(20, 0), LocalTime.of(22, 0), LocalTime.of(8, 30)))
        assertEquals(at(8, 30), late.nextPrompt(at(0)))
        assertEquals(at(8, 30, today.plusDays(1)), late.nextPrompt(at(9)))
        assertNull(schedule(times = listOf(LocalTime.of(22, 0))).nextPrompt(at(8)))
    }

    @Test
    fun nextPrompt_isNull_whenOffOrOnceADay() {
        assertNull(schedule(enabled = false).nextPrompt(at(8)))
        assertNull(schedule(MoodFrequency.END_OF_DAY).nextPrompt(at(8)))
    }

    @Test
    fun nextPrompt_waitsForTheNextSelectedWeekday() {
        assertEquals(at(9, day = today.plusDays(1)), schedule(weekdays = notTuesday).nextPrompt(at(8)))
        val tuesdays = schedule(weekdays = setOf(2))
        assertEquals(at(9), tuesdays.nextPrompt(at(8)))
        assertEquals("a week later", at(9, day = today.plusDays(7)), tuesdays.nextPrompt(at(17)))
    }

    @Test
    fun nextPrompt_keepsTheWallClock_acrossDaylightSaving() {
        val before = LocalDate.of(2027, 3, 27)
        assertEquals(at(9, day = before.plusDays(1)), schedule().nextPrompt(at(19, 30, before)))
    }

    @Test
    fun prompt_isSkipped_afterACheckInWithinTheLastHour() {
        assertTrue(schedule().promptsAt(at(13), emptyList()))
        assertFalse(schedule().promptsAt(at(13), listOf(checkIn(12, 0))))
        assertTrue(schedule().promptsAt(at(13), listOf(checkIn(11, 59))))
    }

    @Test
    fun prompt_firingLate_staysOutOfTheNightTheCheckupAndOtherDays() {
        assertFalse(schedule().promptsAt(at(0, 10), emptyList()))
        assertFalse(schedule().promptsAt(at(20), emptyList()))
        assertTrue(schedule().promptsAt(at(19, 59), emptyList()))
        assertFalse(schedule(weekdays = notTuesday).promptsAt(at(13), emptyList()))
    }

    @Test
    fun home_asksWhileTheLatestPromptIsUnanswered() {
        assertFalse("before the first prompt", schedule().isUnanswered(at(8, 59), emptyList()))
        assertTrue(schedule().isUnanswered(at(9), emptyList()))
        assertFalse("answered", schedule().isUnanswered(at(12, 59), listOf(checkIn(9, 5))))
        assertTrue("the next prompt asks again", schedule().isUnanswered(at(13), listOf(checkIn(9, 5))))
        assertFalse("a skipped prompt doesn't", schedule().isUnanswered(at(13), listOf(checkIn(12, 30))))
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
        val now = at(20)
        assertTrue(schedule().checkupAsks(now, listOf(checkIn(17, 5))))
        assertFalse(schedule().checkupAsks(now, listOf(checkIn(19, 5))))
        assertFalse(schedule(MoodFrequency.END_OF_DAY).checkupAsks(now, listOf(checkIn(7))))
        assertFalse(schedule(enabled = false).checkupAsks(now, emptyList()))
    }

    @Test
    fun nothingAsks_onADeselectedWeekday_whateverTheFrequency() {
        MoodFrequency.entries.forEach {
            val off = schedule(it, weekdays = notTuesday)
            assertFalse(off.checkupAsks(at(20), emptyList()))
            assertFalse(off.isUnanswered(at(21), emptyList()))
        }
    }
}
