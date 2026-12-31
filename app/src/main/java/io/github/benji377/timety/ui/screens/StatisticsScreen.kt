package io.github.benji377.timety.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.benji377.timety.R
import io.github.benji377.timety.ui.components.common.BackNavigationIcon
import io.github.benji377.timety.ui.components.common.NeoCard
import io.github.benji377.timety.ui.components.common.NeoTopBar
import io.github.benji377.timety.ui.components.stats.SectionHeader
import io.github.benji377.timety.ui.components.stats.StatTile
import io.github.benji377.timety.ui.components.stats.StatTileRow
import io.github.benji377.timety.ui.components.stats.StatsNavRow
import io.github.benji377.timety.ui.components.stats.SynergyChart
import io.github.benji377.timety.ui.screens.stats.StatsPage
import io.github.benji377.timety.ui.screens.stats.focusPeakValue
import io.github.benji377.timety.ui.screens.stats.isBehind
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.ErrorColor
import io.github.benji377.timety.ui.theme.FocusColor
import io.github.benji377.timety.ui.theme.HabitColor
import io.github.benji377.timety.ui.theme.SuccessColor
import io.github.benji377.timety.ui.theme.TaskColor
import io.github.benji377.timety.ui.theme.WarningColor
import io.github.benji377.timety.ui.utils.formatMinutesCompact
import io.github.benji377.timety.ui.utils.rememberToday
import io.github.benji377.timety.ui.viewmodel.AppViewModelProvider
import io.github.benji377.timety.ui.viewmodel.FocusViewModel
import io.github.benji377.timety.ui.viewmodel.GoalViewModel
import io.github.benji377.timety.ui.viewmodel.HabitViewModel
import io.github.benji377.timety.ui.viewmodel.MoodViewModel
import io.github.benji377.timety.ui.viewmodel.RecurringTaskViewModel
import io.github.benji377.timety.ui.viewmodel.SettingsViewModel
import io.github.benji377.timety.ui.viewmodel.TaskViewModel
import io.github.benji377.timety.ui.viewmodel.activityScopedViewModel
import io.github.benji377.timety.util.habit.HabitRates
import io.github.benji377.timety.util.stats.FocusPatterns
import io.github.benji377.timety.util.stats.FocusPeriodStats
import io.github.benji377.timety.util.stats.FocusSessionDayStats
import io.github.benji377.timety.util.stats.GoalPace
import io.github.benji377.timety.util.stats.MoodStats
import io.github.benji377.timety.util.stats.PeriodSummary
import io.github.benji377.timety.util.stats.ReportPeriod
import io.github.benji377.timety.util.stats.TaskTiming
import io.github.benji377.timety.ui.utils.LocalClock
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import io.github.benji377.timety.data.model.focus.FocusSessionEntity
import io.github.benji377.timety.data.model.goal.GoalWithEntries
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.data.model.task.RecurringTaskWithOccurrences
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.di.appContainer
import io.github.benji377.timety.util.habit.HabitRate
import io.github.benji377.timety.util.stats.DueDateRate
import io.github.benji377.timety.util.stats.FocusPeak
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.TextStyle
import kotlin.math.abs

private const val DAYS_PER_WEEK = 7

/**
 * The statistics overview: today's numbers, the synergy graph and one line per page for this week.
 * Tiles and lines open the page with the details.
 */
