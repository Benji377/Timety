package io.github.benji377.timety.workflow

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.drive
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate

/** What logging a mood does to the check-ins a day already has. */
@RunWith(AndroidJUnit4::class)
class MoodCheckInTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    @get:Rule
    val appRule = TestApplicationRule()

    private val container get() = appRule.container
    private val moods get() = container.moodCheckInRepository



    private fun checkIn(rating: DayRating, second: Long, day: LocalDate = DEC_1) =
        MoodCheckInEntity(day = day, rating = rating.value, createdAt = Instant.ofEpochSecond(second))

    private suspend fun ratings(day: LocalDate = DEC_1) = moods.getForDay(day).map { DayRating.fromValue(it.rating) }

    @Test
    fun ratingADayAgain_replacesItsOnlyCheckIn() = drive {
        moods.log(checkIn(DayRating.BAD, 1), MoodFrequency.END_OF_DAY)
        moods.log(checkIn(DayRating.OK, 1, day = NOV_30), MoodFrequency.END_OF_DAY)
        moods.log(checkIn(DayRating.GREAT, 2), MoodFrequency.END_OF_DAY)
        assertEquals(listOf(DayRating.GREAT), ratings())
        assertEquals("other days stay as they are", listOf(DayRating.OK), ratings(NOV_30))
    }

    @Test
    fun ratingADayWithSeveralCheckIns_addsOne() = drive {
                container.database.moodCheckInDao().insert(checkIn(DayRating.BAD, 1))
        container.database.moodCheckInDao().insert(checkIn(DayRating.OK, 2))
        moods.log(checkIn(DayRating.GREAT, 3), MoodFrequency.END_OF_DAY)
        assertEquals(listOf(DayRating.BAD, DayRating.OK, DayRating.GREAT), ratings())
    }

    @Test
    fun delete_removesOnlyThatCheckIn() = drive {
        val first = checkIn(DayRating.BAD, 1)
                container.database.moodCheckInDao().insert(first)
        container.database.moodCheckInDao().insert(checkIn(DayRating.OK, 2))
        moods.delete(first.id)
        assertEquals(listOf(DayRating.OK), ratings())
    }

    @Test
    fun setTimes_everyAnswerCounts() = drive {
        moods.log(checkIn(DayRating.BAD, 1), MoodFrequency.SET_TIMES)
        moods.log(checkIn(DayRating.GREAT, 2), MoodFrequency.SET_TIMES)
        assertEquals(listOf(DayRating.BAD, DayRating.GREAT), ratings())
    }

    private companion object {
        val DEC_1: LocalDate = LocalDate.of(2026, 12, 1)
        val NOV_30: LocalDate = LocalDate.of(2026, 11, 30)
    }
}
