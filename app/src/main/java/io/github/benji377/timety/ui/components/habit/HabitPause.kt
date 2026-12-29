package io.github.benji377.timety.ui.components.habit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.habit.HabitPauseEntity
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.ui.components.common.NeoAlertDialog
import io.github.benji377.timety.ui.components.common.NeoButton
import io.github.benji377.timety.ui.components.common.NeoCard
import io.github.benji377.timety.ui.components.common.NeoDatePickerDialog
import io.github.benji377.timety.ui.components.common.NeoListTile
import io.github.benji377.timety.ui.components.common.NeoPickerField
import io.github.benji377.timety.ui.components.common.NeoTextButton
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.HabitColor
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import java.time.LocalDate
import java.util.UUID

/** How long a new pause lasts by default: a week, the first day included. */
private const val DEFAULT_PAUSE_DAYS = 7L

private enum class PauseDateField { FIRST_DAY, LAST_DAY }

private fun shortDate(date: LocalDate) = AppDateFormatUtils.formatShortDate(date)

/**
 * Pop-up to start or change a pause of [habitId], or of every habit when it is null: from a day,
 * past ones included, until a date or until resumed. [initial] is the pause being changed.
 */
@Composable
fun HabitPauseDialog(
    habitId: String?,
    today: LocalDate,
    initial: HabitPauseEntity?,
    onSave: (HabitPauseEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    var firstDay by remember { mutableStateOf(initial?.firstDay ?: today) }
    var lastDay by remember {
        mutableStateOf(initial?.lastDay ?: (initial?.firstDay ?: today).plusDays(DEFAULT_PAUSE_DAYS - 1))
    }
    var hasEnd by remember { mutableStateOf(initial == null || initial.lastDay != null) }
    var picking by remember { mutableStateOf<PauseDateField?>(null) }
    val endBeforeStart = hasEnd && lastDay.isBefore(firstDay)

    NeoAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (habitId == null) R.string.habitPauseAllTitle else R.string.habitPauseTitle))
        },
        text = {
            Column {
                NeoPickerField(
                    value = if (firstDay == today) stringResource(R.string.habitTodayTitle) else shortDate(firstDay),
                    label = stringResource(R.string.habitPauseFrom),
                    onClick = { picking = PauseDateField.FIRST_DAY },
                    leadingIcon = { Icon(AppIcons.CalendarTodayFilled, null) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(AppTheme.spaceMedium))
                RadioRow(stringResource(R.string.habitPauseUntilDate), selected = hasEnd) { hasEnd = true }
                if (hasEnd) {
                    NeoPickerField(
                        value = shortDate(lastDay),
                        label = stringResource(R.string.habitPauseLastDay),
                        onClick = { picking = PauseDateField.LAST_DAY },
                        leadingIcon = { Icon(AppIcons.CalendarTodayFilled, null) },
                        errorText = if (endBeforeStart) stringResource(R.string.habitPauseEndBeforeStart) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 48.dp),
                    )
                }
                RadioRow(stringResource(R.string.habitPauseUntilResumed), selected = !hasEnd) { hasEnd = false }
                Spacer(Modifier.size(AppTheme.spaceSmall))
                Text(
                    stringResource(R.string.habitPauseInfo),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            NeoButton(
                enabled = !endBeforeStart,
                onClick = {
                    onSave(
                        HabitPauseEntity(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            habitId = habitId,
                            firstDay = firstDay,
                            lastDay = lastDay.takeIf { hasEnd },
                        )
                    )
                },
            ) {
                Text(stringResource(if (initial == null) R.string.habitPauseAction else R.string.commonLabelSave))
            }
        },
        dismissButton = { NeoTextButton(onClick = onDismiss, text = stringResource(R.string.commonLabelCancel)) },
    )

    picking?.let { field ->
        NeoDatePickerDialog(
            initialDate = if (field == PauseDateField.FIRST_DAY) firstDay else lastDay,
            onConfirm = {
                if (field == PauseDateField.FIRST_DAY) firstDay = it else lastDay = it
                picking = null
            },
            onDismiss = { picking = null },
        )
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/** "All habits paused until Jan 3", for a pause of every habit that is running or still to come. */
@Composable
@ReadOnlyComposable
fun allPausedText(pause: HabitPauseEntity, today: LocalDate): String = when {
    pause.firstDay.isAfter(today) -> stringResource(R.string.habitPausedAllStartsOn, shortDate(pause.firstDay))
    pause.lastDay != null -> stringResource(R.string.habitPausedAllUntil, shortDate(pause.lastDay))
    else -> stringResource(R.string.habitPausedAllNoEndDate)
}

/** Banner on Home and the Habits tab while every habit is paused. */
@Composable
fun AllPausedBanner(pause: HabitPauseEntity, today: LocalDate, onResume: () -> Unit, modifier: Modifier = Modifier) {
    NeoCard(modifier = modifier, borderColor = HabitColor) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = AppTheme.spaceLarge, end = AppTheme.spaceSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AppIcons.PauseFilled, null, tint = HabitColor)
            Spacer(Modifier.width(AppTheme.spaceMedium))
            Text(allPausedText(pause, today), modifier = Modifier.weight(1f), fontWeight = AppTheme.fwBold)
            NeoTextButton(onClick = onResume, text = stringResource(R.string.habitPauseResume), color = HabitColor)
        }
    }
}

