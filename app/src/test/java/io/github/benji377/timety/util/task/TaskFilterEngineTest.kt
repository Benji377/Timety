package io.github.benji377.timety.util.task

import io.github.benji377.timety.data.model.task.Priority
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.model.task.TaskSize
import io.github.benji377.timety.data.model.task.TaskSortOption
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

/** The Tasks list's search and sort: what the user sees after typing a query or picking an order. */
class TaskFilterEngineTest {
    private val now = Instant.parse("2026-12-02T10:00:00Z")

    private fun task(title: String, description: String = "", due: Long? = null, priority: Priority = Priority.MEDIUM, size: TaskSize = TaskSize.MEDIUM) =
        TaskEntity(
            id = title,
            title = title,
            description = description,
            dueDate = due?.let { now.plusSeconds(it * 3600) },
            priority = priority,
            size = size,
            createdAt = now,
        )

    private val tasks = listOf(
        task("buy Milk", due = 5, priority = Priority.LOW, size = TaskSize.LARGE),
        task("Call Anna", description = "about the MILK delivery", due = 1, priority = Priority.VERY_HIGH, size = TaskSize.SMALL),
        task("archive", priority = Priority.HIGH, size = TaskSize.VERY_LARGE),
        task("Dentist", due = 3, priority = Priority.MEDIUM, size = TaskSize.MEDIUM),
    )

    private fun titles(engine: TaskFilterEngine) = engine.process(tasks) { it }.map { it.title }

    @Test
    fun search_matchesTitleOrDescription_ignoringCase() {
        assertEquals(listOf("Call Anna", "buy Milk"), titles(TaskFilterEngine(searchQuery = "milk")))
        assertEquals(emptyList<String>(), titles(TaskFilterEngine(searchQuery = "nothing")))
        assertEquals(4, titles(TaskFilterEngine(searchQuery = "")).size)
    }

    @Test
    fun dueDateSort_putsUndatedTasksLast_andFirstWhenReversed() {
        assertEquals(listOf("Call Anna", "Dentist", "buy Milk", "archive"), titles(TaskFilterEngine()))
        assertEquals(listOf("archive", "buy Milk", "Dentist", "Call Anna"), titles(TaskFilterEngine(isAscending = false)))
    }

    @Test
    fun otherSorts() {
        assertEquals(
            listOf("archive", "buy Milk", "Call Anna", "Dentist"),
            titles(TaskFilterEngine(sortOption = TaskSortOption.ALPHABETICAL)),
        )
        assertEquals(
            listOf("Call Anna", "archive", "Dentist", "buy Milk"),
            titles(TaskFilterEngine(sortOption = TaskSortOption.PRIORITY, isAscending = false)),
        )
        assertEquals(
            listOf("Call Anna", "Dentist", "buy Milk", "archive"),
            titles(TaskFilterEngine(sortOption = TaskSortOption.SIZE)),
        )
    }

    @Test
    fun worksOnWrapperTypes() {
        val wrapped = tasks.map { it to it.title.length }
        val result = TaskFilterEngine(searchQuery = "an").process(wrapped) { it.first }
        assertEquals(listOf("Call Anna" to 9), result.map { it.first.title to it.second })
    }
}
