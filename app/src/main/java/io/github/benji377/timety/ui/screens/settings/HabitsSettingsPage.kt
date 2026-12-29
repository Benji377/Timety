package io.github.benji377.timety.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.benji377.timety.R
import io.github.benji377.timety.ui.components.habit.HabitPauseDialog
import io.github.benji377.timety.ui.components.habit.allPausedText
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.HabitColor
import io.github.benji377.timety.ui.utils.rememberToday
import io.github.benji377.timety.ui.viewmodel.AppViewModelProvider
import io.github.benji377.timety.ui.viewmodel.HabitViewModel
import io.github.benji377.timety.ui.viewmodel.SettingsViewModel
import io.github.benji377.timety.ui.viewmodel.activityScopedViewModel
import io.github.benji377.timety.util.habit.HabitPauses

/** Habit settings: pausing every habit at once, and the note pop-up after a check-in. */
@Composable
internal fun HabitsSettings(
    settingsViewModel: SettingsViewModel = activityScopedViewModel(),
    habitViewModel: HabitViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val askHabitCheckInNote by settingsViewModel.askHabitCheckInNote.collectAsState()
    val pauses by habitViewModel.pauses.collectAsState()
    val today by rememberToday()
    // The pause of every habit that is running or still to come; ended ones are history.
    val allPaused = HabitPauses.currentOrNext(pauses, null, today)
    var showPauseAll by remember { mutableStateOf(false) }
    if (showPauseAll) {
        HabitPauseDialog(
            habitId = null,
            today = today,
            initial = null,
            onSave = {
                habitViewModel.savePause(it)
                showPauseAll = false
            },
            onDismiss = { showPauseAll = false },
        )
    }
    if (allPaused == null) {
        NavSettingsItem(
            title = stringResource(R.string.habitPauseAllTitle),
            subtitle = stringResource(R.string.settingsPauseAllInfo),
            icon = AppIcons.PauseFilled,
            iconTint = HabitColor,
            onClick = { showPauseAll = true },
        )
    } else {
        NavSettingsItem(
            title = stringResource(
                if (allPaused.firstDay.isAfter(today)) R.string.settingsCancelPauseAll else R.string.settingsResumeAll
            ),
            subtitle = allPausedText(allPaused, today),
            icon = AppIcons.PlayArrowFilled,
            iconTint = HabitColor,
            trailing = SettingsTrailing.NONE,
            onClick = { habitViewModel.endPause(allPaused) },
        )
    }
    SwitchSettingsItem(
        title = stringResource(R.string.settingsFormsCheckInNote),
        subtitle = stringResource(R.string.settingsFormsCheckInNoteInfo),
        icon = AppIcons.EditNote,
        iconTint = HabitColor,
        checked = askHabitCheckInNote,
        onCheckedChange = { settingsViewModel.setAskHabitCheckInNote(it) },
    )
}
