package io.github.benji377.timety.services.backup

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.model.task.TaskStatus
import io.github.benji377.timety.services.backup.TaskImportSkipReason.ALREADY_EXISTS
import io.github.benji377.timety.services.backup.TaskImportSkipReason.BAD_DATE
import io.github.benji377.timety.services.backup.TaskImportSkipReason.BAD_VALUE
import io.github.benji377.timety.services.backup.TaskImportSkipReason.LOOKS_LIKE_EXISTING
import io.github.benji377.timety.services.backup.TaskImportSkipReason.NO_TITLE
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

// org.json is an Android class, so these run under Robolectric.
@RunWith(AndroidJUnit4::class)
class TaskImportTest {
    private val now = Instant.parse("2027-01-01T09:00:00Z")
    private val utc = ZoneOffset.UTC

    private fun plan(
        file: String,
        tasks: List<TaskEntity> = emptyList(),
        recurring: List<RecurringTaskEntity> = emptyList(),
    ) = planTaskImport(JSONObject(file), tasks, recurring, now, utc)

    @Test
    fun itemsWithoutIds_matchByTitleAndDue_inTimetyAndInTheFile() {
        val existing = TaskEntity(id = "t1", title = "Renew passport", dueDay = LocalDate.parse("2027-02-01"), createdAt = now)
        val plan = plan(
            """
            {"tasks": [
              {"title": "  renew   PASSPORT ", "dueDate": "2027-02-01"},
              {"title": "Renew passport", "dueDate": "2027-03-01"},
              {"title": "Call mum"},
              {"title": "call mum"},
              {"id": "t1", "title": "Something else"},
              {"id": "own", "title": "Call mum"}
            ]}
            """,
            tasks = listOf(existing),
        )

        assertEquals(listOf("Renew passport", "Call mum", "Call mum"), plan.tasks.map { it.item.task.title })
        assertEquals(listOf(LOOKS_LIKE_EXISTING, LOOKS_LIKE_EXISTING, ALREADY_EXISTS), plan.skipped.map { it.reason })
        // The one with its own id is added with it: ids, not titles, identify items that have one.
        assertEquals("own", plan.tasks.last().item.task.id)
    }

    @Test
    fun recurringTasksWithoutIds_matchByTitleAndRepeat_notByDueDate() {
        val existing = RecurringTaskEntity(
            id = "r1", title = "Water the plants", dueDate = now, unit = RecurrenceUnit.WEEK, createdAt = now,
        )
        val plan = plan(
            """
            {"recurringTasks": [
              {"title": "Water the plants", "unit": "weekly", "dueDate": "2027-06-01"},
              {"title": "Water the plants", "unit": "WEEK", "interval": 2},
              {"title": "Mum's birthday", "unit": "yearly", "dueDate": "2027-04-12"}
            ]}
            """,
            recurring = listOf(existing),
        )

        assertEquals(listOf(2, 1), plan.recurringTasks.map { it.item.task.interval })
        assertEquals(listOf(LOOKS_LIKE_EXISTING), plan.skipped.map { it.reason })
        val birthday = plan.recurringTasks.last().item.task
        assertEquals(RecurrenceUnit.YEAR, birthday.unit)
        // A date-only due is all day, from the start of that day.
        assertFalse(birthday.hasDueTime)
        assertEquals(Instant.parse("2027-04-12T00:00:00Z"), birthday.dueDate)
    }

    @Test
    fun addingTheSameFileTwice_addsNothingTheSecondTime() {
        val file = """
            {"tasks": [{"title": "Buy milk", "dueDate": "2027-01-05T10:00"}, {"title": "Read a book"}],
             "recurringTasks": [{"title": "Bins", "unit": "WEEK", "daysOfWeek": [1, 4]}]}
        """
        val first = plan(file)
        val second = plan(file, first.tasks.map { it.item.task }, first.recurringTasks.map { it.item.task })

        assertEquals(2, first.tasks.size)
        assertEquals("[1,4]", first.recurringTasks.single().item.task.daysOfWeek)
        assertTrue(second.isEmpty)
        assertEquals(3, second.skipped.size)
    }

    @Test
    fun badValues_skipTheItem_andNameTheField() {
        val plan = plan(
            """
            {"tasks": [
              {"title": ""},
              {"title": "A", "dueDate": "next Tuesday"},
              {"title": "B", "priority": "urgent"},
              {"title": "C", "reminders": ["2027-01-05 10:00"]},
              {"title": "D", "tags": "Work"},
              "not an object"
            ],
             "recurringTasks": [
              {"title": "E"},
              {"title": "F", "unit": "fortnightly"},
              {"title": "G", "unit": "WEEK", "daysOfWeek": [1, 8]},
              {"title": "H", "unit": "MONTH", "interval": 0}
            ]}
            """
        )

        assertTrue(plan.isEmpty)
        assertEquals(
            listOf(
                SkippedImport("", NO_TITLE),
                SkippedImport("A", BAD_DATE, "dueDate"),
                SkippedImport("B", BAD_VALUE, "priority"),
                SkippedImport("C", BAD_DATE, "reminders"),
                SkippedImport("D", BAD_VALUE, "tags"),
                SkippedImport("", BAD_VALUE),
                SkippedImport("E", BAD_VALUE, "unit"),
                SkippedImport("F", BAD_VALUE, "unit"),
                SkippedImport("G", BAD_VALUE, "daysOfWeek"),
                SkippedImport("H", BAD_VALUE, "interval"),
            ),
            plan.skipped,
        )
    }

    @Test
    fun looseInput_dateOnlyDue_plainSubtasks_tagNames_andFinishedTasks() {
        val plan = plan(
            """
            {"tags": [{"id": "g1", "name": "Work", "colorValue": 1}],
             "tasks": [
              {"title": "Report", "dueDate": "2027-01-05", "tagIds": ["g1"], "tags": ["work", "Home"],
               "subtasks": ["Collect numbers", {"id": "s1", "title": "Write", "isCompleted": true}]},
              {"title": "Dentist", "status": "done", "completedAt": "2026-12-20T12:00:00Z"}
            ]}
            """
        )

        val report = plan.tasks.first()
        assertEquals(LocalDate.parse("2027-01-05"), report.item.task.dueDay)
        assertEquals(null, report.item.task.dueAt)
        assertEquals(listOf("Work", "Home"), report.tags.map { it.name })
        assertEquals(listOf("Collect numbers", "Write"), report.item.subtasks.map { it.title })
        assertEquals(listOf(false, true), report.item.subtasks.map { it.isCompleted })
        // Subtasks get new ids, so they can't replace another task's subtask.
        assertNotEquals("s1", report.item.subtasks.last().id)
        assertEquals(TaskStatus.DONE, plan.tasks.last().item.task.status)
    }

    @Test
    fun aFileWithoutTasks_isRejected() {
        assertThrows(IllegalStateException::class.java) { plan("""{"habits": []}""") }
    }
}
