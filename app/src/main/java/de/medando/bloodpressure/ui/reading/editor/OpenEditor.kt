package de.medando.bloodpressure.ui.reading.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable

/**
 * Tells whether the open editor has unsaved input. Asks its ViewModel, as a value passed on by recomposition could
 * lag behind. Until a restored editor is shown again and has a ViewModel, the saved value counts.
 */
class OpenEditor(savedHasInput: Boolean = false) {
    private var source: () -> Boolean = { savedHasInput }
    val hasInput: Boolean get() = source()

    fun attach(viewModel: ReadingEditorViewModel) {
        source = { viewModel.uiState.value.hasInput }
    }
}

@Composable
fun rememberOpenEditor(): OpenEditor =
    rememberSaveable(saver = Saver(save = { it.hasInput }, restore = ::OpenEditor)) { OpenEditor() }
