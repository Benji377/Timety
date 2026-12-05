package io.github.benji377.timety.widget

import android.content.Context
import androidx.glance.appwidget.updateAll

/** Redraws the home-screen widgets after their data changed. Tests swap in a counting fake. */
interface WidgetRefresher {
    suspend fun refreshTasks()
    suspend fun refreshHabits()

    suspend fun refreshAll() {
        refreshTasks()
        refreshHabits()
    }
}

/** [WidgetRefresher] that redraws the real Glance widgets. */
class GlanceWidgetRefresher(private val context: Context) : WidgetRefresher {
    override suspend fun refreshTasks() = TaskWidget().updateAll(context)

    override suspend fun refreshHabits() = HabitWidget().updateAll(context)
}
