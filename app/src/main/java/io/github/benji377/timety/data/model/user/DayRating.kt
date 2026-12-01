package io.github.benji377.timety.data.model.user

/** The three-step mood scale of a check-in; [value] is what's stored and averaged. */
enum class DayRating(val value: Int) {
    BAD(1),
    OK(2),
    GREAT(3);

    companion object {
        fun fromValue(value: Int): DayRating? = entries.find { it.value == value }
    }
}
