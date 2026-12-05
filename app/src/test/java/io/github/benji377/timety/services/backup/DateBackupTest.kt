package io.github.benji377.timety.services.backup

import io.github.benji377.timety.data.model.goal.GoalEntity
import io.github.benji377.timety.data.model.goal.GoalWithEntries
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.model.task.TaskWithSubtasks
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Dates without a time travel through backups as days, and still in the form older versions wrote
 * and read: a date-only due as the start of its day, a goal deadline as the end of its day.
 */
@RunWith(RobolectricTestRunner::class)
class DateBackupTest {
    private val zone = ZoneId.systemDefault()
    private val day = LocalDate.of(2026, 12, 24)

    @Test
    fun aDateOnlyTask_keepsItsDay_andWritesTheOldFormToo() {
        val task = TaskEntity(id = "t", title = "Pack", dueDay = day, createdAt = Instant.EPOCH)

        val json = TaskWithSubtasks(task, emptyList()).toBackupJson()
        val restored = taskFromBackup(json, Instant.EPOCH).task

        assertEquals(day, restored.dueDay)
        assertNull(restored.dueAt)
        assertFalse(json.getBoolean("hasDueTime"))
        assertEquals(day.atStartOfDay(zone).toInstant().toString(), json.getString("dueDate"))
    }

    @Test
    fun anOlderBackupsDateOnlyTask_becomesItsDay() {
        val json = JSONObject()
            .put("title", "Pack")
            .put("dueDate", day.atStartOfDay(zone).toInstant().toString())
            .put("hasDueTime", false)

        val restored = taskFromBackup(json, Instant.EPOCH).task

        assertEquals(day, restored.dueDay)
        assertNull(restored.dueAt)
    }

    @Test
    fun aGoalDeadline_keepsItsDay_andAnOlderBackupsEndOfDayBecomesThatDay() {
        val goal = GoalEntity(
            id = "g", name = "Read", colorValue = 0, targetValue = 10, unitLabel = "books",
            targetDate = day, createdAt = Instant.EPOCH,
        )
        val json = GoalWithEntries(goal, emptyList()).toBackupJson()
        assertEquals(day, goalFromBackup(json, Instant.EPOCH).goal.targetDate)

        json.remove("deadline")
        assertEquals(day, goalFromBackup(json, Instant.EPOCH).goal.targetDate)
    }
}
