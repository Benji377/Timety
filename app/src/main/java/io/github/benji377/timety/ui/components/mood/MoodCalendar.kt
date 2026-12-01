package io.github.benji377.timety.ui.components.mood

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.benji377.timety.R
import io.github.benji377.timety.ui.components.common.MonthNavigator
import io.github.benji377.timety.ui.components.common.NeoCard
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.UserColor
import io.github.benji377.timety.ui.utils.LocalDateFormatSettings
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import io.github.benji377.timety.util.datetime.CalendarUtils
import io.github.benji377.timety.util.stats.MoodStats
import java.time.LocalDate

private val WeekdayHeaders = listOf(
    R.string.calendarHeaderMon,
    R.string.calendarHeaderTue,
    R.string.calendarHeaderWed,
    R.string.calendarHeaderThu,
    R.string.calendarHeaderFri,
    R.string.calendarHeaderSat,
    R.string.calendarHeaderSun,
)

/**
 * One month of moods: each rated day is a circle in its mood colour with the day's average percent.
 * Days up to [today] open [onDayClick]; later days and later months can't be rated yet.
 */
@Composable
fun MoodCalendar(
    month: LocalDate,
    today: LocalDate,
    percents: Map<LocalDate, Int>,
    onMonthChange: (LocalDate) -> Unit,
    onDayClick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val weeks = remember(month) { CalendarUtils.generateWeeks(month) }
    NeoCard(modifier = modifier) {
        Column(modifier = Modifier.padding(AppTheme.spaceSmall)) {
            MonthNavigator(
                focusedMonth = month,
                onPrevious = { onMonthChange(month.minusMonths(1)) },
                onNext = { onMonthChange(month.plusMonths(1)) },
                nextEnabled = month.withDayOfMonth(1).isBefore(today.withDayOfMonth(1)),
            )
            Spacer(Modifier.height(AppTheme.spaceMedium))
            Row(Modifier.fillMaxWidth()) {
                WeekdayHeaders.forEach { header ->
                    Text(
                        text = stringResource(header),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.height(AppTheme.spaceXSmall))
            weeks.forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { day ->
                        MoodDayCell(
                            day = day,
                            percent = percents[day],
                            isToday = day == today,
                            isFuture = day.isAfter(today),
                            isOtherMonth = day.month != month.month,
                            onClick = { onDayClick(day) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MoodDayCell(
    day: LocalDate,
    percent: Int?,
    isToday: Boolean,
    isFuture: Boolean,
    isOtherMonth: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dfs = LocalDateFormatSettings.current
    // Neighbouring months' days only fill the grid: greyed out, no mood, not tappable.
    val shownPercent = percent.takeUnless { isOtherMonth }
    val mood = shownPercent?.let(MoodStats::band)
    val description = "${AppDateFormatUtils.formatDate(day, dfs.dateFormatCode)}: " +
            (shownPercent?.let { "$it%" } ?: stringResource(R.string.moodDayNotRated))
    val dimmed = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    Column(
        modifier = modifier
            .padding(2.dp)
            .clip(AppTheme.brMedium)
            .border(
                width = AppTheme.borderHairline,
                color = if (isToday) UserColor else Color.Transparent,
                shape = AppTheme.brMedium,
            )
            .then(
                if (isFuture || isOtherMonth) Modifier
                else Modifier.clickable(role = Role.Button, onClick = onClick)
            )
            .clearAndSetSemantics {
                if (!isOtherMonth) contentDescription = description
                if (!isFuture && !isOtherMonth) {
                    role = Role.Button
                    onClick {
                        onClick()
                        true
                    }
                }
            }
            .padding(vertical = AppTheme.spaceXSmall),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = day.dayOfMonth.toString(),
            fontSize = 11.sp,
            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
            color = if (isFuture || isOtherMonth) dimmed else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
            when {
                mood != null -> Box(
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(mood.color),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "$shownPercent",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
                // Other months' past days: a faint filled circle, told apart from upcoming days.
                isOtherMonth && !isFuture -> Box(
                    Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                )
                // An empty ring marks a day that can still be rated; upcoming days get a faint one.
                else -> Box(
                    Modifier
                        .size(22.dp)
                        .border(
                            AppTheme.borderHairline,
                            if (isFuture || isOtherMonth) {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                            } else {
                                MaterialTheme.colorScheme.outline
                            },
                            CircleShape,
                        )
                )
            }
        }
    }
}
