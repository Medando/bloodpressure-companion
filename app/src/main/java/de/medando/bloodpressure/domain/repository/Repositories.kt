package de.medando.bloodpressure.domain.repository

import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.Settings
import de.medando.bloodpressure.domain.model.WidgetTheme
import kotlinx.coroutines.flow.Flow
import java.time.Instant

interface ReadingRepository {
    /** Newest first. */
    fun observeAll(): Flow<List<Reading>>
    fun observeLatest(): Flow<Reading?>
    /** `null` while no reading has this id, e.g. after it was deleted. */
    fun observe(id: Long): Flow<Reading?>
    suspend fun get(id: Long): Reading?
    /**
     * Inserts with a generated id when [Reading.id] is 0. Otherwise updates the row with that id,
     * or inserts it under that id if it no longer exists (undo of a delete). Returns the id.
     */
    suspend fun save(reading: Reading): Long
    suspend fun delete(id: Long)
    /** Deletes readings measured from [from] inclusive to [until] exclusive. */
    suspend fun deleteBetween(from: Instant, until: Instant)
}

interface DeviceRepository {
    /** Alphabetical. */
    fun observeAll(): Flow<List<String>>
    suspend fun add(name: String)
    suspend fun delete(name: String)
}

interface SettingsRepository {
    val settings: Flow<Settings>
    suspend fun update(transform: (Settings) -> Settings)
}

interface WidgetThemeRepository {
    /** `null` if none is stored. */
    suspend fun get(widgetId: Int): WidgetTheme?
    suspend fun set(widgetId: Int, theme: WidgetTheme)
    suspend fun delete(widgetIds: List<Int>)
    /** Moves the themes from old to new ids after a device restore. */
    suspend fun remap(newIds: Map<Int, Int>)
}
