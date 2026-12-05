package io.github.benji377.timety.util.task

import io.github.benji377.timety.data.model.task.MonthlyMode
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class RecurrenceRuleTest {
    private val base = RecurringTaskEntity(id = "r", title = "r", dueDate = Instant.EPOCH, unit = RecurrenceUnit.DAY, createdAt = Instant.EPOCH)

    // 2026-12-31 is the fifth and last Thursday of December; 2026-12-10 the second.
    private val lastThursday = LocalDate.of(2026, 12, 31)
    private val secondThursday = LocalDate.of(2026, 12, 10)

    private fun rule(unit: RecurrenceUnit, due: LocalDate, choice: MonthlyChoice, weekdays: Set<Int> = emptySet(), kept: Int? = null) =
        base.withRule(unit, 2, due, weekdays, choice, kept)

    @Test
    fun aWeekdayChoice_fallsBackToTheDayOfTheMonth_onADayThatDoesntOfferIt() {
        assertEquals(MonthlyChoice.DAY_OF_MONTH, MonthlyChoice.NTH_WEEKDAY.effectiveOn(lastThursday))
        assertEquals(MonthlyChoice.LAST_WEEKDAY, MonthlyChoice.LAST_WEEKDAY.effectiveOn(lastThursday))
        assertEquals(MonthlyChoice.DAY_OF_MONTH, MonthlyChoice.LAST_WEEKDAY.effectiveOn(secondThursday))
        assertEquals(MonthlyChoice.NTH_WEEKDAY, MonthlyChoice.NTH_WEEKDAY.effectiveOn(secondThursday))
    }

    @Test
    fun monthlyOnAWeekday_storesItsOrdinalAndWeekday_andNoDay() {
        val nth = rule(RecurrenceUnit.MONTH, secondThursday, MonthlyChoice.NTH_WEEKDAY)
        assertEquals(MonthlyMode.NTH_WEEKDAY, nth.monthlyMode)
        assertEquals(2 to 4, nth.monthlyOrdinal to nth.monthlyWeekday)
        assertNull(nth.monthlyDay)

        val last = rule(RecurrenceUnit.MONTH, lastThursday, MonthlyChoice.LAST_WEEKDAY)
        assertEquals(RecurringTaskEntity.LAST_ORDINAL, last.monthlyOrdinal)
        assertEquals(MonthlyChoice.LAST_WEEKDAY, MonthlyChoice.of(last))
    }

    @Test
    fun monthlyOnADay_keepsAClampedDay_andOtherUnitsDropTheMonthlyFields() {
        val monthly = rule(RecurrenceUnit.MONTH, LocalDate.of(2027, 2, 28), MonthlyChoice.DAY_OF_MONTH, kept = 31)
        assertEquals(MonthlyMode.DAY_OF_MONTH to 31, monthly.monthlyMode to monthly.monthlyDay)
        assertEquals(2, monthly.interval)

        val weekly = rule(RecurrenceUnit.WEEK, secondThursday, MonthlyChoice.NTH_WEEKDAY)
        assertEquals("[4]", weekly.daysOfWeek)
        assertEquals(MonthlyMode.DAY_OF_MONTH, weekly.monthlyMode)
        assertNull(weekly.monthlyDay)
        assertNull(weekly.monthlyOrdinal)

        assertEquals(10, rule(RecurrenceUnit.YEAR, secondThursday, MonthlyChoice.DAY_OF_MONTH).monthlyDay)
    }
}
