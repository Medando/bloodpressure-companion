package de.medando.bloodpressure.data.backup

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.test.mock.MockContentResolver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.medando.bloodpressure.data.export.ShareCache
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.Settings
import de.medando.bloodpressure.domain.repository.DeviceRepository
import de.medando.bloodpressure.domain.repository.ReadingRepository
import de.medando.bloodpressure.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** Saving to a picked document, against a fake documents provider. */
@RunWith(AndroidJUnit4::class)
class FileBackupExporterTest {

    /** Serves one document backed by [file]; [open] decides what opening it does. */
    private class FakeProvider(val file: File) : ContentProvider() {
        var open: (String) -> ParcelFileDescriptor = { mode ->
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
        }
        var deleted = false

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = open(mode)

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor =
            MatrixCursor(arrayOf(OpenableColumns.SIZE)).apply { addRow(arrayOf(file.length())) }

        // DocumentsContract.deleteDocument
        override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
            if (method == "android:deleteDocument") deleted = true
            return null
        }

        override fun onCreate() = true
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    }

    private class FakeReadings(private val all: Flow<List<Reading>>) : ReadingRepository {
        override fun observeAll() = all
        override fun observeLatest(): Flow<Reading?> = emptyFlow()
        override fun observe(id: Long): Flow<Reading?> = emptyFlow()
        override suspend fun get(id: Long): Reading? = null
        override suspend fun save(reading: Reading): Long = 0
        override suspend fun delete(id: Long) = Unit
        override suspend fun deleteBetween(from: Instant, until: Instant) = Unit
    }

    private class FakeDevices : DeviceRepository {
        override fun observeAll() = flowOf(listOf("Omron"))
        override suspend fun add(name: String) = Unit
        override suspend fun delete(name: String) = Unit
    }

    private class FakeSettings : SettingsRepository {
        override val settings = flowOf(Settings())
        override suspend fun update(transform: (Settings) -> Settings) = Unit
    }

    private val app: Context = ApplicationProvider.getApplicationContext()
    private val document = File(app.cacheDir, "picked.json")
    private val provider = FakeProvider(document)
    private val uri = "content://$AUTHORITY/document/picked.json"
    private val readings = List(3) {
        Reading(measuredAt = Instant.parse("2026-12-0${it + 1}T08:00:00Z"), systolic = 120, diastolic = 80, pulse = 70)
    }

    private fun exporter(all: Flow<List<Reading>> = flowOf(readings)): FileBackupExporter {
        val resolver = MockContentResolver(app).apply { addProvider(AUTHORITY, provider) }
        val context = object : ContextWrapper(app) {
            override fun getContentResolver(): ContentResolver = resolver
        }
        return FileBackupExporter(
            context, FakeReadings(all), FakeDevices(), FakeSettings(), ShareCache(app, Dispatchers.IO),
            Clock.fixed(Instant.parse("2026-12-25T09:00:00.123456Z"), ZoneOffset.UTC), { ZoneId.of("UTC") }, Dispatchers.IO,
        )
    }

    @Before
    fun setUp() {
        provider.attachInfo(app, ProviderInfo().apply { authority = AUTHORITY })
        document.delete()
    }

    @Test
    fun savesAllDataInWholeSecondsAndReturnsTheNumberOfReadings() = runBlocking {
        document.writeText("an older, longer backup that is overwritten completely")

        assertEquals(3, exporter().saveTo(uri))

        assertEquals(SAVED, document.readText())
        assertFalse(provider.deleted)
    }

    @Test
    fun providerRuntimeFailureOnOpenIsAnIoErrorAndKeepsThePickedFile() = runBlocking {
        document.writeText(INTACT)
        provider.open = { throw IllegalArgumentException("Unsupported mode: $it") }

        saveFails<IOException>(exporter())

        assertFalse(provider.deleted)
        assertEquals(INTACT, document.readText())
    }

    @Test
    fun failedOpenDiscardsAnEmptyNewDocument() = runBlocking {
        document.writeText("")
        provider.open = { throw IllegalStateException("provider gone") }

        saveFails<IOException>(exporter())

        assertTrue(provider.deleted)
    }

    @Test
    fun failedWriteDiscardsTheHalfWrittenFile() = runBlocking {
        provider.open = {
            // Nobody reads the pipe, so writing fails.
            val (read, write) = ParcelFileDescriptor.createPipe()
            read.close()
            write
        }

        saveFails<IOException>(exporter())

        assertTrue(provider.deleted)
    }

    @Test
    fun failedSnapshotDiscardsOnlyAnEmptyNewDocument() = runBlocking {
        val failing = flow<List<Reading>> { throw IllegalStateException("database closed") }
        document.writeText("")
        saveFails<IllegalStateException>(exporter(failing))
        assertTrue(provider.deleted)

        provider.deleted = false
        document.writeText(INTACT)
        saveFails<IllegalStateException>(exporter(failing))
        assertFalse(provider.deleted)
        assertEquals(INTACT, document.readText())
    }

    private inline fun <reified T : Throwable> saveFails(exporter: FileBackupExporter) {
        assertThrows(T::class.java) { runBlocking { exporter.saveTo(uri) } }
    }

    private companion object {
        const val AUTHORITY = "de.medando.bloodpressure.test.documents"
        const val INTACT = "{ \"schemaVersion\": 1 }"
        val SAVED = """
            {
                "schemaVersion": 1,
                "createdAt": "2026-12-25T09:00:00Z",
                "readings": [
                    {
                        "measuredAt": "2026-12-01T08:00:00Z",
                        "systolic": 120,
                        "diastolic": 80,
                        "pulse": 70
                    },
                    {
                        "measuredAt": "2026-12-02T08:00:00Z",
                        "systolic": 120,
                        "diastolic": 80,
                        "pulse": 70
                    },
                    {
                        "measuredAt": "2026-12-03T08:00:00Z",
                        "systolic": 120,
                        "diastolic": 80,
                        "pulse": 70
                    }
                ],
                "devices": [
                    "Omron"
                ],
                "settings": {
                    "timesOfDay": {
                        "morning": "05:00",
                        "afternoon": "11:00",
                        "evening": "17:00",
                        "night": "23:00"
                    },
                    "guideline": "ESC_2024",
                    "report": {
                        "values": true,
                        "details": false,
                        "statistics": true,
                        "distribution": true,
                        "distributionBasis": "BOTH",
                        "readingsChart": true,
                        "meansChart": true,
                        "distributionChart": true
                    }
                }
            }
        """.trimIndent()
    }
}
