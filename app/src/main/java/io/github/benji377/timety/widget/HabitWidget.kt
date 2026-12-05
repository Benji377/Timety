package io.github.benji377.timety.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.CheckBox
import androidx.compose.ui.graphics.Color
import androidx.glance.layout.fillMaxHeight
import androidx.glance.appwidget.CheckboxDefaults
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.itemsIndexed
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import io.github.benji377.timety.R
import io.github.benji377.timety.di.AppContainer
import io.github.benji377.timety.di.appContainer
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.ui.navigation.AppRoute
import io.github.benji377.timety.ui.navigation.BottomNavItem
import io.github.benji377.timety.ui.theme.HabitColor
import io.github.benji377.timety.ui.theme.SuccessColor
import io.github.benji377.timety.util.datetime.AppDateUtils
import io.github.benji377.timety.util.habit.HabitUtils
import io.github.benji377.timety.util.habit.StackLock
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.util.Locale

/** A single flattened row in the widget's habit list: a stack header/footer or a habit entry. */
internal sealed interface HabitWidgetRow {
    data class StackHeader(val name: String, val completed: Int, val total: Int) : HabitWidgetRow
    data class Habit(
        val id: String,
        val name: String,
        val subtitle: String,
        val isDone: Boolean,
        val lock: StackLock,
        val isStacked: Boolean,
        val color: Color,
    ) : HabitWidgetRow

    data object StackFooter : HabitWidgetRow
}

/** The habit widget's content: how many habits are due today, and their rows. */
internal data class HabitWidgetContent(val dueCount: Int, val rows: List<HabitWidgetRow>)

/** Today's due habits as the widget lists them, with each stacked habit's lock. */
internal suspend fun loadHabitWidgetContent(context: Context, appContainer: AppContainer): HabitWidgetContent {
    val habitRepository = appContainer.habitRepository
    val today = LocalDate.now(appContainer.clock)
    // Due-today/completed-today checks only look at the current Monday-based week, so a
    // week-bounded query is enough (padded a day for zone-edge completions).
    val weekCutoff = AppDateUtils.startOfWeekMonday(today)
        .minusDays(1)
        .atStartOfDay(java.time.ZoneId.systemDefault())
        .toInstant()
    val habits = habitRepository.allHabits.first()
    val completionsByHabit = habitRepository.getCompletionsSince(weekCutoff)
        .groupBy { it.habitId }
    val habitsWithCompletions = habits.map { habit ->
        HabitWithCompletions(
            habit = habit,
            completions = completionsByHabit[habit.id].orEmpty()
        )
    }

    val todayHabits = habitsWithCompletions.filter { HabitUtils.isHabitDueToday(it, today) }
    val unorderedStacks = habitRepository.getStacks().filter { !it.inOrder }.mapTo(mutableSetOf()) { it.name }
    return HabitWidgetContent(todayHabits.size, buildRows(context, todayHabits, today, unorderedStacks))
}

/** Stacks first, each with a header and its habits in unlock order, then standalone habits. */
private fun buildRows(
    context: Context,
    todayHabits: List<HabitWithCompletions>,
    today: LocalDate,
    unorderedStacks: Set<String>,
): List<HabitWidgetRow> {
    val completionStatus =
        todayHabits.associate { it.habit.id to HabitUtils.isCompletedOn(it, today) }

    val grouped = todayHabits
        .filter { !it.habit.stackName?.trim().isNullOrEmpty() }
        .groupBy { it.habit.stackName!!.trim() }
    val standalone = todayHabits.filter { it.habit.stackName?.trim().isNullOrEmpty() }

    return buildList {
        for ((stackName, stackHabitsList) in grouped) {
            // Locks follow the stack order, whatever order the rows are shown in.
            val locks = HabitUtils.stackLocksOn(stackHabitsList, today, stackName !in unorderedStacks)
            // Incomplete habits sort before completed ones within a stack, so completed items
            // sink to the bottom as they're checked off; ties break on the stored stack order.
            val stackHabits = stackHabitsList.sortedWith(
                compareBy<HabitWithCompletions> { completionStatus[it.habit.id] == true }
                    .thenBy { it.habit.stackOrder ?: 99 }
            )
            val completedInStack = stackHabits.count { completionStatus[it.habit.id] == true }
            add(HabitWidgetRow.StackHeader(stackName, completedInStack, stackHabits.size))
            stackHabits.forEach { hwc ->
                val isDone = completionStatus[hwc.habit.id] ?: false
                add(
                    HabitWidgetRow.Habit(
                        id = hwc.habit.id,
                        name = hwc.habit.name,
                        subtitle = frequencySubtitle(context, hwc, today),
                        isDone = isDone,
                        lock = locks[hwc.habit.id] ?: StackLock.NONE,
                        isStacked = true,
                        color = Color(hwc.habit.colorValue),
                    )
                )
            }
            add(HabitWidgetRow.StackFooter)
        }
        standalone.forEach { hwc ->
            add(
                HabitWidgetRow.Habit(
                    id = hwc.habit.id,
                    name = hwc.habit.name,
                    subtitle = frequencySubtitle(context, hwc, today),
                    isDone = completionStatus[hwc.habit.id] ?: false,
                    lock = StackLock.NONE,
                    isStacked = false,
                    color = Color(hwc.habit.colorValue),
                )
            )
        }
    }
}

