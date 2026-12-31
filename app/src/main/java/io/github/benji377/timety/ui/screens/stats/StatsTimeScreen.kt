package io.github.benji377.timety.ui.screens.stats

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.benji377.timety.R
import io.github.benji377.timety.ui.components.stats.PeriodBar
import io.github.benji377.timety.ui.components.stats.PeriodBarChart
import io.github.benji377.timety.ui.components.stats.SectionHeader
import io.github.benji377.timety.ui.components.stats.StatTile
import io.github.benji377.timety.ui.components.stats.StatTileRow
import io.github.benji377.timety.ui.components.stats.StatsEmptyState
import io.github.benji377.timety.ui.components.stats.StatsPeriodPage
import io.github.benji377.timety.ui.components.stats.StatsTotal
import io.github.benji377.timety.ui.components.stats.TagBreakdownBars
import io.github.benji377.timety.ui.components.stats.bucketAxisLabel
import io.github.benji377.timety.ui.components.stats.comparisonText
import io.github.benji377.timety.ui.components.stats.currentBucketIndex
import io.github.benji377.timety.ui.components.stats.rememberStatsPeriodState
import io.github.benji377.timety.ui.screens.focus.FocusHeatmap
import io.github.benji377.timety.ui.screens.focus.TargetBreakdownSection
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.FocusColor
import io.github.benji377.timety.ui.theme.WarningColor
import io.github.benji377.timety.ui.utils.formatMinutesCompact
import io.github.benji377.timety.ui.utils.rememberToday
import io.github.benji377.timety.ui.viewmodel.AppViewModelProvider
import io.github.benji377.timety.ui.viewmodel.FocusViewModel
import io.github.benji377.timety.ui.viewmodel.SettingsViewModel
import io.github.benji377.timety.ui.viewmodel.TagViewModel
import io.github.benji377.timety.ui.viewmodel.activityScopedViewModel
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import io.github.benji377.timety.util.stats.FocusHeatmapBucketer
import io.github.benji377.timety.util.stats.FocusPeriodStats
import io.github.benji377.timety.util.stats.FocusSessionDayStats
import io.github.benji377.timety.util.stats.PeriodBuckets
import io.github.benji377.timety.util.stats.PeriodSummary
import io.github.benji377.timety.util.stats.ReportPeriod
import io.github.benji377.timety.util.stats.TagStats
import io.github.benji377.timety.util.tag.TagFilter
import io.github.benji377.timety.ui.utils.LocalClock
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import io.github.benji377.timety.data.model.focus.FocusSessionEntity
import io.github.benji377.timety.di.appContainer
import io.github.benji377.timety.util.stats.GoalDays
import io.github.benji377.timety.util.stats.HeatmapGrid
import io.github.benji377.timety.util.stats.TagBreakdown
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.TextStyle

/**
 * How much was focused in the chosen period: the total against the period before, bars over time,
 * cards, and breakdowns by tag and target, plus the year's heatmap. The tag filter applies to all.
 */
