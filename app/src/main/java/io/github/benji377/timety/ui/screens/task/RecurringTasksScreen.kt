package io.github.benji377.timety.ui.screens.task

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.tag.TagEntity
import io.github.benji377.timety.data.model.task.OccurrenceStatus
import io.github.benji377.timety.data.model.task.RecurringTaskWithOccurrences
import io.github.benji377.timety.data.repository.AccordionKey
import io.github.benji377.timety.ui.components.common.BackNavigationIcon
import io.github.benji377.timety.ui.components.common.ExpansionSection
import io.github.benji377.timety.ui.components.common.NeoFab
import io.github.benji377.timety.ui.components.common.NeoIconButton
import io.github.benji377.timety.ui.components.common.NeoListTile
import io.github.benji377.timety.ui.components.common.NeoTopBar
import io.github.benji377.timety.ui.components.common.PausedBanner
import io.github.benji377.timety.ui.components.common.PinnedMarker
import io.github.benji377.timety.ui.components.common.TagChips
import io.github.benji377.timety.ui.components.common.TagFilterRow
import io.github.benji377.timety.ui.components.common.rememberSnackbars
import io.github.benji377.timety.ui.components.task.SubtaskProgressRow
import io.github.benji377.timety.ui.components.task.recurrenceCadenceLabel
import io.github.benji377.timety.ui.components.task.recurringStatusColor
import io.github.benji377.timety.ui.components.task.rememberRecurringCompleter
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.SuccessColor
import io.github.benji377.timety.ui.theme.TaskColor
import io.github.benji377.timety.ui.utils.LocalClock
import io.github.benji377.timety.ui.utils.LocalDateFormatSettings
import io.github.benji377.timety.ui.utils.quantityString
import io.github.benji377.timety.ui.utils.rememberToday
import io.github.benji377.timety.ui.viewmodel.AppViewModelProvider
import io.github.benji377.timety.ui.viewmodel.RecurringTaskViewModel
import io.github.benji377.timety.ui.viewmodel.SettingsViewModel
import io.github.benji377.timety.ui.viewmodel.TagViewModel
import io.github.benji377.timety.ui.viewmodel.activityScopedViewModel
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import io.github.benji377.timety.util.pause.Pauses
import io.github.benji377.timety.util.tag.TagFilter
import io.github.benji377.timety.util.task.RecurrenceUtils
import io.github.benji377.timety.util.task.RecurringStatus
import io.github.benji377.timety.util.task.due
import java.time.ZoneId

/**
 * Lists all recurring tasks with their cadence, next due date, and completion count. Recurring
 * tasks live only here — never in the normal task list — and are created via this screen's FAB.
 */
