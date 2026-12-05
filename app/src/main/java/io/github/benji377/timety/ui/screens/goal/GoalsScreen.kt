package io.github.benji377.timety.ui.screens.goal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.goal.GoalWithEntries
import io.github.benji377.timety.data.model.tag.TagEntity
import io.github.benji377.timety.ui.components.common.BackNavigationIcon
import io.github.benji377.timety.ui.components.common.DigitsOnly
import io.github.benji377.timety.ui.components.common.ExpansionSection
import io.github.benji377.timety.ui.components.common.NeoAlertDialog
import io.github.benji377.timety.ui.components.common.NeoButton
import io.github.benji377.timety.ui.components.common.NeoCard
import io.github.benji377.timety.ui.components.common.NeoDateTimePickerDialog
import io.github.benji377.timety.ui.components.common.NeoFab
import io.github.benji377.timety.ui.components.common.NeoIconButton
import io.github.benji377.timety.ui.components.common.NeoOutlinedTextField
import io.github.benji377.timety.ui.components.common.NeoPickerField
import io.github.benji377.timety.ui.components.common.NeoProgressBar
import io.github.benji377.timety.ui.components.common.NeoTextButton
import io.github.benji377.timety.ui.components.common.NeoTopBar
import io.github.benji377.timety.ui.components.common.TagChips
import io.github.benji377.timety.ui.components.common.TagFilterRow
import io.github.benji377.timety.ui.components.common.rememberAutoFocus
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.GoalColor
import io.github.benji377.timety.ui.theme.SuccessColor
import io.github.benji377.timety.ui.theme.forText
import io.github.benji377.timety.ui.utils.LocalClock
import io.github.benji377.timety.ui.utils.LocalDateFormatSettings
import io.github.benji377.timety.ui.viewmodel.AppViewModelProvider
import io.github.benji377.timety.ui.viewmodel.GoalViewModel
import io.github.benji377.timety.ui.viewmodel.TagViewModel
import io.github.benji377.timety.ui.viewmodel.activityScopedViewModel
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import io.github.benji377.timety.util.habit.HabitIcons
import io.github.benji377.timety.util.stats.GoalPace
import io.github.benji377.timety.util.stats.GoalPaceStatus
import io.github.benji377.timety.util.tag.TagFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/**
 * Lists the user's goals: active ones as cards with an expected-vs-actual pace indicator and a
 * quick log button, finished ones in a collapsed Completed section.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalsScreen(
    onNavigateBack: () -> Unit,
    onNavigateToGoalDetail: (String?) -> Unit,
    viewModel: GoalViewModel = viewModel(factory = AppViewModelProvider.Factory),
    tagViewModel: TagViewModel = activityScopedViewModel(),
) {
    val goals by viewModel.goalsWithEntries.collectAsState()
    val goalTags by tagViewModel.goalTags.collectAsState()
    var selectedTagIds by remember { mutableStateOf(emptySet<String>()) }
    val usedTags = remember(goals, goalTags) { TagFilter.usedTags(goals.map { it.goal.id }, goalTags) }
    val activeTagIds = TagFilter.activeIds(selectedTagIds, usedTags)
    val visibleGoals = TagFilter.filter(goals, activeTagIds, goalTags) { it.goal.id }
    val (completed, active) = visibleGoals.partition { it.goal.completedAt != null }
    var entryDialogFor by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            NeoTopBar(
                title = stringResource(R.string.goalsTitle),
                navigationIcon = {
                    BackNavigationIcon(onClick = onNavigateBack)
                }
            )
        },
        floatingActionButton = {
            NeoFab(
                onClick = { onNavigateToGoalDetail(null) },
                containerColor = GoalColor,
                contentDescription = stringResource(R.string.goalsLabelAdd),
            )
        },
    ) { paddingValues ->
        // With no goals at all, the hint sits mid-screen like the other empty lists.
        if (goals.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = AppTheme.spaceLarge),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.goalsEmpty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(
                top = AppTheme.spaceSmall,
                // Keep the last card's log button clear of the FAB.
                bottom = AppTheme.space3XLarge,
            ),
        ) {
            item {
                TagFilterRow(
                    allColor = GoalColor,
                    tags = usedTags,
                    selectedIds = activeTagIds,
                    onSelectionChange = { selectedTagIds = it },
                    contentPadding = PaddingValues(horizontal = AppTheme.spaceLarge),
                )
            }

            if (visibleGoals.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(AppTheme.space3XLarge),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(R.string.tagFilterNoMatch),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            items(active, key = { it.goal.id }) { goalWithEntries ->
                GoalCard(
                    goalWithEntries = goalWithEntries,
                    tags = goalTags[goalWithEntries.goal.id].orEmpty(),
                    onTap = { onNavigateToGoalDetail(goalWithEntries.goal.id) },
                    onLogProgress = { entryDialogFor = goalWithEntries.goal.id },
                    modifier = Modifier.padding(
                        horizontal = AppTheme.spaceLarge,
                        vertical = AppTheme.spaceSmall,
                    ),
                )
            }

            if (completed.isNotEmpty()) {
                item {
                    ExpansionSection(
                        title = "${stringResource(R.string.goalsSectionCompleted)} (${completed.size})",
                        color = SuccessColor,
                        initiallyExpanded = false,
                    ) {
                        Column {
                            completed.forEach { goalWithEntries ->
                                GoalCard(
                                    goalWithEntries = goalWithEntries,
                                    tags = goalTags[goalWithEntries.goal.id].orEmpty(),
                                    onTap = { onNavigateToGoalDetail(goalWithEntries.goal.id) },
                                    onLogProgress = null,
                                    modifier = Modifier.padding(vertical = AppTheme.spaceSmall),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    entryDialogFor?.let { goalId ->
        val goal = goals.find { it.goal.id == goalId }?.goal
        if (goal != null) {
            GoalEntryDialog(
                unitLabel = goal.unitLabel,
                onConfirm = { value, timestamp ->
                    viewModel.addEntry(goalId, value, timestamp)
                    entryDialogFor = null
                },
                onDismiss = { entryDialogFor = null },
            )
        }
    }
}

/**
 * One goal as a card: icon swatch, name, `12 / 30 km` readout, a progress bar with a tick mark at
 * the pace-expected position, and the ahead/behind and days-left lines. Completed goals swap the
 * pace details for the completion date and drop the log button.
 */
