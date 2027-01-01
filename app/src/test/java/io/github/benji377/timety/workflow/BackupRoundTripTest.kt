package io.github.benji377.timety.workflow

import android.content.Context
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.benji377.timety.data.model.focus.DistractionEntity
import io.github.benji377.timety.data.model.focus.DistractionType
import io.github.benji377.timety.data.model.focus.FocusModeEntity
import io.github.benji377.timety.data.model.focus.FocusModeType
import io.github.benji377.timety.data.model.focus.FocusSessionEntity
import io.github.benji377.timety.data.model.focus.FocusTargetType
import io.github.benji377.timety.data.model.focus.PhaseType
import io.github.benji377.timety.data.model.focus.SessionPhaseEntity
import io.github.benji377.timety.data.model.form.HabitInput
import io.github.benji377.timety.data.model.form.TaskInput
import io.github.benji377.timety.data.model.goal.GoalEntity
import io.github.benji377.timety.data.model.goal.GoalEntryEntity
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.data.model.habit.HabitPauseEntity
import io.github.benji377.timety.data.model.habit.QuickHabitEntity
import io.github.benji377.timety.data.model.tag.TagEntity
import io.github.benji377.timety.data.model.tag.TaggedItemType
import io.github.benji377.timety.data.model.task.Priority
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringOccurrenceEntity
import io.github.benji377.timety.data.model.task.RecurringPauseEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.SubtaskEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.model.task.TaskPlace
import io.github.benji377.timety.data.model.task.TaskSize
import io.github.benji377.timety.data.model.task.TaskStatus
import io.github.benji377.timety.data.model.task.TaskWindowUnit
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.data.model.user.UserProfileEntity
import io.github.benji377.timety.data.repository.AccordionKey
import io.github.benji377.timety.services.FocusTimerManager
import io.github.benji377.timety.testutil.TestAppContainer
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.drive
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Exports a database holding one of every entity kind and restores it into a second, empty one.
 *
 * Assertions compare whole entities rather than a hand-listed set of fields, so a column that
 * backup forgets to serialize fails this test without anyone having to remember to assert on it.
 * That is the point: the two field drops this test was written for (`HabitEntity.sortOrder` and
 * `DistractionEntity.type`) were both invisible to a row-count check.
 */
@RunWith(AndroidJUnit4::class)
class BackupRoundTripTest {
    // The rule's container is the source; the target is a second one on the same dispatcher.
    @get:Rule
    val appRule = TestApplicationRule()
    private val clock get() = appRule.container.clock

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private val source get() = appRule.container
    private lateinit var target: TestAppContainer

    // Truncated to milliseconds: backup serializes instants as ISO-8601 strings, which do not
    // survive nanosecond precision, so equality on raw Instant.now() would fail for the wrong reason.
    private val now: Instant by lazy { clock.instant().truncatedTo(ChronoUnit.MILLIS) }

    @Before
    fun setUp() {
        target = TestAppContainer(context, testDispatcher = appRule.dispatcher)
    }

    @After
    fun tearDown() = target.close()

