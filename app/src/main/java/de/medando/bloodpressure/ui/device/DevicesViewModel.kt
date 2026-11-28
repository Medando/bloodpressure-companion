package de.medando.bloodpressure.ui.device

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.medando.bloodpressure.domain.repository.DeviceRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DevicesUiState(
    /** Alphabetical. */
    val devices: List<String> = emptyList(),
    /** False until the stored list arrives, so the empty state doesn't flash. */
    val isLoaded: Boolean = false,
) {
    /** Names are compared as stored: trimmed, case-sensitive. */
    fun isDuplicate(name: String): Boolean = name.trim() in devices
    fun canAdd(name: String): Boolean = name.isNotBlank() && !isDuplicate(name)
}

@HiltViewModel
class DevicesViewModel @Inject constructor(
    private val repository: DeviceRepository,
) : ViewModel() {

    val uiState: StateFlow<DevicesUiState> = repository.observeAll()
        .map { DevicesUiState(devices = it, isLoaded = true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DevicesUiState())

    fun add(name: String) {
        viewModelScope.launch { repository.add(name) }
    }

    fun delete(name: String) {
        viewModelScope.launch { repository.delete(name) }
    }
}
