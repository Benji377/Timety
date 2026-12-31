package io.github.benji377.timety.ui.screens.stats

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitPauseEntity
import io.github.benji377.timety.data.model.habit.HabitSchedule
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.data.model.habit.schedule
import io.github.benji377.timety.ui.components.common.NeoProgressBar
import io.github.benji377.timety.ui.components.stats.PeriodBar
import io.github.benji377.timety.ui.components.stats.PeriodBarChart
import io.github.benji377.timety.ui.components.stats.SectionHeader
import io.github.benji377.timety.ui.components.stats.StatsEmptyState
import io.github.benji377.timety.ui.components.stats.StatsNavRow
import io.github.benji377.timety.ui.components.stats.StatsPeriodPage
import io.github.benji377.timety.ui.components.stats.StatsTotal
import io.github.benji377.timety.ui.components.stats.bucketAxisLabel
import io.github.benji377.timety.ui.components.stats.comparisonText
import io.github.benji377.timety.ui.components.stats.currentBucketIndex
import io.github.benji377.timety.ui.components.stats.rememberStatsPeriodState
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.HabitColor
import io.github.benji377.timety.ui.utils.rememberToday
import io.github.benji377.timety.ui.viewmodel.AppViewModelProvider
import io.github.benji377.timety.ui.viewmodel.HabitViewModel
import io.github.benji377.timety.ui.viewmodel.TagViewModel
import io.github.benji377.timety.ui.viewmodel.activityScopedViewModel
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import io.github.benji377.timety.util.habit.HabitPauses
import io.github.benji377.timety.util.habit.HabitRate
import io.github.benji377.timety.util.habit.HabitRates
import io.github.benji377.timety.util.habit.HabitStreaks
import io.github.benji377.timety.util.stats.PeriodBuckets
import io.github.benji377.timety.util.tag.TagFilter
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import io.github.benji377.timety.di.appContainer
import io.github.benji377.timety.util.stats.ReportPeriod
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/** One habit in the period: its rate there, and its streaks, which are always all-time. */
private data class HabitRow(
    val habit: HabitEntity,
    val rate: HabitRate,
    val currentStreak: Int,
    val bestStreak: Int,
    /** The habit's own pauses in the shown period. */
    val pauses: List<HabitPauseEntity>,
)

/** What the Habits page shows that doesn't depend on the period, by habit id. */
private data class HabitHistory(
    /** The tag-filtered habits these were worked out for. */
    val habits: List<HabitWithCompletions>,
    /** Each habit's days at its target, and its current and best streak, which are all-time. */
    val daysAndStreaks: Map<String, Pair<List<LocalDate>, Pair<Int, Int>>>,
    /** Days each habit reached its target, counted per day. */
    val checkInsByDay: Map<LocalDate, Int>,
)

/** The Habits page's figures for one period, starting on [start]. */
private data class HabitNumbers(
    val period: ReportPeriod,
    val start: LocalDate,
    val range: ClosedRange<LocalDate>,
    val buckets: List<ClosedRange<LocalDate>>,
    val bucketCheckIns: List<Int>,
    val rows: List<HabitRow>,
    val previousRate: HabitRate,
)

/**
 * How habits went in the chosen period: the share of expected check-ins against the period before,
 * check-ins over time, and each habit's rate and streaks.
 */
