package de.medando.bloodpressure.ui.help

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class HelpViewModel @Inject constructor(settings: SettingsRepository) : ViewModel() {

    /** The guideline chosen in Settings; `null` until the stored one arrives. */
    val guideline: StateFlow<Guideline?> = settings.settings
        .map { it.guideline }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