    @Test
    fun backupThenRestore_preservesEveryFieldAcrossAllTables() = drive {
        val seeded = seedOneOfEverything(source)

        val exported = exportFrom(source)
        assertTrue(
            "restore target should start empty",
            target.habitRepository.allHabits.first().isEmpty(),
        )

        target.backupService.importFromUri(exported).getOrThrow()

        assertEquals("habit", seeded.habit, target.habitRepository.allHabits.first().single())
        assertEquals(
            "habit completion",
            seeded.habitCompletion.copy(id = 0),
            target.habitRepository.allCompletions.first().single().copy(id = 0),
        )
        assertEquals("habit pauses", seeded.pauses, target.habitRepository.allPauses.first().sortedBy { it.id })
        assertEquals(
            "quick habit",
            seeded.quickHabit,
            target.quickHabitRepository.allQuickHabits.first().single(),
        )

        val restoredTask = target.taskRepository.allTasks.first().single()
        assertEquals("task", seeded.task, restoredTask.task)
        assertEquals("subtask", seeded.subtask, restoredTask.subtasks.single())

        val restoredRecurring = target.recurringTaskRepository.allRecurringTasks.first().single()
        assertEquals("recurring task", seeded.recurringTask, restoredRecurring.task)
        assertEquals(
            "recurring occurrence",
            seeded.occurrence.copy(id = 0),
            restoredRecurring.log.single().copy(id = 0),
        )

        val restoredGoal = target.goalRepository.allGoalsWithEntries.first().single()
        assertEquals("goal", seeded.goal, restoredGoal.goal)
        assertEquals(
            "goal entry",
            seeded.goalEntry.copy(id = 0),
            restoredGoal.entries.single().copy(id = 0),
        )

        assertEquals(
            "mood check-ins",
            seeded.moodCheckIns,
            target.moodCheckInRepository.allCheckIns.first(),
        )
        assertEquals("user profile", seeded.profile, target.userRepository.userProfile.first())

        assertEquals("focus mode", seeded.mode, target.focusRepository.allModes.first().single())
        assertEquals(
            "session phase",
            seeded.phase.copy(id = 0),
            target.focusRepository.allModesWithPhases.first().single().phases.single().copy(id = 0),
        )
        assertEquals(
            "focus sessions",
            listOf(seeded.session, seeded.goalSession),
            target.focusRepository.allSessions.first().sortedBy { it.id },
        )
        assertEquals(
            "distraction",
            seeded.distraction.copy(id = 0),
            target.focusRepository.allDistractions.first().single().copy(id = 0),
        )
    }

    /**
     * A payload from an older app version has no `recurringTasks`, `goals`, or `quickHabits` keys
     * at all. Restoring it must still succeed and bring the tables it does carry.
     */
    @Test
    fun restoreLegacyPayloadMissingOptionalKeys_doesNotCrash() = drive {
        seedOneOfEverything(source)
        val full = JSONObject(exportFrom(source).readText())

        listOf("recurringTasks", "goals", "quickHabits", "moodCheckIns").forEach(full::remove)

        target.backupService.importFromJson(full).getOrThrow()

        assertTrue(
            "tables absent from the payload should end up empty, not crash the import",
            target.recurringTaskRepository.allRecurringTasks.first().isEmpty() &&
                target.goalRepository.allGoalsWithEntries.first().isEmpty() &&
                target.quickHabitRepository.allQuickHabits.first().isEmpty(),
        )
        assertEquals(
            "tables present in the payload should still restore",
            1,
            target.habitRepository.allHabits.first().size,
        )
    }

    @Test
    fun restoreProfileWithUnknownKeys_ignoresThem() = drive {
        val seeded = seedOneOfEverything(source)
        val full = JSONObject(exportFrom(source).readText())
        full.getJSONObject("userProfile")
            .put("totalXp", 1234)
            .put("unlockedAchievements", JSONArray(listOf("first_task")))

        target.backupService.importFromJson(full).getOrThrow()

        assertEquals("user profile", seeded.profile, target.userRepository.userProfile.first())
    }

    @Test
    fun brokenBackup_failsWithoutChangingDataOrSettings() = drive {
        val seeded = seedOneOfEverything(target)
        target.settingsRepository.saveShowHomeGreeting(false)

        // Valid up to the tasks array, whose entry is not an object: parsing fails mid-restore.
        val broken = JSONObject(exportFrom(source).readText())
            .put("preferences", JSONObject().put("showHomeGreeting", true))
            .put("tasks", org.json.JSONArray().put("not a task"))

        assertTrue(target.backupService.importFromJson(broken).isFailure)
        assertEquals("habit", seeded.habit, target.habitRepository.allHabits.first().single())
        assertEquals(false, target.settingsRepository.showHomeGreeting.get())
    }

