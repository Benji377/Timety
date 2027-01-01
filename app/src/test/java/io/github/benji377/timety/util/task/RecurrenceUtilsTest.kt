package io.github.benji377.timety.util.task

import io.github.benji377.timety.data.model.task.MonthlyMode
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringPauseEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.TaskWindowUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class RecurrenceUtilsTest {
    private val zone = ZoneId.of("UTC")

    private fun at(y: Int, mo: Int, d: Int, h: Int = 9): Instant =
        LocalDateTime.of(y, mo, d, h, 0).atZone(zone).toInstant()

    private fun task(
        due: Instant,
        unit: RecurrenceUnit,
        interval: Int = 1,
        daysOfWeek: String? = null,
        monthlyMode: MonthlyMode = MonthlyMode.DAY_OF_MONTH,
        monthlyDay: Int? = null,
        monthlyOrdinal: Int? = null,
        monthlyWeekday: Int? = null,
    ) = RecurringTaskEntity(
        id = "t1",
        title = "Test",
        dueDate = due,
        unit = unit,
        interval = interval,
        daysOfWeek = daysOfWeek,
        monthlyMode = monthlyMode,
        monthlyDay = monthlyDay,
        monthlyOrdinal = monthlyOrdinal,
        monthlyWeekday = monthlyWeekday,
        createdAt = due,
    )

    // 2026-07-09 is a Thursday.

    @Test
    fun daily_customInterval_advancesThatManyDays() {
        val t = task(at(2026, 7, 9), RecurrenceUnit.DAY, interval = 10)
        assertEquals(at(2026, 7, 19), RecurrenceUtils.nextDueDate(t, at(2026, 7, 9, 12), zone))
    }

    @Test
    fun daily_completedEarly_staysOnSchedule() {
        // Completing three days before the due date doesn't shift the cycle.
        val t = task(at(2026, 7, 9), RecurrenceUnit.DAY, interval = 10)
        assertEquals(at(2026, 7, 19), RecurrenceUtils.nextDueDate(t, at(2026, 7, 6), zone))
    }

    @Test
    fun daily_longOverdue_skipsMissedOccurrences() {
        // Jul 19 and Jul 29 have passed, so the next real occurrence is Aug 8.
        val t = task(at(2026, 7, 9), RecurrenceUnit.DAY, interval = 10)
        assertEquals(at(2026, 8, 8), RecurrenceUtils.nextDueDate(t, at(2026, 8, 3), zone))
    }

    @Test
    fun daily_crossesMonthAndYearBoundaries() {
        val t = task(at(2026, 12, 20), RecurrenceUnit.DAY, interval = 24)
        assertEquals(at(2027, 1, 13), RecurrenceUtils.nextDueDate(t, at(2026, 12, 20, 12), zone))
    }

    @Test
    fun weekly_singleDay_advancesOneWeek() {
        val t = task(at(2026, 7, 9), RecurrenceUnit.WEEK, daysOfWeek = "[4]")
        assertEquals(at(2026, 7, 16), RecurrenceUtils.nextDueDate(t, at(2026, 7, 9, 12), zone))
    }

    @Test
    fun weekly_emptyDays_fallsBackToDueWeekday() {
        val t = task(at(2026, 7, 9), RecurrenceUnit.WEEK)
        assertEquals(at(2026, 7, 16), RecurrenceUtils.nextDueDate(t, at(2026, 7, 9, 12), zone))
    }

    @Test
    fun weekly_multiDay_picksNextSelectedDay() {
        // Due Friday Jul 10, repeating Mon+Fri: the next occurrence is Monday Jul 13,
        // even when completed early (now is still Thursday).
        val t = task(at(2026, 7, 10), RecurrenceUnit.WEEK, daysOfWeek = "[1,5]")
        assertEquals(at(2026, 7, 13), RecurrenceUtils.nextDueDate(t, at(2026, 7, 9), zone))
    }

    @Test
    fun weekly_intervalTwo_staysWeekAligned() {
        // Anchored in the week of Jul 6: the Thursday one week later is skipped.
        val t = task(at(2026, 7, 9), RecurrenceUnit.WEEK, interval = 2, daysOfWeek = "[4]")
        assertEquals(at(2026, 7, 23), RecurrenceUtils.nextDueDate(t, at(2026, 7, 9, 12), zone))
    }

    @Test
    fun weekly_overdue_skipsPastAllMissedOccurrences() {
        // Due five Thursdays ago, completed today after 09:00: lands next Thursday, not the past ones.
        val t = task(at(2026, 6, 4), RecurrenceUnit.WEEK, daysOfWeek = "[4]")
        val next = RecurrenceUtils.nextDueDate(t, at(2026, 7, 9, 12), zone)
        assertEquals(at(2026, 7, 16), next)
        assertTrue(next.isAfter(at(2026, 7, 9, 12)))
    }

    @Test
    fun monthly_dayOfMonth_futureDueStillAdvancesOnce() {
        val t = task(at(2026, 7, 20), RecurrenceUnit.MONTH, monthlyDay = 20)
        assertEquals(at(2026, 8, 20), RecurrenceUtils.nextDueDate(t, at(2026, 7, 9), zone))
    }

    @Test
    fun monthly_day31_clampsButKeepsIntent() {
        // Jan 31 -> Feb 28 (clamped) -> Mar 31 again, because the intended day is stored.
        val jan = task(at(2026, 1, 31), RecurrenceUnit.MONTH, monthlyDay = 31)
        assertEquals(at(2026, 2, 28), RecurrenceUtils.nextDueDate(jan, at(2026, 2, 1), zone))

        val feb = jan.copy(dueDate = at(2026, 2, 28))
        assertEquals(at(2026, 3, 31), RecurrenceUtils.nextDueDate(feb, at(2026, 3, 1), zone))
    }

    @Test
    fun monthly_secondFriday() {
        // Jul 10 is the second Friday of July 2026; the next one is Aug 14.
        val t = task(
            at(2026, 7, 10),
            RecurrenceUnit.MONTH,
            monthlyMode = MonthlyMode.NTH_WEEKDAY,
            monthlyOrdinal = 2,
            monthlyWeekday = 5,
        )
        assertEquals(at(2026, 8, 14), RecurrenceUtils.nextDueDate(t, at(2026, 7, 10, 12), zone))
    }

    @Test
    fun monthly_lastFriday() {
        // Jul 31 is the last Friday of July 2026; the next one is Aug 28.
        val t = task(
            at(2026, 7, 31),
            RecurrenceUnit.MONTH,
            monthlyMode = MonthlyMode.NTH_WEEKDAY,
            monthlyOrdinal = RecurringTaskEntity.LAST_ORDINAL,
            monthlyWeekday = 5,
        )
        assertEquals(at(2026, 8, 28), RecurrenceUtils.nextDueDate(t, at(2026, 8, 1), zone))
    }

    @Test
    fun monthly_intervalThree_staysMonthAligned() {
        val t = task(at(2026, 7, 3), RecurrenceUnit.MONTH, interval = 3, monthlyDay = 3)
        assertEquals(at(2026, 10, 3), RecurrenceUtils.nextDueDate(t, at(2026, 7, 4), zone))
    }

    @Test
    fun yearly_advancesOneYear() {
        val t = task(at(2026, 7, 9), RecurrenceUnit.YEAR)
        assertEquals(at(2027, 7, 9), RecurrenceUtils.nextDueDate(t, at(2026, 7, 9, 12), zone))
    }

    @Test
    fun statusOf_dueInPast_isOverdue() {
        val t = task(at(2026, 7, 9), RecurrenceUnit.WEEK)
        assertEquals(
            RecurringStatus.OVERDUE,
            RecurrenceUtils.statusOf(t, at(2026, 7, 9, 12), horizonDays = 7, zone = zone)
        )
    }

    @Test
    fun statusOf_dueLaterToday_isDueToday() {
        val t = task(at(2026, 7, 9, 18), RecurrenceUnit.WEEK)
        assertEquals(
            RecurringStatus.DUE_TODAY,
            RecurrenceUtils.statusOf(t, at(2026, 7, 9, 12), horizonDays = 7, zone = zone)
        )
    }

    @Test
    fun statusOf_withinHorizon_isUpcoming() {
        // Due Jul 16, exactly the 7-day horizon boundary from Jul 9: still upcoming.
        val t = task(at(2026, 7, 16), RecurrenceUnit.WEEK)
        assertEquals(
            RecurringStatus.UPCOMING,
            RecurrenceUtils.statusOf(t, at(2026, 7, 9, 12), horizonDays = 7, zone = zone)
        )
    }

    @Test
    fun statusOf_beyondHorizon_isScheduled() {
        val t = task(at(2026, 7, 17), RecurrenceUnit.WEEK)
        assertEquals(
            RecurringStatus.SCHEDULED,
            RecurrenceUtils.statusOf(t, at(2026, 7, 9, 12), horizonDays = 7, zone = zone)
        )
    }

    @Test
    fun statusOf_customDayWindow_overridesHorizon() {
        // Due Jul 12: inside the 7-day default, but outside a 2-day window until Jul 10.
        val t = task(at(2026, 7, 12), RecurrenceUnit.WEEK)
            .copy(windowAmount = 2, windowUnit = TaskWindowUnit.DAY)
        assertEquals(
            RecurringStatus.SCHEDULED,
            RecurrenceUtils.statusOf(t, at(2026, 7, 9, 23), horizonDays = 7, zone = zone)
        )
        assertEquals(
            RecurringStatus.UPCOMING,
            RecurrenceUtils.statusOf(t, at(2026, 7, 10, 0), horizonDays = 7, zone = zone)
        )
    }

    @Test
    fun statusOf_zeroDayWindow_showsOnlyOnTheDueDay() {
        val t = task(at(2026, 7, 10, 18), RecurrenceUnit.WEEK)
            .copy(windowAmount = 0, windowUnit = TaskWindowUnit.DAY)
        assertEquals(
            RecurringStatus.SCHEDULED,
            RecurrenceUtils.statusOf(t, at(2026, 7, 9, 23), horizonDays = 7, zone = zone)
        )
        assertEquals(
            RecurringStatus.DUE_TODAY,
            RecurrenceUtils.statusOf(t, at(2026, 7, 10, 0), horizonDays = 7, zone = zone)
        )
    }

    @Test
    fun statusOf_customWeekWindow_opensBeyondHorizon() {
        val t = task(at(2026, 7, 30), RecurrenceUnit.MONTH)
            .copy(windowAmount = 3, windowUnit = TaskWindowUnit.WEEK)
        assertEquals(
            RecurringStatus.UPCOMING,
            RecurrenceUtils.statusOf(t, at(2026, 7, 9, 12), horizonDays = 7, zone = zone)
        )
    }

    @Test
    fun statusOf_hourWindow_hidesTodayUntilItOpens() {
        val t = task(at(2026, 7, 9, 18), RecurrenceUnit.WEEK)
            .copy(windowAmount = 2, windowUnit = TaskWindowUnit.HOUR)
        assertEquals(
            RecurringStatus.SCHEDULED,
            RecurrenceUtils.statusOf(t, at(2026, 7, 9, 15), horizonDays = 7, zone = zone)
        )
        assertEquals(
            RecurringStatus.DUE_TODAY,
            RecurrenceUtils.statusOf(t, at(2026, 7, 9, 16), horizonDays = 7, zone = zone)
        )
    }

    @Test
    fun statusOf_hourWindowOnDateOnlyTask_usesHorizon() {
        val t = task(at(2026, 7, 12, 0), RecurrenceUnit.WEEK)
            .copy(hasDueTime = false, windowAmount = 2, windowUnit = TaskWindowUnit.HOUR)
        assertEquals(
            RecurringStatus.UPCOMING,
            RecurrenceUtils.statusOf(t, at(2026, 7, 9, 12), horizonDays = 7, zone = zone)
        )
    }

    @Test
    fun yearly_feb29_returnsToThe29thInLeapYears() {
        // Stored day 29: clamped to Feb 28 in 2029, then back on Feb 29 in 2032.
        val t = task(at(2028, 2, 29), RecurrenceUnit.YEAR, monthlyDay = 29)
        val next = RecurrenceUtils.nextDueDate(t, at(2028, 3, 1), zone)
        assertEquals(at(2029, 2, 28), next)
        val afterClamp = t.copy(dueDate = next)
        assertEquals(at(2030, 2, 28), RecurrenceUtils.nextDueDate(afterClamp, at(2029, 3, 1), zone))
        val beforeLeap = t.copy(dueDate = at(2031, 2, 28))
        assertEquals(at(2032, 2, 29), RecurrenceUtils.nextDueDate(beforeLeap, at(2031, 3, 1), zone))
    }

    @Test
    fun yearly_withoutStoredDay_keepsTheDueDatesDay() {
        val t = task(at(2026, 7, 9), RecurrenceUnit.YEAR)
        assertEquals(at(2027, 7, 9), RecurrenceUtils.nextDueDate(t, at(2026, 7, 10), zone))
    }

    @Test
    fun storedTimeOfDay_survivesADaylightSavingGap() {
        // Berlin skips 02:00-03:00 on 2027-03-28, so a 02:30 task resolves to 03:30 that day; the
        // stored time puts the next occurrence back at 02:30.
        val berlin = ZoneId.of("Europe/Berlin")
        val gapDay = LocalDateTime.of(2027, 3, 28, 2, 30).atZone(berlin).toInstant()
        assertEquals(3, gapDay.atZone(berlin).hour)
        val t = task(gapDay, RecurrenceUnit.DAY).copy(timeOfDayMinutes = 2 * 60 + 30)
        val next = RecurrenceUtils.nextDueDate(t, gapDay, berlin).atZone(berlin)
        assertEquals(LocalDateTime.of(2027, 3, 29, 2, 30), next.toLocalDateTime())
    }

    @Test
    fun withoutStoredTimeOfDay_theDueDatesTimeIsKept() {
        val t = task(at(2026, 7, 9, h = 18), RecurrenceUnit.DAY)
        assertEquals(at(2026, 7, 10, h = 18), RecurrenceUtils.nextDueDate(t, at(2026, 7, 9, h = 19), zone))
    }

    @Test
    fun dateOnly_staysAtStartOfDay() {
        val t = task(at(2026, 7, 9, h = 0), RecurrenceUnit.DAY).copy(hasDueTime = false)
        assertEquals(at(2026, 7, 10, h = 0), RecurrenceUtils.nextDueDate(t, at(2026, 7, 9, 12), zone))
    }

    @Test
    fun dateOnly_overdueCatchUpLandsOnTodayWhileItLasts() {
        // Today's occurrence is still on time until midnight, so it's the next one.
        val t = task(at(2026, 7, 6, h = 0), RecurrenceUnit.DAY).copy(hasDueTime = false)
        assertEquals(at(2026, 7, 9, h = 0), RecurrenceUtils.nextDueDate(t, at(2026, 7, 9, 15), zone))
    }

    @Test
    fun dateOnly_dueTodayIsNotOverdueInTheEvening() {
        val t = task(at(2026, 7, 9, h = 0), RecurrenceUnit.DAY).copy(hasDueTime = false)
        assertEquals(RecurringStatus.DUE_TODAY, RecurrenceUtils.statusOf(t, at(2026, 7, 9, 22), 7, zone))
        assertEquals(RecurringStatus.OVERDUE, RecurrenceUtils.statusOf(t, at(2026, 7, 10, 1), 7, zone))
    }

    // End date, pauses and archive (#357).

    @Test
    fun aTask_endsOnceItsNextRoundFallsAfterItsLastDay() {
        val t = task(at(2026, 7, 9), RecurrenceUnit.DAY).copy(endDay = LocalDate.of(2026, 7, 9))
        assertFalse(t.isEnded(zone))
        val after = t.copy(dueDate = RecurrenceUtils.nextDueDate(t, at(2026, 7, 9, 12), zone))
        assertTrue(after.isEnded(zone))
        assertTrue(after.isArchived(zone))
        assertFalse(t.copy(endDay = null).isArchived(zone))
    }

    @Test
    fun afterPauses_movesARoundInADatedPauseToTheFirstOneAfterIt_andLeavesAnOpenPauseAlone() {
        // Weekly on Thursdays; paused from Jul 8 to Jul 20 covers the 9th and the 16th.
        val t = task(at(2026, 7, 9), RecurrenceUnit.WEEK)
        val dated = RecurringPauseEntity("p", t.id, LocalDate.of(2026, 7, 8), LocalDate.of(2026, 7, 20))
        assertEquals(at(2026, 7, 23), RecurrenceUtils.afterPauses(t, listOf(dated), zone).dueDate)
        // Back to back pauses are walked past together.
        val next = RecurringPauseEntity("q", null, LocalDate.of(2026, 7, 21), LocalDate.of(2026, 7, 24))
        assertEquals(at(2026, 7, 30), RecurrenceUtils.afterPauses(t, listOf(dated, next), zone).dueDate)
        val open = RecurringPauseEntity("o", t.id, LocalDate.of(2026, 7, 1), null)
        assertEquals(t.dueDate, RecurrenceUtils.afterPauses(t, listOf(open), zone).dueDate)
        assertFalse(RecurrenceUtils.showsDue(t, listOf(open), zone))
        assertFalse(RecurrenceUtils.isActiveOn(t, listOf(open), LocalDate.of(2026, 7, 9), zone))
        // Another task's pause doesn't count.
        val other = open.copy(recurringTaskId = "t2")
        assertTrue(RecurrenceUtils.showsDue(t, listOf(other), zone))
    }
}
