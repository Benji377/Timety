package io.github.benji377.timety.ui.screens.task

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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.pause.DayPause
import io.github.benji377.timety.data.model.task.RecurringPauseEntity
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.ui.components.common.NeoListTile
import io.github.benji377.timety.ui.components.common.QuietActionButton
import io.github.benji377.timety.ui.components.common.StateCard
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.TaskColor
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import io.github.benji377.timety.util.pause.Pauses
import java.time.LocalDate
import java.time.ZoneId

private fun shortDate(date: LocalDate) = AppDateFormatUtils.formatShortDate(date)

/**
 * The card at the top of a recurring task's page: archived by the user, ended (archived by
 * itself), paused by itself, or paused with every recurring task. Nothing shows while it repeats
 * as usual. [pauses] may be every recurring task pause.
 */
@Composable
internal fun RecurringStateCard(
    task: RecurringTaskEntity,
    pauses: List<RecurringPauseEntity>,
    today: LocalDate,
    zone: ZoneId,
    onRestore: () -> Unit,
    onEditPause: (RecurringPauseEntity) -> Unit,
    onEndPause: (RecurringPauseEntity) -> Unit,
) {
    val archivedAt = task.archivedAt
    val end = task.endDay
    val own = Pauses.currentOrNext(pauses, task.id, today)
    val all = Pauses.currentOrNext(pauses, null, today)?.takeIf { it.covers(today) }
    when {
        archivedAt != null -> StateCard(
            headline = stringResource(R.string.archivedOnHeadline, shortDate(archivedAt.atZone(zone).toLocalDate())),
            detail = stringResource(R.string.archivedDetail),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            action = stringResource(R.string.archiveRestore),
            onAction = onRestore,
            onEdit = null,
            icon = AppIcons.Archive,
        )

        end != null && task.isEnded(zone) -> StateCard(
            headline = stringResource(R.string.recurringTaskEndedHeadline, shortDate(end)),
            detail = stringResource(R.string.recurringTaskEndedDetail),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            action = stringResource(R.string.archiveRestore),
            onAction = onRestore,
            onEdit = null,
            icon = AppIcons.FlagFilled,
        )

        own != null -> {
            val starts = own.firstDay.isAfter(today)
            StateCard(
                headline = if (starts) {
                    stringResource(R.string.pausedStartsOn, shortDate(own.firstDay))
                } else {
                    stringResource(R.string.pausedHeadline)
                },
                detail = backText(own),
                color = TaskColor,
                action = stringResource(if (starts) R.string.commonLabelCancel else R.string.pauseResume),
                onAction = { onEndPause(own) },
                onEdit = { onEditPause(own) },
            )
        }

        all != null -> StateCard(
            headline = stringResource(R.string.recurringTaskPausedAllHeadline),
            detail = backText(all),
            color = TaskColor,
            action = stringResource(R.string.pauseResume),
            onAction = { onEndPause(all) },
            onEdit = null,
        )
    }
}

/** "Back on Jan 8", or "Until you resume it" for a pause without an end. */
@Composable
@ReadOnlyComposable
private fun backText(pause: DayPause<*>): String =
    pause.lastDay?.let { stringResource(R.string.pausedBackOn, shortDate(it.plusDays(1))) }
        ?: stringResource(R.string.pausedNoEnd)

/** "All recurring tasks paused until Jan 3", for a pause of every recurring task, running or to come. */
@Composable
@ReadOnlyComposable
internal fun allRecurringPausedText(pause: RecurringPauseEntity, today: LocalDate): String = when {
    pause.firstDay.isAfter(today) -> stringResource(R.string.recurringTaskPausedAllStartsOn, shortDate(pause.firstDay))
    pause.lastDay != null -> stringResource(R.string.recurringTaskPausedAllUntil, shortDate(pause.lastDay))
    else -> stringResource(R.string.recurringTaskPausedAllNoEndDate)
}

/**
 * "Pause" and "Archive" side by side at the end of a page. [onPause] is null when it is already
 * paused, which leaves Archive alone.
 */
@Composable
internal fun PauseArchiveRow(color: Color, onPause: (() -> Unit)?, onArchive: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppTheme.spaceSmall)) {
        if (onPause != null) QuietActionButton(
            text = stringResource(R.string.pauseAction),
            icon = AppIcons.PauseFilled,
            tint = color,
            onClick = onPause,
            modifier = Modifier.weight(1f),
        )
        QuietActionButton(
            text = stringResource(R.string.archiveAction),
            icon = AppIcons.Archive,
            tint = color,
            onClick = onArchive,
            modifier = Modifier.weight(1f),
        )
    }
}

/** A row in a Paused or Archived section: no quick actions, a tap opens it. */
@Composable
internal fun QuietRecurringRow(
    title: String,
    icon: ImageVector,
    trailing: String,
    onTap: () -> Unit,
    color: Color = TaskColor,
    horizontalPadding: Dp = AppTheme.spaceSmall,
) {
    NeoListTile(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = AppTheme.spaceXSmall),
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
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(AppTheme.spaceMedium))
            Text(
                title,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = AppTheme.fwBold,
            )
            Text(
                trailing,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
