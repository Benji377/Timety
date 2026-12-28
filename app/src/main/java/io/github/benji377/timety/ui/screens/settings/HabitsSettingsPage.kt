package io.github.benji377.timety.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.benji377.timety.R
import io.github.benji377.timety.ui.prototype.PauseDialog
import io.github.benji377.timety.ui.prototype.PauseMockup
import io.github.benji377.timety.ui.prototype.pauseUntilText
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.HabitColor
import io.github.benji377.timety.ui.utils.LocalClock
import io.github.benji377.timety.ui.viewmodel.SettingsViewModel
import io.github.benji377.timety.ui.viewmodel.activityScopedViewModel
import java.time.LocalDate

/** Habit settings: pausing every habit at once, and the note pop-up after a check-in. */
@Composable
internal fun HabitsSettings(settingsViewModel: SettingsViewModel = activityScopedViewModel()) {
    val askHabitCheckInNote by settingsViewModel.askHabitCheckInNote.collectAsState()
    val today = LocalDate.now(LocalClock.current)
    val allPaused = PauseMockup.allPaused
    var showPauseAll by remember { mutableStateOf(false) }
    if (showPauseAll) {
        PauseDialog(
            title = "Pause all habits",
            today = today,
            onPause = { PauseMockup.allPaused = it; showPauseAll = false },
            onDismiss = { showPauseAll = false },
        )
    }
    NavSettingsItem(
        title = if (allPaused == null) "Pause all habits" else "Resume all habits",
        subtitle = if (allPaused == null) "For illness or holidays" else "All habits paused " + pauseUntilText(allPaused),
        icon = if (allPaused == null) AppIcons.PauseFilled else AppIcons.PlayArrowFilled,
        iconTint = HabitColor,
        trailing = if (allPaused == null) SettingsTrailing.CHEVRON else SettingsTrailing.NONE,
        onClick = { if (allPaused == null) showPauseAll = true else PauseMockup.allPaused = null },
    )
    SwitchSettingsItem(
        title = stringResource(R.string.settingsFormsCheckInNote),
        subtitle = stringResource(R.string.settingsFormsCheckInNoteInfo),
        icon = AppIcons.EditNote,
        iconTint = HabitColor,
        checked = askHabitCheckInNote,
        onCheckedChange = { settingsViewModel.setAskHabitCheckInNote(it) },
    )
}
