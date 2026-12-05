package io.github.benji377.timety.ui.utils

import androidx.compose.runtime.staticCompositionLocalOf
import io.github.benji377.timety.util.datetime.DeviceClock
import java.time.Clock

/** The clock screens read the time from: [DeviceClock] in the app, a test clock in tests. */
val LocalClock = staticCompositionLocalOf<Clock> { DeviceClock }
