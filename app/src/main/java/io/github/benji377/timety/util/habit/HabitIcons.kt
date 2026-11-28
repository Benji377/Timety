package io.github.benji377.timety.util.habit

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import io.github.benji377.timety.R

/**
 * Curated icon set users can pick from when customizing a habit's appearance. Habits store an
 * index into [availableIcons], so entries are only ever appended, never reordered or removed.
 */
object HabitIcons {
    /** Icons offered in the habit icon picker, grouped by theme for display. */
    val availableIcons: List<Int> = listOf(
        // Health & Fitness
        R.drawable.ic_fitness_center,
        R.drawable.ic_sports_gymnastics,
        R.drawable.ic_directions_run,
        R.drawable.ic_sports_soccer,
        R.drawable.ic_sports_basketball_filled,
        R.drawable.ic_water_drop_filled,
        R.drawable.ic_favorite_filled,

        // Mental & Wellness
        R.drawable.ic_self_improvement,
        R.drawable.ic_spa_filled,
        R.drawable.ic_psychology_filled,
        R.drawable.ic_sentiment_satisfied,
        R.drawable.ic_mood,
        R.drawable.ic_favorite,

        // Learning & Knowledge
        R.drawable.ic_school_filled,
        R.drawable.ic_library_books_filled,
        R.drawable.ic_auto_stories_filled,
        R.drawable.ic_notes,
        R.drawable.ic_edit_filled,
        R.drawable.ic_lightbulb_filled,
        R.drawable.ic_code,

        // Creativity & Hobbies
        R.drawable.ic_palette_filled,
        R.drawable.ic_music_note,
        R.drawable.ic_brush_filled,
        R.drawable.ic_photo_camera_filled,
        R.drawable.ic_videocam_filled,
        R.drawable.ic_brush,

        // Organization & Productivity
        R.drawable.ic_checklist,
        R.drawable.ic_pending_actions,
        R.drawable.ic_calendar_today_filled,
        R.drawable.ic_schedule,
        R.drawable.ic_cleaning_services_filled,

        // Social & Family
        R.drawable.ic_group_filled,
        R.drawable.ic_groups_filled,
        R.drawable.ic_call_filled,
        R.drawable.ic_chat_filled,

        // Food & Nutrition
        R.drawable.ic_restaurant,
        R.drawable.ic_local_dining,
        R.drawable.ic_lunch_dining_filled,
        R.drawable.ic_local_cafe_filled,
    )

    /** Fallback icon for habits with no icon selected or an out-of-range stored index. */
    @DrawableRes
    val defaultIcon: Int = R.drawable.ic_circle_filled

    /** Looks up an icon by its stored [index], falling back to [defaultIcon] when invalid. */
    @Composable
    fun iconAt(index: Int?): ImageVector {
        val res = if (index == null || index !in availableIcons.indices) defaultIcon else availableIcons[index]
        return ImageVector.vectorResource(res)
    }
}
