package io.github.benji377.timety.ui.components.mood

import io.github.benji377.timety.data.model.user.DayRating
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt
import kotlin.random.Random

/** One mood check-in at a time of day. */
data class MoodCheckIn(val time: LocalTime, val mood: DayRating)

/** UI preview only: generated check-ins and comparisons, not read from the database. */
object MoodPreview {
    private val CheckInTimes = listOf(LocalTime.of(9, 5), LocalTime.of(12, 10), LocalTime.of(15, 20), LocalTime.of(21, 0))

    /** About four months of check-ins up to [today], 1-4 per day, some days skipped. */
    fun checkIns(today: LocalDate): Map<LocalDate, List<MoodCheckIn>> {
        val result = mutableMapOf<LocalDate, List<MoodCheckIn>>()
        for (offset in 0L..120L) {
            val day = today.minusDays(offset)
            val random = Random(day.toEpochDay())
            if (offset > 0 && random.nextInt(100) < 15) continue
            // Each day leans a little, so averages spread over all three bands.
            val lean = random.nextInt(3)
            val count = if (offset == 0L) 2 else 1 + random.nextInt(4)
            result[day] = CheckInTimes.takeLast(count).map { time ->
                val roll = random.nextInt(100)
                val value = when {
                    roll < 55 -> lean + 1
                    roll < 80 -> (lean + 1).coerceAtMost(2) + 1
                    else -> (lean).coerceAtLeast(1)
                }.coerceIn(1, 3)
                MoodCheckIn(time, DayRating.fromValue(value)!!)
            }
        }
        return result
    }

    /** Each rated day's average percent. */
    fun percents(checkIns: Map<LocalDate, List<MoodCheckIn>>): Map<LocalDate, Int> =
        checkIns.mapNotNull { (day, list) -> moodPercent(list)?.let { day to it } }.toMap()

    /** Average day percent per weekday, highest first. */
    fun weekdayAverages(percents: Map<LocalDate, Int>): List<Pair<DayOfWeek, Int>> =
        percents.entries.groupBy({ it.key.dayOfWeek }, { it.value })
            .map { (weekday, values) -> weekday to values.average().roundToInt() }
            .sortedByDescending { it.second }

    /** Focus minutes per rated day, by mood band. */
    val focusByMood = mapOf(DayRating.GREAT to 96, DayRating.OK to 61, DayRating.BAD to 24)

    /** Tasks completed per rated day, by mood band. */
    val tasksByMood = mapOf(DayRating.GREAT to 4.3f, DayRating.OK to 2.9f, DayRating.BAD to 1.2f)
}

/** The day's mood as a whole percent: Bad 0, OK 50, Great 100, averaged. Null without check-ins. */
fun moodPercent(checkIns: List<MoodCheckIn>): Int? {
    if (checkIns.isEmpty()) return null
    return ((checkIns.map { it.mood.value }.average() - 1) / 2 * 100).roundToInt()
}

/** The colour band of [percent]: 0-33 Bad, 34-66 OK, 67-100 Great. */
fun moodBand(percent: Int): DayRating = when {
    percent <= 33 -> DayRating.BAD
    percent <= 66 -> DayRating.OK
    else -> DayRating.GREAT
}
