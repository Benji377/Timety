package io.github.benji377.timety.services

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.service.notification.StatusBarNotification
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import io.github.benji377.timety.TimetyApplication
import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.data.repository.SettingsRepository
import io.github.benji377.timety.util.datetime.AppDateUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate

/** A fired mood prompt asks, adds each answer to the day, arms the next one, and stays quiet after a recent answer. */
@RunWith(AndroidJUnit4::class)
class MoodPromptNotificationTest {
    @get:Rule
    val notificationPermission: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val manager: NotificationManager = context.getSystemService(NotificationManager::class.java)
    private val container get() = (context.applicationContext as TimetyApplication).container
    private val moods get() = container.moodCheckInRepository
    private val settings get() = container.settingsRepository
    private val todayKey get() = AppDateUtils.dayKey(LocalDate.now())

    @Before
    fun askAllDay() = runBlocking {
        clearToday()
        settings.saveMoodFrequency(MoodFrequency.EVERY_2_HOURS)
        settings.saveMoodFirstCheckIn("00:00")
        settings.saveEndOfDayCheckupTime("23:59")
        cancelArmedPrompt()
    }

    @After
    fun restore() = runBlocking {
        clearToday()
        settings.saveMoodFrequency(MoodFrequency.END_OF_DAY)
        settings.saveMoodFirstCheckIn(SettingsRepository.DEFAULT_MOOD_FIRST_CHECK_IN)
        settings.saveEndOfDayCheckupTime(SettingsRepository.DEFAULT_END_OF_DAY_CHECKUP_TIME)
        cancelArmedPrompt()
    }

    private suspend fun clearToday() {
        manager.cancelAll()
        moods.getForDay(todayKey).forEach { moods.delete(it.id) }
    }

    private fun armedPrompt(): PendingIntent? = PendingIntent.getBroadcast(
        context,
        NotificationService.MOOD_PROMPT_ID,
        Intent(context, ReminderReceiver::class.java),
        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun cancelArmedPrompt() {
        armedPrompt()?.cancel()
    }

    private fun checkIn(rating: DayRating, createdAt: Instant) =
        MoodCheckInEntity(dayKey = todayKey, rating = rating.value, createdAt = createdAt)

    private fun firePrompt() = context.sendBroadcast(
        Intent(context, ReminderReceiver::class.java)
            .putExtra(NotificationService.EXTRA_NOTIFICATION_ID, NotificationService.MOOD_PROMPT_ID)
            .putExtra(NotificationService.EXTRA_TITLE, "How are you feeling?")
            .putExtra(NotificationService.EXTRA_CHANNEL_ID, NotificationService.CHANNEL_MOOD)
    )

    @Test
    fun prompt_posts_armsTheNext_andAnAnswerAddsToTheDay() {
        runBlocking {
            moods.log(
                checkIn(DayRating.BAD, Instant.now().minusSeconds(2 * 60 * 60)),
                MoodFrequency.EVERY_2_HOURS,
            )
        }
        firePrompt()

        val prompt = await { shown() }
        assertNotNull("the prompt never appeared", prompt)
        assertNotNull("the next prompt should be armed", armedPrompt())

        prompt!!.notification.actions.last().actionIntent.send()
        val stored = await { runBlocking { moods.getForDay(todayKey) }.takeIf { it.size == 2 } }
        assertEquals(
            setOf(DayRating.BAD, DayRating.GREAT),
            stored?.map { DayRating.fromValue(it.rating) }?.toSet(),
        )
        assertTrue("the prompt should go once answered", awaitTrue { shown() == null })
    }

    @Test
    fun prompt_afterARecentCheckIn_staysQuiet_butArmsTheNext() {
        runBlocking { moods.log(checkIn(DayRating.OK, Instant.now()), MoodFrequency.EVERY_2_HOURS) }
        firePrompt()

        assertTrue("the next prompt should be armed", awaitTrue { armedPrompt() != null })
        Thread.sleep(500)
        assertNull(shown())
    }

    @Test
    fun turningMoodOff_dropsTheArmedAndTheShowingPrompt() {
        firePrompt()
        assertNotNull(await { shown() })
        runBlocking {
            settings.saveMoodCheckIns(false)
            try {
                ReminderScheduler.create(context).scheduleMoodPrompt(settings.moodScheduleFlow.first())
                assertTrue(awaitTrue { shown() == null })
                cancelArmedPrompt()
                firePrompt()
                Thread.sleep(1_000)
                assertFalse("an alarm left over must not ask", shown() != null)
                assertNull("nor arm another one", armedPrompt())
            } finally {
                settings.saveMoodCheckIns(true)
            }
        }
    }

    private fun shown(): StatusBarNotification? =
        manager.activeNotifications.find { it.id == NotificationService.MOOD_PROMPT_ID }

    private fun awaitTrue(condition: () -> Boolean): Boolean = await { true.takeIf { condition() } } == true

    private fun <T : Any> await(block: () -> T?): T? {
        repeat(50) {
            block()?.let { return it }
            Thread.sleep(100)
        }
        return null
    }
}
