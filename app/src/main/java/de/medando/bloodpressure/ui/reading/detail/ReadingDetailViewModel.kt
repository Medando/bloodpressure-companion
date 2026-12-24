package de.medando.bloodpressure.ui.reading.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import de.medando.bloodpressure.di.DefaultDispatcher
import de.medando.bloodpressure.domain.model.category
import de.medando.bloodpressure.domain.model.effectiveTargetRange
import de.medando.bloodpressure.domain.model.isAboveTarget
import de.medando.bloodpressure.domain.repository.ReadingRepository
import de.medando.bloodpressure.domain.repository.SettingsRepository
import de.medando.bloodpressure.ui.reading.list.ReadingItem
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Provider

data class ReadingDetailUiState(
    /** `null` until loaded, and once the reading no longer exists. */
    val item: ReadingItem? = null,
    val isLoaded: Boolean = false,
) {
    /** Deleted, here or elsewhere; the screen closes. */
    val isGone: Boolean get() = isLoaded && item == null
}

@HiltViewModel(assistedFactory = ReadingDetailViewModel.Factory::class)
class ReadingDetailViewModel @AssistedInject constructor(
    @Assisted private val id: Long,
    private val readings: ReadingRepository,
    settings: SettingsRepository,
    private val zone: Provider<ZoneId>,
    @DefaultDispatcher dispatcher: CoroutineDispatcher,
) : ViewModel() {

    val uiState: StateFlow<ReadingDetailUiState> = combine(
        readings.observe(id),
        settings.settings.map { it.guideline to it.effectiveTargetRange }.distinctUntilChanged(),
    ) { reading, (guideline, target) ->
        ReadingDetailUiState(
            item = reading?.let {
                ReadingItem(it, LocalDateTime.ofInstant(it.measuredAt, zone.get()), it.category(guideline), it.isAboveTarget(target))
            },
            isLoaded = true,
        )
    }.flowOn(dispatcher).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReadingDetailUiState())

    /** The screen closes once the deletion shows in [uiState]. */
    fun delete() {
        viewModelScope.launch { readings.delete(id) }
    }

    @AssistedFactory
    interface Factory {
        fun create(id: Long): ReadingDetailViewModel
    }
}
