package de.medando.bloodpressure.ui.widget

import android.appwidget.AppWidgetManager
import androidx.lifecycle.SavedStateHandle
import de.medando.bloodpressure.domain.model.WidgetTheme
import de.medando.bloodpressure.domain.repository.WidgetThemeRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WidgetConfigurationViewModelTest {

    private class FakeWidgetThemeRepository : WidgetThemeRepository {
        val themes = mutableMapOf(WIDGET_ID to WidgetTheme.RED)
        val isReadable = CompletableDeferred<Unit>()
        override suspend fun get(widgetId: Int): WidgetTheme? {
            isReadable.await()
            return themes[widgetId]
        }
        var isWritable = CompletableDeferred(Unit)
        override suspend fun set(widgetId: Int, theme: WidgetTheme) {
            isWritable.await()
            themes[widgetId] = theme
        }
        override suspend fun delete(widgetIds: List<Int>) = error("Not used")
        override suspend fun remap(newIds: Map<Int, Int>) = error("Not used")
    }

    private val repository = FakeWidgetThemeRepository()
    private val savedStateHandle = SavedStateHandle(mapOf(AppWidgetManager.EXTRA_APPWIDGET_ID to WIDGET_ID))

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = WidgetConfigurationViewModel(WidgetTheme.LIGHT, savedStateHandle, repository)

    @Test
    fun `preselects the widget's current theme once loaded`() {
        val viewModel = viewModel()
        assertNull(viewModel.uiState.value.theme)
        viewModel.save()
        assertFalse(viewModel.uiState.value.isSaved)

        repository.isReadable.complete(Unit)

        assertEquals(WidgetTheme.RED, viewModel.uiState.value.theme)
    }

    @Test
    fun `preselects the default theme for a new widget`() {
        repository.themes.clear()
        repository.isReadable.complete(Unit)

        assertEquals(WidgetTheme.LIGHT, viewModel().uiState.value.theme)
        assertTrue(repository.themes.isEmpty())
    }

    @Test
    fun `reports the stored theme when another is chosen while saving`() {
        repository.isReadable.complete(Unit)
        repository.isWritable = CompletableDeferred()
        val viewModel = viewModel()

        viewModel.save()
        viewModel.onThemeChange(WidgetTheme.LIGHT)
        repository.isWritable.complete(Unit)

        assertEquals(WidgetTheme.RED, repository.themes[WIDGET_ID])
        assertEquals(WidgetConfigurationUiState(WidgetTheme.RED, isSaved = true), viewModel.uiState.value)
    }

    @Test
    fun `stores the chosen theme only when saved`() {
        repository.isReadable.complete(Unit)
        val viewModel = viewModel()

        viewModel.onThemeChange(WidgetTheme.LIGHT)
        assertEquals(WidgetTheme.RED, repository.themes[WIDGET_ID])

        viewModel.save()
        assertEquals(WidgetTheme.LIGHT, repository.themes[WIDGET_ID])
        assertTrue(viewModel.uiState.value.isSaved)
    }

    @Test
    fun `the selection survives process death`() {
        repository.isReadable.complete(Unit)
        viewModel().onThemeChange(WidgetTheme.LIGHT)

        assertEquals(WidgetTheme.LIGHT, viewModel().uiState.value.theme)
    }

    private companion object {
        const val WIDGET_ID = 7
    }
}
