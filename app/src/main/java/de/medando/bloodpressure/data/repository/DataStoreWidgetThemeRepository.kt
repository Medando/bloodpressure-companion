package de.medando.bloodpressure.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import de.medando.bloodpressure.domain.model.WidgetTheme
import de.medando.bloodpressure.domain.repository.WidgetThemeRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Shares the settings' DataStore; not part of `Settings`, so the themes stay out of the JSON backup. */
class DataStoreWidgetThemeRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : WidgetThemeRepository {

    override suspend fun get(widgetId: Int): WidgetTheme? {
        val stored = dataStore.data.first()[key(widgetId)]
        return WidgetTheme.entries.firstOrNull { it.name == stored }
    }

    override suspend fun set(widgetId: Int, theme: WidgetTheme) {
        dataStore.edit { it[key(widgetId)] = theme.name }
    }

    override suspend fun delete(widgetIds: List<Int>) {
        dataStore.edit { prefs -> widgetIds.forEach { prefs.remove(key(it)) } }
    }

    override suspend fun remap(newIds: Map<Int, Int>) {
        dataStore.edit { prefs ->
            // Takes all old values first, as a new id can equal another widget's old one.
            val themes = newIds.map { (old, new) -> new to prefs[key(old)] }
            newIds.keys.forEach { prefs.remove(key(it)) }
            themes.forEach { (new, theme) -> if (theme != null) prefs[key(new)] = theme }
        }
    }

    private fun key(widgetId: Int) = stringPreferencesKey("widget_theme_$widgetId")
}
