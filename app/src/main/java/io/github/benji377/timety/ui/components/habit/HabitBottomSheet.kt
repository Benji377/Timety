package io.github.benji377.timety.ui.components.habit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.ui.components.common.ConfirmationDialog
import io.github.benji377.timety.ui.components.common.NeoTimePickerDialog
import io.github.benji377.timety.ui.components.common.NoteText
import io.github.benji377.timety.ui.components.common.rememberFullHeightSheetState
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.ErrorColor
import io.github.benji377.timety.ui.theme.HabitColor
import io.github.benji377.timety.ui.theme.SuccessColor
import io.github.benji377.timety.ui.utils.LocalDateFormatSettings
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import io.github.benji377.timety.ui.viewmodel.HabitViewModel
import io.github.benji377.timety.util.habit.HabitRates
import io.github.benji377.timety.util.habit.isPausedOn
import io.github.benji377.timety.ui.utils.LocalClock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

/** [HabitBottomSheet] wired to [viewModel]'s backfill, delete and note actions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitHistorySheet(
    habitWithCompletions: HabitWithCompletions,
    viewModel: HabitViewModel,
    onDismissRequest: () -> Unit,
) {
    val habitId = habitWithCompletions.habit.id
    HabitBottomSheet(
        habitWithCompletions = habitWithCompletions,
        onDismissRequest = onDismissRequest,
        onDateSelected = { viewModel.markCompletionOnDate(habitId, it) },
        onDateDeselected = { viewModel.unmarkCompletionOnDate(habitId, it) },
        onDeleteCompletion = { viewModel.deleteCompletion(it) },
        onSaveNote = { completion, note -> viewModel.setCompletionNote(completion, note) },
    )
}

/**
 * Bottom sheet showing a habit's completion history: stat summary, a month calendar, and a
 * chronological timeline. Tapping a past date adds a check-in, or removes the latest once the
 * day reached its target; the timeline deletes single check-ins and adds or edits their notes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitBottomSheet(
    habitWithCompletions: HabitWithCompletions,
    onDismissRequest: () -> Unit,
    onDateSelected: (Instant) -> Unit,
    onDateDeselected: (LocalDate) -> Unit,
    onDeleteCompletion: (HabitCompletionEntity) -> Unit,
    onSaveNote: (HabitCompletionEntity, String) -> Unit,
    sheetState: SheetState = rememberFullHeightSheetState(),
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    ) {
        Box(modifier = Modifier.fillMaxHeight(0.90f)) {
            UnifiedCalendarSheetContent(
                habitWithCompletions = habitWithCompletions,
                onDateSelected = onDateSelected,
                onDateDeselected = onDateDeselected,
                onDeleteCompletion = onDeleteCompletion,
                onSaveNote = onSaveNote,
            )
        }
    }
}

@Composable
private fun UnifiedCalendarSheetContent(
    habitWithCompletions: HabitWithCompletions,
    onDateSelected: (Instant) -> Unit,
    onDateDeselected: (LocalDate) -> Unit,
    onDeleteCompletion: (HabitCompletionEntity) -> Unit,
    onSaveNote: (HabitCompletionEntity, String) -> Unit,
) {
    val clock = LocalClock.current
    val today = remember { LocalDate.now(clock) }
    var displayedMonth by remember { mutableStateOf(YearMonth.from(today)) }

    val zone = ZoneId.systemDefault()
    val completions = remember(habitWithCompletions) {
        habitWithCompletions.completions.sortedByDescending { it.completionDate }
    }
    // Days that reached the target count as done; days with fewer check-ins are partial.
    val metDays = remember(habitWithCompletions) {
        HabitRates.completionDays(habitWithCompletions, zone).toSet()
    }
    val checkedInDays = remember(completions) {
        completions.map { it.completionDate.atZone(zone).toLocalDate() }.toSet()
    }

    val count30 = metDays.count { it.isAfter(today.minusDays(30)) }
    val count90 = metDays.count { it.isAfter(today.minusDays(90)) }
    val countAll = metDays.size

    var dateForRemoval by remember { mutableStateOf<LocalDate?>(null) }
    var dateForAdd by remember { mutableStateOf<LocalDate?>(null) }
    var noteTarget by remember { mutableStateOf<HabitCompletionEntity?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
    ) {
        Text(
            text = stringResource(R.string.habitHistoryTitle),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(AppTheme.spaceLarge),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppTheme.spaceLarge),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            HistoryStatCard(stringResource(R.string.habitHistoryStatLast30), count30.toString())
            HistoryStatCard(stringResource(R.string.habitHistoryStatLast90), count90.toString())
            HistoryStatCard(stringResource(R.string.habitHistoryStatTotal), countAll.toString())
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = AppTheme.spaceXLarge))

        // Calendar header.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppTheme.spaceLarge),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { displayedMonth = displayedMonth.minusMonths(1) }) {
                Icon(AppIcons.ChevronLeft, contentDescription = stringResource(R.string.commonLabelPrevious))
            }
            Text(
                text = AppDateFormatUtils.formatMonthYear(
                    displayedMonth.atDay(1)
                ),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            IconButton(onClick = { displayedMonth = displayedMonth.plusMonths(1) }) {
                Icon(AppIcons.ChevronRight, contentDescription = stringResource(R.string.commonLabelNext))
            }
        }

        Spacer(modifier = Modifier.height(AppTheme.spaceSmall))

        // Weekday header.
        val weekdayLabels = listOf(
            stringResource(R.string.commonWeekdayMon),
            stringResource(R.string.commonWeekdayTue),
            stringResource(R.string.commonWeekdayWed),
            stringResource(R.string.commonWeekdayThu),
            stringResource(R.string.commonWeekdayFri),
            stringResource(R.string.commonWeekdaySat),
            stringResource(R.string.commonWeekdaySun),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppTheme.spaceLarge, vertical = AppTheme.spaceSmall),
        ) {
            weekdayLabels.forEach { day ->
                Text(
                    text = day,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    fontSize = AppTheme.fsBodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Calendar grid.
        val daysInMonth = displayedMonth.lengthOfMonth()
        val firstDayOfWeek = displayedMonth.atDay(1).dayOfWeek.value // 1=Mon..7=Sun
        val emptySlotsPrefix = firstDayOfWeek - 1
        val cells: List<LocalDate?> = buildList {
            repeat(emptySlotsPrefix) { add(null) }
            for (day in 1..daysInMonth) add(displayedMonth.atDay(day))
            while (size % 7 != 0) add(null)
        }
        val rows = cells.chunked(7)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppTheme.spaceLarge),
            verticalArrangement = Arrangement.spacedBy(AppTheme.spaceSmall),
        ) {
            rows.forEach { rowCells ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AppTheme.spaceSmall),
                ) {
                    rowCells.forEach { date ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1.1f)
                        ) {
                            if (date == null) {
                                // Empty slot.
                            } else {
                                val isToday = date == today
                                val isCompleted = date in metDays
                                val isPartial = !isCompleted && date in checkedInDays
                                val isFuture = date.isAfter(today)
                                // Paused days, planned ones included, are outlined and unfilled,
                                // so a gap in the dots reads as a pause, not as a miss.
                                val isPaused = habitWithCompletions.isPausedOn(date)

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight()
                                        // Solid fill, not an alpha tint - matches the CalendarScreen
                                        // day-cell precedent: a flat neutral surface for a
                                        // clickable/past cell, transparent for a disabled future one.
                                        .background(
                                            color = if (isFuture || isPaused) Color.Transparent
                                            else MaterialTheme.colorScheme.surfaceContainerHighest,
                                            shape = AppTheme.brNeo,
                                        )
                                        .then(
                                            when {
                                                isToday -> Modifier.border(2.dp, HabitColor, AppTheme.brNeo)
                                                isPaused -> Modifier.border(
                                                    AppTheme.borderHairline,
                                                    MaterialTheme.colorScheme.outline,
                                                    AppTheme.brNeo,
                                                )
                                                else -> Modifier
                                            }
                                        )
                                        .clickable(enabled = !isFuture) {
                                            if (isCompleted) dateForRemoval = date else dateForAdd =
                                                date
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = date.dayOfMonth.toString(),
                                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                                        // A dimmed text tint (not a container fill) for the disabled
                                        // future state - the data-vs-chrome exemption for inactive
                                        // text/icon tints applies here, so this alpha stays.
                                        color = when {
                                            isFuture -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                                            isPaused -> MaterialTheme.colorScheme.onSurfaceVariant
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                    if (isCompleted) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .padding(bottom = 4.dp)
                                                .size(6.dp)
                                                .background(HabitColor, CircleShape),
                                        )
                                    } else if (isPartial) {
                                        // A ring, not a faded dot: started but short of the target.
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .padding(bottom = 4.dp)
                                                .size(6.dp)
                                                .border(1.dp, HabitColor, CircleShape),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(AppTheme.spaceLarge))
        HorizontalDivider()

        // Timeline.
        if (completions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.habitHistoryEmpty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(
                    top = AppTheme.spaceLarge,
                    bottom = AppTheme.space2XLarge
                ),
            ) {
                items(completions, key = { it.id }) { completion ->
                    val isLast = completion == completions.last()
                    TimelineItem(
                        completion = completion,
                        isLast = isLast,
                        onDelete = { onDeleteCompletion(completion) },
                        onEditNote = { noteTarget = completion },
                    )
                }
            }
        }
    }

    // Remove-completion confirmation dialog.
    val removalDate = dateForRemoval
    if (removalDate != null) {
        val formattedDate = AppDateFormatUtils.formatDate(
            removalDate,
            LocalDateFormatSettings.current.dateFormatCode
        )
        ConfirmationDialog(
            visible = true,
            title = stringResource(R.string.habitHistoryRemoveTitle),
            content = stringResource(R.string.habitHistoryRemoveCompletion, formattedDate),
            confirmLabel = stringResource(R.string.commonLabelRemove),
            confirmColor = ErrorColor,
            onConfirm = {
                onDateDeselected(removalDate)
                dateForRemoval = null
            },
            onDismiss = { dateForRemoval = null },
        )
    }

    noteTarget?.let { completion ->
        CheckInNoteDialog(
            title = stringResource(
                if (completion.note.isBlank()) R.string.habitHistoryAddNote else R.string.habitHistoryEditNote,
            ),
            hint = stringResource(R.string.habitCheckInNoteHint),
            dismissLabel = stringResource(R.string.commonLabelCancel),
            initialNote = completion.note,
            onSave = { note ->
                onSaveNote(completion, note)
                noteTarget = null
            },
            onDismiss = { noteTarget = null },
        )
    }

    // Add-completion time picker.
    val addDate = dateForAdd
    if (addDate != null) {
        val now = LocalTime.now(clock)
        NeoTimePickerDialog(
            initialHour = now.hour,
            initialMinute = now.minute,
            title = {
                Text(
                    stringResource(R.string.habitHistoryTimePrompt),
                    fontWeight = FontWeight.Normal,
                    style = MaterialTheme.typography.bodyLarge
                )
            },
            onConfirm = { hour, minute ->
                onDateSelected(addDate.atTime(hour, minute).atZone(zone).toInstant())
                dateForAdd = null
            },
            onDismiss = { dateForAdd = null },
        )
    }
}

@Composable
private fun HistoryStatCard(label: String, count: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = count,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = SuccessColor,
        )
        Text(
            text = label,
            fontSize = AppTheme.fsBodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun TimelineItem(
    completion: HabitCompletionEntity,
    isLast: Boolean,
    onDelete: () -> Unit,
    onEditNote: () -> Unit,
) {
    val dfs = LocalDateFormatSettings.current
    val dateLabel = AppDateFormatUtils.formatDate(
        completion.completionDate, dfs.dateFormatCode
    )
    val timeLabel = AppDateFormatUtils.formatTime(
        completion.completionDate, dfs.use24HourFormat
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(horizontal = AppTheme.spaceLarge),
    ) {
        // Left: timeline graphics (dot + connecting line).
        Box(
            modifier = Modifier
                .width(32.dp)
                .fillMaxHeight(),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (!isLast) {
                // Solid, not alpha-faded: the connector is chrome (a decorative timeline line), not
                // chart-interior data, so it follows the same "no alpha-blended fills" rule as every
                // other container/line in the app. Uses the outline ink color (as ModeTimeline's
                // connector line does) rather than HabitColor, so the line reads as structure and
                // the accent color stays reserved for the dots.
                Box(
                    modifier = Modifier
                        .padding(top = 16.dp)
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.outline),
                )
            }
            Box(
                modifier = Modifier
                    .padding(top = 12.dp)
                    .size(12.dp)
                    .background(HabitColor, CircleShape),
            )
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = AppTheme.spaceXLarge, top = AppTheme.spaceSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = dateLabel, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.habitHistoryCompletedAt, timeLabel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                )
                NoteText(completion.note, modifier = Modifier.padding(top = AppTheme.spaceXSmall))
            }
            IconButton(onClick = onEditNote) {
                Icon(
                    imageVector = AppIcons.EditNote,
                    contentDescription = stringResource(
                        if (completion.note.isBlank()) R.string.habitHistoryAddNote else R.string.habitHistoryEditNote,
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(AppTheme.iconSizeMedium),
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = AppIcons.Delete,
                    contentDescription = stringResource(R.string.habitHistoryRemoveTooltip),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(AppTheme.iconSizeMedium),
                )
            }
        }
    }
}