@Composable
fun StatsHabitsScreen(
    onOpenHabit: (String) -> Unit,
    habitViewModel: HabitViewModel = viewModel(factory = AppViewModelProvider.Factory),
    tagViewModel: TagViewModel = activityScopedViewModel(),
) {
    val allHabits by habitViewModel.habitsWithCompletions.collectAsState()
    val pauses by habitViewModel.pauses.collectAsState()
    val habitTags by tagViewModel.habitTags.collectAsState()
    val today by rememberToday()
    val state = rememberStatsPeriodState(today)
    val zone = remember { ZoneId.systemDefault() }

    if (allHabits.isEmpty()) {
        StatsEmptyState(stringResource(R.string.habitStatsLabelEmpty))
        return
    }

    val usedTags = remember(allHabits, habitTags) {
        TagFilter.usedTags(allHabits.map { it.habit.id }, habitTags)
    }
    val activeTagIds = TagFilter.activeIds(state.selectedTagIds, usedTags)
    val habits = remember(allHabits, activeTagIds, habitTags) {
        TagFilter.filter(allHabits, activeTagIds, habitTags) { it.habit.id }
    }
    // Pauses of every habit: told above the chart, and their days greyed out in it.
    val allPauses = remember(pauses) { pauses.filter { it.habitId == null } }

    // The numbers read every check-in ever made, so they're worked out off the main thread, as Focus
    // history is: first what doesn't depend on the period, then what the chosen period adds.
    val default = LocalContext.current.appContainer.dispatchers.default
    val history by produceState<HabitHistory?>(null, habits, today) {
        value = withContext(default) {
            HabitHistory(
                habits = habits,
                daysAndStreaks = habits.associate { item ->
                    val days = HabitRates.completionDays(item, zone)
                    item.habit.id to (days to HabitStreaks.streaks(item.habit, days, today, item.pauses))
                },
                checkInsByDay = HabitRates.metCheckIns(habits, zone)
                    .groupingBy { it.atZone(zone).toLocalDate() }
                    .eachCount(),
            )
        }
    }
    val numbers by produceState<HabitNumbers?>(null, history, state.period, state.start, today) {
        val shownHistory = history ?: return@produceState
        val period = state.period
        val start = state.start
        val range = state.range
        value = withContext(default) {
            val buckets = PeriodBuckets.of(period, start)
            val previous = period.comparisonRange(start, today)
            HabitNumbers(
                period = period,
                start = start,
                range = range,
                buckets = buckets,
                bucketCheckIns = PeriodBuckets.sum(buckets, shownHistory.checkInsByDay),
                rows = shownHistory.habits.map { item ->
                    val (days, streaks) = shownHistory.daysAndStreaks.getValue(item.habit.id)
                    HabitRow(
                        item.habit,
                        HabitRates.of(item.habit, days, range, today, zone, item.pauses),
                        streaks.first,
                        streaks.second,
                        HabitPauses.overlapping(item.pauses.filter { it.habitId != null }, range, today),
                    )
                }.sortedWith(compareByDescending<HabitRow> { it.rate.percent ?: -1 }.thenBy { it.habit.name.lowercase() }),
                previousRate = HabitRates.total(
                    shownHistory.habits.map { item ->
                        val days = shownHistory.daysAndStreaks.getValue(item.habit.id).first
                        HabitRates.of(item.habit, days, previous, previous.endInclusive, zone, item.pauses)
                    },
                ),
            )
        }
    }
    val shown = numbers
    if (history == null || shown == null) {
        StatsPeriodPage(state, today, usedTags, activeTagIds, HabitColor, itemSpacing = 0.dp) {}
        return
    }
    // The figures shown are for the period they were worked out for, which trails a switch briefly.
    val rows = shown.rows
    val buckets = shown.buckets
    val rate = HabitRates.total(rows.map { it.rate })
    val shownAllPauses = HabitPauses.overlapping(allPauses, shown.range, today)
    val bars = buckets.indices.map { index ->
        val count = shown.bucketCheckIns[index]
        PeriodBar(
            axisLabel = bucketAxisLabel(shown.period, buckets[index]),
            readout = stringResource(
                R.string.statsBarReadout,
                bucketTitle(shown.period, buckets[index]),
                pluralStringResource(R.plurals.statsCheckIns, count, count),
            ),
            values = listOf(count),
            paused = HabitPauses.coversAll(allPauses, buckets[index], today),
        )
    }
    val currentPercent = rate.percent
    val previousPercent = shown.previousRate.percent

    StatsPeriodPage(
        state = state,
        today = today,
        tags = usedTags,
        activeTagIds = activeTagIds,
        accentColor = HabitColor,
        itemSpacing = 0.dp,
    ) {
        item(key = "total") {
            Column(modifier = Modifier.padding(bottom = AppTheme.space2XLarge)) {
                StatsTotal(
                    currentPercent?.let { "$it%" } ?: "-",
                    caption = stringResource(R.string.statsHabitsRateCaption),
                    comparison = if (currentPercent != null && previousPercent != null) {
                        comparisonText(shown.period, shown.start, today, currentPercent - previousPercent, "%")
                    } else {
                        null
                    },
                )
                pauseSummary(shownAllPauses, today, ofAllHabits = true)?.let {
                    Spacer(Modifier.height(AppTheme.spaceSmall))
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(AppTheme.spaceLarge))
                PeriodBarChart(
                    bars = bars,
                    seriesColors = listOf(HabitColor),
                    currentIndex = currentBucketIndex(buckets, today),
                    resetKey = shown.period to shown.start,
                )
            }
        }
        item(key = "header") {
            SectionHeader(stringResource(R.string.statsYourHabits))
            Spacer(Modifier.height(AppTheme.spaceSmall))
        }
        items(rows, key = { it.habit.id }) { row ->
            HabitStatsRow(row, today, onClick = { onOpenHabit(row.habit.id) })
            HorizontalDivider()
        }
    }
}

