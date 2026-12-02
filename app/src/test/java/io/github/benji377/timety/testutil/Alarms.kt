package io.github.benji377.timety.testutil

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import io.github.benji377.timety.services.NotificationService
import io.github.benji377.timety.services.ReminderReceiver
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAlarmManager
import java.time.Instant

/** A reminder alarm as the system holds it: when it rings and what [ReminderReceiver] gets then. */
data class ArmedReminder(
    val requestCode: Int,
    val triggerAt: Instant,
    val isExact: Boolean,
    val intent: Intent,
) {
    val title: String? get() = intent.getStringExtra(NotificationService.EXTRA_TITLE)
    val body: String? get() = intent.getStringExtra(NotificationService.EXTRA_BODY)
    val channelId: String? get() = intent.getStringExtra(NotificationService.EXTRA_CHANNEL_ID)
    val repeat: String? get() = intent.getStringExtra(NotificationService.EXTRA_REPEAT)
}

/** Every pending alarm of the app, whatever receiver it goes to. */
fun Context.allAlarms(): List<ArmedAlarm> =
    Shadow.extract<RecordingAlarmManager>(getSystemService(AlarmManager::class.java)).armed

/** What the alarm sends when it rings. */
val ArmedAlarm.intent: Intent get() = shadowOf(operation).savedIntent

/** The pending alarms that go to [ReminderReceiver]. */
fun Context.armedReminders(): List<ArmedReminder> = allAlarms().mapNotNull { alarm ->
    val operation = shadowOf(alarm.operation)
    val intent = operation.savedIntent
    if (intent.component?.className != ReminderReceiver::class.java.name) return@mapNotNull null
    ArmedReminder(
        requestCode = operation.requestCode,
        triggerAt = Instant.ofEpochMilli(alarm.triggerAtMs),
        isExact = alarm.windowLengthMs == ShadowAlarmManager.WINDOW_EXACT,
        intent = intent,
    )
}

/** The pending reminder with this request code (= notification id), or null. */
fun Context.armedReminder(requestCode: Int): ArmedReminder? =
    armedReminders().singleOrNull { it.requestCode == requestCode }

/** The request codes of every pending reminder. */
fun Context.armedReminderIds(): Set<Int> = armedReminders().mapTo(mutableSetOf()) { it.requestCode }

/** Delivers a reminder alarm to [ReminderReceiver] the way the system does when it rings. */
fun Context.ring(reminder: ArmedReminder) = sendBroadcast(Intent(reminder.intent))

/** The notification showing with [id], or null. */
fun Context.shownNotification(id: Int): Notification? =
    shadowOf(getSystemService(NotificationManager::class.java)).activeNotifications
        .firstOrNull { it.id == id }?.notification

/** A shown notification's text as the user reads it when expanded. */
val Notification.bigText: String?
    get() = extras.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT)?.toString()

val Notification.titleText: String?
    get() = extras.getCharSequence(NotificationCompat.EXTRA_TITLE)?.toString()

val Notification.contentText: String?
    get() = extras.getCharSequence(NotificationCompat.EXTRA_TEXT)?.toString()

/** Drops the pending reminder with this request code, as if it had rung and gone. */
fun Context.dropReminder(requestCode: Int) {
    val manager = getSystemService(AlarmManager::class.java)
    allAlarms().filter { alarm -> shadowOf(alarm.operation).requestCode == requestCode }
        .forEach { alarm -> manager.cancel(alarm.operation) }
}
