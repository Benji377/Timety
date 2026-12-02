package io.github.benji377.timety.ui.components.task

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.benji377.timety.data.model.task.Priority
import io.github.benji377.timety.data.model.task.TaskSize
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.forText
import io.github.benji377.timety.ui.utils.AppUtils
import io.github.benji377.timety.ui.utils.LocalDateFormatSettings
import io.github.benji377.timety.ui.utils.showsPriorityEffort
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import io.github.benji377.timety.util.task.Due

/**
 * A task tile's top-right corner: the due date, with the time on a second line when the task has
 * one. Both take [color], the tile's border color, so the overdue and due-today state reads here too.
 */
@Composable
internal fun TaskDueCorner(
    due: Due,
    color: Color,
    modifier: Modifier = Modifier,
    dateFormatCode: String = LocalDateFormatSettings.current.dateFormatCode,
    use24HourFormat: Boolean = LocalDateFormatSettings.current.use24HourFormat,
) {
    val textColor = color.forText()
    Column(modifier = modifier, horizontalAlignment = Alignment.End) {
        Text(
            text = AppDateFormatUtils.formatDate(due.at, dateFormatCode),
            fontSize = AppTheme.fsLabel,
            lineHeight = DUE_LINE_HEIGHT,
            fontWeight = AppTheme.fwBold,
            color = textColor,
        )
        if (due.hasTime) {
            Text(
                text = AppDateFormatUtils.formatTime(due.at, use24HourFormat),
                fontSize = AppTheme.fsLabel,
                lineHeight = DUE_LINE_HEIGHT,
                fontWeight = AppTheme.fwMedium,
                color = textColor,
            )
        }
    }
}

/**
 * Priority and effort as two outlined chips, each with the glyph and the label the task editor
 * uses for it, so the list reads the same as the details screen.
 */
@Composable
internal fun PriorityEffortChips(priority: Priority, size: TaskSize, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(AppTheme.spaceXSmall),
        verticalArrangement = Arrangement.spacedBy(AppTheme.spaceXSmall),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        val priorityColor = AppUtils.priorityColor(priority)
        OutlinedChip(borderColor = priorityColor) {
            AppUtils.PriorityIcon(priority = priority, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(2.dp))
            ChipLabel(stringResource(AppUtils.priorityLabel(priority)), priorityColor.forText())
        }
        val sizeColor = MaterialTheme.colorScheme.onSurfaceVariant
        OutlinedChip(borderColor = MaterialTheme.colorScheme.outline) {
            Text(
                text = AppUtils.getSizeEmoji(size),
                fontSize = AppTheme.fsLabel,
                fontWeight = AppTheme.fwBold,
                color = sizeColor,
            )
            Spacer(Modifier.width(4.dp))
            ChipLabel(stringResource(AppUtils.sizeLabel(size)), sizeColor)
        }
    }
}

/**
 * A tile's status line: the priority and effort chips when [showsPriorityEffort] allows them, and
 * the checklist progress when the task has subtasks. Next to the chips the progress is just its
 * count, as a bar would be squeezed to a stub there; alone it gets the full-width bar. Emits
 * nothing when neither applies.
 */
@Composable
internal fun TaskStatusLine(
    priority: Priority,
    size: TaskSize,
    subtasksCompleted: Int,
    subtasksTotal: Int,
    barColor: Color,
) {
    val showChips = showsPriorityEffort(priority, size)
    val hasSubtasks = subtasksTotal > 0
    if (!showChips && !hasSubtasks) return
    Spacer(Modifier.height(6.dp))
    if (!showChips) {
        SubtaskProgressRow(subtasksCompleted, subtasksTotal, barColor)
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        PriorityEffortChips(priority, size)
        if (hasSubtasks) {
            Spacer(Modifier.width(AppTheme.spaceMedium))
            SubtaskCount(subtasksCompleted, subtasksTotal)
        }
    }
}

@Composable
private fun OutlinedChip(borderColor: Color, content: @Composable () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .border(1.dp, borderColor, AppTheme.brSmall)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) { content() }
}

@Composable
private fun ChipLabel(text: String, color: Color) {
    Text(
        text = text,
        maxLines = 1,
        fontSize = AppTheme.fsLabel,
        fontWeight = AppTheme.fwMedium,
        color = color,
    )
}

private val DUE_LINE_HEIGHT = 16.sp
