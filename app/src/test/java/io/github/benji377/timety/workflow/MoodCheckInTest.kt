package io.github.benji377.timety.workflow

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.testutil.TestAppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/** What logging a mood does to the check-ins a day already has. */
@RunWith(AndroidJUnit4::class)
class MoodCheckInTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var container: TestAppContainer
    private val moods get() = container.moodCheckInRepository

    @Before
    fun setUp() {
        container = TestAppContainer(context)
    }

    @After
    fun tearDown() = container.close()

    private fun checkIn(rating: DayRating, second: Long, day: String = "2026-12-01") =
        MoodCheckInEntity(dayKey = day, rating = rating.value, createdAt = Instant.ofEpochSecond(second))

    private suspend fun ratings(day: String = "2026-12-01") = moods.getForDay(day).map { DayRating.fromValue(it.rating) }

    @Test
    fun ratingADayAgain_replacesItsOnlyCheckIn() = runBlocking {
        moods.log(checkIn(DayRating.BAD, 1), MoodFrequency.END_OF_DAY)
        moods.log(checkIn(DayRating.OK, 1, day = "2026-11-30"), MoodFrequency.END_OF_DAY)
        moods.log(checkIn(DayRating.GREAT, 2), MoodFrequency.END_OF_DAY)
        assertEquals(listOf(DayRating.GREAT), ratings())
        assertEquals("other days stay as they are", listOf(DayRating.OK), ratings("2026-11-30"))
    }

    @Test
    fun ratingADayWithSeveralCheckIns_addsOne() = runBlocking {
        withContext(Dispatchers.IO) {
            container.database.moodCheckInDao().insert(checkIn(DayRating.BAD, 1))
            container.database.moodCheckInDao().insert(checkIn(DayRating.OK, 2))
        }
        moods.log(checkIn(DayRating.GREAT, 3), MoodFrequency.END_OF_DAY)
        assertEquals(listOf(DayRating.BAD, DayRating.OK, DayRating.GREAT), ratings())
    }

    @Test
    fun delete_removesOnlyThatCheckIn() = runBlocking {
        val first = checkIn(DayRating.BAD, 1)
        withContext(Dispatchers.IO) {
            container.database.moodCheckInDao().insert(first)
            container.database.moodCheckInDao().insert(checkIn(DayRating.OK, 2))
        }
        moods.delete(first.id)
        assertEquals(listOf(DayRating.OK), ratings())
    }

    @Test
    fun periodicCheckIns_allCount() = runBlocking {
        moods.log(checkIn(DayRating.BAD, 1), MoodFrequency.EVERY_2_HOURS)
        moods.log(checkIn(DayRating.GREAT, 2), MoodFrequency.EVERY_2_HOURS)
        assertEquals(listOf(DayRating.BAD, DayRating.GREAT), ratings())
    }
}
