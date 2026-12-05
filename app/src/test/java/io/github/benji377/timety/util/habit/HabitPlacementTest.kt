package io.github.benji377.timety.util.habit

import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class HabitPlacementTest {
    private fun habit(id: String, sortOrder: Int, stack: String? = null, stackOrder: Int? = null) = HabitEntity(
        id = id, name = id, frequency = HabitFrequency.DAILY, createdAt = Instant.EPOCH, colorValue = 0,
        sortOrder = sortOrder, stackName = stack, stackOrder = stackOrder,
    )

    private val walk = habit("walk", sortOrder = 0)
    private val read = habit("read", sortOrder = 4)
    private val tea = habit("tea", sortOrder = 2, stack = "Evening", stackOrder = 0)
    private val journal = habit("journal", sortOrder = 2, stack = "Evening", stackOrder = 1)
    private val all = listOf(walk, read, tea, journal)

    @Test
    fun anEditThatKeepsTheStack_movesNothing() {
        assertEquals(HabitPlacement(1, 2), HabitPlacement.of(journal, "Evening", all))
        assertEquals(HabitPlacement(null, 4), HabitPlacement.of(read, null, all))
    }

    @Test
    fun joiningAStack_goesLastInIt_whereTheStackIs() {
        assertEquals(HabitPlacement(2, 2), HabitPlacement.of(walk, "Evening", all))
    }

    @Test
    fun aNewStack_goesAfterTheOtherStacks_andANewStandaloneHabitAfterTheOthers() {
        assertEquals(HabitPlacement(0, 3), HabitPlacement.of(null, "Morning", all))
        assertEquals(HabitPlacement(null, 5), HabitPlacement.of(null, null, all))
        assertEquals("leaving a stack goes last among standalone habits", HabitPlacement(null, 5), HabitPlacement.of(tea, null, all))
    }
}
