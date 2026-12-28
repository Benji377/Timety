package io.github.benji377.timety.ui.prototype

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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

// UI mockup for #336: pauses live in memory only and reset when the app restarts. Delete this file
// and its call sites once the real feature replaces it.

/** One pause: [from] and [until] are both paused days; no [until] means until resumed. */
data class MockPause(val from: LocalDate, val until: LocalDate?) {
    fun covers(date: LocalDate) = !date.isBefore(from) && (until == null || !date.isAfter(until))
}

/** In-memory pauses for the mockup, seeded for the sample habits. */
object PauseMockup {
    val habitPauses = mutableStateMapOf(
        "mock-stretch" to MockPause(LocalDate.of(2026, 12, 21), LocalDate.of(2027, 1, 3)),
        "mock-garden" to MockPause(LocalDate.of(2026, 10, 1), null),
    )
    var allPaused by mutableStateOf<MockPause?>(null)

    fun globalOn(date: LocalDate): MockPause? = allPaused?.takeIf { it.covers(date) }

    fun pauseOn(habitId: String, date: LocalDate): MockPause? =
        globalOn(date) ?: habitPauses[habitId]?.takeIf { it.covers(date) }

    /** The habit's own pause that is running or still to come. */
    fun ownPauseFrom(habitId: String, date: LocalDate): MockPause? =
        habitPauses[habitId]?.takeIf { it.until == null || !it.until.isBefore(date) }
}

private fun shortDate(date: LocalDate) = AppDateFormatUtils.formatShortDate(date)

/** "until 3 Jan", or "with no end date". */
fun pauseUntilText(pause: MockPause): String = pause.until?.let { "until ${shortDate(it)}" } ?: "with no end date"

/** Pop-up to start a pause: from a day (past allowed), until a date or until resumed. */
@Composable
fun PauseDialog(title: String, today: LocalDate, onPause: (MockPause) -> Unit, onDismiss: () -> Unit) {
    var from by remember { mutableStateOf(today) }
    var untilDate by remember { mutableStateOf(today.plusDays(6)) }
    var hasEnd by remember { mutableStateOf(true) }
    var picking by remember { mutableStateOf<String?>(null) }
    val endBeforeStart = hasEnd && untilDate.isBefore(from)

    NeoAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                NeoPickerField(
                    value = if (from == today) "Today" else shortDate(from),
                    label = "From",
                    onClick = { picking = "from" },
                    leadingIcon = { Icon(AppIcons.CalendarTodayFilled, null) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(AppTheme.spaceMedium))
                RadioRow("Until a date", selected = hasEnd) { hasEnd = true }
                if (hasEnd) {
                    NeoPickerField(
                        value = shortDate(untilDate),
                        label = "Last paused day",
                        onClick = { picking = "until" },
                        leadingIcon = { Icon(AppIcons.CalendarTodayFilled, null) },
                        errorText = if (endBeforeStart) "Can't end before it starts" else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 48.dp),
                    )
                }
                RadioRow("Until I resume it", selected = !hasEnd) { hasEnd = false }
                Spacer(Modifier.size(AppTheme.spaceSmall))
                Text(
                    "Paused days don't count as missed, so streaks are kept. No reminders while paused.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            NeoButton(
                enabled = !endBeforeStart,
                onClick = { onPause(MockPause(from, untilDate.takeIf { hasEnd })) },
            ) { Text("Pause") }
        },
        dismissButton = { NeoTextButton(onClick = onDismiss, text = "Cancel") },
    )

    when (picking) {
        "from" -> NeoDatePickerDialog(
            initialDate = from,
            onConfirm = { from = it; picking = null },
            onDismiss = { picking = null },
        )
        "until" -> NeoDatePickerDialog(
            initialDate = untilDate,
            onConfirm = { untilDate = it; picking = null },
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

/** Banner on Home and the Habits tab while all habits are paused. */
@Composable
fun AllPausedBanner(pause: MockPause, onResume: () -> Unit, modifier: Modifier = Modifier) {
    NeoCard(modifier = modifier, borderColor = HabitColor) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = AppTheme.spaceLarge, end = AppTheme.spaceSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AppIcons.PauseFilled, null, tint = HabitColor)
            Spacer(Modifier.width(AppTheme.spaceMedium))
            Text(
                "All habits paused " + pauseUntilText(pause),
                modifier = Modifier.weight(1f),
                fontWeight = AppTheme.fwBold,
            )
            NeoTextButton(onClick = onResume, text = "Resume", color = HabitColor)
        }
    }
}

/** Card at the top of a paused habit's page. */
@Composable
fun HabitPausedCard(pause: MockPause, isGlobal: Boolean, today: LocalDate, onResume: () -> Unit) {
    val starts = pause.from.isAfter(today)
    val headline = when {
        isGlobal -> "All habits are paused"
        starts -> "Pause starts on ${shortDate(pause.from)}"
        else -> "Paused"
    }
    val detail = when {
        pause.until != null -> "Back on ${shortDate(pause.until.plusDays(1))}. Paused days don't count as missed."
        else -> "Until you resume it. Paused days don't count as missed."
    }
    NeoCard(modifier = Modifier.fillMaxWidth(), borderColor = HabitColor) {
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
            NeoTextButton(onClick = onResume, text = if (starts) "Cancel" else "Resume", color = HabitColor)
        }
    }
}

/** "Pause habit" button under Scheduling in view mode. */
@Composable
fun PauseHabitButton(onClick: () -> Unit) {
    NeoButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Icon(AppIcons.PauseFilled, null, tint = HabitColor)
        Spacer(Modifier.width(AppTheme.spaceSmall))
        Text("Pause habit")
    }
}

/** A compact row in the Habits tab's Paused section: no check-in, tap opens the habit. */
@Composable
fun PausedHabitRow(hwc: HabitWithCompletions, pause: MockPause, onTap: () -> Unit) {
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
                pause.until?.let { "until ${shortDate(it)}" } ?: "No end date",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
