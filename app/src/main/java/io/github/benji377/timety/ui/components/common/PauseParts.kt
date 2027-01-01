package io.github.benji377.timety.ui.components.common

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.benji377.timety.R
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import java.time.LocalDate

/** How long a new pause lasts by default: a week, the first day included. */
private const val DEFAULT_PAUSE_DAYS = 7L

private enum class PauseDateField { FIRST_DAY, LAST_DAY }

/**
 * Pop-up to start or change a pause, of habits or recurring tasks: from a day, past ones included,
 * until a date or until resumed. [initialFirstDay] is null for a new pause. [onSave] gets the first
 * and the last paused day, null for "until resumed".
 */
@Composable
fun PauseDatesDialog(
    title: String,
    info: String,
    today: LocalDate,
    initialFirstDay: LocalDate?,
    initialLastDay: LocalDate?,
    onSave: (firstDay: LocalDate, lastDay: LocalDate?) -> Unit,
    onDismiss: () -> Unit,
) {
    val isNew = initialFirstDay == null
    var firstDay by remember { mutableStateOf(initialFirstDay ?: today) }
    var lastDay by remember { mutableStateOf(initialLastDay ?: firstDay.plusDays(DEFAULT_PAUSE_DAYS - 1)) }
    var hasEnd by remember { mutableStateOf(isNew || initialLastDay != null) }
    var picking by remember { mutableStateOf<PauseDateField?>(null) }
    val endBeforeStart = hasEnd && lastDay.isBefore(firstDay)

    NeoAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                NeoPickerField(
                    value = if (firstDay == today) {
                        stringResource(R.string.habitTodayTitle)
                    } else {
                        AppDateFormatUtils.formatShortDate(firstDay)
                    },
                    label = stringResource(R.string.habitPauseFrom),
                    onClick = { picking = PauseDateField.FIRST_DAY },
                    leadingIcon = { Icon(AppIcons.CalendarTodayFilled, null) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(AppTheme.spaceMedium))
                PauseRadioRow(stringResource(R.string.habitPauseUntilDate), selected = hasEnd) { hasEnd = true }
                if (hasEnd) {
                    NeoPickerField(
                        value = AppDateFormatUtils.formatShortDate(lastDay),
                        label = stringResource(R.string.habitPauseLastDay),
                        onClick = { picking = PauseDateField.LAST_DAY },
                        leadingIcon = { Icon(AppIcons.CalendarTodayFilled, null) },
                        errorText = if (endBeforeStart) stringResource(R.string.habitPauseEndBeforeStart) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 48.dp),
                    )
                }
                PauseRadioRow(stringResource(R.string.habitPauseUntilResumed), selected = !hasEnd) { hasEnd = false }
                Spacer(Modifier.size(AppTheme.spaceSmall))
                Text(
                    info,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            NeoButton(enabled = !endBeforeStart, onClick = { onSave(firstDay, lastDay.takeIf { hasEnd }) }) {
                Text(stringResource(if (isNew) R.string.habitPauseAction else R.string.commonLabelSave))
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
private fun PauseRadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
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

/** A borderless button with a tinted icon, for the Pause and Archive actions at the end of a page. */
@Composable
fun QuietActionButton(
    text: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NeoButton(
        onClick = onClick,
        modifier = modifier,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Icon(icon, null, tint = tint)
        Spacer(Modifier.width(AppTheme.spaceSmall))
        Text(text)
    }
}

/** Banner on a list page while everything of one kind is paused, with a Resume button. */
@Composable
fun PausedBanner(text: String, color: Color, onResume: () -> Unit, modifier: Modifier = Modifier) {
    NeoCard(modifier = modifier, borderColor = color) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = AppTheme.spaceLarge, end = AppTheme.spaceSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AppIcons.PauseFilled, null, tint = color)
            Spacer(Modifier.width(AppTheme.spaceMedium))
            Text(text, modifier = Modifier.weight(1f), fontWeight = AppTheme.fwBold)
            NeoTextButton(onClick = onResume, text = stringResource(R.string.habitPauseResume), color = color)
        }
    }
}

/**
 * Card at the top of a detail page that says why the item isn't due: paused, or for a recurring
 * task, ended. [onEdit] makes the card open the pause to change it; null when it can't be changed
 * here. [action] is the button at the end, such as Resume.
 */
@Composable
fun StateCard(
    headline: String,
    detail: String,
    color: Color,
    action: String,
    onAction: () -> Unit,
    onEdit: (() -> Unit)?,
    icon: ImageVector = AppIcons.PauseFilled,
) {
    NeoCard(modifier = Modifier.fillMaxWidth(), borderColor = color, onClick = onEdit) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppTheme.spaceLarge),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = color)
            Spacer(Modifier.width(AppTheme.spaceMedium))
            Column(modifier = Modifier.weight(1f)) {
                Text(headline, fontWeight = AppTheme.fwBold)
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            NeoTextButton(onClick = onAction, text = action, color = color)
        }
    }
}
