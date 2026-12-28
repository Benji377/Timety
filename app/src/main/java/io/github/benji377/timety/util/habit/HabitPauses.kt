package io.github.benji377.timety.util.habit

import io.github.benji377.timety.data.model.habit.HabitPauseEntity
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import java.time.LocalDate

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

    private fun touches(a: HabitPauseEntity, b: HabitPauseEntity): Boolean {
        fun endsBefore(x: HabitPauseEntity, y: HabitPauseEntity) = x.lastDay != null && x.lastDay.plusDays(1).isBefore(y.firstDay)
        return !endsBefore(a, b) && !endsBefore(b, a)
    }
}

/** Whether [day] is paused for this habit, by its own pause or one of every habit. */
fun HabitWithCompletions.isPausedOn(day: LocalDate): Boolean = pauses.any { it.covers(day) }
