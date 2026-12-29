package io.github.benji377.timety.util.habit

import io.github.benji377.timety.data.model.habit.HabitPauseEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class HabitPausesTest {
    private fun dec(day: Int): LocalDate = LocalDate.of(2026, 12, day)
    private fun pause(id: String, first: Int, last: Int?, habitId: String? = "h") =
        HabitPauseEntity(id, habitId, dec(first), last?.let(::dec))

    @Test
    fun merge_joinsOverlappingAndTouchingPausesOfTheSameScopeOnly() {
        val existing = listOf(
            pause("a", 1, 5),
            pause("b", 6, 8), // touches a new pause from 9
            pause("c", 20, null),
            pause("other", 9, 12, habitId = "other"),
            pause("all", 9, 12, habitId = null),
        )
        // 9..10 touches b, which then reaches a; c is too far off.
        val (replaced, merged) = HabitPauses.merge(pause("new", 9, 10), existing)
        assertEquals(setOf("a", "b"), replaced.toSet())
        assertEquals(pause("new", 1, 10), merged)

        // A pause without an end swallows the end of whatever it joins.
        val (_, open) = HabitPauses.merge(pause("new", 18, 19), existing)
        assertEquals(pause("new", 18, null), open)
    }

    @Test
    fun merge_ofAnEditedPause_replacesItsOldRowToo() {
        val existing = listOf(pause("a", 1, 5))
        val (replaced, merged) = HabitPauses.merge(pause("a", 1, 9), existing)
        assertEquals(listOf("a"), replaced)
        assertEquals(pause("a", 1, 9), merged)
    }

    @Test
    fun endedBefore_endsYesterday_orDropsAPauseThatHadNotStarted() {
        assertEquals(pause("a", 1, 9), HabitPauses.endedBefore(pause("a", 1, null), dec(10)))
        assertNull(HabitPauses.endedBefore(pause("a", 10, 15), dec(10)))
        assertNull(HabitPauses.endedBefore(pause("a", 12, 15), dec(10)))
    }

    @Test
    fun currentOrNext_skipsEndedPausesAndOtherScopes() {
        val all = listOf(pause("old", 1, 3), pause("later", 20, 25), pause("all", 10, null, habitId = null))
        assertEquals(pause("later", 20, 25), HabitPauses.currentOrNext(all, "h", dec(10)))
        assertEquals(all[2], HabitPauses.currentOrNext(all, null, dec(10)))
        assertEquals(listOf(all[0], all[1], all[2]), HabitPauses.applyingTo(all, "h"))
    }

    @Test
    fun overlapping_showsStartedPausesThatTouchTheRange_oldestFirst() {
        val all = listOf(pause("later", 20, null), pause("before", 1, 4), pause("in", 8, 12), pause("planned", 29, 30))
        // Dec 5 to 25, seen on Dec 28: "before" ends too early, "planned" hasn't started.
        assertEquals(listOf("in", "later"), HabitPauses.overlapping(all, dec(5)..dec(25), dec(28)).map { it.id })
    }

    @Test
    fun lengths_countPlannedDays_andRunToTodayWithoutAnEnd() {
        assertEquals(7, HabitPauses.lengthInDays(pause("a", 12, 18), dec(13)))
        assertEquals(9, HabitPauses.lengthInDays(pause("a", 20, null), dec(28)))
        // Overlapping pauses count a day once.
        assertEquals(6, HabitPauses.pausedDays(listOf(pause("a", 1, 4), pause("b", 3, 6, habitId = null)), dec(1), dec(10)))
    }

    @Test
    fun coversAll_judgesABucketOnlyUpToToday() {
        val pauses = listOf(pause("a", 7, null))
        assertEquals(true, HabitPauses.coversAll(pauses, dec(7)..dec(13), dec(10)))
        assertEquals(false, HabitPauses.coversAll(pauses, dec(6)..dec(12), dec(10)))
        // Nothing of it has happened yet.
        assertEquals(false, HabitPauses.coversAll(pauses, dec(14)..dec(20), dec(10)))
        assertEquals(pauses[0], HabitPauses.coveringOn(pauses + pause("b", 5, 9), dec(8)))
    }
}