@Composable
private fun GoalCard(
    goalWithEntries: GoalWithEntries,
    tags: List<TagEntity>,
    onTap: () -> Unit,
    onLogProgress: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val goal = goalWithEntries.goal
    val goalColor = Color(goal.colorValue)
    val progress = goalWithEntries.progress
    val isCompleted = goal.completedAt != null
    val dateFmt = LocalDateFormatSettings.current

    NeoCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onTap,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppTheme.spaceLarge),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(AppTheme.brNeo)
                    // Chrome badge: a flat neutral fill (not an alpha-faded tint of goalColor) plus
                    // a solid goalColor border, so the goalColor-tinted icon on top keeps full
                    // contrast against the background - same bordered-badge language as the habit
                    // toggle circle in HabitListTile.
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .border(
                        BorderStroke(AppTheme.borderHairline, goalColor),
                        AppTheme.brNeo,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = HabitIcons.iconAt(goal.iconCodePoint),
                    contentDescription = null,
                    tint = goalColor,
                )
            }
            Spacer(Modifier.width(AppTheme.spaceLarge))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = goal.name,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(
                        R.string.goalProgressLabel,
                        progress, goal.targetValue, goal.unitLabel,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(AppTheme.spaceSmall))
                PacedProgressBar(
                    progressFraction = if (goal.targetValue > 0) {
                        progress.toFloat() / goal.targetValue
                    } else 1f,
                    // The tick is pace guidance for active goals only.
                    expectedFraction = if (isCompleted) null else goalPace(goalWithEntries).expectedFraction,
                    color = if (isCompleted) SuccessColor else goalColor,
                )
                Spacer(Modifier.height(AppTheme.spaceSmall))
                val completedAt = goal.completedAt
                if (completedAt != null) {
                    Text(
                        text = stringResource(
                            R.string.goalCompletedOn,
                            AppDateFormatUtils.formatDate(completedAt, dateFmt.dateFormatCode),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = SuccessColor.forText(),
                    )
                } else {
                    PaceSummaryRow(goalWithEntries)
                }
                if (tags.isNotEmpty()) {
                    Spacer(Modifier.height(AppTheme.spaceSmall))
                    TagChips(tags)
                }
            }
            if (onLogProgress != null) {
                Spacer(Modifier.width(AppTheme.spaceMedium))
                // Solid fill + border instead of a tonal alpha container, matching the icon badge
                // above: a flat neutral background keeps the goalColor icon readable.
                NeoIconButton(
                    onClick = onLogProgress,
                    icon = AppIcons.Add,
                    contentDescription = stringResource(R.string.goalsLabelLogProgress),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = goalColor,
                )
            }
        }
    }
}