    @Test
    fun restore_dropsMistypedSettings_andKeepsTheStoredDndFilter() = drive {
        target.settingsRepository.saveStoredInterruptionFilter(2)
        val payload = JSONObject()
            .put("payloadType", "user_data")
            .put(
                "preferences",
                JSONObject()
                    .put("appLocaleCode", 1)
                    .put("showHomeGreeting", false)
                    .put("notASetting", "x"),
            )

        target.backupService.importFromJson(payload).getOrThrow()

        // A mistyped locale would otherwise crash every launch when read as a String.
        assertEquals("system", target.settingsRepository.appLocaleCode.get())
        assertEquals(false, target.settingsRepository.showHomeGreeting.get())
        assertEquals(2, target.settingsRepository.storedInterruptionFilter.get())
    }

    @Test
    fun restoreDuringAFocusSession_failsWithoutChangingAnything() = drive {
        val seeded = seedOneOfEverything(target)
        val backup = JSONObject(exportFrom(source).readText())
        FocusTimerManager.setMode(25 * 60, isRestPhase = false)
        FocusTimerManager.startTimer()
        try {
            val result = target.backupService.importFromJson(backup)
            assertTrue(result.isFailure)
            assertEquals(
                "Stop the running focus session before importing a backup.",
                result.exceptionOrNull()?.message,
            )
        } finally {
            FocusTimerManager.stopTimer(discard = true)
        }
        // The session's mode is still there for it to be logged against.
        assertEquals("mode", seeded.mode, target.focusRepository.allModes.first().single { it.id == seeded.mode.id })
        assertEquals("habit", seeded.habit, target.habitRepository.allHabits.first().single())
    }

    @Test
    fun export_leavesOutDeviceState() = drive {
        source.settingsRepository.saveStoredInterruptionFilter(2)
        source.settingsRepository.saveLegacyHabitAlarmsCleared()
        source.settingsRepository.saveExactAlarmPromptDeclined(true)
        source.settingsRepository.saveShowHomeGreeting(false)

        val exported = source.settingsRepository.exportAll()

        assertEquals(false, exported["showHomeGreeting"])
        assertTrue("storedInterruptionFilter" !in exported)
        assertTrue("legacyHabitAlarmsCleared" !in exported)
        assertTrue("exactAlarmPromptDeclined" !in exported)
    }

    @Test
    fun restore_replacesTheSettingsButKeepsDeviceState() = drive {
        val settings = source.settingsRepository
        settings.saveStoredInterruptionFilter(2)
        settings.saveExactAlarmPromptDeclined(true)
        settings.saveShowHomeGreeting(false)
        settings.saveAccordionExpanded(AccordionKey.TASKS_DONE, true)

        settings.restoreAll(mapOf("maxNodeMins" to 90, "exactAlarmPromptDeclined" to false))

        assertEquals("not in the backup, so back to its default", true, settings.showHomeGreeting.get())
        assertEquals(false, settings.accordionExpanded(AccordionKey.TASKS_DONE).get())
        assertEquals(90, settings.maxNodeMins.get())
        assertEquals(2, settings.storedInterruptionFilter.get())
        assertTrue("\"Don't ask again\" belongs to this phone", settings.exactAlarmPromptDeclined.get())
    }

    @Test
    fun backupThenRestore_keepsReorderedSubtaskOrder() = drive {
        val task = TaskEntity(id = "task-1", title = "Pack", createdAt = now)
        source.taskRepository.insertTask(task)
        // Inserted out of display order, as after a drag-reorder.
        source.taskRepository.insertSubtask(SubtaskEntity("a", task.id, "Shoes", sortOrder = 2))
        source.taskRepository.insertSubtask(SubtaskEntity("b", task.id, "Passport", sortOrder = 0))
        source.taskRepository.insertSubtask(SubtaskEntity("c", task.id, "Charger", sortOrder = 5))

        target.backupService.importFromUri(exportFrom(source)).getOrThrow()

        val restored = target.taskRepository.allTasks.first().single().subtasks
        assertEquals(listOf("b", "a", "c"), restored.map { it.id })
        assertEquals(listOf(0, 1, 2), restored.map { it.sortOrder })
    }

