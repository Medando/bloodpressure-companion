package de.medando.bloodpressure.ui.analysis

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.medando.bloodpressure.di.DefaultDispatcher
import de.medando.bloodpressure.di.SystemLocale
import de.medando.bloodpressure.domain.model.AnalysisSelection
import de.medando.bloodpressure.domain.model.AnalysisTab
import de.medando.bloodpressure.domain.model.ClassificationBasis
import de.medando.bloodpressure.domain.model.Distribution
import de.medando.bloodpressure.domain.model.Period
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.Settings
import de.medando.bloodpressure.domain.model.Statistics
import de.medando.bloodpressure.domain.model.TargetRange
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.domain.model.effectiveTargetRange
import de.medando.bloodpressure.domain.model.systemFirstDayOfWeek
import de.medando.bloodpressure.domain.repository.ReadingRepository
import de.medando.bloodpressure.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import javax.inject.Inject
import javax.inject.Provider

data class AnalysisUiState(
    val selection: AnalysisSelection = AnalysisSelection(),
    /** The readings [selection] covers, newest first. */
    val readings: List<Reading> = emptyList(),
    val statistics: Statistics = Statistics(),
    /** Of [readings] under the selected guideline, on [AnalysisSelection.basis]. */
    val distribution: Distribution = Distribution(),
    /** The stored first day of week, else the locale's; weekday charts start on it. */
    val firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    /** The user's target range, else the guideline's default; the chart shows it. */
    val targetRange: TargetRange = Settings().effectiveTargetRange,
    /** The device time zone the readings were filtered in; the chart's time axis is local to it. */
    val zone: ZoneId = ZoneOffset.UTC,
    /** False until the stored selection arrives, so defaults don't flash before the user's choice. */
    val isLoaded: Boolean = false,
)

@HiltViewModel
class AnalysisViewModel @Inject constructor(
    private val settings: SettingsRepository,
    readings: ReadingRepository,
    private val clock: Clock,
    private val zone: Provider<ZoneId>,
    @SystemLocale private val locale: Provider<Locale>,
    @DefaultDispatcher dispatcher: CoroutineDispatcher,
) : ViewModel() {

    /** Ticks now and at every following midnight, so "today" moves on while the screen stays open. */
    private val dayChanges = flow {
        while (true) {
            emit(Unit)
            val zone = zone.get()
            val now = clock.instant()
            val nextDay = LocalDate.ofInstant(now, zone).plusDays(1).atStartOfDay(zone).toInstant()
            delay(Duration.between(now, nextDay).toMillis().coerceAtLeast(1))
        }
    }

    val uiState: StateFlow<AnalysisUiState> =
        combine(settings.settings, readings.observeAll(), dayChanges) { settings, all, _ ->
            val zone = zone.get()
            val firstDayOfWeek = settings.firstDayOfWeek ?: systemFirstDayOfWeek(locale.get())
            val matches = settings.analysis.filter.matcher(
                today = LocalDate.ofInstant(clock.instant(), zone),
                zone = zone,
                firstDayOfWeek = firstDayOfWeek,
                timesOfDay = settings.timesOfDay,
            )
            val filtered = all.filter(matches)
            AnalysisUiState(
                selection = settings.analysis,
                readings = filtered,
                statistics = Statistics.of(filtered, zone, settings.timesOfDay),
                distribution = Distribution.of(filtered, settings.guideline, settings.analysis.basis),
                firstDayOfWeek = firstDayOfWeek,
                targetRange = settings.effectiveTargetRange,
                zone = zone,
                isLoaded = true,
            )
        }.flowOn(dispatcher).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AnalysisUiState())

    fun onPeriodChange(period: Period) = updateSelection { it.copy(filter = it.filter.copy(period = period)) }

    /** `null` is any time of day. */
    fun onTimeOfDayChange(timeOfDay: TimeOfDay?) =
        updateSelection { it.copy(filter = it.filter.copy(timeOfDay = timeOfDay)) }

    fun onTabChange(tab: AnalysisTab) = updateSelection { it.copy(tab = tab) }

    fun onBasisChange(basis: ClassificationBasis) = updateSelection { it.copy(basis = basis) }

    private fun updateSelection(transform: (AnalysisSelection) -> AnalysisSelection) {
        viewModelScope.launch { settings.update { it.copy(analysis = transform(it.analysis)) } }
    }
}
