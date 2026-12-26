package de.medando.bloodpressure.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import de.medando.bloodpressure.data.export.ShareCache
import de.medando.bloodpressure.di.IoDispatcher
import de.medando.bloodpressure.domain.model.BACKUP_MIME_TYPE
import de.medando.bloodpressure.domain.model.Backup
import de.medando.bloodpressure.domain.model.backupFileName
import de.medando.bloodpressure.domain.repository.BackupExporter
import de.medando.bloodpressure.domain.repository.DeviceRepository
import de.medando.bloodpressure.domain.repository.ReadingRepository
import de.medando.bloodpressure.domain.repository.SettingsRepository
import de.medando.bloodpressure.domain.repository.SharedBackup
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

@Singleton
class FileBackupExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val readings: ReadingRepository,
    private val devices: DeviceRepository,
    private val settings: SettingsRepository,
    private val cache: ShareCache,
    private val clock: Clock,
    private val zone: Provider<ZoneId>,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : BackupExporter {

    override suspend fun saveTo(uri: String): Int {
        val target = uri.toUri()
        val backup = try {
            snapshot()
        } catch (e: Exception) {
            withContext(NonCancellable + dispatcher) { discardIfEmpty(target) }
            throw e
        }
        withContext(dispatcher) {
            val bytes = content(backup)
            // Truncates, in case the user picked an existing file to overwrite.
            val stream = try {
                provider { context.contentResolver.openOutputStream(target, "wt") } ?: throw IOException("No stream")
            } catch (e: IOException) {
                // Nothing is truncated yet.
                discardIfEmpty(target)
                throw e
            }
            // Only now is a file the user picked to overwrite no longer intact.
            try {
                provider { stream.use { it.write(bytes) } }
            } catch (e: IOException) {
                discard(target)
                throw e
            }
        }
        return backup.readings.size
    }

    override suspend fun share(): SharedBackup {
        val backup = snapshot()
        val name = backupFileName(LocalDate.ofInstant(backup.createdAt, zone.get()))
        val file = cache.write(name, BACKUP_MIME_TYPE) { it.write(content(backup)) }
        return SharedBackup(file, backup.readings.size)
    }

    override suspend fun clear() = cache.clear()

    private suspend fun snapshot() = Backup(
        createdAt = clock.instant().truncatedTo(ChronoUnit.SECONDS),
        readings = readings.observeAll().first(),
        devices = devices.observeAll().first(),
        settings = settings.settings.first(),
    )

    /** Encryption (BK-5) goes here. */
    private fun content(backup: Backup): ByteArray = encodeBackup(backup).toByteArray()

    /** Providers fail with these too, some passed on through Binder. */
    private inline fun <T> provider(block: () -> T): T = try {
        block()
    } catch (e: SecurityException) {
        throw IOException(e)
    } catch (e: IllegalArgumentException) {
        throw IOException(e)
    } catch (e: IllegalStateException) {
        throw IOException(e)
    } catch (e: UnsupportedOperationException) {
        throw IOException(e)
    }

    /** The document the picker just created, unless it is a file the user picked to overwrite. */
    private fun discardIfEmpty(uri: Uri) {
        val size = try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
                if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null
            }
        } catch (_: Exception) {
            null
        }
        if (size == 0L) discard(uri)
    }

    /** A half-written file in the picked location would look like a good backup. */
    private fun discard(uri: Uri) {
        try {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        } catch (_: Exception) {
            // The write failed already; that's what the user is told.
        }
    }
}
