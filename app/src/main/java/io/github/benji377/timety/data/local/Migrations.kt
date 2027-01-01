package io.github.benji377.timety.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.benji377.timety.data.model.focus.FocusTargetType
import io.github.benji377.timety.data.model.task.TaskStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.util.UUID

/**
 * Room migrations. The 2.0.0 release shipped schema version 1; every schema change from here on
 * needs a migration tested against the committed schema JSONs, since users update in place.
 */

/**
 * 2.1.0 schema additions: the `quick_habits` table (interval reminders), the `recurring_tasks`
 * / `recurring_occurrences` tables (recurring tasks with their completion log), the
 * `day_ratings` table (end-of-day quality ratings), and the `goals` / `goal_entries` tables
 * (quantified deadline goals with their progress log).
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `quick_habits` (" +
                    "`id` TEXT NOT NULL, `name` TEXT NOT NULL, `intervalMinutes` INTEGER NOT NULL, " +
                    "`startMinuteOfDay` INTEGER, `endMinuteOfDay` INTEGER, `targetWeekdays` TEXT, " +
                    "`isEnabled` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `recurring_tasks` (" +
                    "`id` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, " +
                    "`category` TEXT NOT NULL, " +
                    "`dueDate` INTEGER NOT NULL, `unit` TEXT NOT NULL, `interval` INTEGER NOT NULL, " +
                    "`daysOfWeek` TEXT, `monthlyMode` TEXT NOT NULL, `monthlyDay` INTEGER, " +
                    "`monthlyOrdinal` INTEGER, `monthlyWeekday` INTEGER, " +
                    "`reminderOffsetsMinutes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`id`))"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `recurring_occurrences` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`recurringTaskId` TEXT NOT NULL, `completedAt` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`recurringTaskId`) REFERENCES `recurring_tasks`(`id`) " +
                    "ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_recurring_occurrences_recurringTaskId` " +
                    "ON `recurring_occurrences` (`recurringTaskId`)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `day_ratings` (" +
                    "`dayKey` TEXT NOT NULL, `rating` INTEGER NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`dayKey`))"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `goals` (" +
                    "`id` TEXT NOT NULL, `name` TEXT NOT NULL, `description` TEXT NOT NULL, " +
                    "`colorValue` INTEGER NOT NULL, `iconCodePoint` INTEGER, " +
                    "`targetValue` INTEGER NOT NULL, `unitLabel` TEXT NOT NULL, " +
                    "`targetDate` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
                    "`completedAt` INTEGER, PRIMARY KEY(`id`))"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `goal_entries` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`goalId` TEXT NOT NULL, `value` INTEGER NOT NULL, `timestamp` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`goalId`) REFERENCES `goals`(`id`) " +
                    "ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_goal_entries_goalId` ON `goal_entries` (`goalId`)"
        )
    }
}

/**
 * 2.2.0: adds `sortOrder` to `habits`, backing the new manual drag-to-reorder feature for
 * standalone habits. Backfilled from the current `createdAt DESC` ordering (rather than left
 * at the column default for every row) so the update doesn't visibly reshuffle existing habits.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `habits` ADD COLUMN `sortOrder` INTEGER NOT NULL DEFAULT 0")
        db.query("SELECT `id` FROM `habits` ORDER BY `createdAt` DESC").use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow("id")
            var order = 0
            while (cursor.moveToNext()) {
                db.execSQL(
                    "UPDATE `habits` SET `sortOrder` = ? WHERE `id` = ?",
                    arrayOf<Any>(order, cursor.getString(idIndex))
                )
                order++
            }
        }
    }
}

/**
 * Replaces `habits.targetTimeMinutes` (one reminder time) with `reminderTimes` (a JSON
 * list, so a habit can have several). SQLite on API 26 cannot drop a column, so the table is
 * rebuilt. Dropping `habits` cascades to `habit_completions`, so those rows are parked in a
 * temporary table and restored afterwards.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE `habit_completions_backup` AS SELECT * FROM `habit_completions`")
        db.execSQL(
            "CREATE TABLE `habits_new` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                    "`frequency` TEXT NOT NULL, `targetDaysPerWeek` INTEGER, `targetWeekdays` TEXT, " +
                    "`reminderTimes` TEXT, `createdAt` INTEGER NOT NULL, `colorValue` INTEGER NOT NULL, " +
                    "`notes` TEXT, `iconCodePoint` INTEGER, `stackName` TEXT, `stackOrder` INTEGER, " +
                    "`sortOrder` INTEGER NOT NULL, PRIMARY KEY(`id`))"
        )
        db.execSQL(
            "INSERT INTO `habits_new` SELECT `id`, `name`, `frequency`, `targetDaysPerWeek`, " +
                    "`targetWeekdays`, " +
                    "CASE WHEN `targetTimeMinutes` IS NULL THEN NULL " +
                    "ELSE '[' || `targetTimeMinutes` || ']' END, " +
                    "`createdAt`, `colorValue`, `notes`, `iconCodePoint`, `stackName`, " +
                    "`stackOrder`, `sortOrder` FROM `habits`"
        )
        db.execSQL("DROP TABLE `habits`")
        db.execSQL("ALTER TABLE `habits_new` RENAME TO `habits`")
        db.execSQL("DELETE FROM `habit_completions`")
        db.execSQL("INSERT INTO `habit_completions` SELECT * FROM `habit_completions_backup`")
        db.execSQL("DROP TABLE `habit_completions_backup`")
    }
}

/**
 * Adds `tasks.place`, a JSON snapshot of the picked search result, so place details no longer
 * need a network lookup by name (which could resolve to a different place with the same name).
 * Existing tasks keep their location text with no place.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `tasks` ADD COLUMN `place` TEXT")
    }
}

/**
 * Drops `user_profile.unlockedAchievements` and `user_profile.totalXp` (SQLite on API 26 cannot
 * drop a column, so the table is rebuilt), adds the recurring-task columns and
 * `subtasks.sortOrder`, and replaces the task categories and focus tags with global tags.
 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE `user_profile_new` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, " +
                    "`profileImagePath` TEXT, `accountCreated` INTEGER NOT NULL, PRIMARY KEY(`id`))"
        )
        db.execSQL(
            "INSERT INTO `user_profile_new` SELECT `id`, `name`, `profileImagePath`, " +
                    "`accountCreated` FROM `user_profile`"
        )
        db.execSQL("DROP TABLE `user_profile`")
        db.execSQL("ALTER TABLE `user_profile_new` RENAME TO `user_profile`")

        db.execSQL("ALTER TABLE `recurring_tasks` ADD COLUMN `timeOfDayMinutes` INTEGER")
        db.execSQL("ALTER TABLE `recurring_occurrences` ADD COLUMN `previousDueDate` INTEGER")

        // Numbered 0..n-1 per task in insertion order, the order subtasks were shown in before.
        db.execSQL("ALTER TABLE `subtasks` ADD COLUMN `sortOrder` INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "UPDATE `subtasks` SET `sortOrder` = (SELECT COUNT(*) FROM `subtasks` AS `s` " +
                    "WHERE `s`.`taskId` = `subtasks`.`taskId` AND `s`.`rowid` < `subtasks`.`rowid`)"
        )

        createGlobalTags(db)
    }
}

/**
 * Reads the task categories and focus tags, removes them, then creates the tag tables and fills
 * them. The join tables come after the rebuilt tables, so they never need parking.
 */