@Composable
private fun HabitStatsRow(row: HabitRow, today: LocalDate, onClick: () -> Unit) {
    val percent = row.rate.percent
    val streak = streakText(row.habit, row.currentStreak)
    StatsNavRow(onClick) {
        Column(modifier = Modifier.weight(1f)) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    row.habit.name,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(AppTheme.spaceSmall))
                Text(percent?.let { "$it%" } ?: "-", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(AppTheme.spaceXSmall))
            NeoProgressBar(
                progress = { (percent ?: 0) / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp),
                color = Color(row.habit.colorValue),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
            Spacer(Modifier.height(AppTheme.spaceXSmall))
            Text(
                if (percent != null) {
                    stringResource(R.string.statsHabitRow, row.rate.done, row.rate.expected, streak, row.bestStreak)
                } else {
                    stringResource(R.string.statsHabitRowNoRate, streak, row.bestStreak)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            pauseSummary(row.pauses, today, ofAllHabits = false)?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * When and how long [pauses], all in the shown period, lasted: "Paused Oct 12 – Oct 18 · 7 days",
 * "Paused since Dec 20 · 9 days", or how often and how long in all for more than one. Null when
 * there were none.
 */
@Composable
@ReadOnlyComposable
private fun pauseSummary(pauses: List<HabitPauseEntity>, today: LocalDate, ofAllHabits: Boolean): String? {
    val single = pauses.singleOrNull()
    val days = pauses.sumOf { HabitPauses.lengthInDays(it, today) }
    val daysText = pluralStringResource(R.plurals.statsPausedDays, days, days)
    return when {
        pauses.isEmpty() -> null
        single?.lastDay != null -> stringResource(
            if (ofAllHabits) R.string.statsAllPausedRange else R.string.statsHabitPausedRange,
            AppDateFormatUtils.formatShortDate(single.firstDay),
            AppDateFormatUtils.formatShortDate(single.lastDay),
            daysText,
        )
        single != null -> stringResource(
            if (ofAllHabits) R.string.statsAllPausedSince else R.string.statsHabitPausedSince,
            AppDateFormatUtils.formatShortDate(single.firstDay),
            daysText,
        )
        else -> pluralStringResource(
            if (ofAllHabits) R.plurals.statsAllPausedTimes else R.plurals.statsHabitPausedTimes,
            pauses.size,
            pauses.size,
            daysText,
        )
    }
}

/** A streak in the steps [habit] is scheduled in: days, weeks or months. */
@Composable
@ReadOnlyComposable
private fun streakText(habit: HabitEntity, streak: Int): String = pluralStringResource(
    when (habit.schedule) {
        HabitSchedule.Daily, is HabitSchedule.OnWeekdays -> R.plurals.statsStreakDays
        is HabitSchedule.PerWeek -> R.plurals.statsStreakWeeks
        is HabitSchedule.PerMonth -> R.plurals.statsStreakMonths
    },
    streak,
    streak,
)