    @Test
    fun backupThenRestore_keepsTimesPerDayAndEveryCheckIn() = drive {
        val habit = HabitEntity(
            id = "teeth", name = "Brush teeth", frequency = HabitFrequency.DAILY,
            timesPerDay = 3, createdAt = now, colorValue = 0,
        )
        source.habitRepository.insertHabit(habit)
        repeat(3) { i ->
            source.habitRepository.insertCompletion(
                HabitCompletionEntity(habitId = habit.id, completionDate = now.plusSeconds(i * 60L))
            )
        }

        target.backupService.importFromUri(exportFrom(source)).getOrThrow()

        assertEquals(habit, target.habitRepository.allHabits.first().single())
        assertEquals(3, target.habitRepository.allCompletions.first().size)
    }

    @Test
    fun backupThenRestore_keepsArchivesEndDaysAndRecurringPauses() = drive {
        val today = now.atZone(ZoneId.systemDefault()).toLocalDate()
        val habit = HabitEntity(
            id = "guitar", name = "Guitar", frequency = HabitFrequency.DAILY,
            createdAt = now, colorValue = 0, archivedAt = now,
        )
        val archived = RecurringTaskEntity(
            id = "course", title = "Language course", dueDate = now.plus(2, ChronoUnit.DAYS),
            unit = RecurrenceUnit.WEEK, createdAt = now, archivedAt = now,
        )
        val ending = RecurringTaskEntity(
            id = "physio", title = "Physio", dueDate = now.plus(1, ChronoUnit.DAYS),
            unit = RecurrenceUnit.WEEK, createdAt = now, endDay = today.plusWeeks(6),
        )
        // Ended before the next rounds, and still to come, so neither moves a due date.
        val pauses = listOf(
            RecurringPauseEntity("all", null, today.plusWeeks(10), null),
            RecurringPauseEntity("own", ending.id, today.minusDays(20), today.minusDays(10)),
        )
        source.habitRepository.insertHabit(habit)
        source.recurringTaskRepository.insertTask(archived)
        source.recurringTaskRepository.insertTask(ending)
        pauses.forEach { source.recurringTaskRepository.savePause(it) }

        target.backupService.importFromUri(exportFrom(source)).getOrThrow()

        assertEquals(habit, target.habitRepository.allHabits.first().single())
        assertEquals(
            listOf(archived, ending),
            target.recurringTaskRepository.allRecurringTasks.first().map { it.task }.sortedBy { it.id },
        )
        assertEquals(pauses, target.recurringTaskRepository.getAllPauses().sortedBy { it.id })
    }

    @Test
    fun restore_dropsTheStackAndPinOfAnArchivedHabit() = drive {
        val payload = JSONObject().put(
            "habits",
            JSONArray().put(
                JSONObject()
                    .put("id", "h").put("name", "Stretch").put("frequency", "DAILY")
                    .put("stackName", "Morning").put("stackOrder", 0)
                    .put("pinnedAt", now.toString()).put("archivedAt", now.toString())
            ),
        )

        target.backupService.importFromJson(payload).getOrThrow()

        val restored = target.habitRepository.allHabits.first().single()
        assertEquals(now, restored.archivedAt)
        assertNull(restored.stackName)
        assertNull(restored.stackOrder)
        assertNull(restored.pinnedAt)
    }

    @Test
    fun backupThenRestore_keepsEachCheckInsOwnNote() = drive {
        val habit = HabitEntity(
            id = "bike", name = "Bike ride", frequency = HabitFrequency.DAILY,
            timesPerDay = 3, createdAt = now, colorValue = 0,
        )
        source.habitRepository.insertHabit(habit)
        val notes = listOf("Outdoor, to the lake", "", "Indoor trainer")
        notes.forEachIndexed { i, note ->
            source.habitRepository.insertCompletion(
                HabitCompletionEntity(habitId = habit.id, completionDate = now.plusSeconds(i * 60L), note = note)
            )
        }

        target.backupService.importFromUri(exportFrom(source)).getOrThrow()

        assertEquals(notes, target.habitRepository.allCompletions.first().sortedBy { it.completionDate }.map { it.note })
    }

