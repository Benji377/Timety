package io.github.benji377.timety.ui.components.task

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.task.OccurrenceStatus
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.ui.components.common.LocalSnackbars
import io.github.benji377.timety.ui.components.common.Snackbars
import io.github.benji377.timety.ui.utils.LocalDateFormatSettings
import io.github.benji377.timety.ui.viewmodel.RecurringTaskViewModel
import io.github.benji377.timety.util.datetime.AppDateFormatUtils

/**
 * A completion action for recurring tasks shared by every surface that offers one: it logs the
 * occurrence through [viewModel] as [status] (a completion, or a skip) and shows a snackbar on
 * [snackbars] with the new due date and an Undo action that reverts it.
 */
@Composable
fun rememberRecurringCompleter(
    viewModel: RecurringTaskViewModel,
    status: OccurrenceStatus = OccurrenceStatus.COMPLETED,
    snackbars: Snackbars = LocalSnackbars.current,
): (RecurringTaskEntity) -> Unit {
    val dateFmt = LocalDateFormatSettings.current
    val undoLabel = stringResource(R.string.commonLabelUndo)
    // Resolved at composition (not Context.getString in the callback) so the template
    // tracks configuration changes; the date is formatted into it when the snackbar shows.
    val completedTemplate = stringResource(
        when (status) {
            OccurrenceStatus.COMPLETED -> R.string.recurringTaskCompletedSnackbar
            OccurrenceStatus.SKIPPED -> R.string.recurringTaskSkippedSnackbar
        }
    )
    return remember(viewModel, snackbars, status, dateFmt, undoLabel, completedTemplate) {
        { task ->
            viewModel.completeOccurrence(task, status) { undo ->
                val nextDue = AppDateFormatUtils.formatDate(undo.advancedTask.dueDate, dateFmt.dateFormatCode)
                snackbars.offerUndo(completedTemplate.format(nextDue), undoLabel) {
                    viewModel.undoCompleteOccurrence(undo)
                }
            }
        }
    }
}