@Composable
fun StatisticsScreen(
    onNavigateBack: () -> Unit,
    onOpenPage: (StatsPage) -> Unit,
    taskViewModel: TaskViewModel = viewModel(factory = AppViewModelProvider.Factory),
    recurringViewModel: RecurringTaskViewModel = viewModel(factory = AppViewModelProvider.Factory),
    focusViewModel: FocusViewModel = activityScopedViewModel(),
    settingsViewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
    habitViewModel: HabitViewModel = viewModel(factory = AppViewModelProvider.Factory),
    goalViewModel: GoalViewModel = viewModel(factory = AppViewModelProvider.Factory),
    moodViewModel: MoodViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val clock = LocalClock.current
    val tasks by taskViewModel.allTasks.collectAsState()
    val recurring by recurringViewModel.allRecurringTasks.collectAsState()
    val dailyFocusTarget by settingsViewModel.dailyFocusTarget.collectAsState()
    val sessions by focusViewModel.allSessions.collectAsState()
    val habits by habitViewModel.habitsWithCompletions.collectAsState()
    val goals by goalViewModel.goalsWithEntries.collectAsState()
    val showMood by moodViewModel.enabled.collectAsState()
    val loadedMoods by moodViewModel.percentByDay.collectAsState()
    val zone = remember { ZoneId.systemDefault() }
    val today by rememberToday()

    val last7Days = remember(today) { (6L downTo 0L).map { today.minusDays(it) } }
    val weekStart = ReportPeriod.WEEK.startOf(today)
    val weekDays = remember(weekStart, today) {
        (0L until DAYS_PER_WEEK).map { weekStart.plusDays(it) }.filterNot { it.isAfter(today) }
    }
    val moodPercents = loadedMoods.orEmpty()

    // These read the whole history, so they're worked out off the main thread, as Focus history is.
    val default = LocalContext.current.appContainer.dispatchers.default
    val numbers by produceState<OverviewNumbers?>(null, tasks, recurring, sessions, habits, goals, today) {
        value = withContext(default) {
            OverviewNumbers.of(
                tasks = tasks.map { it.task },
                recurring = recurring,
                sessions = sessions,
                habits = habits,
                goals = goals,
                now = ZonedDateTime.now(clock.withZone(zone)),
            )
        }
    }

    Scaffold(
        topBar = {
            NeoTopBar(
                title = stringResource(R.string.statsTitle),
                navigationIcon = { BackNavigationIcon(onClick = onNavigateBack) },
            )
        },
    ) { padding ->
        val shown = numbers ?: return@Scaffold
        val tasksPerDay = shown.tasksPerDay
        val focusMinutesByDay = shown.focusMinutesByDay
        val checkInsPerDay = shown.checkInsPerDay
        val activePaces = shown.activePaces
        val thisWeek = shown.thisWeek
        val lastWeek = shown.lastWeek
        val tasksToday = tasksPerDay[today] ?: 0
        val focusToday = focusMinutesByDay[today] ?: 0
        // Like the Home card, goes past 100% and is cut off rather than rounded. Null on days without a target, shown as "-".
        val goalPercent = dailyFocusTarget.minutesOn(today)?.let { target -> focusToday * 100 / target }
        val goalsBehind = activePaces.count { it.status.isBehind }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(AppTheme.spaceLarge),
            verticalArrangement = Arrangement.spacedBy(AppTheme.spaceXLarge),
        ) {
            item(key = "today") {
                Column {
                    SectionHeader(stringResource(R.string.statsSectionToday))
                    Spacer(Modifier.height(AppTheme.spaceMedium))
                    StatTileRow(
                        listOf(
                            StatTile(
                                stringResource(R.string.statsTileTasksDone),
                                "$tasksToday",
                                AppIcons.TaskAlt,
                                TaskColor,
                                onClick = { onOpenPage(StatsPage.TASKS) },
                            ),
                            StatTile(
                                stringResource(R.string.statsTileFocus),
                                formatMinutesCompact(focusToday),
                                AppIcons.Timer,
                                FocusColor,
                                onClick = { onOpenPage(StatsPage.TIME) },
                            ),
                            StatTile(
                                stringResource(R.string.statsTileFocusGoal),
                                goalPercent?.let { "$it%" } ?: "-",
                                AppIcons.TrackChanges,
                                FocusColor,
                                onClick = { onOpenPage(StatsPage.TIME) },
                            ),
                        )
                    )
                }
            }
            item(key = "synergy") {
                NeoCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(AppTheme.spaceLarge)) {
                        SectionHeader(
                            stringResource(R.string.statsLabelProductivity),
                            stringResource(R.string.statsSynergyHint),
                        )
                        Spacer(Modifier.height(AppTheme.spaceMedium))
                        SynergyChart(
                            days = last7Days,
                            dailyFocus = last7Days.map { focusMinutesByDay[it] ?: 0 },
                            dailyTasks = last7Days.map { tasksPerDay[it] ?: 0 },
                        )
                    }
                }
            }
            item(key = "week") {
                Column {
                    SectionHeader(stringResource(R.string.statsSectionThisWeek))
                    Spacer(Modifier.height(AppTheme.spaceSmall))
                    OverviewRow(
                        title = stringResource(StatsPage.TIME.titleRes),
                        summary = timeSummary(thisWeek.focusMinutes, lastWeek.focusMinutes),
                        sparkline = weekDays.map { focusMinutesByDay[it] ?: 0 },
                        sparklineColor = FocusColor,
                        onClick = { onOpenPage(StatsPage.TIME) },
                    )
                    HorizontalDivider()
                    OverviewRow(
                        title = stringResource(StatsPage.TASKS.titleRes),
                        summary = tasksSummary(thisWeek.tasksCompleted, shown.dueRate.percent),
                        sparkline = weekDays.map { tasksPerDay[it] ?: 0 },
                        sparklineColor = TaskColor,
                        onClick = { onOpenPage(StatsPage.TASKS) },
                    )
                    HorizontalDivider()
                    OverviewRow(
                        title = stringResource(StatsPage.HABITS.titleRes),
                        summary = shown.habitRate.percent?.let { stringResource(R.string.statsRowHabits, it) },
                        sparkline = weekDays.map { checkInsPerDay[it] ?: 0 },
                        sparklineColor = HabitColor,
                        onClick = { onOpenPage(StatsPage.HABITS) },
                    )
                    HorizontalDivider()
                    OverviewRow(
                        title = stringResource(StatsPage.GOALS.titleRes),
                        summary = if (activePaces.isEmpty()) {
                            stringResource(R.string.statsRowGoalsNone)
                        } else {
                            stringResource(R.string.statsRowGoals, activePaces.size - goalsBehind, goalsBehind)
                        },
                        onClick = { onOpenPage(StatsPage.GOALS) },
                    )
                    HorizontalDivider()
                    if (showMood) {
                        OverviewRow(
                            title = stringResource(StatsPage.MOOD.titleRes),
                            summary = moodSummary(
                                average = MoodStats.average(weekDays.mapNotNull { moodPercents[it] }),
                                previous = MoodStats.average(
                                    moodPercents.filterKeys {
                                        it in ReportPeriod.WEEK.comparisonRange(weekStart, today)
                                    }.values
                                ),
                            ),
                            onClick = { onOpenPage(StatsPage.MOOD) },
                            moodSparkline = weekDays.map { moodPercents[it] },
                        )
                        HorizontalDivider()
                    }
                    OverviewRow(
                        title = stringResource(StatsPage.PATTERNS.titleRes),
                        summary = shown.focusPeak?.let {
                            stringResource(R.string.statsRowPeak, focusPeakValue(it, TextStyle.SHORT))
                        }
                            ?: stringResource(R.string.statsRowPatternsNone),
                        onClick = { onOpenPage(StatsPage.PATTERNS) },
                    )
                }
            }
        }
    }
}

