package io.github.benji377.timety.widget

import io.github.benji377.timety.di.AppContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * Redraws each widget whenever what it shows changes, whoever changed it: a screen, a widget or
 * notification action, or a restore. Started once per process. Writes that come in a burst (a
 * restore, a habit stack saved habit by habit) redraw once, after the last of them.
 */
fun AppContainer.keepWidgetsCurrent() {
    val settings = settingsRepository
    redrawOn(
        merge(
            tableChanges("tasks", "recurring_tasks", "recurring_occurrences"),
            // The time format and the upcoming window change how the tasks show.
            settings.use24HourFormat.flow.drop(1),
            settings.upcomingTasksHorizon.flow.drop(1),
        ),
    ) { widgets.refreshTasks() }
    redrawOn(tableChanges("habits", "habit_completions", "habit_stacks", "habit_pauses")) { widgets.refreshHabits() }
}

private fun AppContainer.redrawOn(changes: Flow<Any>, redraw: suspend () -> Unit) {
    applicationScope.launch {
        changes.collectLatest {
            delay(BURST_WINDOW)
            redraw()
        }
    }
}

private val BURST_WINDOW = 300.milliseconds
