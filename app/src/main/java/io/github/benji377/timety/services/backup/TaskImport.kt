package io.github.benji377.timety.services.backup

import io.github.benji377.timety.data.model.tag.TagEntity
import io.github.benji377.timety.data.model.task.MonthlyMode
import io.github.benji377.timety.data.model.task.Priority
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.RecurringTaskWithOccurrences
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.model.task.TaskSize
import io.github.benji377.timety.data.model.task.TaskStatus
import io.github.benji377.timety.data.model.task.TaskWindowUnit
import io.github.benji377.timety.data.model.task.TaskWithSubtasks
import io.github.benji377.timety.util.habit.HabitUtils
import io.github.benji377.timety.util.habit.QuickHabitScheduling.MINUTES_PER_DAY
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException

// Adding tasks from a JSON file to the ones already there, unlike a restore, which replaces
// everything. Only tasks, recurring tasks and their tags are read. The format is the backup's,
// read more loosely, so a file written by hand, by a script or by an AI tool works too (see
// docs/tasks/add-tasks-from-a-file.md). A value it can't read exactly skips the item with a reason
// instead of falling back to a default, as a restore does.

/** Why an item in the file is not added. */
enum class TaskImportSkipReason {
    /** Its id is already used, in Timety or earlier in the file. */
    ALREADY_EXISTS,

    /** It has no id, and an item with the same title and due date (or repeat) is already there. */
    LOOKS_LIKE_EXISTING,
    NO_TITLE,

    /** [SkippedImport.field] holds a date that can't be read. */
    BAD_DATE,

    /** [SkippedImport.field] holds a value Timety doesn't know, or is missing when required. */
    BAD_VALUE,
}

/** An item from the file that is not added, and which of its fields was the problem, if one was. */
data class SkippedImport(val title: String, val reason: TaskImportSkipReason, val field: String? = null)

/** An item to add, with the tags it had in the file. */
data class ImportedItem<T>(val item: T, val tags: List<TagEntity>)

/** What adding a file would do: the items it adds and the ones it skips, in file order. */
data class TaskImportPlan(
    val tasks: List<ImportedItem<TaskWithSubtasks>>,
    val recurringTasks: List<ImportedItem<RecurringTaskWithOccurrences>>,
    val skipped: List<SkippedImport>,
) {
    val isEmpty: Boolean get() = tasks.isEmpty() && recurringTasks.isEmpty()
}

/**
 * Reads the tasks and recurring tasks in [json] that can be added next to [existingTasks] and
 * [existingRecurring]. Nothing already there changes:
 * - an item whose id is taken is skipped;
 * - an item without an id is skipped when one with the same title (ignoring case and extra
 *   spaces) and the same due date, or for a recurring task the same repeat, is already there or
 *   earlier in the file. Otherwise it gets a new id.
 *
 * Subtasks always get new ids. Tags are returned by name, to be matched when the plan is applied.
 */