/** The overview's numbers that read the whole history, as of [OverviewNumbers.of]'s `now`. */
private data class OverviewNumbers(
    val tasksPerDay: Map<LocalDate, Int>,
    val focusMinutesByDay: Map<LocalDate, Int>,
    val habitRate: HabitRate,
    val checkInsPerDay: Map<LocalDate, Int>,
    val activePaces: List<GoalPace>,
    val focusPeak: FocusPeak?,
    val thisWeek: PeriodSummary,
    /** The same days of last week, up to the same time. */
    val lastWeek: PeriodSummary,
    val dueRate: DueDateRate,
) {
    companion object {
        fun of(
            tasks: List<TaskEntity>,
            recurring: List<RecurringTaskWithOccurrences>,
            sessions: List<FocusSessionEntity>,
            habits: List<HabitWithCompletions>,
            goals: List<GoalWithEntries>,
            now: ZonedDateTime,
        ): OverviewNumbers {
            val zone = now.zone
            val today = now.toLocalDate()
            val weekStart = ReportPeriod.WEEK.startOf(today)
            val week = weekStart..ReportPeriod.WEEK.endOf(weekStart)
            return OverviewNumbers(
                tasksPerDay = TaskTiming.completions(tasks, recurring)
                    .groupingBy { it.atZone(zone).toLocalDate() }
                    .eachCount(),
                focusMinutesByDay = FocusSessionDayStats.minutesByDay(sessions, zone),
                habitRate = HabitRates.total(habits, week, today, zone),
                checkInsPerDay = HabitRates.metCheckIns(habits, zone)
                    .groupingBy { it.atZone(zone).toLocalDate() }
                    .eachCount(),
                activePaces = goals.filter { it.goal.completedAt == null }
                    .map { GoalPace.of(it.goal, it.progress, today, zone) },
                focusPeak = FocusPatterns.focusPeak(sessions, FocusPatterns.window(today), zone),
                thisWeek = PeriodSummary.of(week, tasks, recurring, emptyList(), sessions, zone),
                lastWeek = PeriodSummary.comparison(
                    ReportPeriod.WEEK, weekStart, now, tasks = tasks, recurring = recurring, sessions = sessions,
                ),
                dueRate = TaskTiming.dueDateRate(tasks, recurring, week, zone),
            )
        }
    }
}

