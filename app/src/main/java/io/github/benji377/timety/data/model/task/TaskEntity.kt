package io.github.benji377.timety.data.model.task

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate

/** Priority level of a task, from low to very high. */
enum class Priority(val value: Int) {
    LOW(0),
    MEDIUM(1),
    HIGH(2),
    VERY_HIGH(3)
}

/** Relative size/effort estimate for a task. */
enum class TaskSize(val value: Int) {
    SMALL(0),
    MEDIUM(1),
    LARGE(2),
    VERY_LARGE(3)
}

/** Available sort orders for the task list. */
enum class TaskSortOption {
    DUE_DATE,
    PRIORITY,
    SIZE,
    ALPHABETICAL
}

/** Where a one-off task stands. */
enum class TaskStatus {
    OPEN,
    DONE,

    /** Closed on purpose without doing it: kept in the history, never counted as done. */
    WONT_DO,
}

/** A single task with its scheduling and completion state. */
@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey
    val id: String,
    val title: String,
    val description: String = "",
    /** When a task with a time of day is due; null for a date-only task or one without a due date. */
    val dueAt: Instant? = null,
    /**
     * The day a date-only task is due, any time that day. Stored as a date, so it stays on its day
     * when the time zone changes. Never set together with [dueAt].
     */
    val dueDay: LocalDate? = null,
    val location: String = "",
    val priority: Priority = Priority.MEDIUM,
    val size: TaskSize = TaskSize.MEDIUM,
    val status: TaskStatus = TaskStatus.OPEN,
    /** When the task was closed, as done or as "Won't do"; null while it's open. */
    val completedAt: Instant? = null,
    val createdAt: Instant,
    val reminders: List<Instant> = emptyList(),
    // Set only when [location] was picked from a search; a hand-typed location has no place.
    val place: TaskPlace? = null,
    /**
     * When the user pinned it, to keep it at the top of Home and the Tasks list; null = not
     * pinned, and closing the task unpins it. Several pinned tasks show oldest pin first.
     */
    val pinnedAt: Instant? = null,
) {
    /** Still to do: shown in the active lists, reminded, offered as a focus target. */
    val isOpen: Boolean get() = status == TaskStatus.OPEN

    /** Completed; a "Won't do" task is closed but not done. */
    val isDone: Boolean get() = status == TaskStatus.DONE

    /**
     * This task moved to [newStatus] at [now]. Closing it, as done or "Won't do", records when and
     * unpins it; reopening clears the time and doesn't pin it again.
     */
    fun withStatus(newStatus: TaskStatus, now: Instant): TaskEntity = when (newStatus) {
        TaskStatus.OPEN -> copy(status = newStatus, completedAt = null)
        else -> copy(status = newStatus, completedAt = now, pinnedAt = null)
    }
}

/** A task paired with its subtasks, for a Room `@Relation` query. */
data class TaskWithSubtasks(
    @androidx.room.Embedded val task: TaskEntity,
    @androidx.room.Relation(
        parentColumn = "id",
        entityColumn = "taskId"
    )
    val subtasks: List<SubtaskEntity>
)

/** Room returns `@Relation` rows unordered, so readers that show or export subtasks sort them here. */
fun TaskWithSubtasks.withSortedSubtasks(): TaskWithSubtasks =
    copy(subtasks = subtasks.sortedBy { it.sortOrder })
