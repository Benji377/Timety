package io.github.benji377.timety.ui.viewmodel

import android.app.Application
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.data.repository.MoodCheckInRepository
import io.github.benji377.timety.data.repository.SettingsRepository
import io.github.benji377.timety.services.NotificationService
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import io.github.benji377.timety.util.datetime.AppDateUtils
import io.github.benji377.timety.util.stats.MoodStats
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Each day's mood from its check-ins, and rating or clearing any past day. */
class DayRatingViewModel(
    private val application: Application,
    private val moodCheckInRepository: MoodCheckInRepository,
    settingsRepository: SettingsRepository,
) : AndroidViewModel(application) {
    /** Each rated day's mood band. Null until the ratings have loaded, so screens don't mistake "not loaded" for "unrated". */
    val ratingsByDay: StateFlow<Map<LocalDate, DayRating>?> = moodCheckInRepository.allCheckIns
        .map { checkIns -> MoodStats.byDay(checkIns).mapValues { MoodStats.band(it.value) } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    /** When the evening checkup fires; the rate-today prompt shows from then on. Null until loaded. */
    val checkupTime: StateFlow<LocalTime?> = settingsRepository.endOfDayCheckupTimeFlow
        .map { time ->
            val (hour, minute) = AppDateFormatUtils.parseHHmm(time, defaultHour = 20, defaultMinute = 0)
            LocalTime.of(hour, minute)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    fun setRating(day: LocalDate, rating: DayRating) = viewModelScope.launch {
        moodCheckInRepository.replaceDay(
            MoodCheckInEntity(
                dayKey = AppDateUtils.dayKey(day),
                rating = rating.value,
                createdAt = Instant.now(),
            )
        )
        // Today is answered, so the checkup no longer needs to ask.
        if (day == LocalDate.now()) {
            NotificationManagerCompat.from(application).cancel(NotificationService.END_OF_DAY_CHECKUP_ID)
        }
    }

    fun clearRating(day: LocalDate) = viewModelScope.launch {
        moodCheckInRepository.deleteDay(AppDateUtils.dayKey(day))
    }
}
