package io.github.benji377.timety.util.habit

import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.data.model.habit.HabitPauseEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class HabitStreaksTest {
    // A Wednesday; its Monday-based week starts on Oct 26.
    private val today = LocalDate.of(2026, 10, 28)

    private fun habit(
        frequency: HabitFrequency,
        targetCount: Int? = null,
        targetWeekdays: Set<Int>? = null,
    ) = HabitEntity(
        id = "h1",
        name = "Test Habit",
        frequency = frequency,
        targetCount = targetCount,
        targetWeekdays = targetWeekdays,
        createdAt = Instant.EPOCH,
        colorValue = 0,
    )

    private fun oct(vararg days: Int) = days.map { LocalDate.of(2026, 10, it) }

    @Test
    fun daily_countsDaysWithTheNeverMissTwiceRule() {
        // Oct 25 is missed and bridged; today is still open.
        val streaks = HabitStreaks.streaks(habit(HabitFrequency.DAILY), oct(23, 24, 26, 27), today)
        assertEquals(4 to 4, streaks)
    }

    @Test
    fun weeklyExact_countsOnlyScheduledDays() {
        // Every Monday and Friday for three weeks: the gaps between them aren't misses.
        val mondayFriday = habit(HabitFrequency.WEEKLY_EXACT, targetWeekdays = setOf(1, 5))
        val streaks = HabitStreaks.streaks(mondayFriday, oct(12, 16, 19, 23, 26), today)
        assertEquals(5 to 5, streaks)
    }

    @Test
    fun weeklyExact_twoMissedScheduledDaysBreakTheStreak() {
        // Monday 19 and Friday 23 are both missed.
        val mondayFriday = habit(HabitFrequency.WEEKLY_EXACT, targetWeekdays = setOf(1, 5))
        val streaks = HabitStreaks.streaks(mondayFriday, oct(12, 16, 26), today)
        assertEquals(1 to 2, streaks)
    }

    @Test
    fun weeklyExact_ignoresCompletionsOnUnscheduledDays() {
        val mondayFriday = habit(HabitFrequency.WEEKLY_EXACT, targetWeekdays = setOf(1, 5))
        assertEquals(0 to 0, HabitStreaks.streaks(mondayFriday, oct(21, 28), today))
    }

    @Test
    fun weeklyExact_lastScheduledDayCountsOnAnUnscheduledToday() {
        // Today is Wednesday, so Monday 26 is already over: missing it and Friday 23 ends the run.
        val mondayFriday = habit(HabitFrequency.WEEKLY_EXACT, targetWeekdays = setOf(1, 5))
        assertEquals(0 to 2, HabitStreaks.streaks(mondayFriday, oct(16, 19), today))
    }

    @Test
    fun weeklyExact_openScheduledTodayIsNotAMiss() {
        // Today is Friday 30, scheduled but not done yet.
        val mondayFriday = habit(HabitFrequency.WEEKLY_EXACT, targetWeekdays = setOf(1, 5))
        val streaks = HabitStreaks.streaks(mondayFriday, oct(12, 16, 19, 23, 26), LocalDate.of(2026, 10, 30))
        assertEquals(5 to 5, streaks)
    }

    @Test
    fun weeklyExact_afterTheWeeksLastScheduledDayItCounts() {
        // Today is Saturday 31: Friday 30 and Monday 26 were both missed.
        val mondayFriday = habit(HabitFrequency.WEEKLY_EXACT, targetWeekdays = setOf(1, 5))
        val streaks = HabitStreaks.streaks(mondayFriday, oct(23), LocalDate.of(2026, 10, 31))
        assertEquals(0 to 1, streaks)
    }

    @Test
    fun weeklyFlexible_countsWeeksThatMetTheTarget() {
        // Weeks of Oct 5 and Oct 19 met 2x; the week of Oct 12 (1x) is bridged; this week is open.
        val twiceAWeek = habit(HabitFrequency.WEEKLY_FLEXIBLE, targetCount = 2)
        val streaks = HabitStreaks.streaks(twiceAWeek, oct(5, 7, 14, 20, 24, 26), today)
        assertEquals(2 to 2, streaks)
    }

    @Test
    fun weeklyFlexible_metCurrentWeekCounts() {
        val twiceAWeek = habit(HabitFrequency.WEEKLY_FLEXIBLE, targetCount = 2)
        val streaks = HabitStreaks.streaks(twiceAWeek, oct(20, 24, 26, 27), today)
        assertEquals(2 to 2, streaks)
    }

    @Test
    fun weeklyFlexible_twoMissedWeeksBreakTheStreak() {
        // The weeks of Oct 12 and Oct 19 fall short.
        val twiceAWeek = habit(HabitFrequency.WEEKLY_FLEXIBLE, targetCount = 2)
        val streaks = HabitStreaks.streaks(twiceAWeek, oct(5, 7, 14, 20, 26, 27), today)
        assertEquals(1 to 1, streaks)
    }

    @Test
    fun monthlyFlexible_countsMonthsThatMetTheTarget() {
        // August and October met 2x; September (1x) is bridged.
        val twiceAMonth = habit(HabitFrequency.MONTHLY_FLEXIBLE, targetCount = 2)
        val dates = listOf(
            LocalDate.of(2026, 8, 3), LocalDate.of(2026, 8, 20),
            LocalDate.of(2026, 9, 14),
        ) + oct(1, 27)
        assertEquals(2 to 2, HabitStreaks.streaks(twiceAMonth, dates, today))
    }

    @Test
    fun monthlyFlexible_openMonthAndShortFirstMonthAreNotMisses() {
        // July (the first month, 1x) falls short; October has 1 of 2 so far.
        val twiceAMonth = habit(HabitFrequency.MONTHLY_FLEXIBLE, targetCount = 2)
        val dates = listOf(
            LocalDate.of(2026, 7, 31),
            LocalDate.of(2026, 8, 3), LocalDate.of(2026, 8, 20),
            LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30),
        ) + oct(2)
        assertEquals(2 to 2, HabitStreaks.streaks(twiceAMonth, dates, today))
    }

    @Test
    fun monthlyFlexible_monthsRunAcrossTheYearEnd() {
        val twiceAMonth = habit(HabitFrequency.MONTHLY_FLEXIBLE, targetCount = 2)
        val dates = listOf(
            LocalDate.of(2025, 12, 5), LocalDate.of(2025, 12, 30),
            LocalDate.of(2026, 1, 2), LocalDate.of(2026, 1, 9),
        )
        assertEquals(2 to 2, HabitStreaks.streaks(twiceAMonth, dates, LocalDate.of(2026, 1, 15)))
    }

    @Test
    fun monthlyFlexible_twoMissedMonthsBreakTheStreak() {
        // August and September fall short; October is met.
        val twiceAMonth = habit(HabitFrequency.MONTHLY_FLEXIBLE, targetCount = 2)
        val dates = listOf(
            LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 2),
            LocalDate.of(2026, 8, 3),
        ) + oct(1, 2)
        assertEquals(1 to 1, HabitStreaks.streaks(twiceAMonth, dates, today))
    }

    // Pauses: paused steps are left out, as if they didn't exist.

    private fun paused(first: LocalDate, last: LocalDate?) = listOf(HabitPauseEntity("p", "h1", first, last))

    @Test
    fun daily_aPauseKeepsTheStreak_duringAndAfterIt() {
        // Done Oct 1 to 10, paused 11 to 24, done again on the 25th.
        val done = (1..10).map { LocalDate.of(2026, 10, it) }
        val pause = paused(LocalDate.of(2026, 10, 11), LocalDate.of(2026, 10, 24))
        val daily = habit(HabitFrequency.DAILY)
        assertEquals(10 to 10, HabitStreaks.streaks(daily, done, LocalDate.of(2026, 10, 20), pause))
        assertEquals(11 to 11, HabitStreaks.streaks(daily, done + oct(25), LocalDate.of(2026, 10, 25), pause))
        // Without the pause, the gap ends it.
        assertEquals(1 to 10, HabitStreaks.streaks(daily, done + oct(25), LocalDate.of(2026, 10, 25)))
    }

    @Test
    fun daily_missesRightBeforeAndAfterAPauseStillCount() {
        // Done 1 to 5, missed 6, paused 7 to 9, missed 10: two misses in a row once the pause is gone.
        val done = (1..5).map { LocalDate.of(2026, 10, it) } + oct(11)
        val pause = paused(LocalDate.of(2026, 10, 7), LocalDate.of(2026, 10, 9))
        assertEquals(1 to 5, HabitStreaks.streaks(habit(HabitFrequency.DAILY), done, LocalDate.of(2026, 10, 11), pause))
    }

    @Test
    fun daily_aCheckInOnAPausedDayCounts() {
        val pause = paused(LocalDate.of(2026, 10, 24), null)
        assertEquals(3 to 3, HabitStreaks.streaks(habit(HabitFrequency.DAILY), oct(23, 24, 25), today, pause))
    }

    @Test
    fun weeklyExact_skipsOnlyPausedScheduledDays() {
        // Mondays and Fridays; Friday 16 and Monday 19 are paused.
        val mondayFriday = habit(HabitFrequency.WEEKLY_EXACT, targetWeekdays = setOf(1, 5))
        val pause = paused(LocalDate.of(2026, 10, 15), LocalDate.of(2026, 10, 20))
        assertEquals(4 to 4, HabitStreaks.streaks(mondayFriday, oct(9, 12, 23, 26), today, pause))
    }

    @Test
    fun weeklyFlexible_aPausedWeekCountsIfMet_andIsSkippedIfNot() {
        // Twice a week: met the weeks of Oct 5 and Oct 26, short in the paused weeks between.
        val twice = habit(HabitFrequency.WEEKLY_FLEXIBLE, targetCount = 2)
        val done = oct(5, 6, 13, 26, 27)
        val pause = paused(LocalDate.of(2026, 10, 14), LocalDate.of(2026, 10, 23))
        assertEquals(2 to 2, HabitStreaks.streaks(twice, done, today, pause))
        // A paused week whose target was met counts.
        assertEquals(3 to 3, HabitStreaks.streaks(twice, done + oct(19, 20), today, pause))
    }

    @Test
    fun monthlyFlexible_aMonthPausedAtItsEdgeIsSkippedUnlessMet() {
        // Three times a month: met in July and October; paused Aug 25 to Sep 10 and short in both.
        val monthly = habit(HabitFrequency.MONTHLY_FLEXIBLE, targetCount = 3)
        val done = listOf(
            LocalDate.of(2026, 7, 2), LocalDate.of(2026, 7, 9), LocalDate.of(2026, 7, 16),
            LocalDate.of(2026, 8, 3),
            LocalDate.of(2026, 9, 20),
            LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 8), LocalDate.of(2026, 10, 15),
        )
        val pause = paused(LocalDate.of(2026, 8, 25), LocalDate.of(2026, 9, 10))
        assertEquals(2 to 2, HabitStreaks.streaks(monthly, done, today, pause))
        // Without the pause, August and September are two misses in a row.
        assertEquals(1 to 1, HabitStreaks.streaks(monthly, done, today))
    }
}
