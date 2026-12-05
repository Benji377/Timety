package io.github.benji377.timety.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.di.appContainer
import kotlinx.coroutines.flow.first

/**
 * Handles a Bad/OK/Great tap on the evening checkup or a mood prompt: stores the rating for the day
 * the notification was posted on and dismisses the notification as feedback.
 */
class DayRatingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val dayKey = intent.getStringExtra(EXTRA_DAY_KEY) ?: return
        val rating = DayRating.fromValue(intent.getIntExtra(EXTRA_RATING, -1)) ?: return
        val app = context.applicationContext
        val container = app.appContainer

        launchAsync(app) {
            container.moodCheckInRepository.log(
                MoodCheckInEntity(
                    dayKey = dayKey,
                    rating = rating.value,
                    createdAt = container.clock.instant(),
                ),
                container.settingsRepository.moodFrequencyFlow.first(),
            )
            NotificationManagerCompat.from(app).cancel(
                // Notifications posted by older versions don't name themselves.
                intent.getIntExtra(EXTRA_NOTIFICATION_ID, NotificationService.END_OF_DAY_CHECKUP_ID)
            )
        }
    }

    companion object {
        internal const val EXTRA_DAY_KEY = "dayKey"
        internal const val EXTRA_RATING = "rating"
        internal const val EXTRA_NOTIFICATION_ID = "notificationId"
    }
}
