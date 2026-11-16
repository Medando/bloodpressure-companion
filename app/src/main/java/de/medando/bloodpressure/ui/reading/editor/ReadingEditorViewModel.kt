package de.medando.bloodpressure.ui.reading.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.MeasurementSite
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.repository.ReadingRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Provider
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

enum class ValueField(val default: Int, val of: (Reading) -> Int) {
    SYSTOLIC(Reading.DEFAULT_SYSTOLIC, Reading::systolic),
    DIASTOLIC(Reading.DEFAULT_DIASTOLIC, Reading::diastolic),
    PULSE(Reading.DEFAULT_PULSE, Reading::pulse),
}

enum class SleepField(val range: IntRange) {
    HOURS(0..24),
    MINUTES(0..59),
}

/** Field values are kept as typed text, so an empty or partial entry survives recomposition. */
data class ReadingEditorUiState(
    val measuredAt: LocalDateTime,
    val values: Map<ValueField, String> = ValueField.entries.associateWith { it.default.toString() },
    val site: MeasurementSite? = null,
    val position: BodyPosition? = null,
    val device: String? = null,
    val sleep: Map<SleepField, String> = SleepField.entries.associateWith { "" },
    val comment: String = "",
    /** True until the initial values are loaded; the form is hidden meanwhile. */
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
) {
    fun isValid(field: ValueField): Boolean = values.getValue(field).toIntOrNull() in Reading.VALUE_RANGE
    fun isValid(field: SleepField): Boolean = sleep.getValue(field).let { it.isEmpty() || it.toIntOrNull() in field.range }
    val isSleepWithinDay: Boolean get() = sleepTotal <= MAX_SLEEP
    /** Stays false after a successful save, so a second tap cannot store a duplicate. */
    val canSave: Boolean
        get() = !isLoading && !isSaving && !isSaved &&
            ValueField.entries.all(::isValid) && SleepField.entries.all(::isValid) && isSleepWithinDay

    /** Empty parts count as zero; a zero total means no sleep was recorded. */
    val sleepDuration: Duration? get() = sleepTotal.takeIf { it.isPositive() }

    private val sleepTotal: Duration
        get() {
            val (hours, minutes) = SleepField.entries.map { sleep.getValue(it).toIntOrNull() ?: 0 }
            return hours.hours + minutes.minutes
        }

    companion object {
        val MAX_SLEEP = 24.hours
    }
}