    @Test
    fun backupThenRestore_keepsWontDo_andABackupWithoutStatusReadsTheDoneFlag() = drive {
        val seeded = seedOneOfEverything(source)
        val dropped = seeded.task.copy(id = "task-2", title = "Sort old photos", status = TaskStatus.WONT_DO)
        source.taskRepository.insertTask(dropped)
        val full = JSONObject(exportFrom(source).readText())

        val written = full.getJSONArray("tasks").let { tasks -> (0 until tasks.length()).map(tasks::getJSONObject) }
            .single { it.getString("id") == dropped.id }
        assertEquals("WONT_DO", written.getString("status"))
        assertTrue("older versions see it as not done", !written.getBoolean("isCompleted"))

        target.backupService.importFromJson(full).getOrThrow()
        assertEquals(dropped, target.taskRepository.getTaskById(dropped.id))

        // A backup from before "Won't do" has only the done flag.
        val tasks = full.getJSONArray("tasks")
        (0 until tasks.length()).forEach { tasks.getJSONObject(it).remove("status") }
        target.backupService.importFromJson(full).getOrThrow()
        assertEquals(TaskStatus.DONE, target.taskRepository.getTaskById(seeded.task.id)!!.status)
        assertEquals(TaskStatus.OPEN, target.taskRepository.getTaskById(dropped.id)!!.status)
    }

    @Test
    fun restoreBackupWithoutNotes_restoresEmptyNotes() = drive {
        seedOneOfEverything(source)
        val full = JSONObject(exportFrom(source).readText())
        full.getJSONArray("habits").getJSONObject(0).remove("completionNotes")
        val sessions = full.getJSONObject("focus").getJSONArray("sessions")
        (0 until sessions.length()).forEach { sessions.getJSONObject(it).remove("note") }

        target.backupService.importFromJson(full).getOrThrow()

        assertEquals("", target.habitRepository.allCompletions.first().single().note)
        assertTrue(target.focusRepository.allSessions.first().all { it.note.isEmpty() })
    }

    @Test
    fun backupThenRestore_keepsTheFormSwitches_overANewInstallsPreset() = drive {
        // An empty "on" list is the extreme: every input off must survive the JSON file too.
        TaskInput.entries.forEach { source.settingsRepository.setTaskInputOn(it, false) }
        source.settingsRepository.setHabitInputOn(HabitInput.STACK, false)
        target.settingsRepository.applyNewInstallFormPreset()

        target.backupService.importFromUri(exportFrom(source)).getOrThrow()

        assertEquals(emptySet<TaskInput>(), target.settingsRepository.taskSkeleton.get().on)
        assertEquals(
            HabitInput.entries.toSet() - HabitInput.STACK,
            target.settingsRepository.habitSkeleton.get().on,
        )
    }

    @Test
    fun restore_defaultsTimesPerDayAndKeepsFlexibleHabitsAtOne() = drive {
        seedOneOfEverything(source)
        val full = JSONObject(exportFrom(source).readText())
        val habits = full.getJSONArray("habits")
        val legacy = JSONObject(habits.getJSONObject(0).toString()).apply {
            put("id", "legacy"); put("frequency", "DAILY"); remove("timesPerDay")
        }
        val flexible = JSONObject(habits.getJSONObject(0).toString()).apply {
            put("id", "flexible"); put("timesPerDay", 4)
        }
        val tooMany = JSONObject(habits.getJSONObject(0).toString()).apply {
            put("id", "too-many"); put("frequency", "DAILY"); put("timesPerDay", 50)
        }
        full.put("habits", JSONArray(listOf(legacy, flexible, tooMany)))

        target.backupService.importFromJson(full).getOrThrow()

        val restored = target.habitRepository.allHabits.first().associate { it.id to it.timesPerDay }
        assertEquals(mapOf("legacy" to 1, "flexible" to 1, "too-many" to 10), restored)
    }

