package io.github.benji377.timety.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.ui.components.common.NeoFilterChip
import io.github.benji377.timety.ui.components.common.NeoTimePickerDialog
import io.github.benji377.timety.ui.components.common.WeekdayToggleRow
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.FocusColor
import io.github.benji377.timety.ui.theme.HabitColor
import io.github.benji377.timety.ui.theme.UserColor
import io.github.benji377.timety.ui.theme.WarningColor
import io.github.benji377.timety.ui.theme.forText
import io.github.benji377.timety.ui.utils.LocalDateFormatSettings
import io.github.benji377.timety.ui.viewmodel.SettingsViewModel
import io.github.benji377.timety.ui.viewmodel.activityScopedViewModel
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import io.github.benji377.timety.util.reminder.MoodSchedule
import java.time.LocalTime

/** Mood settings: whether the app asks for a mood, on which days and when. */
@Composable
internal fun MoodSettings(
    settingsViewModel: SettingsViewModel = activityScopedViewModel(),
) {
    val moodCheckIns by settingsViewModel.moodCheckIns.collectAsState()
    val schedule by settingsViewModel.moodSchedule.collectAsState()

    Spacer(modifier = Modifier.height(8.dp))
    SwitchSettingsItem(
        title = stringResource(R.string.settingsLabelMoodCheckIns),
        subtitle = stringResource(R.string.settingsLabelMoodCheckInsSubtitle),
        icon = AppIcons.Mood,
        iconTint = HabitColor,
        checked = moodCheckIns,
        onCheckedChange = { settingsViewModel.setMoodCheckIns(it) },
    )
    schedule?.takeIf { moodCheckIns }?.let { MoodScheduleSettings(it, settingsViewModel) }
}

@Composable
private fun MoodScheduleSettings(schedule: MoodSchedule, settingsViewModel: SettingsViewModel) {
    val labels = MoodFrequency.entries.associateWith {
        stringResource(
            when (it) {
                MoodFrequency.END_OF_DAY -> R.string.settingsMoodEndOfDay
                MoodFrequency.SET_TIMES -> R.string.settingsMoodSetTimes
            }
        )
    }
    InfoSettingsItem(
        title = stringResource(R.string.settingsLabelMoodDays),
        subtitle = stringResource(R.string.settingsLabelMoodDaysSubtitle),
        icon = AppIcons.CalendarTodayFilled,
        iconTint = UserColor,
    )
    // Deselecting the last weekday is a no-op: the switch above is the only "off".
    WeekdayToggleRow(
        selected = schedule.weekdays,
        onToggle = { settingsViewModel.toggleMoodWeekday(it) },
        selectedColor = UserColor,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 56.dp, end = 16.dp),
    )

    // Apart from the times, as the same times apply on every selected day.
    SettingsGroupDivider()
    DropdownSettingsItem(
        headlineText = stringResource(R.string.settingsLabelMoodFrequency),
        leadingIcon = { Icon(AppIcons.Schedule, null, tint = FocusColor) },
        currentLabel = labels.getValue(schedule.frequency),
        options = labels.map { (frequency, label) -> label to frequency.storageValue },
        onSelect = { settingsViewModel.setMoodFrequency(MoodFrequency.fromStorage(it)) },
    )
    if (schedule.frequency == MoodFrequency.SET_TIMES) {
        MoodTimes(
            schedule = schedule,
            onAdd = { settingsViewModel.addMoodTime(it) },
            onRemove = { settingsViewModel.removeMoodTime(it) },
        )
    }
}

/** The set times as chips: tapping one removes it, the last chip adds one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoodTimes(schedule: MoodSchedule, onAdd: (LocalTime) -> Unit, onRemove: (LocalTime) -> Unit) {
    val use24HourFormat = LocalDateFormatSettings.current.use24HourFormat
    var showPicker by remember { mutableStateOf(false) }
    var pickedTooLate by remember { mutableStateOf(false) }
    val atLimit = schedule.times.size >= MoodSchedule.MAX_TIMES

    if (showPicker) {
        NeoTimePickerDialog(
            initialHour = 12,
            initialMinute = 0,
            title = { Text(stringResource(R.string.habitDetailReminderAddTime)) },
            onConfirm = { hour, minute ->
                val time = LocalTime.of(hour, minute)
                pickedTooLate = schedule.isTooLate(time)
                if (!pickedTooLate) onAdd(time)
                showPicker = false
            },
            onDismiss = { showPicker = false },
        )
    }

    Column(modifier = Modifier.padding(start = 56.dp, end = 16.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(AppTheme.spaceSmall),
            verticalArrangement = Arrangement.spacedBy(AppTheme.spaceSmall),
        ) {
            schedule.times.forEach { time ->
                NeoFilterChip(
                    selected = !schedule.isTooLate(time),
                    onClick = { onRemove(time) },
                    label = AppDateFormatUtils.formatTime(time, use24HourFormat),
                )
            }
            NeoFilterChip(
                selected = false,
                onClick = { showPicker = true },
                label = stringResource(R.string.habitDetailReminderAddTime),
                enabled = !atLimit,
                modifier = Modifier.alpha(if (atLimit) 0.4f else 1f),
                leadingIcon = { Icon(AppIcons.Add, null, modifier = Modifier.size(16.dp)) },
            )
        }
        // Also when the checkup was moved before a time picked earlier.
        if (pickedTooLate || schedule.times.any(schedule::isTooLate)) {
            Spacer(Modifier.height(AppTheme.spaceSmall))
            Text(
                stringResource(
                    R.string.settingsMoodTimeTooLate,
                    AppDateFormatUtils.formatTime(schedule.checkup, use24HourFormat),
                ),
                color = WarningColor.forText(),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
