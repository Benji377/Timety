package io.github.benji377.timety.testutil

import android.app.AlarmManager
import android.app.PendingIntent
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAlarmManager

/**
 * An [AlarmManager] that refuses new alarms past [cap] pending ones, like Android's per-app limit
 * of 500. Use with `@Config(shadows = [CappedAlarmManager::class])`.
 */
@Implements(AlarmManager::class)
class CappedAlarmManager : ShadowAlarmManager() {
    private fun checkCap(operation: PendingIntent?) {
        val replacing = scheduledAlarms.any { it.operation == operation }
        check(replacing || scheduledAlarms.size < cap) { "Maximum limit of concurrent alarms $cap reached" }
    }

    @Implementation
    override fun setExactAndAllowWhileIdle(type: Int, triggerAtTime: Long, operation: PendingIntent?) {
        checkCap(operation)
        super.setExactAndAllowWhileIdle(type, triggerAtTime, operation)
    }

    @Implementation
    override fun setAndAllowWhileIdle(type: Int, triggerAtTime: Long, operation: PendingIntent?) {
        checkCap(operation)
        super.setAndAllowWhileIdle(type, triggerAtTime, operation)
    }

    @Implementation
    override fun setWindow(type: Int, windowStartMillis: Long, windowLengthMillis: Long, operation: PendingIntent?) {
        checkCap(operation)
        super.setWindow(type, windowStartMillis, windowLengthMillis, operation)
    }

    companion object {
        const val ANDROID_ALARM_CAP = 500

        /** Set it back in `@After`: it outlives the test. */
        var cap: Int = ANDROID_ALARM_CAP
    }
}