    @Test
    fun backupThenRestore_keepsTagsOnEveryItemType() = drive {
        seedOneOfEverything(source)
        val work = TagEntity("tag-work", "Work", 1)
        val meeting = TagEntity("tag-meeting", "meeting", 2)
        source.tagRepository.getOrCreateTag(work)
        source.tagRepository.getOrCreateTag(meeting)
        val attached = mapOf(
            TaggedItemType.TASK to "task-1",
            TaggedItemType.RECURRING_TASK to "recurring-1",
            TaggedItemType.HABIT to "habit-1",
            TaggedItemType.GOAL to "goal-1",
            TaggedItemType.SESSION to "session-1",
        )
        attached.forEach { (type, id) ->
            source.tagRepository.setItemTags(type, id, listOf(work.id, meeting.id))
        }

        target.backupService.importFromUri(exportFrom(source)).getOrThrow()

        assertEquals(setOf(work, meeting), target.tagRepository.allTags.first().toSet())
        attached.forEach { (type, id) ->
            assertEquals(
                type.name,
                setOf(work, meeting),
                target.tagRepository.tagsByItem(type).first()[id].orEmpty().toSet(),
            )
        }
    }

    @Test
    fun restore_skipsAttachmentsToTagsTheBackupDoesNotHave() = drive {
        seedOneOfEverything(source)
        source.tagRepository.getOrCreateTag(TagEntity("tag-work", "Work", 1))
        val full = JSONObject(exportFrom(source).readText())
        full.getJSONArray("tasks").getJSONObject(0)
            .put("tagIds", JSONArray(listOf("tag-work", "missing")))

        target.backupService.importFromJson(full).getOrThrow()

        val tags = target.tagRepository.tagsByItem(TaggedItemType.TASK).first()["task-1"].orEmpty()
        assertEquals(listOf("tag-work"), tags.map { it.id })
    }

    /** A backup from before global tags has categories and focus tags, which get merged. */
    @Test
    fun restoreOldBackup_mergesCategoriesAndFocusTagsIntoTags() = drive {
        seedOneOfEverything(source)
        val full = JSONObject(exportFrom(source).readText())
        full.remove("tags")
        full.put("schemaVersion", 1)
        full.getJSONArray("tasks").getJSONObject(0).put("category", "Work")
        full.getJSONArray("recurringTasks").getJSONObject(0).put("category", "Home")
        full.put("taskCategories", JSONArray().put(legacyTag("c1", "Work")))
        val focus = full.getJSONObject("focus")
        focus.put("tags", JSONArray().put(legacyTag("tag-1", "Study")))
        val sessions = focus.getJSONArray("sessions")
        sessions.put(
            JSONObject(sessions.getJSONObject(0).toString())
                .put("id", "session-3")
                .put("tagId", "tag-1")
                .put("targetType", FocusTargetType.TAG.name)
                .put("targetId", "tag-1")
                .put("targetLabel", "Study")
        )

        target.backupService.importFromJson(full).getOrThrow()

        val names = target.tagRepository.allTags.first().map { it.name }.toSet()
        assertEquals(setOf("Home", "Study", "Work"), names)
        fun tagNames(type: TaggedItemType, id: String) = drive {
            target.tagRepository.tagsByItem(type).first()[id].orEmpty().map { it.name }
        }
        assertEquals(listOf("Work"), tagNames(TaggedItemType.TASK, "task-1"))
        assertEquals(listOf("Home"), tagNames(TaggedItemType.RECURRING_TASK, "recurring-1"))
        // A session on a task takes the task's category; a session on a goal has no tag.
        assertEquals(listOf("Work"), tagNames(TaggedItemType.SESSION, "session-1"))
        assertEquals(emptyList<String>(), tagNames(TaggedItemType.SESSION, "session-2"))
        // A tag session keeps its tag, but the tag is no longer its target.
        assertEquals(listOf("Study"), tagNames(TaggedItemType.SESSION, "session-3"))
        val tagSession = target.focusRepository.allSessions.first().single { it.id == "session-3" }
        assertEquals(null, tagSession.targetId)
        assertEquals(null, tagSession.targetLabel)
    }

    @Test
    fun export_leavesOutCategoriesAndFocusTags() = drive {
        seedOneOfEverything(source)
        val full = JSONObject(exportFrom(source).readText())

        assertFalse(full.has("taskCategories"))
        assertFalse(full.getJSONObject("focus").has("tags"))
        assertFalse(full.getJSONArray("tasks").getJSONObject(0).has("category"))
        assertFalse(full.getJSONArray("recurringTasks").getJSONObject(0).has("category"))
        assertFalse(full.getJSONObject("focus").getJSONArray("sessions").getJSONObject(0).has("tagId"))
    }

