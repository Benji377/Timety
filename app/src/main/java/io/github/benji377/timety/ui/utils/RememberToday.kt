package io.github.benji377.timety.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Today's date that rolls over at midnight while the screen stays open, so "today" figures don't
 * stay on yesterday until the user navigates away and back.
 */
@Composable
fun rememberToday(): State<LocalDate> {
    val clock = LocalClock.current
    return produceState(LocalDate.now(clock), clock) {
        while (true) {
            val nextMidnight = value.plusDays(1).atStartOfDay()
            val wait = LocalDateTime.now(clock).until(nextMidnight, ChronoUnit.MILLIS).milliseconds
            // A small margin past midnight, and a cap so a clock or time-zone change is caught up on.
            delay(wait.coerceIn(Duration.ZERO, MAX_WAIT) + MIDNIGHT_MARGIN)
            value = LocalDate.now(clock)
        }
    }
}

private val MIDNIGHT_MARGIN = 1.seconds
private val MAX_WAIT = 15.minutes
