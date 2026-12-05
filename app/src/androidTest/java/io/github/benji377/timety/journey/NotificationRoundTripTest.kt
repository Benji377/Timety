package io.github.benji377.timety.journey

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.service.notification.StatusBarNotification
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.services.NotificationService
import io.github.benji377.timety.services.ReminderReceiver
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.ui.components.mood.labelRes
import io.github.benji377.timety.util.datetime.AppDateUtils
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID

/**
 * Journey B: mood notifications on the real system, there and back. The evening checkup asks with
 * three moods and an answer is stored; a later prompt asks again, arms the next one, and its answer
 * adds to the day; once answered recently, the checkup comes without the moods.
 *
 * The order matters: a check-in under an hour old takes the checkup's rating buttons away.
 */
@RunWith(AndroidJUnit4::class)
class NotificationRoundTripTest : JourneyTest() {
    // Midnight is a check-in time that has always passed, and the checkup moves to the last minute
    // so the prompt is allowed at the journey's hour.
    override suspend fun configure() {
        settings.saveMoodFrequency(MoodFrequency.SET_TIMES)
        settings.addMoodTime(0)
        settings.saveEndOfDayCheckupTime("23:59")
    }

    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private val todayKey get() = AppDateUtils.dayKey(LocalDate.now())

    private fun ratingsToday(): List<DayRating> =
        runBlocking { container.moodCheckInRepository.getForDay(todayKey) }.mapNotNull { DayRating.fromValue(it.rating) }

    private fun shown(id: Int): StatusBarNotification? = manager.activeNotifications.firstOrNull { it.id == id }

    private fun fire(id: Int, channel: String) = context.sendBroadcast(
        Intent(context, ReminderReceiver::class.java)
            .putExtra(NotificationService.EXTRA_NOTIFICATION_ID, id)
            .putExtra(NotificationService.EXTRA_TITLE, str(R.string.moodCheckInTitle))
            .putExtra(NotificationService.EXTRA_CHANNEL_ID, channel),
    )

    private fun fireCheckup() = fire(NotificationService.END_OF_DAY_CHECKUP_ID, NotificationService.CHANNEL_EVENING)

    private fun promptArmed(): Boolean = PendingIntent.getBroadcast(
        context,
        NotificationService.MOOD_PROMPT_ID,
        Intent(context, ReminderReceiver::class.java),
        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
    ) != null

    private fun tapAction(id: Int, rating: DayRating) =
        shown(id)!!.notification.actions.first { it.title == str(rating.labelRes) }.actionIntent.send()

    @Test
    fun theCheckupAndAPrompt_askStoreAndDismiss() {
        val checkupId = NotificationService.END_OF_DAY_CHECKUP_ID
        val promptId = NotificationService.MOOD_PROMPT_ID

        fireCheckup()
        assertTrue("the checkup is posted", awaitTrue { shown(checkupId) != null })
        assertEquals(
            listOf(DayRating.BAD, DayRating.OK, DayRating.GREAT).map { str(it.labelRes) },
            shown(checkupId)!!.notification.actions.map { it.title.toString() },
        )
        tapAction(checkupId, DayRating.BAD)
        assertTrue("the answer is stored", awaitTrue { ratingsToday() == listOf(DayRating.BAD) })
        assertTrue("and the checkup goes", awaitTrue { shown(checkupId) == null })

        // Two hours later the next prompt comes.
        runBlocking {
            val checkIn = container.moodCheckInRepository.getForDay(todayKey).single()
            container.moodCheckInRepository.delete(checkIn.id)
            container.moodCheckInRepository.log(
                checkIn.copy(id = UUID.randomUUID().toString(), createdAt = checkIn.createdAt.minusSeconds(2 * 3600L)),
                MoodFrequency.SET_TIMES,
            )
        }
        fire(promptId, NotificationService.CHANNEL_MOOD)
        assertTrue("the prompt is posted", awaitTrue { shown(promptId) != null })
        assertTrue("and the next one is armed", awaitTrue { promptArmed() })
        tapAction(promptId, DayRating.GREAT)
        assertTrue("the answer adds to the day", awaitTrue { ratingsToday().sorted() == listOf(DayRating.BAD, DayRating.GREAT) })
        assertTrue("the prompt goes once answered", awaitTrue { shown(promptId) == null })

        fireCheckup()
        assertTrue("the checkup is posted again", awaitTrue { shown(checkupId) != null })
        assertNotNull(shown(checkupId))
        assertTrue("just answered, it comes without the moods", shown(checkupId)!!.notification.actions.isNullOrEmpty())
    }
}
