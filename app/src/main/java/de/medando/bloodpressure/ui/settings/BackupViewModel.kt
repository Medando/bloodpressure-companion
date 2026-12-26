package de.medando.bloodpressure.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.medando.bloodpressure.domain.model.backupFileName
import de.medando.bloodpressure.domain.repository.BackupExporter
import de.medando.bloodpressure.domain.repository.ExportedFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Provider

data class BackupUiState(
    val isWorking: Boolean = false,
    /** A written file waiting to be handed to the share sheet. */
    val share: ExportedFile? = null,
    /** The number of readings in the backup just saved to a file, until shown. */
    val savedReadings: Int? = null,
    /** The number of readings in the backup just handed to the share sheet, until shown. */
    val sharedReadings: Int? = null,
    val isFailed: Boolean = false,
)

/** Backups from the Settings screen. Visits are handled like on the Export screen, see `ExportViewModel`. */
@HiltViewModel
class BackupViewModel @Inject constructor(
    private val exporter: BackupExporter,
    private val clock: Clock,
    private val zone: Provider<ZoneId>,
) : ViewModel() {

    private val state = MutableStateFlow(BackupUiState())
    val uiState: StateFlow<BackupUiState> = state.asStateFlow()

    /** Counts visits of the screen; recreating it, e.g. on rotation, stays within one. */
    private var visit = 0
    private var isVisiting = false

    /** The screen was opened. A new visit deletes earlier shared files. */
    fun onOpen() {
        if (isVisiting) return
        isVisiting = true
        visit++
        viewModelScope.launch { exporter.clear() }
    }

    /** The user left the screen; a backup still running then shows nothing on return. */
    fun onLeave() {
        isVisiting = false
        state.update { it.copy(share = null, savedReadings = null, sharedReadings = null, isFailed = false) }
    }

    /** Suggested for the file picker. */
    fun fileName(): String = backupFileName(LocalDate.ofInstant(clock.instant(), zone.get()))

    /** Saves a backup to [uri], a document the user picked. */
    fun onSaveToFile(uri: String) = write { BackupUiState(savedReadings = exporter.saveTo(uri)) }

    /** Writes a backup, then offers it through [BackupUiState.share]. */
    fun onShare() = write {
        val backup = exporter.share()
        BackupUiState(share = backup.file, sharedReadings = backup.readings)
    }

    /** The share sheet was opened for [BackupUiState.share]. */
    fun onShared() = state.update { it.copy(share = null) }

    fun onMessageShown() = state.update { it.copy(savedReadings = null, sharedReadings = null, isFailed = false) }

    private fun write(backup: suspend () -> BackupUiState) {
        if (state.value.isWorking) return
        val startedIn = visit
        state.value = BackupUiState(isWorking = true)
        viewModelScope.launch {
            val result = try {
                backup()
            } catch (e: IOException) {
                BackupUiState(isFailed = true)
            }
            // Only the visit that started the backup hears of its result.
            state.value = if (isVisiting && visit == startedIn) result else BackupUiState()
        }
    }
}
