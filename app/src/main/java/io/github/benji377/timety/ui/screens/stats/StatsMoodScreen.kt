package io.github.benji377.timety.ui.screens.stats

import androidx.compose.foundation.layout.Arrangement
import io.github.benji377.timety.ui.components.mood.icon
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.benji377.timety.ui.components.mood.MoodCalendar
import io.github.benji377.timety.ui.components.mood.MoodDaySheet
import io.github.benji377.timety.ui.components.mood.MoodDistributionBar
import io.github.benji377.timety.ui.components.mood.MoodPreview
import io.github.benji377.timety.ui.components.mood.MoodsWorstFirst
import io.github.benji377.timety.ui.components.mood.color
import io.github.benji377.timety.ui.components.mood.labelRes
import io.github.benji377.timety.ui.components.mood.moodBand
import io.github.benji377.timety.ui.components.stats.BreakdownBar
import io.github.benji377.timety.ui.components.stats.SectionHeader
import io.github.benji377.timety.ui.components.stats.StatsTotal
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import java.time.LocalDate

/** Mood stats page: the month's average, its calendar, mood comparisons and the all-time split. */
@Composable
fun StatsMoodScreen() {
    val today = remember { LocalDate.now() }
    // UI preview: generated check-ins instead of stored ones.
    val checkIns = remember(today) { MoodPreview.checkIns(today) }
    val percents = remember(checkIns) { MoodPreview.percents(checkIns) }
    var month by remember { mutableStateOf(today.withDayOfMonth(1)) }
    var sheetDay by remember { mutableStateOf<LocalDate?>(null) }

    sheetDay?.let { day ->
        MoodDaySheet(day = day, initial = checkIns[day].orEmpty(), onDismiss = { sheetDay = null })
    }

    val monthPercents = percents.filterKeys { it.year == month.year && it.month == month.month }.values
    val monthAverage = monthPercents.takeIf { it.isNotEmpty() }?.average()?.toInt()
    val previousMonth = month.minusMonths(1)
    val previousAverage = percents
        .filterKeys { it.year == previousMonth.year && it.month == previousMonth.month }
        .values.takeIf { it.isNotEmpty() }?.average()?.toInt()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AppTheme.spaceLarge),
        verticalArrangement = Arrangement.spacedBy(AppTheme.space2XLarge),
    ) {
        item(key = "total") {
            Column {
                SectionHeader("Average mood")
                Spacer(Modifier.height(AppTheme.spaceSmall))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val band = monthAverage?.let(::moodBand)
                    if (band != null) {
                        Icon(band.icon, contentDescription = null, tint = band.color, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.width(AppTheme.spaceMedium))
                    }
                    StatsTotal(
                        value = monthAverage?.let { "$it%" } ?: "-",
                        caption = "${monthPercents.size} rated days this month",
                        comparison = if (monthAverage != null && previousAverage != null) {
                            "${previousAverage}% the month before"
                        } else {
                            null
                        },
                    )
                }
                Spacer(Modifier.height(AppTheme.spaceLarge))
                MoodCalendar(
                    month = month,
                    today = today,
                    percents = percents,
                    onMonthChange = { month = it },
                    onDayClick = { sheetDay = it },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        item(key = "focus") {
            Column {
                SectionHeader("Focus by mood", "Average focus time on rated days")
                Spacer(Modifier.height(AppTheme.spaceLarge))
                val max = MoodPreview.focusByMood.values.max().coerceAtLeast(1).toFloat()
                MoodsWorstFirst.forEach { mood ->
                    MoodPreview.focusByMood[mood]?.let { minutes ->
                        BreakdownBar(
                            label = stringResource(mood.labelRes),
                            color = mood.color,
                            value = AppDateFormatUtils.formatMinutesCompact(minutes),
                            fraction = minutes / max,
                        )
                    }
                }
            }
        }
        item(key = "tasks") {
            Column {
                SectionHeader("Tasks by mood", "Average tasks done on rated days")
                Spacer(Modifier.height(AppTheme.spaceLarge))
                val max = MoodPreview.tasksByMood.values.max().coerceAtLeast(1f)
                MoodsWorstFirst.forEach { mood ->
                    MoodPreview.tasksByMood[mood]?.let { tasks ->
                        BreakdownBar(
                            label = stringResource(mood.labelRes),
                            color = mood.color,
                            value = "%.1f".format(tasks),
                            fraction = tasks / max,
                        )
                    }
                }
            }
        }
        item(key = "split") {
            MoodDistributionBar(moods = percents.values.map(::moodBand))
        }
    }
}