private fun createGlobalTags(db: SupportSQLiteDatabase) {
    val taskCategories = readCategoriesById(db, "tasks")
    val recurringCategories = readCategoriesById(db, "recurring_tasks")
    val categories = readLegacyTags(db, "task_categories")
    val focusTags = readLegacyTags(db, "focus_tags")
    val sessions = readLegacySessions(db)

    dropCategoriesAndFocusTags(db)

    db.execSQL(
        "CREATE TABLE `tags` (`id` TEXT NOT NULL, `name` TEXT NOT NULL COLLATE NOCASE, " +
                "`colorValue` INTEGER NOT NULL, PRIMARY KEY(`id`))"
    )
    db.execSQL("CREATE UNIQUE INDEX `index_tags_name` ON `tags` (`name`)")
    createTagJoinTable(db, "task_tags", "taskId", "tasks")
    createTagJoinTable(db, "recurring_task_tags", "recurringTaskId", "recurring_tasks")
    createTagJoinTable(db, "habit_tags", "habitId", "habits")
    createTagJoinTable(db, "goal_tags", "goalId", "goals")
    createTagJoinTable(db, "session_tags", "sessionId", "focus_sessions")

    val merged = mergeLegacyTags(
        categories = categories,
        focusTags = focusTags,
        usedNames = taskCategories.values + recurringCategories.values +
                sessions.values.mapNotNull { it.deletedTagLabel(focusTags) },
    )
    merged.tags.forEach { tag ->
        db.execSQL(
            "INSERT INTO `tags` (`id`, `name`, `colorValue`) VALUES (?, ?, ?)",
            arrayOf<Any>(tag.id, tag.name, tag.colorValue)
        )
    }

    fun attach(table: String, column: String, itemId: String, tagId: String) = db.execSQL(
        "INSERT OR IGNORE INTO `$table` (`$column`, `tagId`) VALUES (?, ?)",
        arrayOf<Any>(itemId, tagId)
    )
    taskCategories.forEach { (id, category) ->
        merged.idForName(category)?.let { attach("task_tags", "taskId", id, it) }
    }
    recurringCategories.forEach { (id, category) ->
        merged.idForName(category)?.let { attach("recurring_task_tags", "recurringTaskId", id, it) }
    }
    sessions.forEach { (id, session) ->
        val tagId = merged.idForSession(session) { type, targetId ->
            if (type == FocusTargetType.TASK) taskCategories[targetId] else recurringCategories[targetId]
        }
        tagId?.let { attach("session_tags", "sessionId", id, it) }
    }
}

