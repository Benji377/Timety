package io.github.benji377.timety.data.model.user

/** When the app asks for a mood: only in the evening checkup, or at set times before it as well. */
enum class MoodFrequency(val storageValue: String) {
    END_OF_DAY("endOfDay"),
    SET_TIMES("setTimes");

    companion object {
        fun fromStorage(value: String?): MoodFrequency =
            entries.firstOrNull { it.storageValue == value } ?: END_OF_DAY
    }
}
