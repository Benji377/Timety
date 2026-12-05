package io.github.benji377.timety.util.datetime

import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/**
 * The phone's clock, in the phone's current time zone. Unlike [Clock.systemDefaultZone], it reads
 * the zone on every call, so it stays right after the user travels.
 */
object DeviceClock : Clock() {
    override fun getZone(): ZoneId = ZoneId.systemDefault()

    override fun withZone(zone: ZoneId): Clock = system(zone)

    override fun instant(): Instant = Instant.now()

    override fun millis(): Long = System.currentTimeMillis()
}