/**
 * Removes `tasks.category`, `recurring_tasks.category` and `focus_sessions.tagId` (SQLite on API 26
 * cannot drop a column), and the tables they pointed to. A tag session's target was its focus tag,
 * so those lose it: only items are targets now.
 */
private fun dropCategoriesAndFocusTags(db: SupportSQLiteDatabase) {
    rebuildTable(
        db,
        table = "tasks",
        children = listOf("subtasks"),
        definition = "`id` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, " +
                "`dueDate` INTEGER, `location` TEXT NOT NULL, `priority` TEXT NOT NULL, " +
                "`size` TEXT NOT NULL, `isCompleted` INTEGER NOT NULL, `completedAt` INTEGER, " +
                "`createdAt` INTEGER NOT NULL, `reminders` TEXT NOT NULL, `place` TEXT, " +
                "PRIMARY KEY(`id`)",
        columns = "`id`, `title`, `description`, `dueDate`, `location`, `priority`, `size`, " +
                "`isCompleted`, `completedAt`, `createdAt`, `reminders`, `place`",
    )
    rebuildTable(
        db,
        table = "recurring_tasks",
        children = listOf("recurring_occurrences"),
        definition = "`id` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, " +
                "`dueDate` INTEGER NOT NULL, `timeOfDayMinutes` INTEGER, `unit` TEXT NOT NULL, " +
                "`interval` INTEGER NOT NULL, `daysOfWeek` TEXT, `monthlyMode` TEXT NOT NULL, " +
                "`monthlyDay` INTEGER, `monthlyOrdinal` INTEGER, `monthlyWeekday` INTEGER, " +
                "`reminderOffsetsMinutes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`)",
        columns = "`id`, `title`, `description`, `dueDate`, `timeOfDayMinutes`, `unit`, `interval`, " +
                "`daysOfWeek`, `monthlyMode`, `monthlyDay`, `monthlyOrdinal`, `monthlyWeekday`, " +
                "`reminderOffsetsMinutes`, `createdAt`",
    )
    rebuildTable(
        db,
        table = "focus_sessions",
        children = listOf("distractions"),
        definition = "`id` TEXT NOT NULL, `modeId` TEXT NOT NULL, `startTime` INTEGER NOT NULL, " +
                "`endTime` INTEGER, `totalSecondsFocused` INTEGER NOT NULL, " +
                "`isCompleted` INTEGER NOT NULL, `targetType` TEXT NOT NULL, `targetId` TEXT, " +
                "`targetLabel` TEXT, PRIMARY KEY(`id`), FOREIGN KEY(`modeId`) REFERENCES " +
                "`focus_modes`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT",
        columns = "`id`, `modeId`, `startTime`, `endTime`, `totalSecondsFocused`, `isCompleted`, " +
                "`targetType`, `targetId`, `targetLabel`",
        indexSql = "CREATE INDEX `index_focus_sessions_modeId` ON `focus_sessions` (`modeId`)",
    )
    db.execSQL(
        "UPDATE `focus_sessions` SET `targetId` = NULL, `targetLabel` = NULL " +
                "WHERE `targetType` = '${FocusTargetType.TAG.name}'"
    )
    db.execSQL("DROP TABLE `task_categories`")
    db.execSQL("DROP TABLE `focus_tags`")
}

