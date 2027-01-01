package io.github.benji377.timety.services.backup

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

// org.json is an Android class, so these run under Robolectric.
@RunWith(AndroidJUnit4::class)
class TaskImportTest {
    private val now = Instant.parse("2027-01-01T09:00:00Z")

    @Test
    fun addsNewItems_skipsTakenIdsAndBlankTitles_andKeepsTags() {
        val file = JSONObject(
            """
            {
              "tags": [{"id": "g1", "name": "Work", "colorValue": 1}],
              "tasks": [
                {"id": "t1", "title": "Already here"},
                {"title": "No id yet", "tagIds": ["g1", "missing"], "subtasks": [{"id": "s1", "title": "Step"}]},
                {"id": "t2", "title": "New"},
                {"id": "t2", "title": "Twice in the file"},
                {"id": "t3", "title": "  "}
              ],
              "recurringTasks": [
                {"id": "r1", "title": "Birthday", "unit": "YEAR", "dueDate": "2027-03-04T09:00:00Z"}
              ]
            }
            """.trimIndent()
        )

        val plan = planTaskImport(file, existingTaskIds = setOf("t1"), existingRecurringIds = emptySet(), now)

        assertEquals(listOf("No id yet", "New"), plan.tasks.map { it.item.task.title })
        assertEquals(
            listOf(TaskImportSkipReason.ALREADY_EXISTS, TaskImportSkipReason.ALREADY_EXISTS, TaskImportSkipReason.NO_TITLE),
            plan.skipped.map { it.reason },
        )
        val withoutId = plan.tasks.first()
        assertEquals(listOf("Work"), withoutId.tags.map { it.name })
        // Subtasks get new ids, so they can't replace another task's subtask.
        assertNotEquals("s1", withoutId.item.subtasks.single().id)
        assertEquals(withoutId.item.task.id, withoutId.item.subtasks.single().taskId)
        assertEquals(RecurrenceUnit.YEAR, plan.recurringTasks.single().item.task.unit)
    }

    @Test
    fun aFileWithoutTasks_isRejected() {
        assertThrows(IllegalStateException::class.java) {
            planTaskImport(JSONObject("""{"habits": []}"""), emptySet(), emptySet(), now)
        }
    }
}
