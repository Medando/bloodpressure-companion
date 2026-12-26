package de.medando.bloodpressure.data.backup

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.core.net.toUri
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import de.medando.bloodpressure.data.local.AppDatabase
import de.medando.bloodpressure.data.local.DeviceEntity
import de.medando.bloodpressure.data.local.toEntity
import de.medando.bloodpressure.di.IoDispatcher
import de.medando.bloodpressure.domain.model.InvalidLegacyFileException
import de.medando.bloodpressure.domain.model.LegacyFile
import de.medando.bloodpressure.domain.model.LegacyImportResult
import de.medando.bloodpressure.domain.repository.LegacyImporter
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

class FileLegacyImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: AppDatabase,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : LegacyImporter {

    override suspend fun read(uri: String): LegacyFile = withContext(dispatcher) {
        val bytes = provider {
            context.contentResolver.openInputStream(uri.toUri())?.use { it.readNBytes(MAX_LEGACY_FILE_BYTES + 1) }
        } ?: throw IOException("No stream")
        if (bytes.size > MAX_LEGACY_FILE_BYTES) throw InvalidLegacyFileException("Larger than $MAX_LEGACY_FILE_BYTES bytes")
        parseLegacyBpc(bytes)
    }

    // Once confirmed, the import completes even if the user leaves the screen.
    override suspend fun import(file: LegacyFile): LegacyImportResult = withContext(dispatcher + NonCancellable) {
        try {
            transaction(file)
        } catch (e: SQLiteException) {
            // E.g. a full disk; the transaction is rolled back.
            throw IOException(e)
        }
    }

    private suspend fun transaction(file: LegacyFile) = db.withTransaction {
        val dao = db.importDao()
        val added = newReadings(file.readings, dao.measuredAt()).map { it.toEntity() }
        dao.insertReadings(added)
        // Merged by name; names already listed stay.
        dao.insertDevices(added.mapNotNull { it.device }.distinct().map(::DeviceEntity))
        LegacyImportResult(added = added.size, skipped = file.readings.size - added.size, invalid = file.invalid)
    }
}