/**
 * Replaces [table] with one holding only [columns], filled from [select] on the old table (by
 * default the same columns). Dropping it cascades to [children], so their rows are parked in
 * temporary tables and restored afterwards.
 */
private fun rebuildTable(
    db: SupportSQLiteDatabase,
    table: String,
    children: List<String>,
    definition: String,
    columns: String,
    select: String = columns,
    indexSql: String? = null,
) {
    children.forEach { db.execSQL("CREATE TABLE `${it}_backup` AS SELECT * FROM `$it`") }
    db.execSQL("CREATE TABLE `${table}_new` ($definition)")
    db.execSQL("INSERT INTO `${table}_new` ($columns) SELECT $select FROM `$table`")
    db.execSQL("DROP TABLE `$table`")
    db.execSQL("ALTER TABLE `${table}_new` RENAME TO `$table`")
    indexSql?.let(db::execSQL)
    children.forEach { child ->
        db.execSQL("DELETE FROM `$child`")
        db.execSQL("INSERT INTO `$child` SELECT * FROM `${child}_backup`")
        db.execSQL("DROP TABLE `${child}_backup`")
    }
}

private fun createTagJoinTable(db: SupportSQLiteDatabase, table: String, column: String, parent: String) {
    db.execSQL(
        "CREATE TABLE `$table` (`$column` TEXT NOT NULL, `tagId` TEXT NOT NULL, " +
                "PRIMARY KEY(`$column`, `tagId`), " +
                "FOREIGN KEY(`$column`) REFERENCES `$parent`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, " +
                "FOREIGN KEY(`tagId`) REFERENCES `tags`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
    )
    db.execSQL("CREATE INDEX `index_${table}_tagId` ON `$table` (`tagId`)")
}

private fun readLegacyTags(db: SupportSQLiteDatabase, table: String): List<LegacyTag> =
    db.query("SELECT `id`, `name`, `colorValue` FROM `$table`").use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(LegacyTag(cursor.getString(0), cursor.getString(1), cursor.getInt(2)))
            }
        }
    }

/** The non-empty category of every row in [table], by row id. */
private fun readCategoriesById(db: SupportSQLiteDatabase, table: String): Map<String, String> =
    db.query("SELECT `id`, `category` FROM `$table` WHERE `category` != ''").use { cursor ->
        buildMap {
            while (cursor.moveToNext()) put(cursor.getString(0), cursor.getString(1))
        }
    }

private fun readLegacySessions(db: SupportSQLiteDatabase): Map<String, LegacySession> =
    db.query("SELECT `id`, `targetType`, `targetId`, `tagId`, `targetLabel` FROM `focus_sessions`").use { cursor ->
        buildMap {
            while (cursor.moveToNext()) {
                val type = cursor.getString(1)
                put(
                    cursor.getString(0),
                    LegacySession(
                        targetType = FocusTargetType.entries.firstOrNull { it.name == type } ?: FocusTargetType.TAG,
                        targetId = cursor.getString(2),
                        tagId = cursor.getString(3),
                        targetLabel = cursor.getString(4),
                    )
                )
            }
        }
    }

/**
 * Adds `hasDueTime` to tasks and recurring tasks (existing due dates all have a time),
 * `timesPerDay` to habits (existing habits are once a day), and the per-task window to recurring
 * tasks (null = the global window).
 */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `tasks` ADD COLUMN `hasDueTime` INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE `recurring_tasks` ADD COLUMN `hasDueTime` INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE `habits` ADD COLUMN `timesPerDay` INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE `recurring_tasks` ADD COLUMN `windowAmount` INTEGER")
        db.execSQL("ALTER TABLE `recurring_tasks` ADD COLUMN `windowUnit` TEXT")
    }
}

