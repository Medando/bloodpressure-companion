package de.medando.bloodpressure.ui.reading.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.medando.bloodpressure.di.DefaultDispatcher
import de.medando.bloodpressure.domain.model.Category
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.category
import de.medando.bloodpressure.domain.model.effectiveTargetRange
import de.medando.bloodpressure.domain.model.isAboveTarget
import de.medando.bloodpressure.domain.repository.ReadingRepository
import de.medando.bloodpressure.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Provider

data class ReadingItem(
    val reading: Reading,
    val measuredAt: LocalDateTime,
    val category: Category,
    val isAboveTarget: Boolean = false,
)

data class MonthGroup(val month: YearMonth, val readings: List<ReadingItem>)

data class ReadingsUiState(
    /** Newest first, as are the readings within each month. */
    val months: List<MonthGroup> = emptyList(),
    /** False until the stored readings arrive, so the empty state doesn't flash. */
    val isLoaded: Boolean = false,
)

@HiltViewModel
class ReadingsViewModel @Inject constructor(
    readings: ReadingRepository,
    settings: SettingsRepository,
    private val zone: Provider<ZoneId>,
    @DefaultDispatcher dispatcher: CoroutineDispatcher,
) : ViewModel() {

    /** Months and times are local to the device time zone current when the readings, guideline or target change. */
    val uiState: StateFlow<ReadingsUiState> = combine(
        readings.observeAll(),
        settings.settings.map { it.guideline to it.effectiveTargetRange }.distinctUntilChanged(),
    ) { list, (guideline, target) ->
        val zone = zone.get()
        val items = list.map {
            ReadingItem(it, LocalDateTime.ofInstant(it.measuredAt, zone), it.category(guideline), it.isAboveTarget(target))
        }
        ReadingsUiState(
            months = items.groupBy { YearMonth.from(it.measuredAt) }.map { (month, items) -> MonthGroup(month, items) },
            isLoaded = true,
        )
    }.flowOn(dispatcher).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReadingsUiState())
}
