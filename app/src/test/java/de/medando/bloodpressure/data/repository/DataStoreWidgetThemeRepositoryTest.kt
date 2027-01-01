package de.medando.bloodpressure.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import de.medando.bloodpressure.domain.model.WidgetTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class DataStoreWidgetThemeRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = TestScope(UnconfinedTestDispatcher())
    private val dataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(scope = scope.backgroundScope) { tmp.newFile("settings.preferences_pb") }
    }
    private val repository by lazy { DataStoreWidgetThemeRepository(dataStore) }

    @Test
    fun `themes are stored per widget`() = scope.runTest {
        repository.set(1, WidgetTheme.RED)
        repository.set(2, WidgetTheme.LIGHT)

        assertEquals(WidgetTheme.RED, repository.get(1))
        assertEquals(WidgetTheme.LIGHT, repository.get(2))
    }

    @Test
    fun `a missing or unknown theme is null`() = scope.runTest {
        dataStore.edit { it[stringPreferencesKey("widget_theme_1")] = "PINK" }

        assertNull(repository.get(1))
        assertNull(repository.get(2))
    }

    @Test
    fun `deleted widgets leave nothing behind`() = scope.runTest {
        repository.set(1, WidgetTheme.RED)
        repository.set(2, WidgetTheme.LIGHT)

        repository.delete(listOf(1, 2, 3))

        assertTrue(dataStore.data.first().asMap().isEmpty())
    }

    @Test
    fun `remapping copes with new ids that equal old ones`() = scope.runTest {
        repository.set(1, WidgetTheme.RED)
        repository.set(2, WidgetTheme.LIGHT)

        repository.remap(mapOf(1 to 2, 2 to 3, 4 to 5))

        assertEquals(WidgetTheme.RED, repository.get(2))
        assertEquals(WidgetTheme.LIGHT, repository.get(3))
        assertEquals(2, dataStore.data.first().asMap().size)
    }

    @Test
    fun `themes survive a settings update`() = scope.runTest {
        repository.set(1, WidgetTheme.RED)

        DataStoreSettingsRepository(dataStore).update { it.copy(name = "Ada") }

        assertEquals(WidgetTheme.RED, repository.get(1))
    }
}