/**
 * Gives recurring tasks the priority, effort, location, and checklist of one-off tasks (#266): the
 * new fields get the defaults a new one-off task gets, the checklist is a table of its own, and
 * each logged occurrence can record how much of the checklist was done. Logged rounds also get a
 * status, so a round can be skipped (#265). Tasks, recurring tasks and habits can be pinned (#274).
 * Habit stacks get a settings table (#263), and stack names on habits are trimmed to match it.
 */
val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `recurring_tasks` ADD COLUMN `priority` TEXT NOT NULL DEFAULT 'MEDIUM'")
        db.execSQL("ALTER TABLE `recurring_tasks` ADD COLUMN `size` TEXT NOT NULL DEFAULT 'MEDIUM'")
        db.execSQL("ALTER TABLE `recurring_tasks` ADD COLUMN `location` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `recurring_tasks` ADD COLUMN `place` TEXT")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `recurring_subtasks` (`id` TEXT NOT NULL, " +
                "`recurringTaskId` TEXT NOT NULL, `title` TEXT NOT NULL, `isCompleted` INTEGER NOT NULL, " +
                "`sortOrder` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`recurringTaskId`) " +
                "REFERENCES `recurring_tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_recurring_subtasks_recurringTaskId` " +
                "ON `recurring_subtasks` (`recurringTaskId`)"
        )
        db.execSQL("ALTER TABLE `recurring_occurrences` ADD COLUMN `subtasksDone` INTEGER")
        db.execSQL("ALTER TABLE `recurring_occurrences` ADD COLUMN `subtasksTotal` INTEGER")
        // Every round logged so far was a completion; skipping is new (#265).
        db.execSQL("ALTER TABLE `recurring_occurrences` ADD COLUMN `status` TEXT NOT NULL DEFAULT 'COMPLETED'")
        // Pinning (#274): nothing is pinned yet.
        db.execSQL("ALTER TABLE `tasks` ADD COLUMN `pinnedAt` INTEGER")
        db.execSQL("ALTER TABLE `recurring_tasks` ADD COLUMN `pinnedAt` INTEGER")
        db.execSQL("ALTER TABLE `habits` ADD COLUMN `pinnedAt` INTEGER")
        // Stack settings (#263): one row per stack, keyed by the trimmed name its habits share.
        // Every existing stack keeps the in-order lock it always had.
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `habit_stacks` (`name` TEXT NOT NULL, `inOrder` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`name`))"
        )
        db.execSQL("UPDATE `habits` SET `stackName` = NULLIF(TRIM(`stackName`), '') WHERE `stackName` IS NOT NULL")
        db.execSQL(
            "INSERT OR IGNORE INTO `habit_stacks` (`name`, `inOrder`) " +
                    "SELECT DISTINCT `stackName`, 1 FROM `habits` WHERE `stackName` IS NOT NULL"
        )
    }
}

/**
 * Replaces `day_ratings` (one per day) with `mood_checkins` (any number per day, #273): every rating
 * becomes one check-in. Also drops the avatar and creation date from `user_profile` (SQLite on
 * API 26 cannot drop a column, so the table is rebuilt), and adds notes to habit check-ins and
 * focus sessions (#293).
 */