    @Test
    fun export_writesCheckInsInTheNewFormatOnly() = drive {
        seedOneOfEverything(source)
        val full = JSONObject(exportFrom(source).readText())

        assertEquals(2, full.getJSONArray("moodCheckIns").length())
        assertFalse(full.has("dayRatings"))
    }

    private fun legacyTag(id: String, name: String) =
        JSONObject().put("id", id).put("name", name).put("colorValue", 0xFFFF0000.toInt())

    private fun Uri.readText(): String =
        context.contentResolver.openInputStream(this)!!.use { it.reader().readText() }

    // Exports to a plain file: FileProvider caches its roots per process, which breaks once
    // Robolectric gives the next test a new data directory.
    private suspend fun exportFrom(container: TestAppContainer): Uri {
        val uri = Uri.fromFile(File.createTempFile("backup", ".json", context.cacheDir))
        container.backupService.exportToUri(uri).getOrThrow()
        return uri
    }

    private suspend fun seedOneOfEverything(container: TestAppContainer): Seeded {
        val habit = HabitEntity(
            id = "habit-1",
            name = "Read",
            // The newest frequency: an exporter or importer that doesn't know it falls back to daily.
            frequency = HabitFrequency.MONTHLY_FLEXIBLE,
            targetCount = 3,
            reminderTimes = "[1260]",
            createdAt = now,
            colorValue = 0xFF00FF00.toInt(),
            notes = "20 pages",
            iconCodePoint = 0xE800,
            stackName = "Evening",
            stackOrder = 3,
            // The reorder feature's column, dropped by an earlier version of the exporter.
            sortOrder = 7,
        )
        val habitCompletion = HabitCompletionEntity(habitId = habit.id, completionDate = now, note = "On the train")
        container.habitRepository.insertHabit(habit)
        container.habitRepository.insertCompletion(habitCompletion)
        // One pause of the habit, ended, and one of every habit, still open.
        val pauses = listOf(
            HabitPauseEntity("pause-1", habit.id, LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 8)),
            HabitPauseEntity("pause-all", null, LocalDate.of(2026, 4, 1), null),
        )
        pauses.forEach { container.habitRepository.savePause(it) }

        val quickHabit = QuickHabitEntity(
            id = "quick-1",
            name = "Drink water",
            intervalMinutes = 90,
            startMinuteOfDay = 8 * 60,
            endMinuteOfDay = 20 * 60,
            targetWeekdays = setOf(1, 2, 3, 4, 5),
            isEnabled = false,
            createdAt = now,
        )
        container.quickHabitRepository.insert(quickHabit)

        val task = TaskEntity(
            id = "task-1",
            title = "Write the report",
            description = "Two pages",
            dueAt = now.plus(2, ChronoUnit.DAYS),
            location = "Office",
            place = TaskPlace(
                name = "Office",
                details = "Office • Main Street 1 • Bolzano, Trentino-Alto Adige, 39100",
                country = "Italy",
                latitude = 46.49816,
                longitude = 11.35478,
            ),
            priority = Priority.VERY_HIGH,
            size = TaskSize.LARGE,
            status = TaskStatus.DONE,
            completedAt = now,
            createdAt = now,
            reminders = listOf(now.plus(1, ChronoUnit.DAYS)),
        )
        val subtask = SubtaskEntity("sub-1", task.id, "Draft it", isCompleted = true)
        container.taskRepository.insertTask(task)
        container.taskRepository.insertSubtask(subtask)

        val recurringTask = RecurringTaskEntity(
            id = "recurring-1",
            title = "Pay rent",
            description = "Standing order",
            dueDate = now.plus(5, ChronoUnit.DAYS),
            unit = RecurrenceUnit.MONTH,
            interval = 2,
            monthlyDay = 31,
            reminderOffsetsMinutes = listOf(0, 60),
            windowAmount = 3,
            windowUnit = TaskWindowUnit.HOUR,
            createdAt = now,
        )
        val occurrence = RecurringOccurrenceEntity(
            recurringTaskId = recurringTask.id,
            completedAt = now,
        )
        container.recurringTaskRepository.insertTask(recurringTask)
        container.recurringTaskRepository.insertOccurrence(occurrence)

