package io.github.benji377.timety.util.reminder

import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.data.model.user.MoodFrequency
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * When the app asks for a mood: on each of the ISO [weekdays] (1 = Monday) in the evening [checkup],
 * and with [MoodFrequency.SET_TIMES] at the [times] before it as well. Other days aren't asked about.
 */
data class MoodSchedule(
    val enabled: Boolean,
    val frequency: MoodFrequency,
    val times: List<LocalTime>,
    val weekdays: Set<Int>,
    val checkup: LocalTime,
) {
    /** A set time from the checkup on is never asked at, since the checkup is the day's last. */
    fun isTooLate(time: LocalTime): Boolean = !time.isBefore(checkup)

    private val activeTimes: List<LocalTime>
        get() = if (enabled && frequency == MoodFrequency.SET_TIMES) times.filterNot(::isTooLate) else emptyList()

    private fun asksOn(day: ZonedDateTime): Boolean = enabled && day.dayOfWeek.value in weekdays

    /** The first set time after [now] to ask at, or null when there are none. */
    fun nextPrompt(now: ZonedDateTime): ZonedDateTime? = (0..DAYS_PER_WEEK)
        .map { now.plusDays(it) }
        .filter(::asksOn)
        .flatMap { day -> activeTimes.sorted().map { day.toLocalDate().atTime(it).atZone(now.zone) } }
        .firstOrNull { it.isAfter(now) }

    /** Whether a prompt firing at [now] should ask; from [checkup] on that is the checkup's part. */
    fun promptsAt(now: ZonedDateTime, todaysCheckIns: List<MoodCheckInEntity>): Boolean {
        val time = now.toLocalTime()
        return asksOn(now) && activeTimes.any { !time.isBefore(it) } && time.isBefore(checkup) &&
                !isAnswered(now, todaysCheckIns)
    }

    /** Whether the evening checkup, posted at [now], should ask for the mood as well. */
    fun checkupAsks(now: ZonedDateTime, todaysCheckIns: List<MoodCheckInEntity>): Boolean =
        asksOn(now) && !isAnswered(now, todaysCheckIns)

    /** Whether today's latest prompt, the checkup included, is still unanswered at [now]. */
    fun isUnanswered(now: ZonedDateTime, todaysCheckIns: List<MoodCheckInEntity>): Boolean {
        if (!asksOn(now)) return false
        val latest = (activeTimes + checkup).filter { !now.toLocalTime().isBefore(it) }.maxOrNull() ?: return false
        return !isAnswered(now.toLocalDate().atTime(latest).atZone(now.zone), todaysCheckIns)
    }

    /**
     * Whether a prompt at [promptAt] has its answer. Once a day any check-in counts; with set times
     * it needs one from the hour before it, or later.
     */
    private fun isAnswered(promptAt: ZonedDateTime, todaysCheckIns: List<MoodCheckInEntity>): Boolean {
        if (frequency == MoodFrequency.END_OF_DAY) return todaysCheckIns.isNotEmpty()
        val since = promptAt.toInstant().minus(RECENT)
        return todaysCheckIns.any { !it.createdAt.isBefore(since) }
    }

    companion object {
        /** The set times a user starts from, in minutes from midnight: 09:00, 13:00 and 17:00. */
        val DEFAULT_TIMES: List<Int> = listOf(9 * 60, 13 * 60, 17 * 60)
        const val MAX_TIMES = 8

        private const val DAYS_PER_WEEK = 7L
        private val RECENT: Duration = Duration.ofHours(1)
    }
}
