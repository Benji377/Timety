package io.github.benji377.timety.ui.components.mood

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.ui.components.common.rememberFullHeightSheetState
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.forText
import io.github.benji377.timety.ui.utils.LocalDateFormatSettings
import io.github.benji377.timety.ui.utils.quantityString
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import io.github.benji377.timety.util.stats.MoodStats
import io.github.benji377.timety.ui.utils.LocalClock
import java.time.LocalDate
import java.time.ZoneId

/**
 * A day's mood: its average, each check-in with a remove button, and faces to rate it. Picking a
 * face also closes the sheet. With [everyAnswerCounts] a face always adds one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoodDaySheet(
    day: LocalDate,
    percent: Int?,
    checkIns: List<MoodCheckInEntity>,
    everyAnswerCounts: Boolean,
    onPick: (DayRating) -> Unit,
    onRemove: (MoodCheckInEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val clock = LocalClock.current
    val dfs = LocalDateFormatSettings.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberFullHeightSheetState()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = AppTheme.spaceLarge, end = AppTheme.spaceLarge, bottom = AppTheme.spaceXLarge),
            verticalArrangement = Arrangement.spacedBy(AppTheme.spaceMedium),
        ) {
            Text(
                text = if (day == LocalDate.now(clock)) {
                    stringResource(R.string.statsSectionToday)
                } else {
                    AppDateFormatUtils.formatDate(day, dfs.dateFormatCode)
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            if (percent != null) {
                DayAverage(percent, checkIns.size)
                HorizontalDivider()
                checkIns.forEach { CheckInRow(it, day, onRemove = { onRemove(it) }) }
                HorizontalDivider()
            } else {
                Text(stringResource(R.string.moodDayNotRated), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Rating again changes a day's only answer, unless every answer counts ([everyAnswerCounts]).
            val adds = checkIns.size > 1 || (everyAnswerCounts && checkIns.isNotEmpty())
            Text(
                stringResource(if (adds) R.string.moodAddCheckIn else R.string.moodRateDay),
                fontWeight = FontWeight.Bold,
            )
            MoodChoiceRow(
                selected = checkIns.singleOrNull()?.takeUnless { adds }?.let { DayRating.fromValue(it.rating) },
                onPick = {
                    onPick(it)
                    onDismiss()
                },
            )
        }
    }
}

@Composable
private fun DayAverage(percent: Int, checkInCount: Int) {
    val band = MoodStats.band(percent)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(band.icon, contentDescription = null, tint = band.color, modifier = Modifier.size(48.dp))
        Spacer(Modifier.width(AppTheme.spaceMedium))
        Column {
            Text(
                text = "$percent%",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = band.color.forText(),
            )
            Text(
                text = quantityString(R.plurals.moodCheckInCount, checkInCount, 0, checkInCount),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CheckInRow(checkIn: MoodCheckInEntity, day: LocalDate, onRemove: () -> Unit) {
    val mood = DayRating.fromValue(checkIn.rating) ?: return
    val dfs = LocalDateFormatSettings.current
    val loggedAt = checkIn.createdAt.atZone(ZoneId.systemDefault())
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            // A day rated afterwards has no time of its own to show.
            text = if (loggedAt.toLocalDate() == day) {
                AppDateFormatUtils.formatTime(loggedAt.toLocalTime(), dfs.use24HourFormat)
            } else {
                "-"
            },
            modifier = Modifier.width(72.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Icon(mood.icon, contentDescription = null, tint = mood.color)
        Spacer(Modifier.width(AppTheme.spaceSmall))
        Text(stringResource(mood.labelRes), modifier = Modifier.weight(1f))
        IconButton(onClick = onRemove) {
            Icon(
                AppIcons.Delete,
                contentDescription = stringResource(R.string.commonLabelRemove),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