@Composable
fun StatsTimeScreen(
    focusViewModel: FocusViewModel = activityScopedViewModel(),
    tagViewModel: TagViewModel = activityScopedViewModel(),
    settingsViewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val clock = LocalClock.current
    val sessions by focusViewModel.allSessions.collectAsState()
    val distractions by focusViewModel.allDistractions.collectAsState()
    val sessionTags by tagViewModel.sessionTags.collectAsState()
    val dailyTarget by settingsViewModel.dailyFocusTarget.collectAsState()
    val today by rememberToday()
    val state = rememberStatsPeriodState(today)
    val zone = remember { ZoneId.systemDefault() }

    if (sessions.isEmpty()) {
        StatsEmptyState(stringResource(R.string.focusStatsEmpty))
        return
    }

    val usedTags = remember(sessions, sessionTags) {
        TagFilter.usedTags(sessions.map { it.id }, sessionTags)
    }
    val activeTagIds = TagFilter.activeIds(state.selectedTagIds, usedTags)
    val filtered = remember(sessions, activeTagIds, sessionTags) {
        TagFilter.filter(sessions, activeTagIds, sessionTags) { it.id }
    }
    // The numbers read the whole history, so they're worked out off the main thread, as Focus
    // history is: first what depends only on the sessions, then what the chosen period adds.
    val default = LocalContext.current.appContainer.dispatchers.default
    val history by produceState<TimeHistory?>(null, sessions, filtered, today) {
        value = withContext(default) { TimeHistory.of(sessions, filtered, today, zone) }
    }
    val numbers by produceState<TimeNumbers?>(
        null, history, state.period, state.start, today, dailyTarget, distractions, activeTagIds, sessionTags,
    ) {
        val shownHistory = history ?: return@produceState
        val shownSessions = shownHistory.filtered
        val period = state.period
        val start = state.start
        val range = state.range
        val now = ZonedDateTime.now(clock.withZone(zone))
        value = withContext(default) {
            val buckets = PeriodBuckets.of(period, start)
            TimeNumbers(
                period = period,
                start = start,
                range = range,
                buckets = buckets,
                bucketMinutes = PeriodBuckets.sum(buckets, shownHistory.minutesByDay),
                previousMinutes = PeriodSummary.comparison(period, start, now, sessions = shownSessions).focusMinutes,
                averageSession = FocusPeriodStats.averageSessionMinutes(shownSessions, range, zone),
                goalDays = FocusPeriodStats.goalDays(shownHistory.allMinutesByDay, dailyTarget::minutesOn, range, today),
                distractionCount = distractions.count { entry ->
                    entry.distraction.time.atZone(zone).toLocalDate() in range &&
                        TagFilter.matches(sessionTags[entry.session.id].orEmpty(), activeTagIds)
                },
                tagMinutes = TagStats.minutesByTag(shownSessions, sessionTags, range.start, range.endInclusive, zone),
            )
        }
    }
    val shownHistory = history
    val shown = numbers
    if (shownHistory == null || shown == null) {
        StatsPeriodPage(state, today, usedTags, activeTagIds, FocusColor) {}
        return
    }
    // The figures shown are for the period they were worked out for, which trails a switch briefly.
    val buckets = shown.buckets
    val bucketMinutes = shown.bucketMinutes
    val total = bucketMinutes.sum()
    val change = FocusPeriodStats.percentChange(total, shown.previousMinutes)
    val averageSession = shown.averageSession
    val goalDays = shown.goalDays
    val distractionCount = shown.distractionCount
    val tagMinutes = shown.tagMinutes
    val bars = buckets.indices.map { index ->
        val bucket = buckets[index]
        PeriodBar(
            axisLabel = bucketAxisLabel(shown.period, bucket),
            readout = stringResource(
                R.string.statsBarReadout,
                bucketTitle(shown.period, bucket),
                formatMinutesCompact(bucketMinutes[index]),
            ),
            values = listOf(bucketMinutes[index]),
        )
    }

    StatsPeriodPage(
        state = state,
        today = today,
        tags = usedTags,
        activeTagIds = activeTagIds,
        accentColor = FocusColor,
    ) {
        item(key = "total") {
            Column {
                StatsTotal(
                    formatMinutesCompact(total),
                    comparison = change?.let { comparisonText(shown.period, shown.start, today, it, "%") },
                )
                Spacer(Modifier.height(AppTheme.spaceLarge))
                PeriodBarChart(
                    bars = bars,
                    seriesColors = listOf(FocusColor),
                    currentIndex = currentBucketIndex(buckets, today),
                    resetKey = shown.period to shown.start,
                )
            }
        }
        item(key = "cards") {
            StatTileRow(
                listOfNotNull(
                    StatTile(
                        stringResource(R.string.statsAvgSession),
                        averageSession?.let { formatMinutesCompact(it) } ?: "-",
                        AppIcons.Timer,
                        FocusColor,
                    ),
                    if (goalDays.total > 0) {
                        StatTile(
                            stringResource(R.string.statsDaysGoalMet),
                            "${goalDays.met} / ${goalDays.total}",
                            AppIcons.TrackChanges,
                            WarningColor,
                        )
                    } else {
                        null
                    },
                    StatTile(
                        stringResource(R.string.statsDistractions),
                        "$distractionCount",
                        AppIcons.Warning,
                        WarningColor,
                    ),
                )
            )
        }
        if (!tagMinutes.isEmpty) {
            item(key = "tags") {
                Column {
                    SectionHeader(
                        stringResource(R.string.statsByTag),
                        stringResource(R.string.statsByTagSessionsHint),
                    )
                    Spacer(Modifier.height(AppTheme.spaceLarge))
                    TagBreakdownBars(tagMinutes) { formatMinutesCompact(it) }
                }
            }
        }
        item(key = "targets") { TargetBreakdownSection(shownHistory.filtered, sessionTags, shown.range, zone) }
        item(key = "heatmap") { FocusHeatmap(shownHistory.heatmap) }
    }
}

/** What the Time page shows that depends only on the sessions, not on the period. */
private class TimeHistory(
    /** The tag-filtered sessions these were worked out for. */
    val filtered: List<FocusSessionEntity>,
    /** The tag-filtered sessions' minutes by day. */
    val minutesByDay: Map<LocalDate, Int>,
    /** Every session's minutes by day: the daily target counts all focus, whatever the tag filter. */
    val allMinutesByDay: Map<LocalDate, Int>,
    val heatmap: HeatmapGrid,
) {
    companion object {
        fun of(
            sessions: List<FocusSessionEntity>,
            filtered: List<FocusSessionEntity>,
            today: LocalDate,
            zone: ZoneId,
        ): TimeHistory {
            val minutesByDay = FocusSessionDayStats.minutesByDay(filtered, zone)
            return TimeHistory(
                filtered = filtered,
                minutesByDay = minutesByDay,
                // Without a tag filter both are the same sessions, so they're split only once.
                allMinutesByDay = if (filtered === sessions) minutesByDay else FocusSessionDayStats.minutesByDay(sessions, zone),
                heatmap = FocusHeatmapBucketer.grid(minutesByDay, today),
            )
        }
    }
}

/** The Time page's figures for one period, starting on [start]. */
private data class TimeNumbers(
    val period: ReportPeriod,
    val start: LocalDate,
    val range: ClosedRange<LocalDate>,
    val buckets: List<ClosedRange<LocalDate>>,
    val bucketMinutes: List<Int>,
    val previousMinutes: Int,
    val averageSession: Int?,
    val goalDays: GoalDays,
    val distractionCount: Int,
    val tagMinutes: TagBreakdown,
)

/** What a bar of [period] covers, for the line above the chart. */
@Composable
@ReadOnlyComposable
internal fun bucketTitle(period: ReportPeriod, bucket: ClosedRange<LocalDate>): String =
    when (period) {
        ReportPeriod.WEEK -> AppDateFormatUtils.formatWeekdayDay(bucket.start)
        ReportPeriod.MONTH -> stringResource(
            R.string.focusHistoryDateRange,
            AppDateFormatUtils.formatShortDate(bucket.start),
            AppDateFormatUtils.formatShortDate(bucket.endInclusive),
        )

        ReportPeriod.YEAR -> bucket.start.month.getDisplayName(TextStyle.FULL, LocalLocale.current.platformLocale)
    }
