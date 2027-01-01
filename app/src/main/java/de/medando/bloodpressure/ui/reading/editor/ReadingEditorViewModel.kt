package de.medando.bloodpressure.ui.reading.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.MeasurementSite
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.repository.DeviceRepository
import de.medando.bloodpressure.domain.repository.ReadingRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.Collator
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import javax.inject.Provider
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** [stepStart] is where a stepper starts on an empty field. */
enum class ValueField(val stepStart: Int, val of: (Reading) -> Int) {
    SYSTOLIC(120, Reading::systolic),
    DIASTOLIC(80, Reading::diastolic),
    PULSE(70, Reading::pulse),
}

enum class SleepField(val range: IntRange) {
    HOURS(0..24),
    MINUTES(0..59),
}

/** Field values are kept as typed text, so an empty or partial entry survives recomposition. */
data class ReadingEditorUiState(
    val measuredAt: LocalDateTime,
    val values: Map<ValueField, String> = ValueField.entries.associateWith { "" },
    val site: MeasurementSite? = null,
    val position: BodyPosition? = null,
    val device: String? = null,
    /** The stored device list, alphabetical. */
    val devices: List<String> = emptyList(),
    val sleep: Map<SleepField, String> = SleepField.entries.associateWith { "" },
    val comment: String = "",
    /** The user changed something since the initial values were loaded; stays set if the change is taken back. */
    val hasInput: Boolean = false,
    /** Editing a stored reading (IN-5) rather than adding one. */
    val isEditing: Boolean = false,
    /** True until the initial values are loaded; the form is hidden meanwhile. */
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    /** The edited reading was deleted meanwhile; the screen closes without saving. */
    val isGone: Boolean = false,
) {
    fun isValid(field: ValueField): Boolean = values.getValue(field).toIntOrNull() in Reading.VALUE_RANGE
    /** An empty value only blocks saving; it isn't flagged, so a new reading doesn't open with errors. */
    fun showsError(field: ValueField): Boolean = values.getValue(field).isNotEmpty() && !isValid(field)
    fun isValid(field: SleepField): Boolean = sleep.getValue(field).let { it.isEmpty() || it.toIntOrNull() in field.range }
    val isSleepWithinDay: Boolean get() = sleepTotal <= MAX_SLEEP
    /** Stays false after a successful save, so a second tap cannot store a duplicate. */
    val canSave: Boolean
        get() = !isLoading && !isSaving && !isSaved && !isGone &&
            ValueField.entries.all(::isValid) && SleepField.entries.all(::isValid) && isSleepWithinDay

    /** The device list, plus the selected device if it isn't on it (e.g. on an edited reading). */
    val deviceOptions: List<String>
        get() = if (device == null || device in devices) devices else (devices + device).sortedWith(Collator.getInstance())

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

/** Adds a reading, or edits the stored reading [id] when it isn't `null`. */
@HiltViewModel(assistedFactory = ReadingEditorViewModel.Factory::class)
class ReadingEditorViewModel @AssistedInject constructor(
    @Assisted private val id: Long?,
    private val savedStateHandle: SavedStateHandle,
    private val readings: ReadingRepository,
    private val devices: DeviceRepository,
    clock: Clock,
    private val zone: Provider<ZoneId>,
) : ViewModel() {

    private val openedAt = ZonedDateTime.ofInstant(clock.instant(), zone.get())

    /**
     * Offset of "now", or of an edited reading's time, so an untouched time in a DST overlap is saved at the
     * instant it was taken.
     */
    private var preferredOffset: ZoneOffset =
        savedStateHandle[KEY_OFFSET] ?: openedAt.offset.also { savedStateHandle[KEY_OFFSET] = it }
        set(value) {
            savedStateHandle[KEY_OFFSET] = value
            field = value
        }

    // State is mirrored into the SavedStateHandle so it survives process death; `loaded` skips the
    // pre-fill or the load of an edited reading after a restore.
    private val _uiState = MutableStateFlow(
        ReadingEditorUiState(
            measuredAt = savedStateHandle[KEY_MEASURED_AT]
                ?: openedAt.toLocalDateTime().also { savedStateHandle[KEY_MEASURED_AT] = it },
            values = ValueField.entries.associateWith { savedStateHandle[it.name] ?: "" },
            site = savedStateHandle[KEY_SITE],
            position = savedStateHandle[KEY_POSITION],
            device = savedStateHandle[KEY_DEVICE],
            sleep = SleepField.entries.associateWith { savedStateHandle[it.key] ?: "" },
            comment = savedStateHandle[KEY_COMMENT] ?: "",
            hasInput = savedStateHandle[KEY_HAS_INPUT] ?: false,
            isEditing = id != null,
            isLoading = KEY_LOADED !in savedStateHandle,
        ),
    )
    val uiState: StateFlow<ReadingEditorUiState> = _uiState.asStateFlow()

    init {
        if (id != null) {
            viewModelScope.launch {
                // Keeps watching, so a deletion meanwhile closes the editor instead of saving a revived copy.
                combine(readings.observe(id), devices.observeAll()) { reading, listed -> reading to listed }
                    .collect { (reading, listed) ->
                        when {
                            reading == null -> _uiState.update { it.copy(isGone = true) }
                            _uiState.value.isLoading -> load(reading, listed)
                        }
                    }
            }
        } else if (_uiState.value.isLoading) {
            // Waits for both, as the device list may arrive after the latest reading.
            viewModelScope.launch { prefill(readings.observeLatest().first(), devices.observeAll().first()) }
        }
        viewModelScope.launch {
            devices.observeAll().collect { list ->
                // Deleting the selected device (via "Manage devices") clears the selection; a device of an
                // edited reading that was never on the list stays.
                val device = _uiState.value.device
                when {
                    device == null -> Unit
                    device in list -> savedStateHandle[KEY_DEVICE_LISTED] = true
                    savedStateHandle.get<Boolean>(KEY_DEVICE_LISTED) == true -> setDevice(null, isListed = false)
                }
                _uiState.update { it.copy(devices = list) }
            }
        }
    }

    /**
     * Copies site, position and device of [latest]; values, comment and sleep are not carried over. A device
     * no longer on [listed] is not, so a deleted device stays deleted.
     */
    private fun prefill(latest: Reading?, listed: List<String>) {
        if (latest != null) {
            setSite(latest.site)
            setPosition(latest.position)
            setDevice(latest.device?.takeIf { it in listed }, isListed = true)
        }
        savedStateHandle[KEY_LOADED] = true
        _uiState.update { it.copy(isLoading = false) }
    }

    /** Copies all fields of the edited [reading]; its device stays even if it is no longer on [listed]. */
    private fun load(reading: Reading, listed: List<String>) {
        ValueField.entries.forEach { setValue(it, it.of(reading).toString()) }
        val measuredAt = ZonedDateTime.ofInstant(reading.measuredAt, zone.get())
        preferredOffset = measuredAt.offset
        setMeasuredAt(measuredAt.toLocalDateTime())
        setSite(reading.site)
        setPosition(reading.position)
        setDevice(reading.device, isListed = reading.device in listed)
        // Zero parts stay empty, as in the detail screen.
        reading.sleep?.toComponents { hours, minutes, _, _ ->
            setSleep(SleepField.HOURS, hours.takeIf { it > 0 }?.toString().orEmpty())
            setSleep(SleepField.MINUTES, minutes.takeIf { it > 0 }?.toString().orEmpty())
        }
        setComment(reading.comment.orEmpty())
        savedStateHandle[KEY_LOADED] = true
        _uiState.update { it.copy(isLoading = false) }
    }

    /** Runs a change made by the user; picking the current value again is none. */
    private fun input(change: () -> Unit) {
        val before = _uiState.value
        change()
        if (_uiState.value != before) {
            savedStateHandle[KEY_HAS_INPUT] = true
            _uiState.update { it.copy(hasInput = true) }
        }
    }

    fun onValueChange(field: ValueField, text: String) = input {
        setValue(field, text.filter(Char::isDigit).take(MAX_DIGITS))
    }

    /** Moves the value by [delta], starting from [ValueField.stepStart] when the field is empty. */
    fun onStep(field: ValueField, delta: Int) = input {
        val current = _uiState.value.values.getValue(field).toIntOrNull() ?: field.stepStart
        setValue(field, (current + delta).coerceIn(Reading.VALUE_RANGE).toString())
    }

    private fun setValue(field: ValueField, text: String) {
        savedStateHandle[field.name] = text
        _uiState.update { it.copy(values = it.values + (field to text)) }
    }

    fun onDateChange(date: LocalDate) = input { setMeasuredAt(_uiState.value.measuredAt.with(date)) }

    fun onTimeChange(time: LocalTime) = input { setMeasuredAt(_uiState.value.measuredAt.with(time)) }

    private fun setMeasuredAt(dateTime: LocalDateTime) {
        savedStateHandle[KEY_MEASURED_AT] = dateTime
        _uiState.update { it.copy(measuredAt = dateTime) }
    }

    fun onSiteChange(site: MeasurementSite?) = input { setSite(site) }

    private fun setSite(site: MeasurementSite?) {
        savedStateHandle[KEY_SITE] = site
        _uiState.update { it.copy(site = site) }
    }

    fun onPositionChange(position: BodyPosition?) = input { setPosition(position) }

    private fun setPosition(position: BodyPosition?) {
        savedStateHandle[KEY_POSITION] = position
        _uiState.update { it.copy(position = position) }
    }

    fun onDeviceChange(device: String?) = input { setDevice(device, isListed = device in _uiState.value.devices) }

    private fun setDevice(device: String?, isListed: Boolean) {
        savedStateHandle[KEY_DEVICE] = device
        savedStateHandle[KEY_DEVICE_LISTED] = device != null && isListed
        _uiState.update { it.copy(device = device) }
    }

    fun onSleepChange(field: SleepField, text: String) = input {
        setSleep(field, text.filter(Char::isDigit).take(MAX_SLEEP_DIGITS))
    }

    private fun setSleep(field: SleepField, digits: String) {
        savedStateHandle[field.key] = digits
        _uiState.update { it.copy(sleep = it.sleep + (field to digits)) }
    }

    fun onCommentChange(text: String) = input { setComment(text) }

    private fun setComment(text: String) {
        savedStateHandle[KEY_COMMENT] = text
        _uiState.update { it.copy(comment = text) }
    }

    fun save() {
        val state = _uiState.value
        if (!state.canSave) return
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            // Saving under the id of a deleted reading would revive it.
            if (id != null && readings.get(id) == null) {
                _uiState.update { it.copy(isSaving = false, isGone = true) }
                return@launch
            }
            // A failing local insert is a bug, not a user-recoverable state: let it crash.
            // A device on the reading is always on the list, also one an edited reading brought along (IN-4).
            state.device?.let { devices.add(it) }
            readings.save(
                Reading(
                    id = id ?: 0,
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

    @AssistedFactory
    interface Factory {
        fun create(id: Long?): ReadingEditorViewModel
    }

    private companion object {
        const val MAX_DIGITS = 3
        const val MAX_SLEEP_DIGITS = 2
        const val KEY_MEASURED_AT = "measured_at"
        const val KEY_OFFSET = "offset"
        const val KEY_SITE = "site"
        const val KEY_POSITION = "position"
        const val KEY_DEVICE = "device"
        /** Whether the selected device has been on the list, kept so a restored editor still clears it on deletion. */
        const val KEY_DEVICE_LISTED = "device_listed"
        const val KEY_COMMENT = "comment"
        const val KEY_HAS_INPUT = "has_input"
        const val KEY_LOADED = "loaded"
    }
}
