package io.github.benji377.timety.util.pause

import io.github.benji377.timety.data.model.pause.DayPause
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Rules for pauses of habits and recurring tasks that don't need the database. */
object Pauses {
    /**
     * [pause] joined with every pause of the same scope in [existing] that overlaps or touches it,
     * so a scope's pauses never overlap. Returns the ids the joined pause replaces, [pause]'s own
     * included when it is being edited, and the joined pause, which keeps [pause]'s id.
     */
    fun <P : DayPause<P>> merge(pause: P, existing: List<P>): Pair<List<String>, P> {
        val others = existing.filter { it.scopeId == pause.scopeId && it.id != pause.id }
        var merged = pause
        val replaced = mutableListOf<String>()
        // A join can grow into a pause it didn't reach before, so this repeats until nothing joins.
        while (true) {
            val next = others.firstOrNull { it.id !in replaced && touches(it, merged) } ?: break
            replaced += next.id
            val mergedLast = merged.lastDay
            val nextLast = next.lastDay
            merged = merged.withDays(
                firstDay = minOf(merged.firstDay, next.firstDay),
                lastDay = if (mergedLast == null || nextLast == null) null else maxOf(mergedLast, nextLast),
            )
        }
        if (existing.any { it.id == pause.id }) replaced += pause.id
        return replaced to merged
    }

    /**
     * [pause] ended so that [today] is a normal day: it then lasts until yesterday, or is gone
     * (null) when it hadn't started before today.
     */
    fun <P : DayPause<P>> endedBefore(pause: P, today: LocalDate): P? {
        val yesterday = today.minusDays(1)
        return if (pause.firstDay.isAfter(yesterday)) null else pause.withDays(pause.firstDay, yesterday)
    }

    /** The pauses in [all] that apply to [itemId]: its own and those of every item of its kind. */
    fun <P : DayPause<P>> applyingTo(all: List<P>, itemId: String): List<P> =
        all.filter { it.scopeId == null || it.scopeId == itemId }

    /**
     * The pause of exactly [itemId]'s scope (null = every item) that covers [today] or is still to
     * come, the soonest first. Ended pauses are history and aren't returned.
     */
    fun <P : DayPause<P>> currentOrNext(all: List<P>, itemId: String?, today: LocalDate): P? =
        all.filter { pause -> pause.scopeId == itemId && pause.lastDay.let { it == null || !it.isBefore(today) } }
            .minByOrNull { it.firstDay }

    /**
     * The pause in [pauses] that covers [day], the one ending last when several do, so its end is
     * when the item is back. Null when [day] isn't paused.
     */
    fun <P : DayPause<P>> coveringOn(pauses: List<P>, day: LocalDate): P? =
        pauses.filter { it.covers(day) }.maxWithOrNull(compareBy(nullsLast()) { it.lastDay })

    /**
     * The pauses in [pauses] that overlap [range] and had started by [today], oldest first: the
     * pauses a look back at [range] shows. Planned ones aren't history yet.
     */
    fun <P : DayPause<P>> overlapping(
        pauses: List<P>,
        range: ClosedRange<LocalDate>,
        today: LocalDate,
    ): List<P> =
        pauses.filter { pause ->
            !pause.firstDay.isAfter(minOf(range.endInclusive, today)) &&
                pause.lastDay.let { it == null || !it.isBefore(range.start) }
        }.sortedBy { it.firstDay }

    /** How many days [pause] lasts, the planned ones included; one without an end lasts until [today]. */
    fun lengthInDays(pause: DayPause<*>, today: LocalDate): Int =
        ChronoUnit.DAYS.between(pause.firstDay, pause.lastDay ?: today).toInt() + 1

    /** How many days from [from] to [to] at least one of [pauses] covers. */
    fun pausedDays(pauses: List<DayPause<*>>, from: LocalDate, to: LocalDate): Int =
        generateSequence(from) { it.plusDays(1) }
            .takeWhile { !it.isAfter(to) }
            .count { day -> pauses.any { it.covers(day) } }

    /** Whether [pauses] cover every day of [bucket] up to [today], and it has such a day at all. */
    fun coversAll(pauses: List<DayPause<*>>, bucket: ClosedRange<LocalDate>, today: LocalDate): Boolean {
        val last = minOf(bucket.endInclusive, today)
        return !last.isBefore(bucket.start) &&
            pausedDays(pauses, bucket.start, last) == ChronoUnit.DAYS.between(bucket.start, last).toInt() + 1
    }

    private fun touches(a: DayPause<*>, b: DayPause<*>): Boolean {
        fun endsBefore(x: DayPause<*>, y: DayPause<*>) = x.lastDay?.plusDays(1)?.isBefore(y.firstDay) == true
        return !endsBefore(a, b) && !endsBefore(b, a)
    }
}
