package io.github.benji377.timety.data.model.user

/** How often the app asks for a mood: every [intervalHours], or once in the evening when null. */
enum class MoodFrequency(val storageValue: String, val intervalHours: Int?) {
    END_OF_DAY("endOfDay", null),
    EVERY_2_HOURS("2h", 2),
    EVERY_3_HOURS("3h", 3),
    EVERY_4_HOURS("4h", 4);

    val isPeriodic: Boolean get() = intervalHours != null

    companion object {
        fun fromStorage(value: String?): MoodFrequency =
            entries.firstOrNull { it.storageValue == value } ?: END_OF_DAY
    }
}