internal fun planTaskImport(
    json: JSONObject,
    existingTasks: List<TaskEntity>,
    existingRecurring: List<RecurringTaskEntity>,
    now: Instant,
    zone: ZoneId = ZoneId.systemDefault(),
): TaskImportPlan {
    if (!json.has("tasks") && !json.has("recurringTasks")) {
        error("This file has no tasks in it.")
    }
    val fileTags = json.entries("tags").mapNotNull { tag ->
        val id = tag.stringOrNull("id") ?: return@mapNotNull null
        val name = tag.stringOrNull("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        id to TagEntity(id, name, tag.optInt("colorValue", TagEntity.DEFAULT_COLOR_VALUE))
    }.toMap()
    val skipped = mutableListOf<SkippedImport>()

    val taskIds = existingTasks.mapTo(HashSet()) { it.id }
    val taskKeys = existingTasks.mapTo(HashSet()) { it.matchKey() }
    val tasks = json.itemsOrSkip("tasks", skipped).mapNotNull { raw ->
        val item = normalizedTask(raw)
        val title = item.stringOrNull("title").orEmpty()
        val read = readOrSkip(title, skipped, taskProblem(item)) { taskFromBackup(item, now) }
            ?: return@mapNotNull null
        val reason = newItemOrSkip(item, read.task.id, read.task.matchKey(), taskIds, taskKeys)
        if (reason != null) {
            skipped += SkippedImport(title, reason)
            return@mapNotNull null
        }
        ImportedItem(read.copy(subtasks = read.subtasks.map { it.copy(id = newId()) }), tagsOf(item, fileTags))
    }.toList()

    val recurringIds = existingRecurring.mapTo(HashSet()) { it.id }
    val recurringKeys = existingRecurring.mapTo(HashSet()) { it.matchKey() }
    val recurringTasks = json.itemsOrSkip("recurringTasks", skipped).mapNotNull { raw ->
        val item = normalizedRecurring(raw, zone)
        val title = item.stringOrNull("title").orEmpty()
        val read = readOrSkip(title, skipped, recurringProblem(item)) { recurringTaskFromBackup(item, now) }
            ?: return@mapNotNull null
        val reason = newItemOrSkip(item, read.task.id, read.task.matchKey(), recurringIds, recurringKeys)
        if (reason != null) {
            skipped += SkippedImport(title, reason)
            return@mapNotNull null
        }
        ImportedItem(read.copy(subtasks = read.subtasks.map { it.copy(id = newId()) }), tagsOf(item, fileTags))
    }.toList()

    return TaskImportPlan(tasks, recurringTasks, skipped)
}

/** What is wrong with an item: a [reason], and the [field] it is about. */
private class Problem(val reason: TaskImportSkipReason, val field: String? = null)

/**
 * Reads an item with [read] when it has no [problem]; otherwise, or when reading fails anyway,
 * records it in [skipped] and returns null.
 */
private inline fun <T> readOrSkip(
    title: String,
    skipped: MutableList<SkippedImport>,
    problem: Problem?,
    read: () -> T,
): T? {
    if (problem != null) {
        skipped += SkippedImport(title, problem.reason, problem.field)
        return null
    }
    return try {
        read()
    } catch (_: JSONException) {
        skipped += SkippedImport(title, TaskImportSkipReason.BAD_VALUE)
        null
    }
}

/**
 * Null when the item is new, recording its [id] and [key]; otherwise why it is skipped. Only an
 * item without an id in the file is matched by [key].
 */
private fun newItemOrSkip(
    item: JSONObject,
    id: String,
    key: String,
    ids: MutableSet<String>,
    keys: MutableSet<String>,
): TaskImportSkipReason? {
    val hasOwnId = item.stringOrNull("id") != null
    return when {
        hasOwnId && id in ids -> TaskImportSkipReason.ALREADY_EXISTS
        !hasOwnId && key in keys -> TaskImportSkipReason.LOOKS_LIKE_EXISTING
        else -> {
            ids += id
            keys += key
            null
        }
    }
}

private val WHITESPACE = Regex("\\s+")

private fun matchTitle(title: String) = title.trim().replace(WHITESPACE, " ").lowercase()

private fun TaskEntity.matchKey() = "${matchTitle(title)}|${dueAt ?: dueDay ?: ""}"

private fun RecurringTaskEntity.matchKey() = "${matchTitle(title)}|$unit|$interval"

/** The item's tags: those its "tagIds" point to in the file's tag list, and those "tags" names. */
private fun tagsOf(item: JSONObject, fileTags: Map<String, TagEntity>): List<TagEntity> {
    val byId = item.strings("tagIds").mapNotNull(fileTags::get)
    val byName = item.strings("tags").map { it.trim() }.filter { it.isNotEmpty() }
        .map { TagEntity(id = "", name = it, colorValue = TagEntity.DEFAULT_COLOR_VALUE) }
    return (byId + byName).distinctBy { it.name.lowercase() }
}

// Loose input, rewritten into the backup's shape before the backup readers see it.

/** A copy of [item] with a date-only "dueDate" as the day it names, and plain-text subtasks. */
private fun normalizedTask(item: JSONObject): JSONObject = JSONObject(item.toString()).apply {
    plainDate("dueDate")?.let { day ->
        remove("dueDate")
        put("dueDay", day.toString())
        put("hasDueTime", false)
    }
    normalizeSubtasks()
}

/**
 * A copy of [item] with a date-only "dueDate" as an all-day due, a unit such as "weekly" as its
 * name, weekdays as a JSON array, and plain-text subtasks.
 */
private fun normalizedRecurring(item: JSONObject, zone: ZoneId): JSONObject = JSONObject(item.toString()).apply {
    plainDate("dueDate")?.let { day ->
        put("dueDate", day.atStartOfDay(zone).toInstant().toString())
        put("hasDueTime", false)
    }
    stringOrNull("unit")?.let { unit -> UNIT_ALIASES[unit.trim().uppercase()]?.let { put("unit", it.name) } }
    optJSONArray("daysOfWeek")?.let { days -> put("daysOfWeek", days.toString()) }
    normalizeSubtasks()
}

private val UNIT_ALIASES = mapOf(
    "DAILY" to RecurrenceUnit.DAY,
    "WEEKLY" to RecurrenceUnit.WEEK,
    "MONTHLY" to RecurrenceUnit.MONTH,
    "YEARLY" to RecurrenceUnit.YEAR,
)

/** The value at [key] when it is a plain `yyyy-MM-dd` day. */
private fun JSONObject.plainDate(key: String): LocalDate? = stringOrNull(key)?.let {
    try {
        LocalDate.parse(it.trim())
    } catch (_: DateTimeParseException) {
        null
    }
}

/** Turns subtasks given as plain titles into objects. */
private fun JSONObject.normalizeSubtasks() {
    val subtasks = optJSONArray("subtasks") ?: return
    put("subtasks", JSONArray((0 until subtasks.length()).map { index ->
        when (val subtask = subtasks.get(index)) {
            is String -> JSONObject().put("title", subtask)
            else -> subtask
        }
    }))
}

// Checks, run before the lenient backup readers, which would quietly fall back to defaults.

private fun taskProblem(item: JSONObject): Problem? = TASK_CHECKS.firstNotNullOfOrNull { it(item) }

private fun recurringProblem(item: JSONObject): Problem? = RECURRING_CHECKS.firstNotNullOfOrNull { it(item) }

/** The checks for a task, in the order their problems are reported. */
private val TASK_CHECKS: List<(JSONObject) -> Problem?> = listOf(
    ::titleProblem,
    { instantProblem(it, "dueDate", "completedAt", "createdAt", "pinnedAt") },
    { dayProblem(it, "dueDay") },
    { instantListProblem(it, "reminders") },
    { enumProblem<Priority>(it, "priority") },
    { enumProblem<TaskSize>(it, "size") },
    { enumProblem<TaskStatus>(it, "status") },
    ::subtaskProblem,
    { stringListProblem(it, "tags", "tagIds") },
)

/** The checks for a recurring task, in the order their problems are reported. */
private val RECURRING_CHECKS: List<(JSONObject) -> Problem?> = listOf(
    ::titleProblem,
    { if (it.stringOrNull("unit") == null) Problem(TaskImportSkipReason.BAD_VALUE, "unit") else null },
    { enumProblem<RecurrenceUnit>(it, "unit") },
    { rangeProblem(it, "interval", 1..Int.MAX_VALUE) },
    { instantProblem(it, "dueDate", "createdAt", "pinnedAt", "archivedAt") },
    { dayProblem(it, "endDay") },
    { enumProblem<Priority>(it, "priority") },
    { enumProblem<TaskSize>(it, "size") },
    { enumProblem<MonthlyMode>(it, "monthlyMode") },
    { enumProblem<TaskWindowUnit>(it, "windowUnit") },
    { rangeProblem(it, "timeOfDayMinutes", 0 until MINUTES_PER_DAY) },
    { rangeProblem(it, "monthlyDay", 1..MAX_MONTH_DAY) },
    { rangeProblem(it, "monthlyWeekday", 1..DayOfWeek.entries.size) },
    ::ordinalProblem,
    ::weekdaysProblem,
    { intListProblem(it, "reminderOffsetsMinutes") },
    ::subtaskProblem,
    { stringListProblem(it, "tags", "tagIds") },
)

private const val MAX_MONTH_DAY = 31
private const val MAX_ORDINAL = 4

private fun JSONObject.isPresent(key: String) = has(key) && !isNull(key)

private fun titleProblem(item: JSONObject): Problem? =
    if (item.stringOrNull("title").isNullOrBlank()) Problem(TaskImportSkipReason.NO_TITLE) else null

private fun instantProblem(item: JSONObject, vararg keys: String): Problem? = keys.firstOrNull { key ->
    item.isPresent(key) && item.instantOrNull(key) == null
}?.let { Problem(TaskImportSkipReason.BAD_DATE, it) }

private fun dayProblem(item: JSONObject, key: String): Problem? =
    if (item.isPresent(key) && item.localDateOrNull(key) == null) Problem(TaskImportSkipReason.BAD_DATE, key) else null

private inline fun <reified T : Enum<T>> enumProblem(item: JSONObject, key: String): Problem? =
    if (item.isPresent(key) && item.enumOrNull<T>(key) == null) Problem(TaskImportSkipReason.BAD_VALUE, key) else null

/** A whole number in [range]; text such as "3" counts, a fraction doesn't. */
private fun rangeProblem(item: JSONObject, key: String, range: IntRange): Problem? {
    if (!item.isPresent(key)) return null
    val value = item.opt(key).toString().trim().toIntOrNull()
    return if (value == null || value !in range) Problem(TaskImportSkipReason.BAD_VALUE, key) else null
}

private fun ordinalProblem(item: JSONObject): Problem? {
    if (!item.isPresent("monthlyOrdinal")) return null
    val value = item.opt("monthlyOrdinal").toString().trim().toIntOrNull()
    val valid = value != null && (value in 1..MAX_ORDINAL || value == RecurringTaskEntity.LAST_ORDINAL)
    return if (valid) null else Problem(TaskImportSkipReason.BAD_VALUE, "monthlyOrdinal")
}

/** Weekdays as `"[1,5]"` (normalized from an array), each 1 (Monday) to 7. */
private fun weekdaysProblem(item: JSONObject): Problem? {
    val raw = item.stringOrNull("daysOfWeek")?.trim() ?: return null
    val parts = raw.removePrefix("[").removeSuffix("]").split(",").map { it.trim() }.filter { it.isNotEmpty() }
    val valid = parts.size == HabitUtils.parseWeekdays(raw).size && parts.size == parts.toSet().size
    return if (valid) null else Problem(TaskImportSkipReason.BAD_VALUE, "daysOfWeek")
}

private fun instantListProblem(item: JSONObject, key: String): Problem? {
    if (!item.isPresent(key)) return null
    val array = item.optJSONArray(key) ?: return Problem(TaskImportSkipReason.BAD_VALUE, key)
    val readable = (0 until array.length()).all { (array.opt(it) as? String)?.let(::parseInstantFlexible) != null }
    return if (readable) null else Problem(TaskImportSkipReason.BAD_DATE, key)
}

private fun intListProblem(item: JSONObject, key: String): Problem? {
    if (!item.isPresent(key)) return null
    val array = item.optJSONArray(key)
    val valid = array != null && (0 until array.length()).all { array.opt(it) is Int }
    return if (valid) null else Problem(TaskImportSkipReason.BAD_VALUE, key)
}

private fun stringListProblem(item: JSONObject, vararg keys: String): Problem? = keys.firstOrNull { key ->
    item.isPresent(key) && item.optJSONArray(key).let { array ->
        array == null || (0 until array.length()).any { array.opt(it) !is String }
    }
}?.let { Problem(TaskImportSkipReason.BAD_VALUE, it) }

/** Subtasks as an array of objects with a title (plain titles are normalized to objects). */
private fun subtaskProblem(item: JSONObject): Problem? {
    if (!item.isPresent("subtasks")) return null
    val array = item.optJSONArray("subtasks")
    val valid = array != null && (0 until array.length()).all { index ->
        !array.optJSONObject(index)?.stringOrNull("title").isNullOrBlank()
    }
    return if (valid) null else Problem(TaskImportSkipReason.BAD_VALUE, "subtasks")
}

// Reading the file's arrays without failing on one bad entry.

/**
 * The objects in the array at [key]; an entry that isn't an object is recorded in [skipped] as the
 * sequence reaches it, so the skipped list stays in file order.
 */
private fun JSONObject.itemsOrSkip(key: String, skipped: MutableList<SkippedImport>): Sequence<JSONObject> {
    val array = optJSONArray(key) ?: return emptySequence()
    return (0 until array.length()).asSequence().mapNotNull { index ->
        array.optJSONObject(index).also {
            if (it == null) skipped += SkippedImport("", TaskImportSkipReason.BAD_VALUE)
        }
    }
}

/** The objects in the array at [key], ignoring anything else. */
private fun JSONObject.entries(key: String): List<JSONObject> {
    val array = optJSONArray(key) ?: return emptyList()
    return (0 until array.length()).mapNotNull(array::optJSONObject)
}

/** The strings in the array at [key], ignoring anything else. */
private fun JSONObject.strings(key: String): List<String> {
    val array = optJSONArray(key) ?: return emptyList()
    return (0 until array.length()).mapNotNull { array.opt(it) as? String }
}
