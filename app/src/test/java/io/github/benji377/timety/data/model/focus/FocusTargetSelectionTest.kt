package io.github.benji377.timety.data.model.focus

import androidx.compose.ui.graphics.toArgb
import io.github.benji377.timety.data.model.tag.TagEntity
import io.github.benji377.timety.ui.theme.FocusColor
import io.github.benji377.timety.ui.theme.GoalColor
import io.github.benji377.timety.ui.theme.HabitColor
import io.github.benji377.timety.ui.theme.TaskColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

/** What a focus session is logged against and what it is called in history and stats. */
class FocusTargetSelectionTest {
    private val work = TagEntity(id = "t1", name = "Work", colorValue = 0x112233)
    private val deep = TagEntity(id = "t2", name = "Deep", colorValue = 0x445566)

    private fun session(type: FocusTargetType, id: String? = null, label: String? = null) = FocusSessionEntity(
        id = "s",
        modeId = "m",
        startTime = Instant.EPOCH,
        targetType = type,
        targetId = id,
        targetLabel = label,
    )

    @Test
    fun aTagSession_isLoggedAgainstItsFirstTag_inTheTagsColor() {
        val selection = FocusTargetSelection.fromSession(session(FocusTargetType.TAG), listOf(work, deep))!!
        assertEquals(FocusTargetType.TAG, selection.type)
        assertEquals("Work", selection.label)
        assertEquals(0x112233, selection.colorValue)
        assertNull(FocusTargetSelection.fromSession(session(FocusTargetType.TAG), emptyList()))
    }

    @Test
    fun anItemSession_usesTheItemLabel_inItsTypeColor() {
        val selection = FocusTargetSelection.fromSession(session(FocusTargetType.GOAL, "g1", "Marathon"), emptyList())!!
        assertEquals("g1", selection.id)
        assertEquals("Marathon", selection.label)
        assertEquals(GoalColor.toArgb(), selection.colorValue)
        assertEquals(GoalColor, selection.color)
        assertNull("an item target without its id is nothing", FocusTargetSelection.fromSession(session(FocusTargetType.TASK), emptyList()))
        assertEquals("", FocusTargetSelection.fromSession(session(FocusTargetType.HABIT, "h"), emptyList())!!.label)
    }

    @Test
    fun displayName_prefersTheItem_thenTheTags_thenNothing() {
        assertEquals("Essay", session(FocusTargetType.TASK, "x", " Essay ").displayName(listOf(work)))
        assertEquals("Work, Deep", session(FocusTargetType.TAG, label = "ignored").displayName(listOf(work, deep)))
        assertEquals("Work", session(FocusTargetType.TASK, "x", "  ").displayName(listOf(work)))
        assertNull(session(FocusTargetType.TAG).displayName(emptyList()))
    }

    @Test
    fun eachTypeHasItsColor_andEachDistractionItsLook() {
        assertEquals(FocusColor, FocusTargetType.TAG.color)
        assertEquals(TaskColor, FocusTargetType.TASK.color)
        assertEquals(TaskColor, FocusTargetType.RECURRING_TASK.color)
        assertEquals(HabitColor, FocusTargetType.HABIT.color)
        assertEquals(GoalColor, FocusTargetType.GOAL.color)
        assertEquals(FocusTargetType.TASK, FocusTargetSelection.of(FocusTargetType.TASK, "a", "A").type)
        assertEquals("Work", FocusTargetSelection.tag(work).label)

        DistractionType.entries.forEach { type ->
            assertEquals(type, DistractionUIType.fromEntityType(type).entityType)
        }
    }
}