/** The habit's schedule, or today's count for a habit done more than once a day. */
private fun frequencySubtitle(context: Context, hwc: HabitWithCompletions, today: LocalDate): String =
    if (hwc.habit.timesPerDay > 1) {
        "${HabitUtils.countOn(hwc, today).coerceAtMost(hwc.habit.timesPerDay)}/${hwc.habit.timesPerDay}"
    } else when (hwc.habit.frequency) {
        HabitFrequency.DAILY -> context.getString(R.string.habitFreqDaily)
        HabitFrequency.WEEKLY_EXACT -> {
            val days = HabitUtils.parseWeekdays(hwc.habit.targetWeekdays)
                .sorted()
                .joinToString(", ") {
                    AppDateUtils.weekdayToStringShort(Locale.getDefault(), it)
                }
            context.getString(R.string.habitFreqWeekly, days)
        }

        HabitFrequency.WEEKLY_FLEXIBLE -> context.getString(
            R.string.habitFreqFlexible,
            HabitUtils.getCompletionsThisPeriod(hwc, today),
            hwc.habit.targetCount ?: 0
        )

        HabitFrequency.MONTHLY_FLEXIBLE -> context.getString(
            R.string.habitFreqFlexibleMonth,
            HabitUtils.getCompletionsThisPeriod(hwc, today),
            hwc.habit.targetCount ?: 0
        )
    }

