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
    val range = state.range
    val rows = remember(habits, range, today) {
        habits.map { item ->
            val dates = HabitRates.completionDays(item, zone)
            val (current, best) = HabitStreaks.streaks(item.habit, dates, today, item.pauses)
            HabitRow(
                item.habit,
                HabitRates.of(item.habit, dates, range, today, zone, item.pauses),
                current,
                best,
                HabitPauses.overlapping(item.pauses.filter { it.habitId != null }, range, today),
            )
        }.sortedWith(compareByDescending<HabitRow> { it.rate.percent ?: -1 }.thenBy { it.habit.name.lowercase() })
    }
    val rate = HabitRates.total(rows.map { it.rate })
    val previousRate = remember(habits, state.period, state.start, today) {
        val previous = state.period.comparisonRange(state.start, today)
        HabitRates.total(habits, previous, previous.endInclusive, zone)
    }
    // Pauses of every habit: told above the chart, and their days greyed out in it.
    val allPauses = remember(pauses) { pauses.filter { it.habitId == null } }
    val shownAllPauses = HabitPauses.overlapping(allPauses, range, today)
    val buckets = remember(state.period, state.start) { PeriodBuckets.of(state.period, state.start) }
    val bucketCheckIns = remember(buckets, habits) {
        PeriodBuckets.count(buckets, HabitRates.metCheckIns(habits, zone), zone)
    }
    val bars = buckets.indices.map { index ->
        val count = bucketCheckIns[index]
        PeriodBar(
            axisLabel = bucketAxisLabel(state.period, buckets[index]),
            readout = stringResource(
                R.string.statsBarReadout,
                bucketTitle(state.period, buckets[index]),
                pluralStringResource(R.plurals.statsCheckIns, count, count),
            ),
            values = listOf(count),
            paused = HabitPauses.coversAll(allPauses, buckets[index], today),
        )
    }
    val currentPercent = rate.percent
    val previousPercent = previousRate.percent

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
                        comparisonText(state.period, state.start, today, currentPercent - previousPercent, "%")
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
                    resetKey = state.period to state.start,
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