@HiltViewModel
class ReadingEditorViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val readings: ReadingRepository,
    clock: Clock,
    private val zone: Provider<ZoneId>,
) : ViewModel() {

    private val openedAt = ZonedDateTime.ofInstant(clock.instant(), zone.get())

    /** Offset of "now", so an untouched time in a DST overlap is saved at the instant it was taken. */
    private val preferredOffset: ZoneOffset =
        savedStateHandle[KEY_OFFSET] ?: openedAt.offset.also { savedStateHandle[KEY_OFFSET] = it }

    // State is mirrored into the SavedStateHandle so it survives process death; `loaded` skips the
    // pre-fill after a restore.
    private val _uiState = MutableStateFlow(
        ReadingEditorUiState(
            measuredAt = savedStateHandle[KEY_MEASURED_AT]
                ?: openedAt.toLocalDateTime().also { savedStateHandle[KEY_MEASURED_AT] = it },
            values = ValueField.entries.associateWith { savedStateHandle[it.name] ?: it.default.toString() },
            site = savedStateHandle[KEY_SITE],
            position = savedStateHandle[KEY_POSITION],
            device = savedStateHandle[KEY_DEVICE],
            sleep = SleepField.entries.associateWith { savedStateHandle[it.key] ?: "" },
            comment = savedStateHandle[KEY_COMMENT] ?: "",
            isLoading = KEY_LOADED !in savedStateHandle,
        ),
    )
    val uiState: StateFlow<ReadingEditorUiState> = _uiState.asStateFlow()

    init {
        if (_uiState.value.isLoading) viewModelScope.launch { prefill(readings.observeLatest().first()) }
    }

    /** Copies values, site, position and device of [latest]; comment and sleep are not carried over. */
    private fun prefill(latest: Reading?) {
        if (latest != null) {
            ValueField.entries.forEach { setValue(it, it.of(latest).toString()) }
            onSiteChange(latest.site)
            onPositionChange(latest.position)
            savedStateHandle[KEY_DEVICE] = latest.device
            _uiState.update { it.copy(device = latest.device) }
        }
        savedStateHandle[KEY_LOADED] = true
        _uiState.update { it.copy(isLoading = false) }
    }

    fun onValueChange(field: ValueField, text: String) {
        setValue(field, text.filter(Char::isDigit).take(MAX_DIGITS))
    }

    /** Moves the value by [delta], starting from the default when the field is empty. */
    fun onStep(field: ValueField, delta: Int) {
        val current = _uiState.value.values.getValue(field).toIntOrNull() ?: field.default
        setValue(field, (current + delta).coerceIn(Reading.VALUE_RANGE).toString())
    }

    private fun setValue(field: ValueField, text: String) {
        savedStateHandle[field.name] = text
        _uiState.update { it.copy(values = it.values + (field to text)) }
    }

    fun onDateChange(date: LocalDate) = setMeasuredAt(_uiState.value.measuredAt.with(date))

    fun onTimeChange(time: LocalTime) = setMeasuredAt(_uiState.value.measuredAt.with(time))

    private fun setMeasuredAt(dateTime: LocalDateTime) {
        savedStateHandle[KEY_MEASURED_AT] = dateTime
        _uiState.update { it.copy(measuredAt = dateTime) }
    }

    fun onSiteChange(site: MeasurementSite?) {
        savedStateHandle[KEY_SITE] = site
        _uiState.update { it.copy(site = site) }
    }

    fun onPositionChange(position: BodyPosition?) {
        savedStateHandle[KEY_POSITION] = position
        _uiState.update { it.copy(position = position) }
    }

    fun onSleepChange(field: SleepField, text: String) {
        val digits = text.filter(Char::isDigit).take(MAX_SLEEP_DIGITS)
        savedStateHandle[field.key] = digits
        _uiState.update { it.copy(sleep = it.sleep + (field to digits)) }
    }

    fun onCommentChange(text: String) {
        savedStateHandle[KEY_COMMENT] = text
        _uiState.update { it.copy(comment = text) }
    }

    fun save() {
        val state = _uiState.value
        if (!state.canSave) return
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            // A failing local insert is a bug, not a user-recoverable state: let it crash.
            readings.save(
                Reading(
                    measuredAt = ZonedDateTime.ofLocal(state.measuredAt, zone.get(), preferredOffset).toInstant(),
                    systolic = state.values.getValue(ValueField.SYSTOLIC).toInt(),
                    diastolic = state.values.getValue(ValueField.DIASTOLIC).toInt(),
                    pulse = state.values.getValue(ValueField.PULSE).toInt(),
                    site = state.site,
                    position = state.position,
                    device = state.device,
                    sleep = state.sleepDuration,
                    comment = state.comment.trim().ifEmpty { null },
                ),
            )
            _uiState.update { it.copy(isSaving = false, isSaved = true) }
        }
    }

    private val SleepField.key get() = "sleep_$name"

    private companion object {
        const val MAX_DIGITS = 3
        const val MAX_SLEEP_DIGITS = 2
        const val KEY_MEASURED_AT = "measured_at"
        const val KEY_OFFSET = "offset"
        const val KEY_SITE = "site"
        const val KEY_POSITION = "position"
        const val KEY_DEVICE = "device"
        const val KEY_COMMENT = "comment"
        const val KEY_LOADED = "loaded"
    }
}