val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE `mood_checkins` (`id` TEXT NOT NULL, `day` INTEGER NOT NULL, " +
                    "`rating` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
        )
        db.execSQL("CREATE INDEX `index_mood_checkins_day` ON `mood_checkins` (`day`)")
        db.query("SELECT `dayKey`, `rating`, `createdAt` FROM `day_ratings`").use { cursor ->
            while (cursor.moveToNext()) {
                // Ratings were keyed by their `yyyy-MM-dd` day; one that isn't a day can't be placed.
                val day = try {
                    LocalDate.parse(cursor.getString(0))
                } catch (_: DateTimeParseException) {
                    continue
                }
                db.execSQL(
                    "INSERT INTO `mood_checkins` (`id`, `day`, `rating`, `createdAt`) VALUES (?, ?, ?, ?)",
                    arrayOf<Any>(UUID.randomUUID().toString(), day.toEpochDay(), cursor.getInt(1), cursor.getLong(2))
                )
            }
        }
        db.execSQL("DROP TABLE `day_ratings`")

        db.execSQL(
            "CREATE TABLE `user_profile_new` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, PRIMARY KEY(`id`))"
        )
        db.execSQL("INSERT INTO `user_profile_new` SELECT `id`, `name` FROM `user_profile`")
        db.execSQL("DROP TABLE `user_profile`")
        db.execSQL("ALTER TABLE `user_profile_new` RENAME TO `user_profile`")
        db.execSQL("ALTER TABLE `habit_completions` ADD COLUMN `note` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `focus_sessions` ADD COLUMN `note` TEXT NOT NULL DEFAULT ''")
        goalDeadlinesToDays(db)
        unlinkedSessionsWithoutType(db)
        dateOnlyTaskDuesToDays(db)
    }
}

/**
 * A date-only task was due at the local start of its day, with `hasDueTime` off; it gets that day
 * in `dueDay` as an epoch day instead, read in the phone's zone it was picked in. Timed dues keep
 * their instant, under the name `dueAt`.
 */
private fun dateOnlyTaskDuesToDays(db: SupportSQLiteDatabase) {
    val zone = ZoneId.systemDefault()
    val dueDays = buildMap {
        db.query("SELECT `id`, `dueDate` FROM `tasks` WHERE `hasDueTime` = 0 AND `dueDate` IS NOT NULL").use { cursor ->
            while (cursor.moveToNext()) {
                put(cursor.getString(0), Instant.ofEpochMilli(cursor.getLong(1)).atZone(zone).toLocalDate())
            }
        }
    }
    rebuildTable(
        db,
        table = "tasks",
        children = listOf("subtasks", "task_tags"),
        definition = "`id` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, " +
                "`dueAt` INTEGER, `dueDay` INTEGER, `location` TEXT NOT NULL, `priority` TEXT NOT NULL, " +
                "`size` TEXT NOT NULL, `isCompleted` INTEGER NOT NULL, `completedAt` INTEGER, " +
                "`createdAt` INTEGER NOT NULL, `reminders` TEXT NOT NULL, `place` TEXT, `pinnedAt` INTEGER, " +
                "PRIMARY KEY(`id`)",
        columns = "`id`, `title`, `description`, `dueAt`, `location`, `priority`, `size`, " +
                "`isCompleted`, `completedAt`, `createdAt`, `reminders`, `place`, `pinnedAt`",
        select = "`id`, `title`, `description`, CASE WHEN `hasDueTime` = 1 THEN `dueDate` END, " +
                "`location`, `priority`, `size`, `isCompleted`, `completedAt`, `createdAt`, `reminders`, " +
                "`place`, `pinnedAt`",
    )
    dueDays.forEach { (id, day) ->
        db.execSQL("UPDATE `tasks` SET `dueDay` = ? WHERE `id` = ?", arrayOf<Any>(day.toEpochDay(), id))
    }
}

/**
 * A session linked to no item had the type TAG, though its tags live in `session_tags`; it gets
 * no type instead, which needs the column to allow null.
 */
private fun unlinkedSessionsWithoutType(db: SupportSQLiteDatabase) {
    val columns = "`id`, `modeId`, `startTime`, `endTime`, `totalSecondsFocused`, `isCompleted`, " +
            "`targetType`, `targetId`, `targetLabel`, `note`"
    rebuildTable(
        db,
        table = "focus_sessions",
        children = listOf("distractions", "session_tags"),
        definition = "`id` TEXT NOT NULL, `modeId` TEXT NOT NULL, `startTime` INTEGER NOT NULL, " +
                "`endTime` INTEGER, `totalSecondsFocused` INTEGER NOT NULL, " +
                "`isCompleted` INTEGER NOT NULL, `targetType` TEXT, `targetId` TEXT, " +
                "`targetLabel` TEXT, `note` TEXT NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`modeId`) " +
                "REFERENCES `focus_modes`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT",
        columns = columns,
        indexSql = "CREATE INDEX `index_focus_sessions_modeId` ON `focus_sessions` (`modeId`)",
    )
    db.execSQL(
        "UPDATE `focus_sessions` SET `targetType` = NULL, `targetId` = NULL, `targetLabel` = NULL " +
                "WHERE `targetType` = '${FocusTargetType.TAG.name}'"
    )
}

