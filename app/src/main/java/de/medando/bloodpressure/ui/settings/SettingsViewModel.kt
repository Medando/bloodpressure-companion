package de.medando.bloodpressure.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.medando.bloodpressure.di.SystemLocale
import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.Settings
import de.medando.bloodpressure.domain.model.TargetRange
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.domain.model.TimesOfDay
import de.medando.bloodpressure.domain.model.systemFirstDayOfWeek
import de.medando.bloodpressure.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import javax.inject.Provider

data class SettingsUiState(
    val settings: Settings = Settings(),
    /** What "System default" stands for. */
    val systemFirstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    /** False until the stored settings arrive, so defaults don't flash before the user's choices. */
    val isLoaded: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: SettingsRepository,
    private val clock: Clock,
    private val zone: Provider<ZoneId>,
    @SystemLocale private val locale: Provider<Locale>,
) : ViewModel() {

    private val systemFirstDay = MutableStateFlow(systemFirstDayOfWeek(locale.get()))

    val uiState: StateFlow<SettingsUiState> =
        combine(repository.settings, systemFirstDay) { settings, systemFirstDay ->
            SettingsUiState(settings = settings, systemFirstDayOfWeek = systemFirstDay, isLoaded = true)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    /** Reads the device locale again: with a per-app language, its change is no configuration change. */
    fun onResume() {
        systemFirstDay.value = systemFirstDayOfWeek(locale.get())
    }

    /** `null` follows the device locale. */
    fun onFirstDayOfWeekChange(day: DayOfWeek?) {
        viewModelScope.launch { repository.update { it.copy(firstDayOfWeek = day) } }
    }

    /** Ignored if it would put the times of day out of order (see [TimesOfDay.isValid]). */
    fun onTimeOfDayStartChange(timeOfDay: TimeOfDay, start: LocalTime) {
        viewModelScope.launch {
            repository.update { settings ->
                val timesOfDay = settings.timesOfDay.withStart(timeOfDay, start)
                if (timesOfDay.isValid) settings.copy(timesOfDay = timesOfDay) else settings
            }
        }
    }

    /** A range the user set is kept; one never set follows the new guideline's default. */
    fun onGuidelineChange(guideline: Guideline) {
        viewModelScope.launch { repository.update { it.copy(guideline = guideline) } }
    }

    /** `null` follows the guideline's default. An invalid range (see [TargetRange.isValid]) is ignored. */
    fun onTargetRangeChange(range: TargetRange?) {
        if (range?.isValid == false) return
        viewModelScope.launch { repository.update { it.copy(targetRange = range) } }
    }

    /** Trimmed and cut to [MAX_NAME_LENGTH]; the repository stores a blank one as none. */
    fun onNameChange(name: String) {
        viewModelScope.launch { repository.update { it.copy(name = name.trim().take(MAX_NAME_LENGTH)) } }
    }

    /** `null` clears it. A date after today is ignored. */
    fun onDateOfBirthChange(date: LocalDate?) {
        if (date != null && date > LocalDate.ofInstant(clock.instant(), zone.get())) return
        viewModelScope.launch { repository.update { it.copy(dateOfBirth = date) } }
    }

    companion object {
        const val MAX_NAME_LENGTH = 100
    }
}
