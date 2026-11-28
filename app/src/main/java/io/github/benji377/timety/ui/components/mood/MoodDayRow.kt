package io.github.benji377.timety.ui.components.mood

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AddReaction
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.benji377.timety.ui.components.common.NeoCard
import io.github.benji377.timety.ui.theme.AppTheme

/** The selected calendar day's mood, or an invitation to rate it; opens the day's mood sheet. */
@Composable
fun MoodDayRow(
    checkIns: List<MoodCheckIn>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val percent = moodPercent(checkIns)
    val band = percent?.let(::moodBand)
    NeoCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            modifier = Modifier.padding(horizontal = AppTheme.spaceLarge, vertical = AppTheme.spaceMedium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = band?.icon ?: Icons.Outlined.AddReaction,
                contentDescription = null,
                tint = band?.color ?: MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(AppTheme.spaceMedium))
            Text("Mood", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                text = if (percent == null) {
                    "Not rated"
                } else {
                    "$percent% · ${checkIns.size} check-in${if (checkIns.size == 1) "" else "s"}"
                },
                color = band?.color ?: MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