/** The "ahead/behind by N unit" and "N days left / overdue" line under an active goal's bar. */
@Composable
private fun PaceSummaryRow(goalWithEntries: GoalWithEntries) {
    val clock = LocalClock.current
    val goal = goalWithEntries.goal
    val pace = goalPace(goalWithEntries)
    val daysLeft = GoalPace.daysLeft(goal, LocalDate.now(clock)).toInt()
    // Outside the on-pace band the gap is at least one unit, even where rounding says zero.
    val gap = abs(goalWithEntries.progress - pace.expectedValue).coerceAtLeast(1)

    val paceText = when (pace.status) {
        GoalPaceStatus.AHEAD -> stringResource(R.string.goalPaceAhead, gap, goal.unitLabel)
        GoalPaceStatus.BEHIND, GoalPaceStatus.OVERDUE -> stringResource(R.string.goalPaceBehind, gap, goal.unitLabel)
        GoalPaceStatus.ON_PACE -> stringResource(R.string.goalPaceOnTrack)
    }
    val paceColor = when (pace.status) {
        GoalPaceStatus.BEHIND, GoalPaceStatus.OVERDUE -> MaterialTheme.colorScheme.error
        GoalPaceStatus.AHEAD, GoalPaceStatus.ON_PACE -> SuccessColor
    }
    val deadlineText = when {
        daysLeft > 0 -> pluralStringResource(R.plurals.goalDaysLeft, daysLeft, daysLeft)
        daysLeft == 0 -> stringResource(R.string.goalDueToday)
        else -> pluralStringResource(R.plurals.goalDaysOverdue, -daysLeft, -daysLeft)
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = paceText,
            style = MaterialTheme.typography.bodySmall,
            color = paceColor.forText(),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = deadlineText,
            style = MaterialTheme.typography.bodySmall,
            color = if (daysLeft < 0) {
                MaterialTheme.colorScheme.error.forText()
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

/** The pace of an active goal as of today, the same as Stats shows. */
@Composable
@ReadOnlyComposable
private fun goalPace(goalWithEntries: GoalWithEntries): GoalPace = GoalPace.of(
    goalWithEntries.goal,
    goalWithEntries.progress,
    LocalDate.now(LocalClock.current),
    ZoneId.systemDefault(),
)

/** Progress bar with an optional vertical tick mark at the pace-expected fraction. */
@Composable
private fun PacedProgressBar(
    progressFraction: Float,
    expectedFraction: Float?,
    color: Color,
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        NeoProgressBar(
            progress = { progressFraction.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp),
            color = color,
            // A tinted track: the theme's surfaceVariant is nearly the card color, which would
            // leave the unfilled part of the bar invisible.
            trackColor = color.copy(alpha = 0.2f),
        )
        if (expectedFraction != null && expectedFraction > 0f) {
            // Right-aligned inside a box that spans exactly the expected fraction of the width,
            // which lands the tick at that fraction without measuring pixel positions.
            Box(
                modifier = Modifier
                    .fillMaxWidth(expectedFraction.coerceIn(0f, 1f))
                    .height(10.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(10.dp)
                        .background(MaterialTheme.colorScheme.onSurface),
                )
            }
        }
    }
}

/**
 * Dialog for logging a progress increment: an integer amount (default 1) and an editable
 * timestamp defaulting to now, so yesterday's run can still be logged honestly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoalEntryDialog(
    unitLabel: String,
    onConfirm: (value: Int, timestamp: Instant) -> Unit,
    onDismiss: () -> Unit,
) {
    val clock = LocalClock.current
    var valueText by remember { mutableStateOf("1") }
    var timestamp by remember { mutableStateOf(clock.instant()) }
    var showDateTimePicker by remember { mutableStateOf(false) }
    val dateFmt = LocalDateFormatSettings.current
    val value = valueText.toIntOrNull() ?: 0

    NeoAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.goalEntryDialogTitle)) },
        text = {
            Column {
                NeoOutlinedTextField(
                    value = valueText,
                    onValueChange = { valueText = it },
                    inputTransformation = DigitsOnly(maxLength = 6),
                    label = { Text("${stringResource(R.string.goalEntryDialogLabelValue)} ($unitLabel)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    selectAllInitially = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(rememberAutoFocus()),
                )
                Spacer(Modifier.height(AppTheme.spaceLarge))
                val dateLabel = stringResource(R.string.goalEntryDialogLabelDate)
                NeoPickerField(
                    value = AppDateFormatUtils.formatDateTime(
                        timestamp,
                        dateFmt.dateFormatCode,
                        dateFmt.use24HourFormat,
                    ),
                    label = dateLabel,
                    onClick = { showDateTimePicker = true },
                    trailingIcon = { Icon(AppIcons.EditFilled, null) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            NeoButton(
                enabled = value >= 1,
                onClick = { onConfirm(value, timestamp) },
            ) { Text(stringResource(R.string.commonLabelConfirm)) }
        },
        dismissButton = {
            NeoTextButton(onClick = onDismiss) { Text(stringResource(R.string.commonLabelCancel)) }
        },
    )

    if (showDateTimePicker) {
        val zoned = timestamp.atZone(ZoneId.systemDefault())
        NeoDateTimePickerDialog(
            initialDate = timestamp,
            initialHour = zoned.hour,
            initialMinute = zoned.minute,
            onConfirm = { date, hour, minute ->
                timestamp = date.atTime(hour, minute)
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
                showDateTimePicker = false
            },
            onDismiss = { showDateTimePicker = false },
        )
    }
}
