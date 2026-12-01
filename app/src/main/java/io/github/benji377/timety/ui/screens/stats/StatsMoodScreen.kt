package io.github.benji377.timety.ui.screens.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.ui.components.mood.MoodCalendar
import io.github.benji377.timety.ui.components.mood.MoodDaySheet
import io.github.benji377.timety.ui.components.mood.MoodDistributionBar
import io.github.benji377.timety.ui.components.mood.MoodsWorstFirst
import io.github.benji377.timety.ui.components.mood.color
import io.github.benji377.timety.ui.components.mood.icon
import io.github.benji377.timety.ui.components.mood.labelRes
import io.github.benji377.timety.ui.components.stats.BreakdownBar
import io.github.benji377.timety.ui.components.stats.SectionHeader
import io.github.benji377.timety.ui.components.stats.StatsEmptyState
import io.github.benji377.timety.ui.components.stats.StatsTotal
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.utils.quantityString
import io.github.benji377.timety.ui.utils.rememberToday
import io.github.benji377.timety.ui.viewmodel.AppViewModelProvider
import io.github.benji377.timety.ui.viewmodel.FocusViewModel
import io.github.benji377.timety.ui.viewmodel.MoodViewModel
import io.github.benji377.timety.ui.viewmodel.activityScopedViewModel
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import io.github.benji377.timety.util.datetime.AppDateUtils
import io.github.benji377.timety.util.stats.FocusPatterns
import io.github.benji377.timety.util.stats.FocusSessionDayStats
import io.github.benji377.timety.util.stats.MoodStats
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * How the user felt: the month's average and calendar, focus time by mood, and the all-time split.
 * Tapping a day opens its check-ins.
 */
@Composable
fun StatsMoodScreen(
    moodViewModel: MoodViewModel = viewModel(factory = AppViewModelProvider.Factory),
    focusViewModel: FocusViewModel = activityScopedViewModel(),
) {
    val loadedPercents by moodViewModel.percentByDay.collectAsState()
    val checkInsByDay by moodViewModel.checkInsByDay.collectAsState()
    val moodSchedule by moodViewModel.schedule.collectAsState()
    val sessions by focusViewModel.allSessions.collectAsState()
    val today by rememberToday()
    var month by rememberSaveable { mutableStateOf(today.withDayOfMonth(1)) }
    var sheetDay by rememberSaveable { mutableStateOf<LocalDate?>(null) }

    val percents = loadedPercents ?: return
    // Before the empty check, so removing the last check-in doesn't close the sheet.
    sheetDay?.let { day ->
        MoodDaySheet(
            day = day,
            percent = percents[day],
            checkIns = checkInsByDay?.get(AppDateUtils.dayKey(day)).orEmpty(),
            isPeriodic = moodSchedule?.frequency?.isPeriodic == true,
            onPick = { moodViewModel.log(day, it) },
            onRemove = { moodViewModel.remove(it) },
            onDismiss = { sheetDay = null },
        )
    }
    if (percents.isEmpty()) {
        StatsEmptyState(stringResource(R.string.moodEmpty))
        return
    }

    val window = remember(today) { FocusPatterns.window(today) }
    val bands = remember(percents) { percents.mapValues { MoodStats.band(it.value) } }
    val focusByMood = remember(bands, sessions, window) {
        val minutesByDay = FocusSessionDayStats.minutesByDay(sessions, ZoneId.systemDefault())
        FocusPatterns.focusByMood(bands, minutesByDay, window)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AppTheme.spaceLarge),
        verticalArrangement = Arrangement.spacedBy(AppTheme.space2XLarge),
    ) {
        item(key = "month") {
            Column {
                MonthAverage(percents, month)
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
        if (focusByMood != null) {
            item(key = "focus") {
                FocusByMood(focusByMood, ratedDays = bands.keys.count { it in window })
            }
        }
        item(key = "split") { MoodDistributionBar(moods = bands.values) }
    }
}

@Composable
private fun MonthAverage(percents: Map<LocalDate, Int>, month: LocalDate) {
    fun percentsIn(wanted: YearMonth) = percents.filterKeys { YearMonth.from(it) == wanted }.values
    val shown = percentsIn(YearMonth.from(month))
    val average = MoodStats.average(shown)
    val previous = MoodStats.average(percentsIn(YearMonth.from(month).minusMonths(1)))
    SectionHeader(stringResource(R.string.moodAverageTitle))
    Spacer(Modifier.height(AppTheme.spaceSmall))
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (average != null) {
            val band = MoodStats.band(average)
            Icon(band.icon, contentDescription = null, tint = band.color, modifier = Modifier.size(48.dp))
            Spacer(Modifier.width(AppTheme.spaceMedium))
        }
        StatsTotal(
            value = average?.let { "$it%" } ?: "-",
            caption = quantityString(R.plurals.moodRatedDays, shown.size, 0, shown.size),
            comparison = previous?.let { stringResource(R.string.moodPreviousMonth, it) },
        )
    }
}

@Composable
private fun FocusByMood(minutes: Map<DayRating, Int>, ratedDays: Int) {
    Column {
        SectionHeader(
            stringResource(R.string.statsPatternsByMood),
            stringResource(R.string.statsPatternsByMoodHint, ratedDays),
        )
        Spacer(Modifier.height(AppTheme.spaceLarge))
        val max = minutes.values.max().coerceAtLeast(1).toFloat()
        MoodsWorstFirst.forEach { mood ->
            minutes[mood]?.let {
                BreakdownBar(
                    label = stringResource(mood.labelRes),
                    color = mood.color,
                    value = AppDateFormatUtils.formatMinutesCompact(it),
                    fraction = it / max,
                )
            }
        }
    }
}
