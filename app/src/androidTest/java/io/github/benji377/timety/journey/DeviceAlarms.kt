package io.github.benji377.timety.journey

import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import io.github.benji377.timety.services.ReminderReceiver
import java.time.Instant
import kotlin.math.abs

/**
 * The app's alarms as the system holds them, read from `dumpsys alarm`: what is armed, not what
 * the app believes it armed. Journeys check reminders through this instead of waiting for them.
 */
object DeviceAlarms {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    /** Trigger times of the pending alarms that open [ReminderReceiver], soonest first. */
    fun reminders(): List<Instant> = alarms()
        .filter { it.receiver.endsWith(ReminderReceiver::class.java.simpleName) }
        .map { it.triggerAt }
        .sorted()

    /** Whether a reminder is armed within a minute of [at]. */
    fun hasReminderAt(at: Instant): Boolean = reminders().any { abs(it.toEpochMilli() - at.toEpochMilli()) < 60_000 }

    /** Reminders armed now that weren't in [before], which was taken from [reminders]; two at one time count twice. */
    fun remindersSince(before: List<Instant>): List<Instant> = reminders().toMutableList().apply { before.forEach { remove(it) } }

    /** The app's armed alarms, one per line, for failure messages. */
    fun describe(): String = alarms().joinToString("\n") { "${it.triggerAt} ${it.receiver}" }

    private data class Alarm(val triggerAt: Instant, val receiver: String)

    // A pending alarm is listed as
    //   RTC_WAKEUP #3: Alarm{1a2b3c type 0 origWhen 1764691200000 ... io.github.benji377.timety}
    //     tag=*walarm*:io.github.benji377.timety/.services.ReminderReceiver
    private fun alarms(): List<Alarm> {
        val lines = dump().lines()
        val packageName = context.packageName
        return lines.indices.mapNotNull { index ->
            val line = lines[index]
            if (!line.contains("Alarm{") || !line.trimEnd().endsWith("$packageName}")) return@mapNotNull null
            val triggerAt = ORIG_WHEN.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: return@mapNotNull null
            val tag = lines.getOrNull(index + 1)?.trim().orEmpty()
            Alarm(Instant.ofEpochMilli(triggerAt), tag.substringAfterLast('/'))
        }
    }

    private fun dump(): String {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("dumpsys alarm")
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
    }

    private val ORIG_WHEN = Regex("""origWhen (\d+)""")
}
