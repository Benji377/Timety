package io.github.benji377.timety.data.local

import androidx.core.database.getLongOrNull
import androidx.core.database.getStringOrNull
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** Replays the committed schema JSONs to prove each migration upgrades cleanly without wiping user data. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        TimetyDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun migrate1To2_addsNewTablesAndKeepsData() {
        val dbName = "migration-test"

        // Create the released v1 database and seed a habit that must survive the upgrade.
        helper.createDatabase(dbName, 1).apply {
            execSQL(
                "INSERT INTO habits (id, name, frequency, createdAt, colorValue) " +
                    "VALUES ('h1', 'Read', 0, 0, 123)"
            )
            close()
        }

        // runMigrationsAndValidate throws if the resulting schema doesn't match 2.json exactly.
        val db = helper.runMigrationsAndValidate(dbName, 2, true, MIGRATION_1_2)

        db.query("SELECT name FROM habits WHERE id = 'h1'").use { cursor ->
            assertEquals(1, cursor.count)
            cursor.moveToFirst()
            assertEquals("Read", cursor.getString(0))
        }
        // The new quick-habit, recurring-task, day-rating and goal tables exist and are queryable.
        listOf(
            "quick_habits", "recurring_tasks", "recurring_occurrences", "day_ratings",
            "goals", "goal_entries",
        ).forEach { table ->
            db.query("SELECT COUNT(*) FROM $table").use { cursor ->
                cursor.moveToFirst()
                assertEquals(0, cursor.getInt(0))
            }
        }
        db.close()
    }

    @Test
    fun migrate2To3_addsSortOrderAndBackfillsFromCreatedAt() {
        val dbName = "migration-test-2-3"

        // Seed three habits with distinct createdAt values on a v2 database (no sortOrder column
        // yet); the migration must backfill sortOrder from the current createdAt DESC order.
        helper.createDatabase(dbName, 2).apply {
            execSQL(
                "INSERT INTO habits (id, name, frequency, createdAt, colorValue) " +
                    "VALUES ('oldest', 'Oldest', 0, 100, 111)"
            )
            execSQL(
                "INSERT INTO habits (id, name, frequency, createdAt, colorValue) " +
                    "VALUES ('middle', 'Middle', 0, 200, 222)"
            )
            execSQL(
                "INSERT INTO habits (id, name, frequency, createdAt, colorValue) " +
                    "VALUES ('newest', 'Newest', 0, 300, 333)"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 3, true, MIGRATION_2_3)

        db.query("SELECT id, sortOrder FROM habits ORDER BY sortOrder ASC").use { cursor ->
            assertEquals(3, cursor.count)
            val orderedIds = generateSequence { if (cursor.moveToNext()) cursor.getString(0) else null }
                .toList()
            assertEquals(listOf("newest", "middle", "oldest"), orderedIds)
        }
        db.close()
    }

    @Test
    fun migrate3To4_convertsReminderTimeAndKeepsCompletions() {
        val dbName = "migration-test-3-4"

        helper.createDatabase(dbName, 3).apply {
            execSQL(
                "INSERT INTO habits (id, name, frequency, targetTimeMinutes, createdAt, colorValue, sortOrder) " +
                    "VALUES ('timed', 'Timed', 0, 480, 0, 1, 0)"
            )
            execSQL(
                "INSERT INTO habits (id, name, frequency, createdAt, colorValue, sortOrder) " +
                    "VALUES ('untimed', 'Untimed', 0, 0, 2, 1)"
            )
            execSQL("INSERT INTO habit_completions (habitId, completionDate) VALUES ('timed', 100)")
            execSQL("INSERT INTO habit_completions (habitId, completionDate) VALUES ('timed', 200)")
            execSQL("INSERT INTO habit_completions (habitId, completionDate) VALUES ('untimed', 300)")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 4, true, MIGRATION_3_4)

        db.query("SELECT id, reminderTimes FROM habits ORDER BY sortOrder").use { cursor ->
            assertEquals(2, cursor.count)
            cursor.moveToFirst()
            assertEquals("[480]", cursor.getString(1))
            cursor.moveToNext()
            assertTrue(cursor.isNull(1))
        }
        // Rebuilding `habits` must not take its completions down with it.
        db.query("SELECT COUNT(*) FROM habit_completions").use { cursor ->
            cursor.moveToFirst()
            assertEquals(3, cursor.getInt(0))
        }
        db.close()
    }

    @Test
    fun migrate4To5_addsNullablePlaceAndKeepsTasks() {
        val dbName = "migration-test-4-5"

        helper.createDatabase(dbName, 4).apply {
            execSQL(
                "INSERT INTO tasks (id, title, description, location, priority, category, size, " +
                    "isCompleted, createdAt, reminders) " +
                    "VALUES ('t1', 'Visit', '', 'Central Park', 'MEDIUM', '', 'MEDIUM', 0, 0, '')"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 5, true, MIGRATION_4_5)

        // Existing tasks keep their location text and have no stored place.
        db.query("SELECT location, place FROM tasks WHERE id = 't1'").use { cursor ->
            assertEquals(1, cursor.count)
            cursor.moveToFirst()
            assertEquals("Central Park", cursor.getString(0))
            assertTrue(cursor.isNull(1))
        }
        db.close()
    }

    @Test
    fun migrate5To6_dropsXpColumnsAndKeepsProfile_andAddsRecurringColumns() {
        val dbName = "migration-test-5-6"

        helper.createDatabase(dbName, 5).apply {
            execSQL(
                "INSERT INTO user_profile (id, name, profileImagePath, accountCreated, " +
                    "unlockedAchievements, totalXp) VALUES (1, 'Benji', '/avatar.jpg', 42, 'a|||b', 900)"
            )
            execSQL(
                "INSERT INTO recurring_tasks (id, title, description, category, dueDate, unit, interval, " +
                    "monthlyMode, reminderOffsetsMinutes, createdAt) " +
                    "VALUES ('r1', 'Rent', '', '', 1000, 'MONTH', 1, 'DAY_OF_MONTH', '[]', 1)"
            )
            execSQL("INSERT INTO recurring_occurrences (id, recurringTaskId, completedAt) VALUES (7, 'r1', 500)")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 6, true, MIGRATION_5_6)

        db.query("SELECT name, profileImagePath, accountCreated FROM user_profile WHERE id = 1").use { cursor ->
            assertEquals(1, cursor.count)
            cursor.moveToFirst()
            assertEquals("Benji", cursor.getString(0))
            assertEquals("/avatar.jpg", cursor.getString(1))
            assertEquals(42L, cursor.getLong(2))
        }
        // Existing recurring rows keep their data; the new columns start empty.
        db.query("SELECT dueDate, timeOfDayMinutes FROM recurring_tasks WHERE id = 'r1'").use { cursor ->
            assertEquals(1, cursor.count)
            cursor.moveToFirst()
            assertEquals(1000L, cursor.getLong(0))
            assertTrue(cursor.isNull(1))
        }
        db.query("SELECT completedAt, previousDueDate FROM recurring_occurrences WHERE id = 7").use { cursor ->
            assertEquals(1, cursor.count)
            cursor.moveToFirst()
            assertEquals(500L, cursor.getLong(0))
            assertTrue(cursor.isNull(1))
        }
        db.close()
    }

    @Test
    fun migrate5To6_numbersSubtasksPerTaskInInsertionOrder() {
        val dbName = "migration-test-5-6-subtasks"

        helper.createDatabase(dbName, 5).apply {
            listOf("t1", "t2").forEach { id ->
                execSQL(
                    "INSERT INTO tasks (id, title, description, location, priority, category, size, " +
                        "isCompleted, createdAt, reminders) " +
                        "VALUES ('$id', 'Task', '', '', 'MEDIUM', '', 'MEDIUM', 0, 0, '')"
                )
            }
            // Interleaved across tasks so numbering must restart per task.
            listOf("s1" to "t1", "s2" to "t2", "s3" to "t1", "s4" to "t1", "s5" to "t2").forEach { (id, taskId) ->
                execSQL(
                    "INSERT INTO subtasks (id, taskId, title, isCompleted) VALUES ('$id', '$taskId', '$id', 0)"
                )
            }
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 6, true, MIGRATION_5_6)

        db.query("SELECT id, sortOrder FROM subtasks ORDER BY taskId, sortOrder").use { cursor ->
            val rows = buildList {
                while (cursor.moveToNext()) add(cursor.getString(0) to cursor.getInt(1))
            }
            assertEquals(
                listOf("s1" to 0, "s3" to 1, "s4" to 2, "s2" to 0, "s5" to 1),
                rows,
            )
        }
        db.close()
    }

    @Test
    fun migrate5To6_mergesCategoriesAndFocusTagsIntoGlobalTags() {
        val dbName = "migration-test-5-6-tags"

        helper.createDatabase(dbName, 5).apply {
            execSQL("INSERT INTO task_categories (id, name, colorValue) VALUES ('c1', 'Work', 1)")
            execSQL("INSERT INTO focus_tags (id, name, colorValue) VALUES ('f1', 'work', 2)")
            execSQL("INSERT INTO focus_tags (id, name, colorValue) VALUES ('f2', 'Study', 3)")
            execSQL("INSERT INTO focus_tags (id, name, colorValue) VALUES ('default_tag', 'None', 4)")
            execSQL(
                "INSERT INTO tasks (id, title, description, location, priority, category, size, " +
                    "isCompleted, createdAt, reminders) " +
                    "VALUES ('t1', 'Report', '', '', 'MEDIUM', 'Work', 'MEDIUM', 0, 0, '')"
            )
            execSQL(
                "INSERT INTO tasks (id, title, description, location, priority, category, size, " +
                    "isCompleted, createdAt, reminders) " +
                    "VALUES ('t2', 'Fence', '', '', 'MEDIUM', 'Garden', 'MEDIUM', 0, 0, '')"
            )
            execSQL(
                "INSERT INTO recurring_tasks (id, title, description, category, dueDate, unit, interval, " +
                    "monthlyMode, reminderOffsetsMinutes, createdAt) " +
                    "VALUES ('r1', 'Rent', '', 'work', 1000, 'MONTH', 1, 'DAY_OF_MONTH', '[]', 1)"
            )
            execSQL("INSERT INTO focus_modes (id, name, type, isSystem) VALUES ('m1', 'Timer', 'CUSTOM', 0)")
            listOf(
                "('s1', 'f1', 'TAG', 'f1', 'work')",
                "('s2', 'f2', 'TAG', 'f2', 'Study')",
                "('s3', 'default_tag', 'TAG', 'default_tag', 'None')",
                "('s4', NULL, 'TASK', 't1', 'Report')",
                "('s5', NULL, 'TASK', 'deleted', 'Old')",
                "('s6', 'gone', 'TAG', 'gone', 'Reading')",
            ).forEach { row ->
                execSQL(
                    "INSERT INTO focus_sessions (id, tagId, targetType, targetId, targetLabel, modeId, " +
                        "startTime, totalSecondsFocused, isCompleted) " +
                        "SELECT * FROM (VALUES $row) JOIN (SELECT 'm1', 0, 60, 1)"
                )
            }
            execSQL("INSERT INTO subtasks (id, taskId, title, isCompleted) VALUES ('st1', 't1', 'Draft', 1)")
            execSQL("INSERT INTO recurring_occurrences (recurringTaskId, completedAt) VALUES ('r1', 500)")
            execSQL("INSERT INTO distractions (sessionId, time, type, note) VALUES ('s4', 700, 'SNACK', 'Tea')")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 6, true, MIGRATION_5_6)

        fun strings(sql: String) = db.query(sql).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
        // Everything hanging off the rebuilt tables survives.
        assertEquals(listOf("Report", "Fence"), strings("SELECT title FROM tasks ORDER BY rowid"))
        assertEquals(listOf("t1"), strings("SELECT taskId FROM subtasks WHERE id = 'st1'"))
        assertEquals(listOf("r1"), strings("SELECT recurringTaskId FROM recurring_occurrences"))
        assertEquals(listOf("s4"), strings("SELECT sessionId FROM distractions WHERE note = 'Tea'"))
        // Tag sessions lose their target; item sessions keep theirs.
        assertEquals(
            listOf("s4", "s5"),
            strings("SELECT id FROM focus_sessions WHERE targetId IS NOT NULL ORDER BY id"),
        )
        assertEquals(
            listOf("Old", "Report"),
            strings("SELECT targetLabel FROM focus_sessions WHERE targetLabel IS NOT NULL ORDER BY targetLabel"),
        )
        assertEquals(
            emptyList<String>(),
            strings(
                "SELECT name FROM sqlite_master WHERE name IN ('task_categories', 'focus_tags') " +
                    "OR name LIKE '%_backup' OR name LIKE '%_new'"
            ),
        )

        val tags = db.query("SELECT id, name, colorValue FROM tags ORDER BY name").use { cursor ->
            buildMap {
                while (cursor.moveToNext()) put(cursor.getString(1), cursor.getString(0) to cursor.getInt(2))
            }
        }
        assertEquals(setOf("Garden", "Reading", "Study", "Work"), tags.keys)
        assertEquals("c1" to 1, tags["Work"])
        assertEquals("f2" to 3, tags["Study"])

        fun attached(table: String, column: String) =
            db.query("SELECT $column, tags.name FROM $table JOIN tags ON tags.id = tagId").use { cursor ->
                buildMap {
                    while (cursor.moveToNext()) put(cursor.getString(0), cursor.getString(1))
                }
            }
        assertEquals(mapOf("t1" to "Work", "t2" to "Garden"), attached("task_tags", "taskId"))
        assertEquals(mapOf("r1" to "Work"), attached("recurring_task_tags", "recurringTaskId"))
        assertEquals(
            mapOf("s1" to "Work", "s2" to "Study", "s4" to "Work", "s6" to "Reading"),
            attached("session_tags", "sessionId"),
        )
        db.close()
    }

    @Test
    fun migrate5To6_keepsARenamedDefaultTag() {
        val dbName = "migration-test-5-6-renamed-default"

        helper.createDatabase(dbName, 5).apply {
            execSQL("INSERT INTO focus_tags (id, name, colorValue) VALUES ('default_tag', 'Study', 4)")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 6, true, MIGRATION_5_6)

        db.query("SELECT id, name FROM tags").use { cursor ->
            assertEquals(1, cursor.count)
            cursor.moveToFirst()
            assertEquals("default_tag", cursor.getString(0))
            assertEquals("Study", cursor.getString(1))
        }
        db.close()
    }

    @Test
    fun migrate6To7_marksDueDatesTimedHabitsOnceADayAndWindowsDefault() {
        val dbName = "migration-test-6-7"

        helper.createDatabase(dbName, 6).apply {
            execSQL(
                "INSERT INTO tasks (id, title, description, dueDate, location, priority, size, " +
                    "isCompleted, createdAt, reminders) " +
                    "VALUES ('t1', 'Call', '', 1000, '', 'MEDIUM', 'MEDIUM', 0, 0, '[]')"
            )
            execSQL(
                "INSERT INTO recurring_tasks (id, title, description, dueDate, unit, interval, " +
                    "monthlyMode, reminderOffsetsMinutes, createdAt) " +
                    "VALUES ('r1', 'Bins', '', 1000, 'WEEK', 1, 'DAY_OF_MONTH', '[]', 0)"
            )
            execSQL(
                "INSERT INTO habits (id, name, frequency, createdAt, colorValue, sortOrder) " +
                    "VALUES ('h1', 'Read', 'DAILY', 0, 123, 0)"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 7, true, MIGRATION_6_7)

        listOf("tasks" to "t1", "recurring_tasks" to "r1").forEach { (table, id) ->
            db.query("SELECT hasDueTime FROM $table WHERE id = '$id'").use { cursor ->
                cursor.moveToFirst()
                assertEquals(1, cursor.getInt(0))
            }
        }
        db.query("SELECT timesPerDay FROM habits WHERE id = 'h1'").use { cursor ->
            cursor.moveToFirst()
            assertEquals(1, cursor.getInt(0))
        }
        db.query("SELECT windowAmount, windowUnit FROM recurring_tasks WHERE id = 'r1'").use { cursor ->
            cursor.moveToFirst()
            assertTrue(cursor.isNull(0) && cursor.isNull(1))
        }
        db.close()
    }

    @Test
    fun migrate7To8_givesRecurringTasksDefaultsAnEmptyChecklistAndNoSnapshots() {
        val dbName = "migration-test-7-8"

        helper.createDatabase(dbName, 7).apply {
            execSQL(
                "INSERT INTO recurring_tasks (id, title, description, dueDate, hasDueTime, unit, interval, " +
                    "monthlyMode, reminderOffsetsMinutes, createdAt) " +
                    "VALUES ('r1', 'Bins', '', 1000, 1, 'WEEK', 1, 'DAY_OF_MONTH', '[]', 0)"
            )
            execSQL(
                "INSERT INTO recurring_occurrences (recurringTaskId, completedAt, previousDueDate) " +
                    "VALUES ('r1', 500, 400)"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 8, true, MIGRATION_7_8)

        db.query("SELECT priority, size, location, place FROM recurring_tasks WHERE id = 'r1'").use { cursor ->
            cursor.moveToFirst()
            assertEquals("MEDIUM", cursor.getString(0))
            assertEquals("MEDIUM", cursor.getString(1))
            assertEquals("", cursor.getString(2))
            assertTrue(cursor.isNull(3))
        }
        db.query(
            "SELECT subtasksDone, subtasksTotal, status FROM recurring_occurrences WHERE recurringTaskId = 'r1'"
        ).use { cursor ->
            cursor.moveToFirst()
            assertTrue("an old round has no checklist snapshot", cursor.isNull(0) && cursor.isNull(1))
            assertEquals("an old round was a completion", "COMPLETED", cursor.getString(2))
        }
        db.query("SELECT COUNT(*) FROM recurring_subtasks").use { cursor ->
            cursor.moveToFirst()
            assertEquals(0, cursor.getInt(0))
        }
        db.query("SELECT pinnedAt FROM recurring_tasks WHERE id = 'r1'").use { cursor ->
            cursor.moveToFirst()
            assertTrue("nothing is pinned after the upgrade", cursor.isNull(0))
        }
        db.close()
    }

    @Test
    fun migrate7To8_givesEveryExistingStackAnInOrderRow_andTrimsStackNames() {
        val dbName = "migration-test-7-8-stacks"

        helper.createDatabase(dbName, 7).apply {
            listOf("'h1', ' Morning '", "'h2', 'Morning'", "'h3', 'Evening'", "'h4', '  '", "'h5', NULL")
                .forEach { values ->
                    execSQL(
                        "INSERT INTO habits (id, stackName, name, frequency, timesPerDay, createdAt, colorValue, sortOrder) " +
                            "VALUES ($values, 'Habit', 'DAILY', 1, 0, 0, 0)"
                    )
                }
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 8, true, MIGRATION_7_8)

        db.query("SELECT name, inOrder FROM habit_stacks ORDER BY name").use { cursor ->
            val rows = buildList {
                while (cursor.moveToNext()) add(cursor.getString(0) to cursor.getInt(1))
            }
            assertEquals(listOf("Evening" to 1, "Morning" to 1), rows)
        }
        db.query("SELECT stackName FROM habits WHERE id IN ('h1', 'h4') ORDER BY id").use { cursor ->
            cursor.moveToFirst()
            assertEquals("Morning", cursor.getString(0))
            cursor.moveToNext()
            assertTrue("a blank stack name means no stack", cursor.isNull(0))
        }
        db.close()
    }

    @Test
    fun migrate9To10_addsAnEmptyPauseTable_andTurnsTheTaskDoneFlagIntoAStatus() {
        val dbName = "migration-test-9-10"

        helper.createDatabase(dbName, 9).apply {
            execSQL(
                "INSERT INTO habits (id, name, frequency, timesPerDay, createdAt, colorValue, sortOrder) " +
                    "VALUES ('bike', 'Bike ride', 'DAILY', 1, 0, 0, 0)"
            )
            execSQL(
                "INSERT INTO tasks (id, title, description, dueDay, location, priority, size, isCompleted, " +
                    "completedAt, createdAt, reminders, pinnedAt) VALUES " +
                    "('open', 'Call mum', '', 20000, '', 'HIGH', 'SMALL', 0, NULL, 5, '[]', 7), " +
                    "('done', 'Pay rent', '', NULL, '', 'MEDIUM', 'MEDIUM', 1, 900, 6, '[]', NULL)"
            )
            execSQL("INSERT INTO subtasks (id, taskId, title, isCompleted, sortOrder) VALUES ('s1', 'open', 'Dial', 1, 0)")
            execSQL("INSERT INTO tags (id, name, colorValue) VALUES ('home', 'Home', 0)")
            execSQL("INSERT INTO task_tags (taskId, tagId) VALUES ('done', 'home')")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 10, true, MIGRATION_9_10)

        db.query("SELECT id, status, completedAt, dueDay, priority, pinnedAt FROM tasks ORDER BY id").use { cursor ->
            val rows = buildList {
                while (cursor.moveToNext()) {
                    add(listOf(cursor.getString(0), cursor.getString(1), cursor.getLongOrNull(2), cursor.getLongOrNull(3), cursor.getString(4), cursor.getLongOrNull(5)))
                }
            }
            assertEquals(
                listOf(
                    listOf("done", "DONE", 900L, null, "MEDIUM", null),
                    listOf("open", "OPEN", null, 20000L, "HIGH", 7L),
                ),
                rows,
            )
        }
        db.query("SELECT taskId, isCompleted FROM subtasks").use { assertTrue(it.moveToFirst()); assertEquals("open", it.getString(0)); assertEquals(1, it.getInt(1)) }
        db.query("SELECT taskId FROM task_tags").use { assertTrue(it.moveToFirst()); assertEquals("done", it.getString(0)) }

        db.query("SELECT COUNT(*) FROM habit_pauses").use { assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0)) }
        db.execSQL("PRAGMA foreign_keys = ON")
        db.execSQL("INSERT INTO habit_pauses (id, habitId, firstDay, lastDay) VALUES ('own', 'bike', 20000, 20006)")
        db.execSQL("INSERT INTO habit_pauses (id, habitId, firstDay, lastDay) VALUES ('all', NULL, 20010, NULL)")
        db.execSQL("DELETE FROM habits WHERE id = 'bike'")
        db.query("SELECT id FROM habit_pauses").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("all", cursor.getString(0))
            assertTrue(!cursor.moveToNext())
        }
        db.close()
    }

    @Test
    fun migrate10To11_addsNoEndDateNorArchive_andAnEmptyRecurringPauseTable() {
        val dbName = "migration-test-10-11"

        helper.createDatabase(dbName, 10).apply {
            execSQL(
                "INSERT INTO habits (id, name, frequency, timesPerDay, createdAt, colorValue, sortOrder, pinnedAt) " +
                    "VALUES ('bike', 'Bike ride', 'DAILY', 1, 0, 0, 0, 5)"
            )
            execSQL(
                "INSERT INTO recurring_tasks (id, title, description, priority, size, location, dueDate, hasDueTime, " +
                    "unit, interval, monthlyMode, reminderOffsetsMinutes, createdAt) " +
                    "VALUES ('r1', 'Bins', '', 'MEDIUM', 'MEDIUM', '', 1000, 1, 'WEEK', 1, 'DAY_OF_MONTH', '[]', 0)"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 11, true, MIGRATION_10_11)

        db.query("SELECT pinnedAt, archivedAt FROM habits").use {
            assertTrue(it.moveToFirst())
            assertEquals(5L, it.getLongOrNull(0))
            assertNull(it.getLongOrNull(1))
        }
        db.query("SELECT title, dueDate, endDay, archivedAt FROM recurring_tasks").use {
            assertTrue(it.moveToFirst())
            assertEquals("Bins", it.getString(0))
            assertEquals(1000L, it.getLong(1))
            assertNull(it.getLongOrNull(2))
            assertNull(it.getLongOrNull(3))
        }
        // A task's own pauses go with it; a pause of every task stays.
        db.execSQL("PRAGMA foreign_keys = ON")
        db.execSQL("INSERT INTO recurring_pauses (id, recurringTaskId, firstDay, lastDay) VALUES ('own', 'r1', 20000, 20006)")
        db.execSQL("INSERT INTO recurring_pauses (id, recurringTaskId, firstDay, lastDay) VALUES ('all', NULL, 20010, NULL)")
        db.execSQL("DELETE FROM recurring_tasks WHERE id = 'r1'")
        db.query("SELECT id FROM recurring_pauses").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("all", cursor.getString(0))
            assertTrue(!cursor.moveToNext())
        }
        db.close()
    }

    @Test
    fun migrate8To9_givesExistingCheckInsAndSessionsAnEmptyNote() {
        val dbName = "migration-test-8-9-notes"

        helper.createDatabase(dbName, 8).apply {
            execSQL(
                "INSERT INTO habits (id, name, frequency, timesPerDay, createdAt, colorValue, sortOrder) " +
                    "VALUES ('bike', 'Bike ride', 'DAILY', 1, 0, 0, 0)"
            )
            execSQL("INSERT INTO habit_completions (habitId, completionDate) VALUES ('bike', 100)")
            execSQL("INSERT INTO focus_modes (id, name, type, isSystem) VALUES ('mode-1', 'Deep work', 'CUSTOM', 0)")
            execSQL(
                "INSERT INTO focus_sessions (id, modeId, startTime, endTime, totalSecondsFocused, isCompleted, targetType) " +
                    "VALUES ('session-1', 'mode-1', 0, 1500000, 1500, 1, 'TAG')"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 9, true, MIGRATION_8_9)

        db.query("SELECT habitId, completionDate, note FROM habit_completions").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("bike", cursor.getString(0))
            assertEquals(100L, cursor.getLong(1))
            assertEquals("", cursor.getString(2))
        }
        db.query("SELECT totalSecondsFocused, note FROM focus_sessions").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1500, cursor.getInt(0))
            assertEquals("", cursor.getString(1))
        }
        db.close()
    }

    @Test
    fun migrate8To9_turnsRatingsIntoCheckIns_andKeepsOnlyTheNameOfTheProfile() {
        val dbName = "migration-test-8-9"

        helper.createDatabase(dbName, 8).apply {
            execSQL("INSERT INTO day_ratings (dayKey, rating, createdAt) VALUES ('2026-11-01', 1, 100)")
            execSQL("INSERT INTO day_ratings (dayKey, rating, createdAt) VALUES ('2026-11-02', 3, 200)")
            execSQL("INSERT INTO day_ratings (dayKey, rating, createdAt) VALUES ('2026-13-40', 2, 300)")
            execSQL(
                "INSERT INTO user_profile (id, name, profileImagePath, accountCreated) " +
                    "VALUES (1, 'Benji', '/avatar.jpg', 42)"
            )
            close()
        }

        // Validation also proves `day_ratings` and the profile columns are gone.
        val db = helper.runMigrationsAndValidate(dbName, 9, true, MIGRATION_8_9)

        db.query("SELECT id, day, rating, createdAt FROM mood_checkins ORDER BY day").use { cursor ->
            val ids = mutableSetOf<String>()
            val rows = buildList {
                while (cursor.moveToNext()) {
                    ids += UUID.fromString(cursor.getString(0)).toString()
                    add(Triple(LocalDate.ofEpochDay(cursor.getLong(1)), cursor.getInt(2), cursor.getLong(3)))
                }
            }
            assertEquals(
                "the rating that isn't on a real day is dropped",
                listOf(Triple(LocalDate.of(2026, 11, 1), 1, 100L), Triple(LocalDate.of(2026, 11, 2), 3, 200L)),
                rows,
            )
            assertEquals("every check-in gets its own id", 2, ids.size)
        }
        db.query("SELECT id, name FROM user_profile").use { cursor ->
            assertEquals(1, cursor.count)
            cursor.moveToFirst()
            assertEquals(1, cursor.getInt(0))
            assertEquals("Benji", cursor.getString(1))
        }
        db.close()
    }

    @Test
    fun migrate8To9_storesDatesWithoutATimeAsDays_andUnlinkedSessionsWithoutAType() {
        val dbName = "migration-test-8-9-days"
        val zone = ZoneId.systemDefault()
        val trip = LocalDate.of(2026, 12, 24)
        fun millis(day: LocalDate, hour: Int, minute: Int = 0) =
            day.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

        helper.createDatabase(dbName, 8).apply {
            execSQL(
                "INSERT INTO tasks (id, title, description, dueDate, hasDueTime, location, priority, size, " +
                    "isCompleted, createdAt, reminders) VALUES " +
                    "('all-day', 'Pack', '', ${millis(trip, 0)}, 0, '', 'MEDIUM', 'MEDIUM', 0, 0, '[]'), " +
                    "('timed', 'Train', '', ${millis(trip, 9, 30)}, 1, '', 'MEDIUM', 'MEDIUM', 0, 0, '[]'), " +
                    "('none', 'Someday', '', NULL, 1, '', 'MEDIUM', 'MEDIUM', 0, 0, '[]')"
            )
            execSQL("INSERT INTO subtasks (id, taskId, title, isCompleted, sortOrder) VALUES ('s1', 'all-day', 'Socks', 0, 0)")
            execSQL("INSERT INTO tags (id, name, colorValue) VALUES ('travel', 'Travel', 0)")
            execSQL("INSERT INTO task_tags (taskId, tagId) VALUES ('all-day', 'travel')")
            execSQL(
                "INSERT INTO goals (id, name, description, colorValue, targetValue, unitLabel, targetDate, createdAt) " +
                    "VALUES ('g', 'Read', '', 0, 10, 'books', ${millis(trip, 23, 59)}, 0)"
            )
            execSQL("INSERT INTO focus_modes (id, name, type, isSystem) VALUES ('mode-1', 'Deep work', 'CUSTOM', 0)")
            execSQL(
                "INSERT INTO focus_sessions (id, modeId, startTime, totalSecondsFocused, isCompleted, targetType, targetId) " +
                    "VALUES ('tagged', 'mode-1', 0, 600, 1, 'TAG', NULL), ('linked', 'mode-1', 0, 600, 1, 'TASK', 'timed')"
            )
            execSQL("INSERT INTO session_tags (sessionId, tagId) VALUES ('tagged', 'travel')")
            execSQL("INSERT INTO distractions (sessionId, time, type, note) VALUES ('tagged', 5, 'DISTRACTED', '')")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 9, true, MIGRATION_8_9)

        db.query("SELECT id, dueAt, dueDay FROM tasks ORDER BY id").use { cursor ->
            val rows = buildList {
                while (cursor.moveToNext()) {
                    add(Triple(cursor.getString(0), cursor.getLongOrNull(1), cursor.getLongOrNull(2)))
                }
            }
            assertEquals(
                listOf(
                    Triple("all-day", null, trip.toEpochDay()),
                    Triple("none", null, null),
                    Triple("timed", millis(trip, 9, 30), null),
                ),
                rows,
            )
        }
        db.query("SELECT COUNT(*) FROM subtasks").use { assertTrue(it.moveToFirst()); assertEquals(1, it.getInt(0)) }
        db.query("SELECT COUNT(*) FROM task_tags").use { assertTrue(it.moveToFirst()); assertEquals(1, it.getInt(0)) }
        db.query("SELECT targetDate FROM goals").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(trip.toEpochDay(), cursor.getLong(0))
        }
        db.query("SELECT id, targetType FROM focus_sessions ORDER BY id").use { cursor ->
            val rows = buildList { while (cursor.moveToNext()) add(cursor.getString(0) to cursor.getStringOrNull(1)) }
            assertEquals(listOf("linked" to "TASK", "tagged" to null), rows)
        }
        db.query("SELECT COUNT(*) FROM session_tags").use { assertTrue(it.moveToFirst()); assertEquals(1, it.getInt(0)) }
        db.query("SELECT COUNT(*) FROM distractions").use { assertTrue(it.moveToFirst()); assertEquals(1, it.getInt(0)) }
        db.close()
    }
}
