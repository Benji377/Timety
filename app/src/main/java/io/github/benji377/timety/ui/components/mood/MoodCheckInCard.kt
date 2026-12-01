package io.github.benji377.timety.ui.components.mood

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.ui.components.common.NeoCard
import io.github.benji377.timety.ui.theme.AppTheme

/** Compact Home card asking for a mood check-in. */
@Composable
fun MoodCheckInCard(
    onPick: (DayRating) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Leaves once the answer is stored; until then a double tap must not log a second one.
    var answered by remember { mutableStateOf(false) }
    NeoCard(modifier = modifier) {
        Text(
            text = stringResource(R.string.moodCheckInTitle),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(
                start = AppTheme.spaceLarge,
                end = AppTheme.spaceLarge,
                top = AppTheme.spaceLarge,
                bottom = AppTheme.spaceMedium,
            ),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = AppTheme.spaceLarge, end = AppTheme.spaceLarge, bottom = AppTheme.spaceLarge),
            horizontalArrangement = Arrangement.spacedBy(AppTheme.spaceSmall),
        ) {
            MoodsWorstFirst.forEach { mood ->
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(AppTheme.brMedium)
                        .border(AppTheme.borderHairline, MaterialTheme.colorScheme.outline, AppTheme.brMedium)
                        .clickable(enabled = !answered, role = Role.Button) {
                            answered = true
                            onPick(mood)
                        }
                        .padding(vertical = AppTheme.spaceSmall),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(mood.icon, contentDescription = null, tint = mood.color, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(AppTheme.spaceXSmall))
                    Text(stringResource(mood.labelRes))
                }
            }
        }
    }
}
