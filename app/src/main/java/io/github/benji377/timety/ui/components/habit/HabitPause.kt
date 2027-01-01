package io.github.benji377.timety.ui.components.habit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.habit.HabitPauseEntity
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.ui.components.common.NeoListTile
import io.github.benji377.timety.ui.components.common.PauseDatesDialog
import io.github.benji377.timety.ui.components.common.PausedBanner
import io.github.benji377.timety.ui.components.common.StateCard
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.HabitColor
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import java.time.LocalDate
import java.util.UUID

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
    PauseDatesDialog(
        title = stringResource(if (habitId == null) R.string.habitPauseAllTitle else R.string.habitPauseTitle),
        info = stringResource(R.string.habitPauseInfo),
        today = today,
        initialFirstDay = initial?.firstDay,
        initialLastDay = initial?.lastDay,
        onSave = { firstDay, lastDay ->
            onSave(
                HabitPauseEntity(
                    id = initial?.id ?: UUID.randomUUID().toString(),
                    habitId = habitId,
                    firstDay = firstDay,
                    lastDay = lastDay,
                )
            )
        },
        onDismiss = onDismiss,
    )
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
    PausedBanner(text = allPausedText(pause, today), color = HabitColor, onResume = onResume, modifier = modifier)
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
    StateCard(
        headline = headline,
        detail = detail,
        color = HabitColor,
        action = stringResource(if (starts) R.string.commonLabelCancel else R.string.habitPauseResume),
        onAction = onResume,
        onEdit = onEdit,
    )
}

/** A row in the Habits tab's Paused section: no check-in, a tap opens the habit. */
@Composable
fun PausedHabitRow(hwc: HabitWithCompletions, pause: HabitPauseEntity, onTap: () -> Unit) {
    val color = Color(hwc.habit.colorValue)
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
