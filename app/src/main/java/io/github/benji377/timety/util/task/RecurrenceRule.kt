package io.github.benji377.timety.util.task

import io.github.benji377.timety.data.model.task.MonthlyMode
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.util.habit.HabitUtils
import java.time.LocalDate

/** How a monthly recurring task repeats: on the same day of the month, or on a weekday of it. */
enum class MonthlyChoice {
    DAY_OF_MONTH,
    NTH_WEEKDAY,
    LAST_WEEKDAY;

    /**
     * The choice that applies to a task due on [due]. A weekday choice needs that day to be one:
     * only the first four of a weekday are offered as nth, and "last" only on the last one. On
     * any other day it falls back to the day of the month.
     */
    fun effectiveOn(due: LocalDate): MonthlyChoice = when {
        this == LAST_WEEKDAY && RecurrenceUtils.isLastWeekdayOfMonth(due) -> LAST_WEEKDAY
        this == NTH_WEEKDAY && nthOrdinalOf(due) != null -> NTH_WEEKDAY
        else -> DAY_OF_MONTH
    }

    companion object {
        /** The choice a stored task was saved with. */
        fun of(task: RecurringTaskEntity?): MonthlyChoice = when {
            task?.monthlyMode != MonthlyMode.NTH_WEEKDAY -> DAY_OF_MONTH
            task.monthlyOrdinal == RecurringTaskEntity.LAST_ORDINAL -> LAST_WEEKDAY
            else -> NTH_WEEKDAY
        }

        /** Which of its weekday in the month [day] is, 1 to 4; a 5th is offered as "last" instead. */
        fun nthOrdinalOf(day: LocalDate): Int? = RecurrenceUtils.ordinalInMonth(day).takeIf { it <= MAX_NTH }

        private const val MAX_NTH = 4
    }
}

/**
 * [this] repeating every [interval] [unit]s from [due]: on [weekdays] (the due day's own when
 * none) for weekly tasks, and as [monthlyChoice] says for monthly ones. A monthly or yearly task
 * on a day of the month keeps [keptMonthlyDay] when given, so a due date clamped to a short month
 * (Feb 28 for "the 31st") doesn't become the rule.
 */
fun RecurringTaskEntity.withRule(
    unit: RecurrenceUnit,
    interval: Int,
    due: LocalDate,
    weekdays: Set<Int>,
    monthlyChoice: MonthlyChoice,
    keptMonthlyDay: Int?,
): RecurringTaskEntity {
    val choice = if (unit == RecurrenceUnit.MONTH) monthlyChoice.effectiveOn(due) else MonthlyChoice.DAY_OF_MONTH
    val onWeekday = choice != MonthlyChoice.DAY_OF_MONTH
    val onDayOfMonth = unit == RecurrenceUnit.YEAR || (unit == RecurrenceUnit.MONTH && !onWeekday)
    return copy(
        unit = unit,
        interval = interval,
        daysOfWeek = if (unit == RecurrenceUnit.WEEK) {
            HabitUtils.serializeWeekdays(weekdays.ifEmpty { setOf(due.dayOfWeek.value) })
        } else {
            null
        },
        monthlyMode = if (onWeekday) MonthlyMode.NTH_WEEKDAY else MonthlyMode.DAY_OF_MONTH,
        monthlyDay = if (onDayOfMonth) keptMonthlyDay ?: due.dayOfMonth else null,
        monthlyOrdinal = when (choice) {
            MonthlyChoice.NTH_WEEKDAY -> MonthlyChoice.nthOrdinalOf(due)
            MonthlyChoice.LAST_WEEKDAY -> RecurringTaskEntity.LAST_ORDINAL
            MonthlyChoice.DAY_OF_MONTH -> null
        },
        monthlyWeekday = if (onWeekday) due.dayOfWeek.value else null,
    )
}
