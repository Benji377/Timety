package io.github.benji377.timety.util.habit

import io.github.benji377.timety.data.model.habit.HabitPauseEntity
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Rules for habit pauses that don't need the database. */
object HabitPauses {
    /**
     * [pause] joined with every pause of the same scope in [existing] that overlaps or touches it,
     * so a scope's pauses never overlap. Returns the ids the joined pause replaces, [pause]'s own
     * included when it is being edited, and the joined pause, which keeps [pause]'s id.
     */
    fun merge(pause: HabitPauseEntity, existing: List<HabitPauseEntity>): Pair<List<String>, HabitPauseEntity> {
        val others = existing.filter { it.habitId == pause.habitId && it.id != pause.id }
        var merged = pause
        val replaced = mutableListOf<String>()
        // A join can grow into a pause it didn't reach before, so this repeats until nothing joins.
        while (true) {
            val next = others.firstOrNull { it.id !in replaced && touches(it, merged) } ?: break
            replaced += next.id
            merged = merged.copy(
                firstDay = minOf(merged.firstDay, next.firstDay),
                lastDay = if (merged.lastDay == null || next.lastDay == null) null else maxOf(merged.lastDay, next.lastDay),
            )
        }
        if (existing.any { it.id == pause.id }) replaced += pause.id
        return replaced to merged
    }

    /**
     * [pause] ended so that [today] is a normal day: it then lasts until yesterday, or is gone
     * (null) when it hadn't started before today.
     */
    fun endedBefore(pause: HabitPauseEntity, today: LocalDate): HabitPauseEntity? {
        val yesterday = today.minusDays(1)
        return if (pause.firstDay.isAfter(yesterday)) null else pause.copy(lastDay = yesterday)
    }

    /** The pauses in [all] that apply to [habitId]: its own and those of every habit. */
    fun applyingTo(all: List<HabitPauseEntity>, habitId: String): List<HabitPauseEntity> =
        all.filter { it.habitId == null || it.habitId == habitId }

    /**
     * The pause of exactly [habitId]'s scope (null = every habit) that covers [today] or is still
     * to come, the soonest first. Ended pauses are history and aren't returned.
     */
    fun currentOrNext(all: List<HabitPauseEntity>, habitId: String?, today: LocalDate): HabitPauseEntity? =
        all.filter { it.habitId == habitId && (it.lastDay == null || !it.lastDay.isBefore(today)) }
            .minByOrNull { it.firstDay }

    /**
     * The pause in [pauses] that covers [day], the one ending last when several do, so its end is
     * when the habit is back. Null when [day] isn't paused.
     */
    fun coveringOn(pauses: List<HabitPauseEntity>, day: LocalDate): HabitPauseEntity? =
        pauses.filter { it.covers(day) }.maxWithOrNull(compareBy(nullsLast()) { it.lastDay })

    /**
     * The pauses in [pauses] that overlap [range] and had started by [today], oldest first: the
     * pauses a look back at [range] shows. Planned ones aren't history yet.
     */
    fun overlapping(
        pauses: List<HabitPauseEntity>,
        range: ClosedRange<LocalDate>,
        today: LocalDate,
    ): List<HabitPauseEntity> =
        pauses.filter { pause ->
            !pause.firstDay.isAfter(minOf(range.endInclusive, today)) &&
                (pause.lastDay == null || !pause.lastDay.isBefore(range.start))
        }.sortedBy { it.firstDay }

    /** How many days [pause] lasts, the planned ones included; one without an end lasts until [today]. */
    fun lengthInDays(pause: HabitPauseEntity, today: LocalDate): Int =
        ChronoUnit.DAYS.between(pause.firstDay, pause.lastDay ?: today).toInt() + 1

    /** How many days from [from] to [to] at least one of [pauses] covers. */
    fun pausedDays(pauses: List<HabitPauseEntity>, from: LocalDate, to: LocalDate): Int =
        generateSequence(from) { it.plusDays(1) }
            .takeWhile { !it.isAfter(to) }
            .count { day -> pauses.any { it.covers(day) } }

    /** Whether [pauses] cover every day of [bucket] up to [today], and it has such a day at all. */
    fun coversAll(pauses: List<HabitPauseEntity>, bucket: ClosedRange<LocalDate>, today: LocalDate): Boolean {
        val last = minOf(bucket.endInclusive, today)
        if (last.isBefore(bucket.start)) return false
        return pausedDays(pauses, bucket.start, last) == ChronoUnit.DAYS.between(bucket.start, last).toInt() + 1
    }

    private fun touches(a: HabitPauseEntity, b: HabitPauseEntity): Boolean {
        fun endsBefore(x: HabitPauseEntity, y: HabitPauseEntity) = x.lastDay != null && x.lastDay.plusDays(1).isBefore(y.firstDay)
        return !endsBefore(a, b) && !endsBefore(b, a)
    }
}

/** Whether [day] is paused for this habit, by its own pause or one of every habit. */
fun HabitWithCompletions.isPausedOn(day: LocalDate): Boolean = pauses.any { it.covers(day) }
