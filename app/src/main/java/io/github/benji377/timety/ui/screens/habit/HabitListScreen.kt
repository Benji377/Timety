package io.github.benji377.timety.ui.screens.habit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitSchedule
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.data.model.habit.schedule
import io.github.benji377.timety.data.model.tag.TagEntity
import io.github.benji377.timety.data.repository.AccordionKey
import io.github.benji377.timety.ui.components.common.ExpansionSection
import io.github.benji377.timety.ui.components.common.NeoFab
import io.github.benji377.timety.ui.components.common.NeoIconButton
import io.github.benji377.timety.ui.components.common.NeoOutlinedTextField
import io.github.benji377.timety.ui.components.common.NeoTopBar
import io.github.benji377.timety.ui.components.common.TagFilterRow
import io.github.benji377.timety.ui.components.habit.AllPausedBanner
import io.github.benji377.timety.ui.components.habit.GroupedHabitsSection
import io.github.benji377.timety.ui.components.habit.HabitCheckInNoteHost
import io.github.benji377.timety.ui.components.habit.HabitHistorySheet
import io.github.benji377.timety.ui.components.habit.HabitListTile
import io.github.benji377.timety.ui.components.habit.PausedHabitRow
import io.github.benji377.timety.ui.screens.task.HabitMockup
import io.github.benji377.timety.ui.screens.task.QuietRecurringRow
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import io.github.benji377.timety.ui.components.habit.StackSettingsDialog
import io.github.benji377.timety.ui.components.habit.rememberHabitCheckIn
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.HabitColor
import io.github.benji377.timety.ui.theme.InfoColor
import io.github.benji377.timety.ui.theme.SuccessColor
import io.github.benji377.timety.ui.theme.WarningColor
import io.github.benji377.timety.ui.utils.LocalClock
import io.github.benji377.timety.ui.viewmodel.AppViewModelProvider
import io.github.benji377.timety.ui.viewmodel.HabitViewModel
import io.github.benji377.timety.ui.viewmodel.SettingsViewModel
import io.github.benji377.timety.ui.viewmodel.TagViewModel
import io.github.benji377.timety.ui.viewmodel.activityScopedViewModel
import io.github.benji377.timety.util.habit.HabitPauses
import io.github.benji377.timety.util.habit.HabitUtils
import io.github.benji377.timety.util.habit.StackLock
import io.github.benji377.timety.util.habit.isPausedOn
import io.github.benji377.timety.util.tag.TagFilter
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Lists the user's habits grouped into due-today, upcoming, and done sections for the current day.
 */
