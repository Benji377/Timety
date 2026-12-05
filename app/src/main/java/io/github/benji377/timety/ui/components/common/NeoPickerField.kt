package io.github.benji377.timety.ui.components.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.benji377.timety.ui.theme.AppTheme
import io.github.benji377.timety.ui.theme.ErrorColor
import io.github.benji377.timety.ui.theme.forText

/**
 * A field that shows [value] in the outlined text-field look and opens a picker on tap. It is a
 * button, not a text field, so it takes the tap itself; a trailing button such as a clear icon
 * stays tappable on its own.
 */
@Composable
fun NeoPickerField(
    value: String,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    errorText: String? = null,
    colors: TextFieldColors = detailFieldColors(),
) {
    val interactionSource = remember { MutableInteractionSource() }
    val showsError = errorText != null
    val textStyle = LocalTextStyle.current
    Box(
        modifier = modifier
            .padding(top = 8.dp)
            .defaultMinSize(minWidth = OutlinedTextFieldDefaults.MinWidth, minHeight = OutlinedTextFieldDefaults.MinHeight)
            .clickable(interactionSource = interactionSource, enabled = enabled, role = Role.Button, onClick = onClick),
        // The decoration fills the field, so its outline spans the full width and a trailing icon sits at the end.
        propagateMinConstraints = true,
    ) {
        // The decorator only reads the state to place the label (resting or floated), so a
        // throwaway state per value is enough; there is no text input here.
        OutlinedTextFieldDefaults.decorator(
            state = remember(value) { TextFieldState(value) },
            enabled = enabled,
            lineLimits = TextFieldLineLimits.SingleLine,
            outputTransformation = null,
            interactionSource = interactionSource,
            isError = showsError,
            label = { Text(label, maxLines = 1) },
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            supportingText = errorText?.let { { Text(it, color = ErrorColor.forText()) } },
            colors = colors,
            contentPadding = PaddingValues(AppTheme.spaceMedium),
            container = {
                OutlinedTextFieldDefaults.Container(
                    enabled = enabled,
                    isError = showsError,
                    interactionSource = interactionSource,
                    colors = colors,
                    shape = AppTheme.brNeo,
                    focusedBorderThickness = AppTheme.borderHairline,
                    unfocusedBorderThickness = AppTheme.borderHairline,
                )
            },
        ).Decoration {
            Text(value, style = textStyle, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
