package io.github.benji377.timety.util.stats

import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

/** Pure helpers behind day moods and their distribution bar. */
object MoodStats {
    private const val MAX_BAD_PERCENT = 33
    private const val MAX_OK_PERCENT = 66

    /** The average of [ratings] as a whole percent: Bad 0, OK 50, Great 100. Null when empty. */
    fun percent(ratings: Collection<DayRating>): Int? {
        if (ratings.isEmpty()) return null
        val worst = DayRating.BAD.value
        val range = DayRating.GREAT.value - worst
        return ((ratings.map { it.value }.average() - worst) / range * 100).roundToInt()
    }

    /** The mood a day's [percent] counts as: 0-33 Bad, 34-66 OK, 67-100 Great. */
    fun band(percent: Int): DayRating = when {
        percent <= MAX_BAD_PERCENT -> DayRating.BAD
        percent <= MAX_OK_PERCENT -> DayRating.OK
        else -> DayRating.GREAT
    }

    /** The average of several days' percents, rounded like a day's own. Null when empty. */
    fun average(percents: Collection<Int>): Int? =
        percents.takeIf { it.isNotEmpty() }?.average()?.roundToInt()

    /** Each rated day's mood percent; check-ins with an unreadable day or rating are skipped. */
    fun byDay(checkIns: List<MoodCheckInEntity>): Map<LocalDate, Int> {
        val ratings = checkIns.mapNotNull { row ->
            val day = runCatching { LocalDate.parse(row.dayKey) }.getOrNull()
            val rating = DayRating.fromValue(row.rating)
            if (day != null && rating != null) day to rating else null
        }
        return ratings.groupBy({ it.first }, { it.second })
            .mapNotNull { (day, dayRatings) -> percent(dayRatings)?.let { day to it } }
            .toMap()
    }

    /**
     * Each mood's share of [ratings] as whole percentages that always add up to 100 (largest
     * remainder), so the bar's labels never read 33 + 33 + 33. Empty when nothing is rated.
     */
    fun percentages(ratings: Collection<DayRating>): Map<DayRating, Int> {
        if (ratings.isEmpty()) return emptyMap()
        val total = ratings.size
        val counts = DayRating.entries.associateWith { r -> ratings.count { it == r } }
        val floors = counts.mapValues { (_, n) -> n * 100 / total }
        val leftover = 100 - floors.values.sum()
        // Ties go to the better mood, matching the bar's left-to-right order.
        val byRemainder = compareByDescending<DayRating> { counts.getValue(it) * 100 % total }
            .thenByDescending { it.value }
        val bonus = counts.keys
            .sortedWith(byRemainder)
            .take(leftover)
            .toSet()
        return floors.mapValues { (r, p) -> if (r in bonus) p + 1 else p }
    }

    /** Whether to ask for today's rating: from the evening checkup time on, until today is rated. */
    fun shouldPromptToday(ratedToday: Boolean, now: LocalTime, checkupTime: LocalTime): Boolean =
        !ratedToday && !now.isBefore(checkupTime)
}
