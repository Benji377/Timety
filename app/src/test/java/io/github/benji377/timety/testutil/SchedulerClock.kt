package io.github.benji377.timety.testutil

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestCoroutineScheduler
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** A clock that reads the [scheduler]'s virtual time, so `delay` and the time move together. */
class SchedulerClock(
    private val scheduler: TestCoroutineScheduler,
    private val start: Instant = DEFAULT_START,
    private val zoneId: ZoneId = ZoneOffset.UTC,
) : Clock() {
    override fun getZone(): ZoneId = zoneId

    override fun withZone(zone: ZoneId): Clock = SchedulerClock(scheduler, start, zone)

    // The scheduler's virtual time is the clock; reading it is still marked experimental.
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun instant(): Instant = start.plusMillis(scheduler.currentTime)

    companion object {
        /** Where virtual time zero sits on the calendar. */
        val DEFAULT_START: Instant = Instant.parse("2026-10-20T09:00:00Z")
    }
}
