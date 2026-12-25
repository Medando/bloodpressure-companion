package de.medando.bloodpressure.data.export

import android.content.Context
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import de.medando.bloodpressure.R
import de.medando.bloodpressure.di.IoDispatcher
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.repository.ExportedFile
import de.medando.bloodpressure.domain.repository.ReadingExporter
import de.medando.bloodpressure.ui.reading.label
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/** Writes exports to the cache directory, shared through the app's `FileProvider`. */
@Singleton
class CacheReadingExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: Clock,
    private val zone: Provider<ZoneId>,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : ReadingExporter {

    /** Keeps a clear from deleting a file while it is written. */
    private val mutex = Mutex()

    // Locked before switching threads, so calls take turns in the order they were made.
    override suspend fun exportCsv(readings: List<Reading>): ExportedFile =
        mutex.withLock { withContext(dispatcher) { write(readings) } }

    override suspend fun clear() {
        mutex.withLock { withContext(dispatcher) { File(context.cacheDir, DIRECTORY).deleteRecursively() } }
    }

    private fun write(readings: List<Reading>): ExportedFile {
        val zone = zone.get()
        // The application's resources follow the per-app language, like the screens.
        val resources = context.resources
        val labels = CsvLabels(
            header = { resources.getString(it.label) },
            site = { resources.getString(it.label) },
            position = { resources.getString(it.label) },
        )
        // Excel reads a CSV without a byte order mark in the system's legacy code page, garbling umlauts.
        val content = BYTE_ORDER_MARK + readingsCsv(readings, zone, labels)
        val file = File(exportDirectory(), "blood-pressure-${LocalDate.ofInstant(clock.instant(), zone)}.csv")
        file.writeText(content)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return ExportedFile(uri.toString(), CSV)
    }

    /** Emptied first, so earlier exports don't pile up. */
    private fun exportDirectory(): File =
        File(context.cacheDir, DIRECTORY).apply {
            deleteRecursively()
            mkdirs()
        }

    private companion object {
        /** Matches `res/xml/file_paths.xml`. */
        const val DIRECTORY = "exports"
        const val CSV = "text/csv"
        const val BYTE_ORDER_MARK = "\uFEFF"
    }
}

private val CsvColumn.label: Int
    get() = when (this) {
        CsvColumn.DATE -> R.string.field_date
        CsvColumn.TIME -> R.string.field_time
        CsvColumn.SYSTOLIC -> R.string.field_systolic
        CsvColumn.DIASTOLIC -> R.string.field_diastolic
        CsvColumn.PULSE -> R.string.field_pulse
        CsvColumn.SITE -> R.string.field_site
        CsvColumn.POSITION -> R.string.field_position
        CsvColumn.DEVICE -> R.string.field_device
        CsvColumn.SLEEP -> R.string.field_sleep_minutes
        CsvColumn.COMMENT -> R.string.field_comment
    }