@Composable
@ReadOnlyComposable
private fun timeSummary(minutes: Int, previousMinutes: Int): String {
    val time = formatMinutesCompact(minutes)
    val change = FocusPeriodStats.percentChange(minutes, previousMinutes)
    return when {
        change == null || change == 0 -> stringResource(R.string.statsRowTime, time)
        change > 0 -> stringResource(R.string.statsRowTimeMore, time, change)
        else -> stringResource(R.string.statsRowTimeLess, time, abs(change))
    }
}

@Composable
@ReadOnlyComposable
private fun tasksSummary(done: Int, dueDatePercent: Int?): String {
    val doneText = pluralStringResource(R.plurals.statsTasksDone, done, done)
    return dueDatePercent?.let { stringResource(R.string.statsRowTasksDue, doneText, it) } ?: doneText
}

@Composable
@ReadOnlyComposable
private fun moodSummary(average: Int?, previous: Int?): String = when {
    average == null -> stringResource(R.string.statsRowMoodNone)
    previous == null || previous == average -> stringResource(R.string.statsRowMood, average)
    average > previous -> stringResource(R.string.statsRowMoodUp, average, previous)
    else -> stringResource(R.string.statsRowMoodDown, average, previous)
}

@Composable
private fun OverviewRow(
    title: String,
    onClick: () -> Unit,
    summary: String? = null,
    sparkline: List<Int>? = null,
    sparklineColor: Color = Color.Unspecified,
    moodSparkline: List<Int?>? = null,
) {
    StatsNavRow(onClick) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold)
            if (summary != null) {
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // One day is a single point and draws no line.
        if (sparkline != null && sparkline.size > 1) {
            Spacer(Modifier.width(AppTheme.spaceMedium))
            Sparkline(sparkline, sparklineColor)
        }
        if (moodSparkline != null) {
            Spacer(Modifier.width(AppTheme.spaceMedium))
            MoodSparkline(moodSparkline)
        }
        Spacer(Modifier.width(AppTheme.spaceSmall))
    }
}

/**
 * This week's day moods on a fixed 0-100 scale, coloured by height (red low, green high).
 * Unrated days between two rated ones are bridged by a grey dotted line; a week without any
 * check-in is a grey dotted line at 50, the OK baseline.
 */
@Composable
private fun MoodSparkline(values: List<Int?>) {
    val missingColor = MaterialTheme.colorScheme.outline
    Canvas(modifier = Modifier.size(width = 56.dp, height = 24.dp)) {
        val stroke = 2.dp.toPx()
        val dotted = PathEffect.dashPathEffect(floatArrayOf(stroke, stroke * 1.5f))
        val brush = Brush.verticalGradient(
            listOf(SuccessColor, WarningColor, ErrorColor),
            startY = stroke,
            endY = size.height - stroke,
        )
        fun point(index: Int, percent: Int) = Offset(
            index.toFloat() / (DAYS_PER_WEEK - 1) * size.width,
            size.height - stroke - percent / 100f * (size.height - 2 * stroke),
        )
        val rated = values.withIndex().mapNotNull { (i, v) -> v?.let { i to point(i, it) } }
        if (rated.isEmpty()) {
            val y = point(0, 50).y
            drawLine(
                missingColor,
                Offset(0f, y),
                Offset(size.width, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
                pathEffect = dotted,
            )
            return@Canvas
        }
        for ((start, end) in rated.zipWithNext()) {
            val (fromIndex, from) = start
            val (toIndex, to) = end
            if (toIndex - fromIndex == 1) {
                drawLine(brush, from, to, strokeWidth = stroke, cap = StrokeCap.Round)
            } else {
                drawLine(missingColor, from, to, strokeWidth = stroke, cap = StrokeCap.Round, pathEffect = dotted)
            }
        }
        // A single rated day still shows as a dot.
        if (rated.size == 1) drawCircle(brush, radius = stroke, center = rated.single().second)
    }
}

/**
 * A small unlabelled line of this week's [values] so far, on a whole week's width so that days
 * still to come aren't drawn as a drop to zero. The text beside it has the numbers.
 */
@Composable
private fun Sparkline(values: List<Int>, color: Color) {
    Canvas(modifier = Modifier.size(width = 56.dp, height = 24.dp)) {
        val max = (values.maxOrNull() ?: 0).coerceAtLeast(1).toFloat()
        val stroke = 2.dp.toPx()
        val points = values.mapIndexed { index, value ->
            Offset(
                index.toFloat() / (DAYS_PER_WEEK - 1) * size.width,
                size.height - stroke - value / max * (size.height - 2 * stroke),
            )
        }
        for ((from, to) in points.zipWithNext()) {
            drawLine(color, from, to, strokeWidth = stroke, cap = StrokeCap.Round)
        }
    }
}
