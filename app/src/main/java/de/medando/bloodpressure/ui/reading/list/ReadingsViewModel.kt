package de.medando.bloodpressure.ui.reading.list

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.medando.bloodpressure.di.DefaultDispatcher
import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.Category
import de.medando.bloodpressure.domain.model.MeasurementSite
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.category
import de.medando.bloodpressure.domain.model.effectiveTargetRange
import de.medando.bloodpressure.domain.model.isAboveTarget
import de.medando.bloodpressure.domain.repository.ReadingRepository
import de.medando.bloodpressure.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.Serializable
import java.time.Instant
import java.time.LocalDateTime
import java.time.Year
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Provider
import kotlin.time.Duration.Companion.minutes

data class ReadingItem(
    val reading: Reading,
    val measuredAt: LocalDateTime,
    val category: Category,
    val isAboveTarget: Boolean,
)

data class MonthGroup(val month: YearMonth, val readings: List<ReadingItem>)

data class YearCount(val year: Int, val readings: Int)

data class ReadingsUiState(
    /** Newest first, as are the readings within each month. */
    val months: List<MonthGroup> = emptyList(),
    /** Years with readings, newest first. */
    val years: List<YearCount> = emptyList(),
    /** False until the stored readings arrive, so the empty state doesn't flash. */
    val isLoaded: Boolean = false,
    /** Id of the reading deleted last, while its deletion can still be undone. */
    val undoableId: Long? = null,
)

@HiltViewModel
class ReadingsViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val readings: ReadingRepository,
    settings: SettingsRepository,
    private val zone: Provider<ZoneId>,
    @DefaultDispatcher dispatcher: CoroutineDispatcher,
) : ViewModel() {

    /** Months and times are local to the device time zone current when the readings, guideline or target change. */
    val uiState: StateFlow<ReadingsUiState> = combine(
        readings.observeAll(),
        settings.settings.map { it.guideline to it.effectiveTargetRange }.distinctUntilChanged(),
        savedStateHandle.getStateFlow<DeletedReading?>(KEY_DELETED, null),
    ) { list, (guideline, target), deleted ->
        val zone = zone.get()
        val items = list.map {
            ReadingItem(it, LocalDateTime.ofInstant(it.measuredAt, zone), it.category(guideline), it.isAboveTarget(target))
        }
        ReadingsUiState(
            months = items.groupBy { YearMonth.from(it.measuredAt) }.map { (month, items) -> MonthGroup(month, items) },
            years = items.groupingBy { it.measuredAt.year }.eachCount().map { (year, count) -> YearCount(year, count) },
            isLoaded = true,
            undoableId = deleted?.id,
        )
    }.flowOn(dispatcher).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReadingsUiState())

    private var deletion: Job? = null

    /** Deletes [reading] and keeps it, so that [undo] can restore it until [dismissUndo] or the next deletion. */
    fun delete(reading: Reading) {
        savedStateHandle[KEY_DELETED] = DeletedReading(reading)
        deletion = viewModelScope.launch { readings.delete(reading.id) }
    }

    /** Deletes reading [id] as [delete] does; ignored if it no longer exists. */
    fun delete(id: Long) {
        viewModelScope.launch { readings.get(id)?.let(::delete) }
    }

    /** Restores reading [id] under its id, so it returns to its place in the list; ignored unless it was deleted last. */
    fun undo(id: Long) {
        val deleted = savedStateHandle.get<DeletedReading>(KEY_DELETED)?.takeIf { it.id == id } ?: return
        savedStateHandle[KEY_DELETED] = null
        val pending = deletion
        viewModelScope.launch {
            pending?.join()
            readings.save(deleted.toReading())
        }
    }

    /** Deletes the readings of [year] in the device time zone, without undo; a pending undo of one of them is dropped. */
    fun deleteYear(year: Int) {
        val zone = zone.get()
        val from = Year.of(year).atDay(1).atStartOfDay(zone).toInstant()
        val until = Year.of(year + 1).atDay(1).atStartOfDay(zone).toInstant()
        val deleted = savedStateHandle.get<DeletedReading>(KEY_DELETED)
        if (deleted != null && deleted.measuredAt >= from && deleted.measuredAt < until) savedStateHandle[KEY_DELETED] = null
        viewModelScope.launch { readings.deleteBetween(from, until) }
    }

    /** Ignored unless reading [id] was deleted last. */
    fun dismissUndo(id: Long) {
        if (savedStateHandle.get<DeletedReading>(KEY_DELETED)?.id == id) savedStateHandle[KEY_DELETED] = null
    }

    private companion object {
        const val KEY_DELETED = "deleted"
    }
}

/** [Reading] in a form the [SavedStateHandle] keeps across process death; [kotlin.time.Duration] isn't [Serializable]. */
private data class DeletedReading(
    val id: Long,
    val measuredAt: Instant,
    val systolic: Int,
    val diastolic: Int,
    val pulse: Int,
    val site: MeasurementSite?,
    val position: BodyPosition?,
    val device: String?,
    val sleepMinutes: Long?,
    val comment: String?,
) : Serializable {
    constructor(reading: Reading) : this(
        reading.id, reading.measuredAt, reading.systolic, reading.diastolic, reading.pulse,
        reading.site, reading.position, reading.device, reading.sleep?.inWholeMinutes, reading.comment,
    )

    fun toReading() = Reading(id, measuredAt, systolic, diastolic, pulse, site, position, device, sleepMinutes?.minutes, comment)
}