@Composable
fun HabitListScreen(
    viewModel: HabitViewModel = viewModel(factory = AppViewModelProvider.Factory),
    settingsViewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
    onNavigateToHabitDetail: (String?) -> Unit,
    onNavigateToQuickHabits: () -> Unit = {},
    onNavigateToGoals: () -> Unit = {},
    tagViewModel: TagViewModel = activityScopedViewModel(),
) {
    val clock = LocalClock.current
    val allHabitsWithCompletions by viewModel.habitsWithCompletions.collectAsState()
    // MOCKUP (#357): archived habits leave every list but their own section.
    val (archivedHabits, habitsWithCompletions) = allHabitsWithCompletions.partition { it.habit.id in HabitMockup.archivedOn }
    val isArchivedExpanded by settingsViewModel.accordionExpanded(AccordionKey.HABITS_ARCHIVED).collectAsState()
    val habitTags by tagViewModel.habitTags.collectAsState()
    val use24HourFormat by settingsViewModel.use24HourFormat.collectAsState()
    val isDueTodayExpanded by settingsViewModel.accordionExpanded(AccordionKey.HABITS_DUE_TODAY)
        .collectAsState()
    val isUpcomingExpanded by settingsViewModel.accordionExpanded(AccordionKey.HABITS_UPCOMING)
        .collectAsState()
    val isDoneExpanded by settingsViewModel.accordionExpanded(AccordionKey.HABITS_DONE)
        .collectAsState()
    val isPausedExpanded by settingsViewModel.accordionExpanded(AccordionKey.HABITS_PAUSED)
        .collectAsState()
    val pauses by viewModel.pauses.collectAsState()
    var historySheetFor by remember { mutableStateOf<HabitWithCompletions?>(null) }
    // Remembered once for the screen: a habit that finishes its day moves to the Done section, and
    // a per-row scope would leave with the row and take the Undo snackbar along.
    val checkIn = rememberHabitCheckIn(viewModel, settingsViewModel)
    var searchQuery by remember { mutableStateOf("") }
    var reorderMode by remember { mutableStateOf(false) }
    val unorderedStacks by viewModel.unorderedStacks.collectAsState()
    // The stack whose settings pop-up is open.
    var editingStack by rememberSaveable { mutableStateOf<String?>(null) }
    editingStack?.let { name ->
        StackSettingsDialog(
            stackName = name,
            inOrder = name !in unorderedStacks,
            onSave = { newName, inOrder, onResult -> viewModel.saveStack(name, newName, inOrder, onResult) },
            onDismiss = { editingStack = null },
        )
    }
    var selectedTagIds by remember { mutableStateOf(emptySet<String>()) }
    val usedTags = remember(habitsWithCompletions, habitTags) {
        TagFilter.usedTags(habitsWithCompletions.map { it.habit.id }, habitTags)
    }
    val activeTagIds = TagFilter.activeIds(selectedTagIds, usedTags)

    // Habits have no description field (unlike tasks), so search matches name and notes.
    val filteredHabits = remember(habitsWithCompletions, searchQuery, activeTagIds, habitTags) {
        val tagged = TagFilter.filter(habitsWithCompletions, activeTagIds, habitTags) { it.habit.id }
        if (searchQuery.isBlank()) tagged
        else tagged.filter { hwc ->
            hwc.habit.name.lowercase().contains(searchQuery.lowercase()) ||
                    hwc.habit.notes?.lowercase()?.contains(searchQuery.lowercase()) == true
        }
    }

    HabitCheckInNoteHost(viewModel)
    Scaffold(
        topBar = {
            NeoTopBar(
                title = stringResource(R.string.habitsListTitle),
                actions = {
                    NeoIconButton(
                        onClick = onNavigateToGoals,
                        icon = AppIcons.Flag,
                        contentDescription = stringResource(R.string.goalsTitle),
                        modifier = Modifier.padding(end = AppTheme.spaceSmall),
                    )
                    NeoIconButton(
                        onClick = onNavigateToQuickHabits,
                        icon = AppIcons.Alarm,
                        contentDescription = stringResource(R.string.quickHabitsTitle),
                        modifier = Modifier.padding(end = AppTheme.spaceSmall),
                    )
                }
            )
        },
        floatingActionButton = {
            NeoFab(
                onClick = { onNavigateToHabitDetail(null) },
                containerColor = HabitColor
            )
        }
    ) { paddingValues ->
        if (habitsWithCompletions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(R.string.habitScreenEmpty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, top = 8.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NeoOutlinedTextField(
                        value = searchQuery,
                        onValueChange = {
                            searchQuery = it; if (it.isNotEmpty()) reorderMode = false
                        },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(stringResource(R.string.habitListSearchHint)) },
                        leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                        singleLine = true,
                        shape = AppTheme.brNeo
                    )
                    Spacer(modifier = Modifier.width(AppTheme.spaceSmall))
                    NeoIconButton(
                        onClick = {
                            reorderMode = !reorderMode
                            if (reorderMode) {
                                searchQuery = ""
                                selectedTagIds = emptySet()
                            }
                        },
                        icon = AppIcons.DragHandle,
                        contentDescription = stringResource(R.string.habitListReorderToggleTooltip),
                        contentColor = if (reorderMode) HabitColor
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                val bannerDay = LocalDate.now(clock)
                HabitPauses.currentOrNext(pauses, null, bannerDay)?.takeIf { it.covers(bannerDay) }?.let { pause ->
                    AllPausedBanner(
                        pause = pause,
                        today = bannerDay,
                        onResume = { viewModel.endPause(pause) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp, top = 8.dp, end = 8.dp),
                    )
                }

                // Hidden while reordering: a filtered list can't be reordered.
                if (!reorderMode) {
                    TagFilterRow(
                        allColor = HabitColor,
                        tags = usedTags,
                        selectedIds = activeTagIds,
                        onSelectionChange = { selectedTagIds = it },
                        modifier = Modifier.padding(top = AppTheme.spaceSmall),
                    )
                }

                if (filteredHabits.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(R.string.habitListFilterNoMatch),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val today = LocalDate.now(clock)
                    val dueToday = mutableListOf<HabitWithCompletions>()
                    val upcoming = mutableListOf<HabitWithCompletions>()
                    val done = mutableListOf<HabitWithCompletions>()
                    val paused = mutableListOf<HabitWithCompletions>()
                    // Judged on every habit, so a tag filter can't make a stack look finished.
                    val finishedStacks = HabitUtils.finishedStacksOn(habitsWithCompletions, today)

                    filteredHabits.forEach { hwc ->
                        val stackName = hwc.habit.stackName
                        val isDone = HabitUtils.isCompletedOn(hwc, today) || HabitUtils.isPeriodGoalMet(hwc, today)
                        when {
                            hwc.isPausedOn(today) -> paused.add(hwc)
                            // A done step stays with its stack until the whole stack is done.
                            isDone && (stackName == null || stackName in finishedStacks) -> done.add(hwc)
                            isDone -> dueToday.add(hwc)
                            HabitUtils.isHabitDueToday(hwc, today) -> dueToday.add(hwc)
                            else -> upcoming.add(hwc)
                        }
                    }

                    // One accordion of the list; all three differ only in what they hold.
                    @Composable
                    fun HabitSection(
                        title: String,
                        color: Color,
                        key: AccordionKey,
                        expanded: Boolean,
                        habits: List<HabitWithCompletions>,
                    ) {
                        ExpansionSection(
                            title = "$title (${habits.size})",
                            color = color,
                            expanded = expanded,
                            onExpandedChange = { settingsViewModel.setAccordionExpanded(key, it) },
                        ) {
                            GroupedHabitsSection(
                                habits = habits,
                                allHabitsForStacks = habitsWithCompletions,
                                targetDate = today,
                                isReorderMode = reorderMode,
                                // Reorder mode shows the real order, pins aside.
                                pinnedFirst = !reorderMode,
                                unorderedStacks = unorderedStacks,
                                onEditStack = { editingStack = it },
                                onStandaloneReordered = { newOrder ->
                                    viewModel.commitStandaloneReorder(newOrder.map { it.habit })
                                },
                                onStacksReordered = viewModel::commitStacksReorder,
                                onStackReordered = { stackName, newOrder ->
                                    viewModel.commitStackReorder(
                                        stackName,
                                        newOrder.map { it.habit })
                                },
                            ) { habit, isDone, isStacked, lock, isReorderMode ->
                                HabitTileWrapper(
                                    hwc = habit,
                                    isDone = isDone,
                                    isStacked = isStacked,
                                    lock = lock,
                                    isReorderMode = isReorderMode,
                                    viewModel = viewModel,
                                    onCheckIn = checkIn,
                                    use24HourFormat = use24HourFormat,
                                    tags = habitTags[habit.habit.id].orEmpty(),
                                    onNavigateToHabitDetail = onNavigateToHabitDetail,
                                    onOpenHistory = { historySheetFor = habit },
                                )
                            }
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 80.dp)
                    ) {
                        if (dueToday.isNotEmpty()) {
                            item {
                                HabitSection(
                                    title = stringResource(R.string.commonTimeDueToday),
                                    color = WarningColor,
                                    key = AccordionKey.HABITS_DUE_TODAY,
                                    expanded = isDueTodayExpanded,
                                    habits = dueToday,
                                )
                            }
                        }
                        if (upcoming.isNotEmpty()) {
                            item {
                                HabitSection(
                                    title = stringResource(R.string.commonTimeUpcoming),
                                    color = InfoColor,
                                    key = AccordionKey.HABITS_UPCOMING,
                                    expanded = isUpcomingExpanded,
                                    habits = upcoming,
                                )
                            }
                        }
                        if (done.isNotEmpty()) {
                            item {
                                HabitSection(
                                    title = stringResource(R.string.commonTimeDone),
                                    color = SuccessColor,
                                    key = AccordionKey.HABITS_DONE,
                                    expanded = isDoneExpanded,
                                    habits = done,
                                )
                            }
                        }
                        if (paused.isNotEmpty()) {
                            item {
                                ExpansionSection(
                                    title = "${stringResource(R.string.habitListSectionPaused)} (${paused.size})",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    icon = AppIcons.PauseFilled,
                                    expanded = isPausedExpanded,
                                    onExpandedChange = {
                                        settingsViewModel.setAccordionExpanded(AccordionKey.HABITS_PAUSED, it)
                                    },
                                ) {
                                    Column {
                                        paused.forEach { hwc ->
                                            PausedHabitRow(
                                                hwc = hwc,
                                                pause = HabitPauses.coveringOn(hwc.pauses, today) ?: return@forEach,
                                                onTap = { onNavigateToHabitDetail(hwc.habit.id) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (archivedHabits.isNotEmpty() && !reorderMode) {
                            item {
                                ExpansionSection(
                                    title = "${stringResource(R.string.sectionArchived)} (${archivedHabits.size})",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    icon = AppIcons.Archive,
                                    expanded = isArchivedExpanded,
                                    onExpandedChange = {
                                        settingsViewModel.setAccordionExpanded(AccordionKey.HABITS_ARCHIVED, it)
                                    },
                                ) {
                                    Column {
                                        archivedHabits.forEach { hwc ->
                                            QuietRecurringRow(
                                                title = hwc.habit.name,
                                                icon = AppIcons.Archive,
                                                trailing = stringResource(
                                                    R.string.archivedOn,
                                                    AppDateFormatUtils.formatShortDate(HabitMockup.archivedOn.getValue(hwc.habit.id)),
                                                ),
                                                onTap = { onNavigateToHabitDetail(hwc.habit.id) },
                                                color = Color(hwc.habit.colorValue),
                                                horizontalPadding = AppTheme.spaceLarge,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val sheetHabit = historySheetFor?.let { hwc ->
        habitsWithCompletions.find { it.habit.id == hwc.habit.id } ?: hwc
    }
    if (sheetHabit != null) {
        HabitHistorySheet(
            habitWithCompletions = sheetHabit,
            viewModel = viewModel,
            onDismissRequest = { historySheetFor = null },
        )
    }
}

@Composable
private fun HabitTileWrapper(
    hwc: HabitWithCompletions,
    isDone: Boolean,
    isStacked: Boolean,
    lock: StackLock,
    isReorderMode: Boolean,
    viewModel: HabitViewModel,
    onCheckIn: (HabitEntity) -> Unit,
    use24HourFormat: Boolean,
    tags: List<TagEntity>,
    onNavigateToHabitDetail: (String?) -> Unit,
    onOpenHistory: () -> Unit,
) {
    val clock = LocalClock.current
    val habit = hwc.habit
    val completionsThisPeriod = HabitUtils.getCompletionsThisPeriod(hwc, LocalDate.now(clock), includeToday = true)

    var subtitleText = HabitUtils.buildHabitSubtitle(habit, completionsThisPeriod)
    val reminderTimes = HabitUtils.parseReminderTimes(habit.reminderTimes)
    // Monthly habits never remind, even with times carried over from a backup.
    val schedule = habit.schedule
    if (reminderTimes.isNotEmpty() && schedule !is HabitSchedule.PerMonth) {
        val locale = LocalLocale.current.platformLocale
        val formatter = remember(use24HourFormat, locale) {
            DateTimeFormatter.ofPattern(if (use24HourFormat) "HH:mm" else "hh:mm a", locale)
        }
        val formatted = reminderTimes.joinToString(", ") {
            LocalTime.of(it / 60, it % 60).format(formatter)
        }
        subtitleText += " | $formatted"
    }

    val target = when (schedule) {
        is HabitSchedule.PerWeek -> schedule.target
        is HabitSchedule.PerMonth -> schedule.target
        HabitSchedule.Daily, is HabitSchedule.OnWeekdays -> null
    }
    val progressValue = target?.takeIf { !isDone }?.let { completionsThisPeriod.toFloat() / it }

    HabitListTile(
        habit = habit,
        isCompleted = isDone,
        checkInsToday = HabitUtils.countOn(hwc, LocalDate.now(clock)),
        isStacked = isStacked,
        lock = lock,
        isReorderMode = isReorderMode,
        subtitleText = subtitleText,
        tags = tags,
        progressValue = progressValue,
        onToggleCompleted = { onCheckIn(habit) },
        onMarkPastCompletion = onOpenHistory,
        onTap = { onNavigateToHabitDetail(habit.id) },
        onDelete = { viewModel.deleteHabit(habit) },
    )
}
