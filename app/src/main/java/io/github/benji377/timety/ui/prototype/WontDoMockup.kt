package io.github.benji377.timety.ui.prototype

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.benji377.timety.R
import io.github.benji377.timety.ui.components.common.NeoButton
import io.github.benji377.timety.ui.components.common.NeoCard
import io.github.benji377.timety.ui.components.common.NeoDialog
import io.github.benji377.timety.ui.components.common.NeoTextButton
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.ErrorColor
import io.github.benji377.timety.ui.theme.TaskColor
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// UI mockup for #337: "Won't do" lives in memory only and resets when the app restarts. Delete this
// file and its call sites once the real task status replaces it.

/** Tasks closed as "Won't do", by task ID, with the time they were closed. */
object WontDoMockup {
    val closed = mutableStateMapOf<String, Instant>()

    fun isWontDo(taskId: String) = taskId in closed

    fun close(taskId: String, at: Instant) {
        closed[taskId] = at
    }

    fun reopen(taskId: String) {
        closed.remove(taskId)
    }

    /** How many tasks were closed as "Won't do" on a day in [range]. */
    fun countIn(range: ClosedRange<LocalDate>, zone: ZoneId): Int =
        closed.values.count { it.atZone(zone).toLocalDate() in range }
}

/** The muted mark that replaces a task's checkbox once it's closed as "Won't do"; a tap reopens it. */
@Composable
fun WontDoMark(onReopen: () -> Unit) {
    IconButton(onClick = onReopen) {
        Icon(
            AppIcons.DoNotDisturbOnFilled,
            contentDescription = "Reopen",
            tint = MaterialTheme.colorScheme.outline,
        )
    }
}

/** Small "Won't do" label under a task's title in the Done section. */
@Composable
fun WontDoLabel() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            AppIcons.DoNotDisturbOnFilled,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            "Won't do",
            fontSize = AppTheme.fsLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = AppTheme.fwMedium,
        )
    }
}

/** Card at the top of a task's page once it's closed as "Won't do", with a way back. */
@Composable
fun WontDoCard(closedAt: Instant, onReopen: () -> Unit) {
    val day = AppDateFormatUtils.formatShortDate(closedAt.atZone(ZoneId.systemDefault()).toLocalDate())
    NeoCard(modifier = Modifier.fillMaxWidth(), borderColor = MaterialTheme.colorScheme.outline) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppTheme.spaceLarge),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AppIcons.DoNotDisturbOnFilled, null, tint = MaterialTheme.colorScheme.outline)
            Spacer(Modifier.width(AppTheme.spaceMedium))
            Column(modifier = Modifier.weight(1f)) {
                Text("Won't do", fontWeight = AppTheme.fwBold)
                Text(
                    "Closed on $day",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            NeoTextButton(onClick = onReopen, text = "Reopen", color = TaskColor)
        }
    }
}

/** "Won't do" button at the end of an open task's page, styled like "Pause habit". */
@Composable
fun WontDoButton(onClick: () -> Unit) {
    NeoButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Icon(AppIcons.DoNotDisturbOnFilled, null, tint = TaskColor)
        Spacer(Modifier.width(AppTheme.spaceSmall))
        Text("Won't do")
    }
}

/**
 * The task page's delete pop-up. While the task is open it also offers "Won't do instead", which
 * keeps the record, as a full-width button above Cancel and Delete; three buttons in a row don't fit.
 */
@Composable
fun DeleteTaskDialog(
    offerWontDo: Boolean,
    onWontDo: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    NeoDialog(onDismissRequest = onDismiss) {
        Text(stringResource(R.string.taskDeleteTitle), fontSize = AppTheme.fsHeadingSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(AppTheme.spaceMedium))
        Text(
            stringResource(R.string.taskDeleteContent),
            fontSize = AppTheme.fsBodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(AppTheme.spaceLarge))
        if (offerWontDo) {
            NeoButton(
                onClick = onWontDo,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Icon(AppIcons.DoNotDisturbOnFilled, null, tint = TaskColor)
                Spacer(Modifier.width(AppTheme.spaceSmall))
                Text("Won't do instead")
            }
            Spacer(Modifier.height(AppTheme.spaceMedium))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            NeoTextButton(onClick = onDismiss, text = stringResource(R.string.commonLabelCancel))
            Spacer(Modifier.width(AppTheme.spaceSmall))
            NeoButton(
                onClick = onDelete,
                colors = ButtonDefaults.buttonColors(containerColor = ErrorColor, contentColor = Color.White),
            ) {
                Text(stringResource(R.string.commonLabelDelete))
            }
        }
    }
}

/** "Won't do: 4" under the task stats chart; hidden when there are none. */
@Composable
fun WontDoStatsLine(count: Int) {
    if (count == 0) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            AppIcons.DoNotDisturbOnFilled,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(AppTheme.spaceSmall))
        Text(
            "Won't do: $count",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