/**
 * Card at the top of a paused habit's page, or of one whose pause is still to come. [onEdit]
 * opens the pause to change its dates; null for a pause of every habit, changed in Settings.
 */
@Composable
fun HabitPausedCard(
    pause: HabitPauseEntity,
    today: LocalDate,
    onResume: () -> Unit,
    onEdit: (() -> Unit)?,
) {
    val starts = pause.firstDay.isAfter(today)
    val headline = when {
        pause.habitId == null -> stringResource(R.string.habitPausedAllHeadline)
        starts -> stringResource(R.string.habitPausedStartsOn, shortDate(pause.firstDay))
        else -> stringResource(R.string.habitPausedHeadline)
    }
    val detail = pause.lastDay?.let { stringResource(R.string.habitPausedBackOn, shortDate(it.plusDays(1))) }
        ?: stringResource(R.string.habitPausedNoEnd)
    NeoCard(modifier = Modifier.fillMaxWidth(), borderColor = HabitColor, onClick = onEdit) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppTheme.spaceLarge),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AppIcons.PauseFilled, null, tint = HabitColor)
            Spacer(Modifier.width(AppTheme.spaceMedium))
            Column(modifier = Modifier.weight(1f)) {
                Text(headline, fontWeight = AppTheme.fwBold)
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            NeoTextButton(
                onClick = onResume,
                text = stringResource(if (starts) R.string.commonLabelCancel else R.string.habitPauseResume),
                color = HabitColor,
            )
        }
    }
}

/** "Pause habit" button at the end of a habit's page. */
@Composable
fun PauseHabitButton(onClick: () -> Unit) {
    NeoButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Icon(AppIcons.PauseFilled, null, tint = HabitColor)
        Spacer(Modifier.width(AppTheme.spaceSmall))
        Text(stringResource(R.string.habitPauseTitle))
    }
}

/** A row in the Habits tab's Paused section: no check-in, a tap opens the habit. */
@Composable
fun PausedHabitRow(hwc: HabitWithCompletions, pause: HabitPauseEntity, onTap: () -> Unit) {
    val color = hwc.habit.colorValue?.let { Color(it) } ?: HabitColor
    NeoListTile(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppTheme.spaceLarge, vertical = 4.dp),
        borderColor = color.copy(alpha = 0.5f),
        onClick = onTap,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppTheme.spaceLarge, vertical = AppTheme.spaceMedium),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Icon(AppIcons.PauseFilled, null, tint = color, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(AppTheme.spaceMedium))
            Text(
                hwc.habit.name,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = AppTheme.fwBold,
            )
            Text(
                pause.lastDay?.let { stringResource(R.string.habitPausedUntil, shortDate(it)) }
                    ?: stringResource(R.string.habitPausedNoEndDate),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
