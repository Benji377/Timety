package io.github.benji377.timety.ui.utils

import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.LayoutDirection

/** X of the end edge: the right edge in a left-to-right layout, the left edge in a right-to-left one. */
fun DrawScope.endEdgeX(): Float = if (layoutDirection == LayoutDirection.Rtl) 0f else size.width

/**
 * Runs [block] mirrored in a right-to-left layout, so a drawing laid out from x = 0 starts at the
 * start edge. Canvas drawing does not follow the layout direction on its own.
 */
inline fun DrawScope.drawFromStart(block: DrawScope.() -> Unit) =
    scale(scaleX = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, scaleY = 1f, block = block)
