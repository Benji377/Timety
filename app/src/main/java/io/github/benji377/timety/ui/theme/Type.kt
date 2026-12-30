package io.github.benji377.timety.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Policy: no global text theme overrides beyond titleLarge below. Composables set their own
// font size and weight inline via AppTheme's typography tokens where they need something other
// than the Material 3 baseline.
val TimetyTypography = Typography(
    titleLarge = TextStyle(
        fontWeight = FontWeight.ExtraBold,
        fontSize = 20.sp,
        letterSpacing = (-0.5).sp
    )
)

/**
 * [TimetyTypography] for right-to-left layouts. Android draws joined scripts like Arabic without
 * letter spacing but still measures it, so the negative spacing made titles measure too narrow
 * and wrap their last letter onto a second line.
 */
val TimetyTypographyRtl = TimetyTypography.copy(
    titleLarge = TimetyTypography.titleLarge.copy(letterSpacing = 0.sp)
)

// Default shapes (radiusNeo = 14 in AppTheme).
val TimetyShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(16.dp),
)
