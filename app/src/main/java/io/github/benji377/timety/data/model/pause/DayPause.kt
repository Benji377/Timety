package io.github.benji377.timety.data.model.pause

import java.time.LocalDate

/**
 * Days something is paused, a habit or a recurring task, or every one of its kind: not due, no
 * reminders. Both kinds share the rules in [io.github.benji377.timety.util.pause.Pauses].
 */
interface DayPause<P : DayPause<P>> {
    val id: String

    /** The paused item; null pauses every item of its kind, including ones created during it. */
    val scopeId: String?
    val firstDay: LocalDate

    /** The last paused day; null = until resumed. */
    val lastDay: LocalDate?

    /** This pause with other days, keeping its id and scope. */
    fun withDays(firstDay: LocalDate, lastDay: LocalDate?): P

    fun covers(day: LocalDate): Boolean = !day.isBefore(firstDay) && (lastDay == null || !day.isAfter(lastDay))
}