/** Home-screen widget showing today's due habits, see [loadHabitWidgetContent]. */
class HabitWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appContainer = context.appContainer
        val content = loadHabitWidgetContent(context, appContainer)
        provideContent {
            GlanceTheme(colors = TimetyWidgetColors) { WidgetContent(context, content.dueCount, content.rows) }
        }
    }

    @Composable
    private fun WidgetContent(context: Context, dueCount: Int, rows: List<HabitWidgetRow>) {
        val openHabitsTab = actionStartActivity(
            widgetNavIntent(context, BottomNavItem.Habits.route)
        )
        OutlinedBox(
            border = GlanceTheme.colors.outline,
            fill = GlanceTheme.colors.background,
            modifier = GlanceModifier.fillMaxSize(),
            corners = WidgetCorners.CARD,
            innerModifier = GlanceModifier.fillMaxSize(),
        ) {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .padding(12.dp)
                    .clickable(openHabitsTab),
            ) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = GlanceModifier.fillMaxWidth().padding(bottom = 8.dp)
                ) {
                    Text(
                        text = context.getString(R.string.widgetHabitsToday),
                        style = TextStyle(
                            color = widgetTextColor(HabitColor),
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        ),
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    Text(
                        text = "$dueCount",
                        style = TextStyle(
                            color = widgetTextColor(HabitColor),
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    )
                }

                if (rows.isEmpty()) {
                    Box(
                        modifier = GlanceModifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = context.getString(R.string.habitScreenEmpty),
                            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant)
                        )
                    }
                } else {
                    LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                        itemsIndexed(rows) { _, row -> RenderRow(context, row, openHabitsTab) }
                    }
                }
            }
        }
    }

    @Composable
    @android.annotation.SuppressLint("NonObservableLocale")
    private fun RenderRow(
        context: Context,
        row: HabitWidgetRow,
        openHabitsTab: androidx.glance.action.Action,
    ) {
        when (row) {
            // A stack is one outlined block, as in the app: header, habit rows, closing footer.
            is HabitWidgetRow.StackHeader -> OutlinedBox(
                border = GlanceTheme.colors.outline,
                fill = GlanceTheme.colors.surfaceVariant,
                modifier = GlanceModifier.fillMaxWidth(),
                corners = WidgetCorners.TOP,
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth().padding(8.dp).clickable(openHabitsTab),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = row.name.uppercase(Locale.getDefault()),
                        maxLines = 1,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        ),
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    Text(
                        text = "${row.completed} / ${row.total}",
                        style = TextStyle(
                            color = if (row.completed == row.total) widgetTextColor(SuccessColor)
                            else GlanceTheme.colors.onSurface,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                    )
                }
            }

            is HabitWidgetRow.Habit -> if (row.isStacked) {
                OutlinedBox(
                    border = GlanceTheme.colors.outline,
                    fill = GlanceTheme.colors.surface,
                    modifier = GlanceModifier.fillMaxWidth(),
                    corners = WidgetCorners.NONE,
                ) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth().padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // The habit's color bar, the app's stacked-tile accent; neutral once done.
                        Box(
                            modifier = GlanceModifier.width(4.dp).fillMaxHeight()
                                .background(if (row.isDone) GlanceTheme.colors.outline else ColorProvider(row.color))
                        ) {}
                        Spacer(modifier = GlanceModifier.width(4.dp))
                        HabitRowContent(context, row)
                    }
                }
            } else {
                Column(modifier = GlanceModifier.fillMaxWidth()) {
                    // Same rule as the app's tiles: the habit's color, the neutral outline once done.
                    OutlinedBox(
                        border = if (row.isDone) GlanceTheme.colors.outline else ColorProvider(row.color),
                        fill = GlanceTheme.colors.surface,
                        modifier = GlanceModifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = GlanceModifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HabitRowContent(context, row)
                        }
                    }
                    Spacer(modifier = GlanceModifier.height(6.dp))
                }
            }

            HabitWidgetRow.StackFooter -> Column(modifier = GlanceModifier.fillMaxWidth()) {
                OutlinedBox(
                    border = GlanceTheme.colors.outline,
                    fill = GlanceTheme.colors.surface,
                    modifier = GlanceModifier.fillMaxWidth().height(8.dp),
                    corners = WidgetCorners.BOTTOM,
                    innerModifier = GlanceModifier.fillMaxSize(),
                ) {}
                Spacer(modifier = GlanceModifier.height(8.dp))
            }
        }
    }

    @Composable
    private fun androidx.glance.layout.RowScope.HabitRowContent(
        context: Context,
        row: HabitWidgetRow.Habit,
    ) {
        // A locked stacked habit's checkbox carries no action: it waits for its predecessor, or a
        // later habit has to be unchecked first. The text always deep-links into the detail.
        val isWaiting = row.lock == StackLock.WAITING_FOR_PREVIOUS
        // The app's check circle: the habit's color when done, the habit section's purple before.
        CheckBox(
            checked = row.isDone,
            colors = CheckboxDefaults.colors(
                checkedColor = ColorProvider(row.color),
                uncheckedColor = if (isWaiting) GlanceTheme.colors.onSurfaceVariant else ColorProvider(HabitColor),
            ),
            onCheckedChange = if (row.lock != StackLock.NONE) null else actionRunCallback<ToggleHabitCompletionAction>(
                actionParametersOf(HabitIdKey to row.id)
            ),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = GlanceModifier
                .defaultWeight()
                .padding(vertical = 8.dp)
                .clickable(
                    actionStartActivity(
                        widgetNavIntent(context, AppRoute.habitDetail(row.id))
                    )
                ),
        ) {
            Text(
                text = row.name,
                maxLines = 1,
                style = TextStyle(
                    color = if (isWaiting) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    textDecoration = if (row.isDone) TextDecoration.LineThrough else TextDecoration.None
                ),
                modifier = GlanceModifier.defaultWeight()
            )
            Spacer(modifier = GlanceModifier.width(4.dp))
            Text(
                text = row.subtitle,
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 12.sp
                )
            )
        }
    }
}
