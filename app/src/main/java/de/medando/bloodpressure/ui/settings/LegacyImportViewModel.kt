package de.medando.bloodpressure.ui.settings

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.medando.bloodpressure.domain.model.InvalidLegacyFileException
import de.medando.bloodpressure.domain.model.LegacyFile
import de.medando.bloodpressure.domain.model.LegacyImportResult
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.repository.LegacyImporter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Provider

/** A read file: its number of readings, their dates (`null` without readings) and the rows that can't be read. */
data class LegacyImportPreview(val readings: Int, val invalid: Int, val first: LocalDate?, val last: LocalDate?)

enum class LegacyImportError {
    /** The file is no `.bpc` file or can't be read. */
    UNREADABLE,

    /** Nothing was imported. */
    FAILED,
}

data class LegacyImportUiState(
    val isWorking: Boolean = false,
    /** A read file waiting for the user to confirm or cancel its import. */
    val preview: LegacyImportPreview? = null,
    /** The import just done, until shown. */
    val result: LegacyImportResult? = null,
    /** Until shown. */
    val error: LegacyImportError? = null,
)

/**
 * Imports a `.bpc` file of the old app from the Settings screen. Visits are handled like in [BackupViewModel]. The
 * picked file is kept in the [SavedStateHandle] until confirmed or cancelled, so its preview is read again after
 * process death; an import cut off by process death is rolled back and not reported.
 */
@HiltViewModel
class LegacyImportViewModel @Inject constructor(
    private val importer: LegacyImporter,
    private val savedStateHandle: SavedStateHandle,
    private val zone: Provider<ZoneId>,
) : ViewModel() {

    private val state = MutableStateFlow(LegacyImportUiState())
    val uiState: StateFlow<LegacyImportUiState> = state.asStateFlow()

    /** The file of [LegacyImportUiState.preview]. */
    private var file: LegacyFile? = null

    private var visit = 0
    private var isVisiting = false

    fun onOpen() {
        if (isVisiting) return
        isVisiting = true
        visit++
        if (visit == 1) savedStateHandle.get<String>(KEY_URI)?.let(::read)
    }

    /** The user left the screen; a file still being read or imported then shows nothing on return. */
    fun onLeave() {
        isVisiting = false
        forgetFile()
        state.update { it.copy(preview = null, result = null, error = null) }
    }

    /** Reads [uri], a document the user picked, for its preview. */
    fun onPick(uri: String) {
        if (state.value.isWorking) return
        savedStateHandle[KEY_URI] = uri
        read(uri)
    }

    /** Imports the file of the preview. */
    fun onConfirm() {
        val confirmed = file ?: return
        val startedIn = startWork() ?: return
        forgetFile()
        viewModelScope.launch {
            val done = try {
                LegacyImportUiState(result = importer.import(confirmed))
            } catch (_: IOException) {
                LegacyImportUiState(error = LegacyImportError.FAILED)
            }
            if (isStillIn(startedIn)) state.value = done
        }
    }

    fun onCancel() {
        forgetFile()
        state.update { it.copy(preview = null) }
    }

    fun onResultShown() = state.update { it.copy(result = null, error = null) }

    private fun read(uri: String) {
        val startedIn = startWork() ?: return
        viewModelScope.launch {
            val read = try {
                importer.read(uri)
            } catch (_: InvalidLegacyFileException) {
                null
            } catch (_: IOException) {
                null
            }
            // Kept only once shown, so a file read after the user left is dropped.
            if (!isStillIn(startedIn)) return@launch
            if (read == null) {
                forgetFile()
                state.value = LegacyImportUiState(error = LegacyImportError.UNREADABLE)
            } else {
                file = read
                state.value = LegacyImportUiState(preview = read.toPreview())
            }
        }
    }

    /** Returns the visit that starts working, or `null` while already working. */
    private fun startWork(): Int? {
        if (state.value.isWorking) return null
        state.value = LegacyImportUiState(isWorking = true)
        return visit
    }

    /** Whether [startedIn] is still on; otherwise the work's outcome isn't shown and the state is reset. */
    private fun isStillIn(startedIn: Int): Boolean =
        (isVisiting && visit == startedIn).also { if (!it) state.value = LegacyImportUiState() }

    private fun forgetFile() {
        file = null
        savedStateHandle.remove<String>(KEY_URI)
    }

    private fun LegacyFile.toPreview(): LegacyImportPreview {
        fun date(reading: Reading?) = reading?.let { LocalDate.ofInstant(it.measuredAt, zone.get()) }
        return LegacyImportPreview(
            readings.size,
            invalid,
            date(readings.minByOrNull { it.measuredAt }),
            date(readings.maxByOrNull { it.measuredAt }),
        )
    }

    private companion object {
        const val KEY_URI = "legacyImportUri"
    }
}
