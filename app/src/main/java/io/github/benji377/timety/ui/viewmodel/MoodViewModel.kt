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
import io.github.benji377.timety.util.reminder.MoodSchedule
import io.github.benji377.timety.util.stats.MoodStats
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

/** The mood check-ins behind Home, Stats and the Calendar, and adding or removing them. */
class MoodViewModel(
    private val application: Application,
    private val moodCheckInRepository: MoodCheckInRepository,
    private val settingsRepository: SettingsRepository,
    private val clock: Clock,
) : AndroidViewModel(application) {
    /** Whether mood shows up at all. */
    val enabled: StateFlow<Boolean> = settingsRepository.moodCheckIns.flow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), settingsRepository.moodCheckIns.value)

    /** Every check-in by its day. Null until loaded, so "not loaded" isn't "unrated". */
    val checkInsByDay: StateFlow<Map<LocalDate, List<MoodCheckInEntity>>?> = moodCheckInRepository.allCheckIns
        .map { checkIns -> checkIns.groupBy { it.day } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Each rated day's mood percent. Null until loaded. */
    val percentByDay: StateFlow<Map<LocalDate, Int>?> = moodCheckInRepository.allCheckIns
        .map(MoodStats::byDay)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** When the app asks, and how. */
    val schedule: StateFlow<MoodSchedule> = settingsRepository.moodSchedule.flow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), settingsRepository.moodSchedule.value)

    fun log(day: LocalDate, rating: DayRating) = viewModelScope.launch {
        moodCheckInRepository.log(
            MoodCheckInEntity(
                day = day,
                rating = rating.value,
                createdAt = clock.instant(),
            ),
            settingsRepository.moodFrequency.get(),
        )
        // Today is answered, so nothing that is showing needs to ask.
        if (day == LocalDate.now(clock)) {
            val notifications = NotificationManagerCompat.from(application)
            notifications.cancel(NotificationService.END_OF_DAY_CHECKUP_ID)
            notifications.cancel(NotificationService.MOOD_PROMPT_ID)
        }
    }

    fun remove(checkIn: MoodCheckInEntity) = viewModelScope.launch {
        moodCheckInRepository.delete(checkIn.id)
    }
}
