package io.github.benji377.timety.testutil

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * A clock that only moves when the test moves it. Without a [zoneId] it follows the JVM's default
 * zone, like the app's DeviceClock, so a zone set later still applies.
 */
class MutableClock(private var now: Instant, private val zoneId: ZoneId? = null) : Clock() {
    override fun getZone(): ZoneId = zoneId ?: ZoneId.systemDefault()

    override fun withZone(zone: ZoneId): Clock = MutableClock(now, zone)

    override fun instant(): Instant = now

    /** Moves the clock forward by [duration]. */
    fun advanceBy(duration: Duration) {
        now += duration
    }

    /** Sets the clock to [instant], forward or back. */
    fun travelTo(instant: Instant) {
        now = instant
    }
}
