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
import io.github.benji377.timety.util.datetime.AppDateUtils
import io.github.benji377.timety.util.reminder.MoodSchedule
import io.github.benji377.timety.util.stats.MoodStats
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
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
    /** Whether mood shows up at all. False until loaded, so it never flashes up while off. */
    val enabled: StateFlow<Boolean> = settingsRepository.moodCheckInsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    /** Every check-in by [AppDateUtils.dayKey]. Null until loaded, so "not loaded" isn't "unrated". */
    val checkInsByDay: StateFlow<Map<String, List<MoodCheckInEntity>>?> = moodCheckInRepository.allCheckIns
        .map { checkIns -> checkIns.groupBy { it.dayKey } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Each rated day's mood percent. Null until loaded. */
    val percentByDay: StateFlow<Map<LocalDate, Int>?> = moodCheckInRepository.allCheckIns
        .map(MoodStats::byDay)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** When the app asks, and how. Null until loaded. */
    val schedule: StateFlow<MoodSchedule?> = settingsRepository.moodScheduleFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun log(day: LocalDate, rating: DayRating) = viewModelScope.launch {
        moodCheckInRepository.log(
            MoodCheckInEntity(
                dayKey = AppDateUtils.dayKey(day),
                rating = rating.value,
                createdAt = clock.instant(),
            ),
            settingsRepository.moodFrequencyFlow.first(),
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
