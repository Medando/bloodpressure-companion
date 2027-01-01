package de.medando.bloodpressure.ui.widget

import android.appwidget.AppWidgetManager
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import de.medando.bloodpressure.domain.model.WidgetTheme
import de.medando.bloodpressure.domain.repository.WidgetThemeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WidgetConfigurationUiState(
    /** `null` until the widget's current theme is loaded. */
    val theme: WidgetTheme? = null,
    val isSaved: Boolean = false,
)

/** Preselects [defaultTheme] for a new widget. Reads the widget's id from the activity's intent extras. */
@HiltViewModel(assistedFactory = WidgetConfigurationViewModel.Factory::class)
class WidgetConfigurationViewModel @AssistedInject constructor(
    @Assisted private val defaultTheme: WidgetTheme,
    private val savedStateHandle: SavedStateHandle,
    private val themes: WidgetThemeRepository,
) : ViewModel() {

    private val widgetId: Int =
        savedStateHandle[AppWidgetManager.EXTRA_APPWIDGET_ID] ?: AppWidgetManager.INVALID_APPWIDGET_ID

    private val _uiState = MutableStateFlow(WidgetConfigurationUiState(theme = savedStateHandle[KEY_THEME]))
    val uiState: StateFlow<WidgetConfigurationUiState> = _uiState.asStateFlow()

    init {
        if (_uiState.value.theme == null) {
            viewModelScope.launch { onThemeChange(themes.get(widgetId) ?: defaultTheme) }
        }
    }

    fun onThemeChange(theme: WidgetTheme) {
        savedStateHandle[KEY_THEME] = theme
        _uiState.update { it.copy(theme = theme) }
    }

    fun save() {
        val theme = _uiState.value.theme ?: return
        viewModelScope.launch {
            themes.set(widgetId, theme)
            _uiState.update { it.copy(theme = theme, isSaved = true) }
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(defaultTheme: WidgetTheme): WidgetConfigurationViewModel
    }

    private companion object {
        const val KEY_THEME = "theme"
    }
}