@Composable
fun RecurringTasksScreen(
    onNavigateBack: () -> Unit,
    onNavigateToDetail: (String?) -> Unit,
    viewModel: RecurringTaskViewModel = viewModel(factory = AppViewModelProvider.Factory),
    settingsViewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
    tagViewModel: TagViewModel = activityScopedViewModel(),
) {
    val clock = LocalClock.current
    val recurringTasks by viewModel.allRecurringTasks.collectAsState()
    val taskTags by tagViewModel.recurringTaskTags.collectAsState()
    var selectedTagIds by remember { mutableStateOf(emptySet<String>()) }
    val usedTags = remember(recurringTasks, taskTags) {
        TagFilter.usedTags(recurringTasks.map { it.task.id }, taskTags)
    }
    val activeTagIds = TagFilter.activeIds(selectedTagIds, usedTags)
    val visibleTasks = remember(recurringTasks, taskTags, activeTagIds) {
        TagFilter.filter(recurringTasks, activeTagIds, taskTags) { it.task.id }
            // Pinned first, oldest pin first; the rest keep their order (the sort is stable).
            .sortedWith(compareBy(nullsLast()) { it.task.pinnedAt })
    }
    val horizonDays by settingsViewModel.upcomingTasksHorizon.collectAsState()
    val today by rememberToday()
    val zone = ZoneId.systemDefault()
    val pauses by viewModel.pauses.collectAsState()
    // Archived first, so an archived task that is also paused counts as archived.
    val (archivedTasks, notArchived) = visibleTasks.partition { it.task.isArchived(zone) }
    val (activeTasks, pausedTasks) = notArchived.partition { RecurrenceUtils.isActiveOn(it.task, pauses, today, zone) }
    val allPause = Pauses.currentOrNext(pauses, null, today)?.takeIf { it.covers(today) }
    val isPausedExpanded by settingsViewModel.accordionExpanded(AccordionKey.RECURRING_PAUSED).collectAsState()
    val isArchivedExpanded by settingsViewModel.accordionExpanded(AccordionKey.RECURRING_ARCHIVED).collectAsState()
    val snackbars = rememberSnackbars()
    val completeTask = rememberRecurringCompleter(viewModel, snackbars = snackbars)
    val skipTask = rememberRecurringCompleter(viewModel, OccurrenceStatus.SKIPPED, snackbars)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbars.hostState) },
        topBar = {
            NeoTopBar(
                title = stringResource(R.string.recurringTasksTitle),
                navigationIcon = {
                    BackNavigationIcon(onClick = onNavigateBack)
                }
            )
        },
        floatingActionButton = {
            NeoFab(onClick = { onNavigateToDetail(null) }, containerColor = TaskColor)
        }
    ) { paddingValues ->
        if (recurringTasks.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(AppTheme.spaceLarge),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.recurringTasksEmpty),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(
                    top = AppTheme.spaceSmall,
                    // Keep the last card's complete button clear of the FAB.
                    bottom = AppTheme.space3XLarge,
                ),
            ) {
                if (allPause != null) item(key = "all-paused") {
                    PausedBanner(
                        text = allRecurringPausedText(allPause, today),
                        color = TaskColor,
                        onResume = { viewModel.endPause(allPause) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AppTheme.spaceSmall, vertical = AppTheme.spaceSmall),
                    )
                }
                item(key = "tag-filter") {
                    TagFilterRow(
                        allColor = TaskColor,
                        tags = usedTags,
                        selectedIds = activeTagIds,
                        onSelectionChange = { selectedTagIds = it },
                        modifier = Modifier.padding(bottom = AppTheme.spaceSmall),
                    )
                }
                if (visibleTasks.isEmpty()) {
                    item(key = "no-match") {
                        Text(
                            text = stringResource(R.string.tagFilterNoMatch),
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(AppTheme.spaceLarge),
                        )
                    }
                }
                items(activeTasks, key = { it.task.id }) { item ->
                    RecurringTaskCard(
                        item = item,
                        tags = taskTags[item.task.id].orEmpty(),
                        status = RecurrenceUtils.statusOf(item.task, clock.instant(), horizonDays),
                        onClick = { onNavigateToDetail(item.task.id) },
                        onComplete = { completeTask(item.task) },
                        onSkip = { skipTask(item.task) },
                    )
                }
                if (pausedTasks.isNotEmpty()) item(key = "paused") {
                    ExpansionSection(
                        title = "${stringResource(R.string.sectionPaused)} (${pausedTasks.size})",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        icon = AppIcons.PauseFilled,
                        expanded = isPausedExpanded,
                        onExpandedChange = { settingsViewModel.setAccordionExpanded(AccordionKey.RECURRING_PAUSED, it) },
                    ) {
                        Column {
                            pausedTasks.forEach { item ->
                                val pause = Pauses.coveringOn(Pauses.applyingTo(pauses, item.task.id), today)
                                QuietRecurringRow(
                                    title = item.task.title,
                                    icon = AppIcons.PauseFilled,
                                    trailing = pause?.lastDay?.let {
                                        stringResource(R.string.pausedUntil, AppDateFormatUtils.formatShortDate(it))
                                    } ?: stringResource(R.string.pausedNoEndDate),
                                    onTap = { onNavigateToDetail(item.task.id) },
                                )
                            }
                        }
                    }
                }
                if (archivedTasks.isNotEmpty()) item(key = "archived") {
                    ExpansionSection(
                        title = "${stringResource(R.string.sectionArchived)} (${archivedTasks.size})",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        icon = AppIcons.Archive,
                        expanded = isArchivedExpanded,
                        onExpandedChange = { settingsViewModel.setAccordionExpanded(AccordionKey.RECURRING_ARCHIVED, it) },
                    ) {
                        Column {
                            archivedTasks.forEach { item ->
                                val archivedAt = item.task.archivedAt
                                QuietRecurringRow(
                                    title = item.task.title,
                                    icon = if (archivedAt == null) AppIcons.FlagFilled else AppIcons.Archive,
                                    // Ended ones say so; the reason helps tell them apart.
                                    trailing = if (archivedAt != null) {
                                        stringResource(
                                            R.string.archivedOn,
                                            AppDateFormatUtils.formatShortDate(archivedAt.atZone(zone).toLocalDate()),
                                        )
                                    } else {
                                        stringResource(
                                            R.string.recurringTaskEndedOn,
                                            item.task.endDay?.let(AppDateFormatUtils::formatShortDate).orEmpty(),
                                        )
                                    },
                                    onTap = { onNavigateToDetail(item.task.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecurringTaskCard(
    item: RecurringTaskWithOccurrences,
    tags: List<TagEntity>,
    status: RecurringStatus,
    onClick: () -> Unit,
    onComplete: () -> Unit,
    onSkip: () -> Unit,
) {
    val dateFmt = LocalDateFormatSettings.current
    val borderColor = recurringStatusColor(status)
    // A hand-rolled card rather than the RecurringTaskListTile used elsewhere: this card also
    // shows a completed-occurrences count and only offers quick-complete for actionable statuses,
    // neither of which RecurringTaskListTile exposes, so swapping in that composable would drop
    // displayed information and change when the complete action is available.
    NeoListTile(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppTheme.spaceSmall, vertical = AppTheme.spaceXSmall),
        borderColor = borderColor,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = AppTheme.spaceMedium,
                    top = AppTheme.spaceMedium,
                    bottom = AppTheme.spaceMedium,
                    end = AppTheme.spaceSmall,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = AppIcons.Repeat,
                contentDescription = null,
                tint = TaskColor,
            )
            Spacer(modifier = Modifier.width(AppTheme.spaceMedium))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.task.title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.task.pinnedAt != null) PinnedMarker()
                }
                val endDay = item.task.endDay
                Text(
                    text = if (endDay == null) {
                        recurrenceCadenceLabel(item.task)
                    } else {
                        stringResource(
                            R.string.recurrenceUntil,
                            recurrenceCadenceLabel(item.task),
                            AppDateFormatUtils.formatShortDate(endDay),
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(
                        R.string.recurringTasksNextDue,
                        AppDateFormatUtils.formatDue(
                            item.task.due,
                            dateFmt.dateFormatCode,
                            dateFmt.use24HourFormat
                        )
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = quantityString(
                        R.plurals.recurringTasksCompletedCount,
                        item.completed.size,
                        0,
                        item.completed.size,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (item.subtasks.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    SubtaskProgressRow(
                        completed = item.subtasks.count { it.isCompleted },
                        total = item.subtasks.size,
                        barColor = borderColor,
                    )
                }
                if (tags.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(AppTheme.spaceXSmall))
                    TagChips(tags)
                }
            }
            // Quick-complete only makes sense for actionable occurrences; far-future ones are
            // completed early through the detail page instead.
            if (status != RecurringStatus.SCHEDULED) {
                NeoIconButton(
                    onClick = onSkip,
                    icon = AppIcons.StepOver,
                    contentDescription = stringResource(R.string.recurringTaskSkipDescription),
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.width(AppTheme.spaceSmall))
                NeoIconButton(
                    onClick = onComplete,
                    icon = AppIcons.Check,
                    contentDescription = stringResource(R.string.recurringTaskCompleteNow),
                    contentColor = SuccessColor,
                )
            }
        }
    }
}
