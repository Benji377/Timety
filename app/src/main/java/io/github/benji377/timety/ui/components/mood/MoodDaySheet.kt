package io.github.benji377.timety.ui.components.mood

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.benji377.timety.R
import io.github.benji377.timety.ui.components.common.rememberFullHeightSheetState
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.utils.LocalDateFormatSettings
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import java.time.LocalDate
import java.time.LocalTime

/** A day's mood: its average, each check-in with a remove button, and faces to add one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoodDaySheet(
    day: LocalDate,
    initial: List<MoodCheckIn>,
    onDismiss: () -> Unit,
) {
    val dfs = LocalDateFormatSettings.current
    // UI preview: edits only live in the open sheet.
    val checkIns = remember(day) { mutableStateListOf<MoodCheckIn>().apply { addAll(initial) } }
    val percent = moodPercent(checkIns)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberFullHeightSheetState()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = AppTheme.spaceLarge, end = AppTheme.spaceLarge, bottom = AppTheme.spaceXLarge),
            verticalArrangement = Arrangement.spacedBy(AppTheme.spaceMedium),
        ) {
            Text(
                text = if (day == LocalDate.now()) "Today" else AppDateFormatUtils.formatDate(day, dfs.dateFormatCode),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            if (percent != null) {
                val band = moodBand(percent)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(band.icon, contentDescription = null, tint = band.color, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.width(AppTheme.spaceMedium))
                    Column {
                        Text(
                            text = "$percent%",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = band.color,
                        )
                        Text(
                            text = "Average of ${checkIns.size} check-in${if (checkIns.size == 1) "" else "s"}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider()
                checkIns.sortedBy { it.time }.forEach { checkIn ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = AppDateFormatUtils.formatTime(checkIn.time, dfs.use24HourFormat),
                            modifier = Modifier.width(72.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(checkIn.mood.icon, contentDescription = null, tint = checkIn.mood.color)
                        Spacer(Modifier.width(AppTheme.spaceSmall))
                        Text(stringResource(checkIn.mood.labelRes), modifier = Modifier.weight(1f))
                        IconButton(onClick = { checkIns.remove(checkIn) }) {
                            Icon(
                                Icons.Outlined.Delete,
                                contentDescription = stringResource(R.string.commonLabelRemove),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                HorizontalDivider()
            } else {
                Text(stringResource(R.string.moodDayNotRated), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("Add a check-in", fontWeight = FontWeight.Bold)
            MoodChoiceRow(
                selected = null,
                onPick = { checkIns.add(MoodCheckIn(LocalTime.now().withSecond(0).withNano(0), it)) },
            )
        }
    }
}
