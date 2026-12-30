package io.github.benji377.timety.ui.components.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.benji377.timety.R
import io.github.benji377.timety.ui.components.task.weekdayShortName
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.utils.endEdgeX

/**
 * Multi-select weekday picker in the [NeoSegmentedSelector] style, with single-letter segments
 * that never wrap. [selected] holds ISO weekday numbers (1 = Monday).
 */
@Composable
fun WeekdayToggleRow(
    selected: Set<Int>,
    onToggle: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selectedColor: Color = MaterialTheme.colorScheme.primary,
) {
    val borderColor = MaterialTheme.colorScheme.outline
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(AppTheme.neoIconButtonSize)
            .clip(AppTheme.brMedium)
            .background(
                if (enabled) MaterialTheme.colorScheme.surface
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .border(AppTheme.borderCard, borderColor, AppTheme.brMedium)
    ) {
        (1..7).forEach { day ->
            val isSelected = day in selected
            // Selected segments have their own border, so dividers only sit between unselected days.
            val drawsDivider = day < 7 && !isSelected && (day + 1) !in selected
            // The one-letter label is ambiguous (T/T, S/S), so screen readers get the longer name.
            val description = weekdayShortName(day)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .let { m ->
                        if (drawsDivider) {
                            m.drawBehind {
                                drawLine(
                                    color = borderColor,
                                    start = Offset(endEdgeX(), 0f),
                                    end = Offset(endEdgeX(), size.height),
                                    strokeWidth = AppTheme.borderHairline.toPx()
                                )
                            }
                        } else m
                    }
                    .toggleable(
                        value = isSelected,
                        enabled = enabled,
                        role = Role.Checkbox,
                        onValueChange = { onToggle(day) },
                    )
                    .semantics { contentDescription = description }
                    .padding(AppTheme.segmentedSelectorInset)
                    .then(
                        if (isSelected) {
                            Modifier
                                .clip(AppTheme.brMedium)
                                .background(selectedColor, AppTheme.brMedium)
                                .border(AppTheme.borderHairline, borderColor, AppTheme.brMedium)
                        } else Modifier
                    ),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = weekdayLetter(day),
                    fontWeight = if (isSelected) AppTheme.fwBold else AppTheme.fwMedium,
                    color = if (isSelected) Color.White
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = AppTheme.fsBodyMedium,
                )
            }
        }
    }
}

@Composable
@ReadOnlyComposable
private fun weekdayLetter(isoWeekday: Int): String = when (isoWeekday) {
    1 -> stringResource(R.string.calendarHeaderMon)
    2 -> stringResource(R.string.calendarHeaderTue)
    3 -> stringResource(R.string.calendarHeaderWed)
    4 -> stringResource(R.string.calendarHeaderThu)
    5 -> stringResource(R.string.calendarHeaderFri)
    6 -> stringResource(R.string.calendarHeaderSat)
    else -> stringResource(R.string.calendarHeaderSun)
}
