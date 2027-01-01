package io.github.benji377.timety.services.backup

import io.github.benji377.timety.data.model.tag.TagEntity
import io.github.benji377.timety.data.model.task.RecurringTaskWithOccurrences
import io.github.benji377.timety.data.model.task.TaskWithSubtasks
import org.json.JSONObject
import java.time.Instant

// Adding tasks from a Timety JSON file to the ones already there, unlike a restore, which
// replaces everything. Only tasks, recurring tasks and their tags are read.

/** Why an item in the file is not added. */
enum class TaskImportSkipReason {
    /** Its id is already used, in Timety or earlier in the file. */
    ALREADY_EXISTS,
    NO_TITLE,
}

/** An item from the file that is not added. */
data class SkippedImport(val title: String, val reason: TaskImportSkipReason)

/** An item to add, with the tags it had in the file. */
data class ImportedItem<T>(val item: T, val tags: List<TagEntity>)

/** What adding a file would do: the items it adds and the ones it skips. */
data class TaskImportPlan(
    val tasks: List<ImportedItem<TaskWithSubtasks>>,
    val recurringTasks: List<ImportedItem<RecurringTaskWithOccurrences>>,
    val skipped: List<SkippedImport>,
) {
    val isEmpty: Boolean get() = tasks.isEmpty() && recurringTasks.isEmpty()
}

/**
 * Reads the tasks and recurring tasks in [json] that can be added next to the existing ones.
 * An item whose id is in [existingTaskIds] or [existingRecurringIds] is skipped, so nothing
 * already in Timety changes; one without an id gets a new one. Subtasks always get new ids.
 * Tags are returned as the file has them, to be matched by name when the plan is applied.
 */
internal fun planTaskImport(
    json: JSONObject,
    existingTaskIds: Set<String>,
    existingRecurringIds: Set<String>,
    now: Instant,
): TaskImportPlan {
    if (!json.has("tasks") && !json.has("recurringTasks")) {
        error("This file has no tasks in it.")
    }
    val fileTags = json.objects("tags").mapNotNull { tag ->
        val id = tag.stringOrNull("id") ?: return@mapNotNull null
        val name = tag.stringOrNull("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        id to TagEntity(id, name, tag.optInt("colorValue", TagEntity.DEFAULT_COLOR_VALUE))
    }.toMap()
    fun tagsOf(item: JSONObject) = item.stringList("tagIds").mapNotNull(fileTags::get)

    val skipped = mutableListOf<SkippedImport>()

    val taskIds = existingTaskIds.toMutableSet()
    val tasks = json.objects("tasks").mapNotNull { item ->
        val (task, subtasks) = taskFromBackup(item, now)
        when {
            task.title.isBlank() -> skipped += SkippedImport(task.title, TaskImportSkipReason.NO_TITLE)
            !taskIds.add(task.id) -> skipped += SkippedImport(task.title, TaskImportSkipReason.ALREADY_EXISTS)
            else -> return@mapNotNull ImportedItem(
                TaskWithSubtasks(task, subtasks.map { it.copy(id = newId()) }),
                tagsOf(item),
            )
        }
        null
    }

    val recurringIds = existingRecurringIds.toMutableSet()
    val recurringTasks = json.objects("recurringTasks").mapNotNull { item ->
        val recurring = recurringTaskFromBackup(item, now)
        val title = recurring.task.title
        when {
            title.isBlank() -> skipped += SkippedImport(title, TaskImportSkipReason.NO_TITLE)
            !recurringIds.add(recurring.task.id) ->
                skipped += SkippedImport(title, TaskImportSkipReason.ALREADY_EXISTS)

            else -> return@mapNotNull ImportedItem(
                recurring.copy(subtasks = recurring.subtasks.map { it.copy(id = newId()) }),
                tagsOf(item),
            )
        }
        null
    }

    return TaskImportPlan(tasks, recurringTasks, skipped)
}
