package io.github.benji377.timety.workflow

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.data.model.user.UserProfileEntity
import io.github.benji377.timety.services.BackupService
import io.github.benji377.timety.testutil.RecordingReminders
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.drive
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate

/** Restore paths around the data step: what happens after it commits, and data from older backups. */
@RunWith(AndroidJUnit4::class)
class BackupRestoreEdgesTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    @get:Rule
    val appRule = TestApplicationRule()

    private val container get() = appRule.container



    private fun backup(profileImagePath: String?) = JSONObject().apply {
        put("payloadType", "user_data")
        put("schemaVersion", 1)
        put("userProfile", JSONObject().apply {
            put("name", "Restored")
            put("profileImagePath", profileImagePath ?: JSONObject.NULL)
            put("accountCreated", "2026-01-01T00:00:00Z")
        })
        put("tasks", JSONArray().put(JSONObject().apply {
            put("id", "t1")
            put("title", "From the backup")
            put("createdAt", "2026-01-01T00:00:00Z")
        }))
    }

    @Test
    fun aFailureAfterTheDataCommitted_stillReportsSuccess() = drive {
        val failingReminders = object : RecordingReminders() {
            override suspend fun resyncAll() = error("alarm refresh failed")
        }
        val service = BackupService(
            context, container.database, container.settingsRepository, failingReminders, container.dispatchers.io, container.clock,
        )
        val result = service.importFromJson(backup(profileImagePath = null))
        assertTrue("the data is in, so the import succeeded: $result", result.isSuccess)
        assertEquals("From the backup", container.taskRepository.getTaskById("t1")?.title)
    }

    @Test
    fun anOldBackup_restoresTheNameAndIgnoresTheAvatar() = drive {
        container.backupService.importFromJson(backup("/data/gone/avatar_old.img")).getOrThrow()
        assertEquals(UserProfileEntity(name = "Restored"), container.userRepository.userProfile.first())
    }

    @Test
    fun oldDayRatings_becomeOneCheckInPerDay_andReplaceWhatWasThere() = drive {
        container.moodCheckInRepository.log(
            MoodCheckInEntity(day = LocalDate.of(2026, 9, 9), rating = DayRating.OK.value, createdAt = Instant.EPOCH),
            MoodFrequency.END_OF_DAY,
        )
        val json = backup(profileImagePath = null).put("dayRatings", JSONArray().apply {
            put(dayRating("2026-08-11", 3))
            put(dayRating("2026-08-12", 2))
            put(dayRating("2026-08-12", 1)) // A repeated day: the last rating wins.
            put(dayRating("2026-08-13", 9)) // Outside the scale.
        })

        container.backupService.importFromJson(json).getOrThrow()

        val restored = container.moodCheckInRepository.allCheckIns.first()
        assertEquals(
            listOf("2026-08-11" to 3, "2026-08-12" to 1),
            restored.map { it.day.toString() to it.rating },
        )
        assertTrue(restored.all { it.createdAt == Instant.parse("2026-08-11T20:00:00Z") })
        assertEquals("every check-in gets its own id", 2, restored.map { it.id }.toSet().size)
    }

    private fun dayRating(dayKey: String, rating: Int) = JSONObject().apply {
        put("dayKey", dayKey)
        put("rating", rating)
        put("createdAt", "2026-08-11T20:00:00Z")
    }
}