/**
 * Goal deadlines were the local end of the deadline day, in millis; they become that day, as an
 * epoch day, so a time-zone change can't move them. Read in the zone they were picked in, the
 * phone's.
 */
private fun goalDeadlinesToDays(db: SupportSQLiteDatabase) {
    val zone = ZoneId.systemDefault()
    db.query("SELECT `id`, `targetDate` FROM `goals`").use { cursor ->
        while (cursor.moveToNext()) {
            val day = Instant.ofEpochMilli(cursor.getLong(1)).atZone(zone).toLocalDate()
            db.execSQL("UPDATE `goals` SET `targetDate` = ? WHERE `id` = ?", arrayOf<Any>(day.toEpochDay(), cursor.getString(0)))
        }
    }
}

/**
 * Pausing habits (#336): a table of paused day ranges, one habit's or every habit's. None yet.
 * Closing a task as "Won't do" (#337): a task's done flag becomes a status, open or done.
 */
val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        taskDoneFlagToStatus(db)
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `habit_pauses` (`id` TEXT NOT NULL, `habitId` TEXT, " +
                    "`firstDay` INTEGER NOT NULL, `lastDay` INTEGER, PRIMARY KEY(`id`), FOREIGN KEY(`habitId`) " +
                    "REFERENCES `habits`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_habit_pauses_habitId` ON `habit_pauses` (`habitId`)")
    }
}

/** Replaces the tasks' `isCompleted` flag with a `status` column; every task is open or done. */
private fun taskDoneFlagToStatus(db: SupportSQLiteDatabase) {
    rebuildTable(
        db,
        table = "tasks",
        children = listOf("subtasks", "task_tags"),
        definition = "`id` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, " +
                "`dueAt` INTEGER, `dueDay` INTEGER, `location` TEXT NOT NULL, `priority` TEXT NOT NULL, " +
                "`size` TEXT NOT NULL, `status` TEXT NOT NULL, `completedAt` INTEGER, " +
                "`createdAt` INTEGER NOT NULL, `reminders` TEXT NOT NULL, `place` TEXT, `pinnedAt` INTEGER, " +
                "PRIMARY KEY(`id`)",
        columns = "`id`, `title`, `description`, `dueAt`, `dueDay`, `location`, `priority`, `size`, " +
                "`status`, `completedAt`, `createdAt`, `reminders`, `place`, `pinnedAt`",
        select = "`id`, `title`, `description`, `dueAt`, `dueDay`, `location`, `priority`, `size`, " +
                "CASE WHEN `isCompleted` = 1 THEN '${TaskStatus.DONE.name}' ELSE '${TaskStatus.OPEN.name}' END, " +
                "`completedAt`, `createdAt`, `reminders`, `place`, `pinnedAt`",
    )
}

/**
 * Recurring tasks get an end date and pauses, and recurring tasks and habits can be archived. New
 * columns are empty, so nothing ends or is archived.
 */
val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `recurring_tasks` ADD COLUMN `endDay` INTEGER")
        db.execSQL("ALTER TABLE `recurring_tasks` ADD COLUMN `archivedAt` INTEGER")
        db.execSQL("ALTER TABLE `habits` ADD COLUMN `archivedAt` INTEGER")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `recurring_pauses` (`id` TEXT NOT NULL, `recurringTaskId` TEXT, " +
                    "`firstDay` INTEGER NOT NULL, `lastDay` INTEGER, PRIMARY KEY(`id`), FOREIGN KEY(`recurringTaskId`) " +
                    "REFERENCES `recurring_tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_recurring_pauses_recurringTaskId` ON `recurring_pauses` (`recurringTaskId`)"
        )
    }
}

/** All migrations, in order, to register on the Room builder. */
val ALL_MIGRATIONS = arrayOf(
    MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8,
    MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11
)
