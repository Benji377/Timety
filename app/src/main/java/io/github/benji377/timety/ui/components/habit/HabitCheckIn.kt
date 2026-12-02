package io.github.benji377.timety.ui.components.habit

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.repository.CheckInChange
import io.github.benji377.timety.ui.components.common.NeoSegmentedProgressBar
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.LocalSnackbarHostState
import io.github.benji377.timety.ui.theme.SuccessColor
import io.github.benji377.timety.ui.viewmodel.HabitViewModel
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardCapitalization
import io.github.benji377.timety.ui.components.common.NeoAlertDialog
import io.github.benji377.timety.ui.components.common.NeoButton
import io.github.benji377.timety.ui.components.common.NeoOutlinedTextField
import io.github.benji377.timety.ui.components.common.NeoTextButton
import io.github.benji377.timety.ui.components.common.rememberAutoFocus
import io.github.benji377.timety.ui.viewmodel.SettingsViewModel
import io.github.benji377.timety.ui.viewmodel.activityScopedViewModel
import kotlinx.coroutines.launch

/**
 * Today's check-in tap for a habit, shared by every in-app habit list. Habits done more than once
 * a day also get a snackbar with the new count and an Undo that reverts exactly that tap. With the
 * check-in note setting on, a tap that adds a check-in first asks for a note through the screen's
 * [HabitCheckInNoteHost].
 */
@Composable
fun rememberHabitCheckIn(
    viewModel: HabitViewModel,
    settingsViewModel: SettingsViewModel = activityScopedViewModel(),
): (HabitEntity) -> Unit {
    val offerUndo = rememberCheckInUndo(viewModel)
    val askForNote by settingsViewModel.askHabitCheckInNote.collectAsState()
    // Read through a snapshot holder so the returned lambda stays stable across setting changes.
    val promptEnabled = rememberUpdatedState(askForNote)
    return remember(viewModel, offerUndo) {
        { habit ->
            viewModel.toggleCompletionToday(habit.id) { change ->
                if (change is CheckInChange.Added && promptEnabled.value) {
                    viewModel.askForNote(habit, change)
                } else {
                    offerUndo(habit, change)
                }
            }
        }
    }
}

/**
 * Shows the note pop-up for [viewModel]'s pending check-in. Placed once per screen, not per row,
 * because a checked habit moves to another list section and its row leaves the composition.
 */
@Composable
fun HabitCheckInNoteHost(viewModel: HabitViewModel) {
    val pending by viewModel.pendingNote.collectAsState()
    val offerUndo = rememberCheckInUndo(viewModel)
    val (habit, change) = pending ?: return
    CheckInNoteDialog(
        title = stringResource(R.string.habitCheckInNoteTitle, habit.name),
        hint = stringResource(R.string.habitCheckInNoteHint),
        dismissLabel = stringResource(R.string.habitCheckInNoteSkip),
        onSave = { note ->
            viewModel.setCompletionNote(change.completion, note)
            viewModel.clearPendingNote()
            offerUndo(habit, change)
        },
        onDismiss = {
            viewModel.clearPendingNote()
            offerUndo(habit, change)
        },
    )
}

/** The count snackbar with Undo after a check-in, for habits done more than once a day. */
@Composable
private fun rememberCheckInUndo(viewModel: HabitViewModel): (HabitEntity, CheckInChange) -> Unit {
    val snackbarHostState = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val undoLabel = stringResource(R.string.commonLabelUndo)
    val template = stringResource(R.string.habitCheckInSnackbar)
    return remember(viewModel, snackbarHostState, undoLabel, template) {
        { habit, change ->
            if (habit.timesPerDay > 1) {
                scope.launch {
                    // Quick taps replace the snackbar instead of queueing one per tap.
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val result = snackbarHostState.showSnackbar(
                        message = template.format(habit.name, change.countAfter, habit.timesPerDay),
                        actionLabel = undoLabel,
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.undoCheckIn(change)
                }
            }
        }
    }
}

/** Asks for, or edits, the note on one check-in; saving a blank note clears it. */
@Composable
fun CheckInNoteDialog(
    title: String,
    hint: String,
    dismissLabel: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
    initialNote: String = "",
) {
    var note by remember { mutableStateOf(initialNote) }
    NeoAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            NeoOutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text(stringResource(R.string.checkInNoteLabel)) },
                placeholder = { Text(hint) },
                leadingIcon = { Icon(AppIcons.Notes, null) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                minLines = 2,
                maxLines = 5,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(rememberAutoFocus()),
            )
        },
        dismissButton = { NeoTextButton(onClick = onDismiss) { Text(dismissLabel) } },
        confirmButton = {
            NeoButton(onClick = { onSave(note) }) { Text(stringResource(R.string.commonLabelSave)) }
        },
    )
}

/**
 * Deletes one of a habit's check-ins today, with the same snackbar and Undo as a tap; for picking
 * out the wrong one once the tap's own Undo is gone.
 */
@Composable
fun rememberHabitCheckInRemover(viewModel: HabitViewModel): (HabitEntity, HabitCompletionEntity, Int) -> Unit {
    val snackbarHostState = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val undoLabel = stringResource(R.string.commonLabelUndo)
    val template = stringResource(R.string.habitCheckInSnackbar)
    return remember(viewModel, snackbarHostState, undoLabel, template) {
        { habit, completion, countAfter ->
            viewModel.deleteCompletion(completion)
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                val result = snackbarHostState.showSnackbar(
                    message = template.format(habit.name, countAfter, habit.timesPerDay),
                    actionLabel = undoLabel,
                    duration = SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    viewModel.undoCheckIn(CheckInChange.Removed(completion, countAfter))
                }
            }
        }
    }
}

/** The "2/3" row with one bar segment per check-in, for habits done more than once a day. */
@Composable
fun HabitCheckInProgress(count: Int, target: Int, color: Color, modifier: Modifier = Modifier) {
    val isMet = count >= target
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = AppIcons.Repeat,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "${count.coerceAtMost(target)}/$target",
            fontSize = AppTheme.fsLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = AppTheme.fwMedium,
        )
        Spacer(Modifier.width(8.dp))
        NeoSegmentedProgressBar(
            filled = count,
            total = target,
            color = if (isMet) SuccessColor else color,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier
                .weight(1f)
                .height(4.dp),
        )
    }
}
