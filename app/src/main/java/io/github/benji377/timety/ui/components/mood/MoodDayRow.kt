package io.github.benji377.timety.ui.components.mood

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.benji377.timety.R
import io.github.benji377.timety.ui.components.common.NeoCard
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.forText
import io.github.benji377.timety.ui.utils.quantityString
import io.github.benji377.timety.util.stats.MoodStats

/** The selected calendar day's mood, or an invitation to rate it; opens the day's mood sheet. */
@Composable
fun MoodDayRow(
    percent: Int?,
    checkInCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val band = percent?.let(MoodStats::band)
    NeoCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            modifier = Modifier.padding(horizontal = AppTheme.spaceLarge, vertical = AppTheme.spaceMedium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = band?.icon ?: AppIcons.AddReaction,
                contentDescription = null,
                tint = band?.color ?: MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(AppTheme.spaceMedium))
            Text(
                stringResource(R.string.statsPageMood),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = when {
                    percent == null -> stringResource(R.string.moodDayNotRated)
                    checkInCount == 1 -> "$percent%"
                    else -> "$percent% | ${quantityString(R.plurals.moodCheckInCount, checkInCount, 0, checkInCount)}"
                },
                color = band?.color?.forText() ?: MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
            Icon(
                AppIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