        val goal = GoalEntity(
            id = "goal-1",
            name = "Ride 300 km",
            description = "By September",
            colorValue = 0xFF0000FF.toInt(),
            iconCodePoint = 0xE801,
            targetValue = 300,
            unitLabel = "km",
            targetDate = now.plus(30, ChronoUnit.DAYS).atZone(ZoneId.systemDefault()).toLocalDate(),
            createdAt = now,
        )
        val goalEntry = GoalEntryEntity(goalId = goal.id, value = 42, timestamp = now)
        container.goalRepository.insertGoal(goal)
        container.goalRepository.insertEntry(goalEntry)

        // Several check-ins on one day, oldest first as the DAO returns them.
        val moodCheckIns = listOf(
            MoodCheckInEntity(day = LocalDate.of(2026, 8, 11), rating = 1, createdAt = now.minusSeconds(60)),
            MoodCheckInEntity(day = LocalDate.of(2026, 8, 11), rating = 3, createdAt = now),
        )
        moodCheckIns.forEach { container.database.moodCheckInDao().insert(it) }

        val profile = UserProfileEntity(name = "Benji")
        container.userRepository.insertUserProfile(profile)

        val mode = FocusModeEntity("mode-1", "Deep work", FocusModeType.POMODORO)
        val phase = SessionPhaseEntity(
            modeId = mode.id,
            type = PhaseType.FOCUS,
            durationMinutes = 25,
            orderIndex = 0,
        )
        container.focusRepository.insertModeWithPhases(mode, listOf(phase))

        val session = FocusSessionEntity(
            id = "session-1",
            modeId = mode.id,
            startTime = now.minus(1, ChronoUnit.HOURS),
            endTime = now,
            totalSecondsFocused = 1500,
            isCompleted = true,
            targetType = FocusTargetType.TASK,
            targetId = task.id,
            targetLabel = task.title,
            note = "Outline done, intro left",
        )
        container.focusRepository.insertSession(session)

        // One of the newer target types, which older app versions don't know.
        val goalSession = FocusSessionEntity(
            id = "session-2",
            modeId = mode.id,
            startTime = now.minus(3, ChronoUnit.HOURS),
            endTime = now.minus(2, ChronoUnit.HOURS),
            totalSecondsFocused = 3600,
            isCompleted = true,
            targetType = FocusTargetType.GOAL,
            targetId = goal.id,
            targetLabel = goal.name,
        )
        container.focusRepository.insertSession(goalSession)

        val distraction = DistractionEntity(
            sessionId = session.id,
            time = now,
            // Deliberately not the default: an earlier exporter dropped this column, so every
            // restored distraction came back as DISTRACTED.
            type = DistractionType.HYDRATED,
            note = "refilled bottle",
        )
        container.focusRepository.insertDistraction(distraction)

        return Seeded(
            habit, habitCompletion, pauses, quickHabit, task, subtask, recurringTask, occurrence,
            goal, goalEntry, moodCheckIns, profile, mode, phase, session, goalSession,
            distraction,
        )
    }

    private data class Seeded(
        val habit: HabitEntity,
        val habitCompletion: HabitCompletionEntity,
        val pauses: List<HabitPauseEntity>,
        val quickHabit: QuickHabitEntity,
        val task: TaskEntity,
        val subtask: SubtaskEntity,
        val recurringTask: RecurringTaskEntity,
        val occurrence: RecurringOccurrenceEntity,
        val goal: GoalEntity,
        val goalEntry: GoalEntryEntity,
        val moodCheckIns: List<MoodCheckInEntity>,
        val profile: UserProfileEntity,
        val mode: FocusModeEntity,
        val phase: SessionPhaseEntity,
        val session: FocusSessionEntity,
        val goalSession: FocusSessionEntity,
        val distraction: DistractionEntity,
    )
}
