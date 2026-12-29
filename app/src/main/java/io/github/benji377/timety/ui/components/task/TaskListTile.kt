package io.github.benji377.timety.ui.components.task

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.tag.TagEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.ui.components.common.NeoListTile
import io.github.benji377.timety.ui.components.common.NeoProgressBar
import io.github.benji377.timety.ui.components.common.PinnedMarker
import io.github.benji377.timety.ui.components.common.SwipeToDeleteBox
import io.github.benji377.timety.ui.components.common.TagChips
import io.github.benji377.timety.ui.prototype.WontDoLabel
import io.github.benji377.timety.ui.prototype.WontDoMark
import io.github.benji377.timety.ui.prototype.WontDoMockup
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.ErrorColor
import io.github.benji377.timety.ui.theme.SuccessColor
import io.github.benji377.timety.ui.theme.TaskColor
import io.github.benji377.timety.ui.theme.WarningColor
import io.github.benji377.timety.ui.utils.LocalClock
import io.github.benji377.timety.ui.utils.LocalDateFormatSettings
import io.github.benji377.timety.util.task.due
import java.time.LocalDate

/**
 * Card row for a single task: checkbox, title/description, optional subtask progress, priority and
 * effort chips and tags, with the due date and time in the top-right corner. Border color reflects
 * completion, overdue, and due-today state. When [enableDismissible] and [onDelete] are set,
 * swiping end-to-start asks for confirmation before deleting.
 */
@Composable
fun TaskListTile(
    task: TaskEntity,
    onToggleCompleted: () -> Unit,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    onDelete: (() -> Unit)? = null,
    isOverdue: Boolean = false,
    enableDismissible: Boolean = true,
    showDescription: Boolean = true,
    subtasksCompleted: Int = 0,
    subtasksTotal: Int = 0,
    tags: List<TagEntity> = emptyList(),
    use24HourFormat: Boolean = LocalDateFormatSettings.current.use24HourFormat,
    dateFormatCode: String = LocalDateFormatSettings.current.dateFormatCode,
    margin: PaddingValues = AppTheme.listTileScreenMargin,
) {
    // Mockup for #337: a "Won't do" task is muted, with a mark in place of the checkbox.
    val isWontDo = WontDoMockup.isWontDo(task.id)
    val borderColor = if (isWontDo) {
        MaterialTheme.colorScheme.outline
    } else {
        getBorderColor(task, isOverdue, LocalDate.now(LocalClock.current))
    }
    val isClosed = task.isCompleted || isWontDo

    val card = @Composable {
        NeoListTile(
            modifier = Modifier
                .fillMaxWidth()
                .padding(margin)
                .clickable { onTap() },
            borderColor = borderColor,
        ) {
            // Custom row instead of ListItem: M3 ListItem top-aligns leading/trailing
            // content on three-line items, whereas the custom ListTile keeps them
            // vertically centered.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AppTheme.spaceLarge, vertical = AppTheme.spaceSmall),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isWontDo) WontDoMark(onReopen = { WontDoMockup.reopen(task.id) }) else Checkbox(
                    checked = task.isCompleted,
                    onCheckedChange = { onToggleCompleted() },
                    // Material3's Checkbox takes no content description, so the title is set here.
                    modifier = Modifier.semantics { contentDescription = task.title },
                    colors = CheckboxDefaults.colors(
                        checkedColor = SuccessColor,
                        uncheckedColor = TaskColor,
                        checkmarkColor = Color.White,
                    ),
                )
                Spacer(Modifier.width(AppTheme.spaceSmall))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                textDecoration = if (task.isCompleted) TextDecoration.LineThrough else null,
                                color = if (isClosed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                fontWeight = AppTheme.fwBold,
                            ),
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (task.pinnedAt != null) PinnedMarker()
                    }
                    if (isWontDo) WontDoLabel()
                    if (showDescription && task.description.isNotEmpty()) {
                        Text(
                            text = task.description,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontSize = AppTheme.fsLabel,
                        )
                    }

                    TaskStatusLine(
                        priority = task.priority,
                        size = task.size,
                        subtasksCompleted = subtasksCompleted,
                        subtasksTotal = subtasksTotal,
                        barColor = if (task.isCompleted && !isWontDo) SuccessColor else borderColor,
                    )

                    if (tags.isNotEmpty()) {
                        Spacer(Modifier.height(AppTheme.spaceXSmall))
                        TagChips(tags)
                    }
                }
                val due = task.due
                if (due != null) {
                    Spacer(Modifier.width(AppTheme.spaceMedium))
                    TaskDueCorner(
                        due = due,
                        color = borderColor,
                        dateFormatCode = dateFormatCode,
                        use24HourFormat = use24HourFormat,
                        modifier = Modifier
                            .align(Alignment.Top)
                            .padding(top = AppTheme.spaceXSmall),
                    )
                }
            }
        }
    }

    if (!enableDismissible || onDelete == null) {
        Box(modifier = modifier) { card() }
        return
    }

    SwipeToDeleteBox(
        dialogTitle = stringResource(R.string.taskDeleteTitle),
        dialogContent = stringResource(R.string.taskDeleteContent),
        confirmLabel = stringResource(R.string.commonLabelDelete),
        onDelete = onDelete,
        modifier = modifier,
        margin = margin,
    ) {
        card()
    }
}

/** A tile's checklist progress: "2/5" and a thin bar; [total] must be above zero. */
@Composable
internal fun SubtaskProgressRow(completed: Int, total: Int, barColor: Color, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        SubtaskCount(completed, total)
        Spacer(Modifier.width(8.dp))
        NeoProgressBar(
            progress = { completed.toFloat() / total.toFloat() },
            modifier = Modifier
                .weight(1f)
                .height(4.dp),
            color = barColor,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
    }
}

/** The checklist icon and "2/5", in the muted label style of a tile's secondary details. */
@Composable
internal fun SubtaskCount(completed: Int, total: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = AppIcons.Checklist,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "$completed/$total",
            fontSize = AppTheme.fsLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = AppTheme.fwMedium,
        )
    }
}

private fun getBorderColor(task: TaskEntity, isOverdue: Boolean, today: LocalDate): Color {
    if (task.isCompleted) return SuccessColor
    if (isOverdue) return ErrorColor
    return if (task.due?.date() == today) WarningColor else TaskColor
}
