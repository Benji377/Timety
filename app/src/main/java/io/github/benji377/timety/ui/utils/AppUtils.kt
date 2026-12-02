package io.github.benji377.timety.ui.utils

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.task.Priority
import io.github.benji377.timety.data.model.task.TaskSize
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.ErrorColor
import io.github.benji377.timety.ui.theme.TaskColor
import io.github.benji377.timety.ui.theme.WarningColor

/** Small shared UI helpers: size/priority glyphs and labels. */
object AppUtils {
    @StringRes
    fun priorityLabel(priority: Priority): Int = when (priority) {
        Priority.LOW -> R.string.taskPriorityLow
        Priority.MEDIUM -> R.string.taskPriorityMedium
        Priority.HIGH -> R.string.taskPriorityHigh
        Priority.VERY_HIGH -> R.string.taskPriorityVeryHigh
    }

    @StringRes
    fun sizeLabel(size: TaskSize): Int = when (size) {
        TaskSize.SMALL -> R.string.taskSizeSmall
        TaskSize.MEDIUM -> R.string.taskSizeMedium
        TaskSize.LARGE -> R.string.taskSizeLarge
        TaskSize.VERY_LARGE -> R.string.taskSizeVeryLarge
    }

    fun getSizeEmoji(size: TaskSize): String {
        return when (size) {
            TaskSize.SMALL -> "S"
            TaskSize.MEDIUM -> "M"
            TaskSize.LARGE -> "L"
            TaskSize.VERY_LARGE -> "XL"
        }
    }

    /** A priority's severity color: blue for low, amber for medium, red for high and above. */
    fun priorityColor(priority: Priority): Color = when (priority) {
        Priority.LOW -> TaskColor
        Priority.MEDIUM -> WarningColor
        Priority.HIGH, Priority.VERY_HIGH -> ErrorColor
    }

    /**
     * Icon indicating a task's priority level, colored by [priorityColor] by default. Pass [tint]
     * to override that color - e.g. a selected segment on a solid severity-colored fill needs a
     * single readable content color instead of clashing with its own background.
     */
    @Composable
    fun PriorityIcon(priority: Priority, modifier: Modifier = Modifier, tint: Color? = null) {
        val icon = when (priority) {
            Priority.LOW -> AppIcons.KeyboardArrowDown
            Priority.MEDIUM -> AppIcons.DragHandle
            Priority.HIGH -> AppIcons.KeyboardArrowUp
            Priority.VERY_HIGH -> AppIcons.KeyboardDoubleArrowUp
        }
        Icon(imageVector = icon, contentDescription = null, modifier = modifier, tint = tint ?: priorityColor(priority))
    }
}
