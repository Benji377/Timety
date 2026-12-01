package io.github.benji377.timety.util.reminder

import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.data.model.user.MoodFrequency
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * When the app asks for a mood. Periodic prompts run from [firstCheckIn] up to [checkup], the
 * evening checkup, which is always the last one of the day.
 */
data class MoodSchedule(
    val enabled: Boolean,
    val frequency: MoodFrequency,
    val firstCheckIn: LocalTime,
    val checkup: LocalTime,
) {
    /** The day's prompts before the evening checkup; empty when off or only asking in the evening. */
    private val periodicTimes: List<LocalTime>
        get() {
            val hours = frequency.intervalHours?.takeIf { enabled } ?: return emptyList()
            // Counted in minutes of the day, since adding hours to a LocalTime wraps at midnight.
            return (firstCheckIn.minuteOfDay until checkup.minuteOfDay step hours * MINUTES_PER_HOUR)
                .map { LocalTime.of(it / MINUTES_PER_HOUR, it % MINUTES_PER_HOUR) }
        }

    /** Whether periodic prompts fit before the evening checkup; without, only the checkup asks. */
    val hasPeriodicPrompts: Boolean get() = periodicTimes.isNotEmpty()

    /** The first periodic prompt after [now], or null when there are none. */
    fun nextPrompt(now: ZonedDateTime): ZonedDateTime? {
        val times = periodicTimes
        if (times.isEmpty()) return null
        return listOf(now.toLocalDate(), now.toLocalDate().plusDays(1))
            .flatMap { day -> times.map { day.atTime(it).atZone(now.zone) } }
            .firstOrNull { it.isAfter(now) }
    }

    /** Whether a periodic prompt firing at [now] should ask; from [checkup] on that is the checkup's part. */
    fun promptsAt(now: ZonedDateTime, todaysCheckIns: List<MoodCheckInEntity>): Boolean {
        val time = now.toLocalTime()
        return periodicTimes.any { !time.isBefore(it) } && time.isBefore(checkup) &&
                !isAnswered(now.toInstant(), todaysCheckIns)
    }

    /** Whether the evening checkup, posted at [now], should ask for the mood as well. */
    fun checkupAsks(now: Instant, todaysCheckIns: List<MoodCheckInEntity>): Boolean =
        enabled && !isAnswered(now, todaysCheckIns)

    /** Whether today's latest prompt (periodic or evening) is still unanswered at [now]. */
    fun isUnanswered(now: ZonedDateTime, todaysCheckIns: List<MoodCheckInEntity>): Boolean {
        if (!enabled) return false
        val today: LocalDate = now.toLocalDate()
        val latest = (periodicTimes + checkup).lastOrNull { !now.toLocalTime().isBefore(it) } ?: return false
        return !isAnswered(today.atTime(latest).atZone(now.zone).toInstant(), todaysCheckIns)
    }

    /**
     * Whether a prompt at [promptAt] has its answer. Once a day any check-in counts; a periodic one
     * needs a check-in from the half interval before it, or later.
     */
    private fun isAnswered(promptAt: Instant, todaysCheckIns: List<MoodCheckInEntity>): Boolean {
        val hours = frequency.intervalHours ?: return todaysCheckIns.isNotEmpty()
        val since = promptAt.minus(Duration.ofHours(hours.toLong()).dividedBy(2))
        return todaysCheckIns.any { !it.createdAt.isBefore(since) }
    }

    private companion object {
        const val MINUTES_PER_HOUR = 60

        val LocalTime.minuteOfDay: Int get() = hour * MINUTES_PER_HOUR + minute
    }
}
