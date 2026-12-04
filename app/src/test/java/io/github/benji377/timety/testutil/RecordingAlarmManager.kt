package io.github.benji377.timety.testutil

import android.app.AlarmManager
import android.app.PendingIntent
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAlarmManager

/**
 * An alarm the app set: when it rings, how exact, and the [operation] it sends then. Robolectric
 * keeps its own list too, but no longer hands out an alarm's intent, so this one keeps it.
 */
data class ArmedAlarm(val operation: PendingIntent, val triggerAtMs: Long, val windowLengthMs: Long)

/**
 * The [AlarmManager] of every JVM test, set in robolectric.properties: Robolectric's own, that
 * also records each alarm with its intent in [armed]. It covers the calls the app makes, and
 * plain [set] and [setExact] that older versions of it made. Setting
 * an alarm with an intent already armed replaces it, as on a phone.
 */
@Implements(AlarmManager::class)
open class RecordingAlarmManager : ShadowAlarmManager() {
    private val alarms = mutableListOf<ArmedAlarm>()

    /** The pending alarms, soonest first. */
    val armed: List<ArmedAlarm> get() = synchronized(alarms) { alarms.sortedBy { it.triggerAtMs } }

    private fun record(operation: PendingIntent?, triggerAtMs: Long, windowLengthMs: Long) {
        operation ?: return
        synchronized(alarms) {
            alarms.removeAll { it.operation == operation }
            alarms += ArmedAlarm(operation, triggerAtMs, windowLengthMs)
        }
    }

    @Implementation
    override fun set(type: Int, triggerAtTime: Long, operation: PendingIntent?) {
        super.set(type, triggerAtTime, operation)
        record(operation, triggerAtTime, WINDOW_HEURISTIC)
    }

    @Implementation
    override fun setExact(type: Int, triggerAtTime: Long, operation: PendingIntent?) {
        super.setExact(type, triggerAtTime, operation)
        record(operation, triggerAtTime, WINDOW_EXACT)
    }

    @Implementation
    override fun setExactAndAllowWhileIdle(type: Int, triggerAtTime: Long, operation: PendingIntent?) {
        super.setExactAndAllowWhileIdle(type, triggerAtTime, operation)
        record(operation, triggerAtTime, WINDOW_EXACT)
    }

    @Implementation
    override fun setAndAllowWhileIdle(type: Int, triggerAtTime: Long, operation: PendingIntent?) {
        super.setAndAllowWhileIdle(type, triggerAtTime, operation)
        record(operation, triggerAtTime, WINDOW_HEURISTIC)
    }

    @Implementation
    override fun setWindow(type: Int, windowStartMillis: Long, windowLengthMillis: Long, operation: PendingIntent?) {
        super.setWindow(type, windowStartMillis, windowLengthMillis, operation)
        record(operation, windowStartMillis, windowLengthMillis)
    }

    @Implementation
    override fun cancel(operation: PendingIntent?) {
        super.cancel(operation)
        synchronized(alarms) { alarms.removeAll { it.operation == operation } }
    }
}
