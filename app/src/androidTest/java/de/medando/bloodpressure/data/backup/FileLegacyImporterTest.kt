package de.medando.bloodpressure.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.medando.bloodpressure.data.local.AppDatabase
import de.medando.bloodpressure.data.local.DeviceEntity
import de.medando.bloodpressure.data.local.toDomain
import de.medando.bloodpressure.data.local.toEntity
import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.InvalidLegacyFileException
import de.medando.bloodpressure.domain.model.LegacyImportResult
import de.medando.bloodpressure.domain.model.MeasurementSite
import de.medando.bloodpressure.domain.model.Reading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.time.Instant
import kotlin.time.Duration.Companion.minutes

/** Reading a `.bpc` file and merging it into a database. */
@RunWith(AndroidJUnit4::class)
class FileLegacyImporterTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var importer: FileLegacyImporter
    private val file = File(context.cacheDir, "legacy-test.bpc")

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        importer = FileLegacyImporter(context, db, Dispatchers.IO)
    }

    @After
    fun tearDown() {
        db.close()
        file.delete()
    }

    private fun write(text: String): String {
        // Java's UTF-16 encoder writes a big-endian byte order mark, as `.bpc` files have.
        file.writeBytes(text.toByteArray(Charsets.UTF_16))
        return Uri.fromFile(file).toString()
    }

    private fun readings() = runBlocking { db.readingDao().observeAll().first().map { it.toDomain().copy(id = 0) } }
    private fun devices() = runBlocking { db.deviceDao().observeAll().first().sorted() }

    @Test
    fun readsAndImportsFile() = runBlocking {
        val legacy = importer.read(write(SAMPLE))
        val result = importer.import(legacy)

        assertEquals(LegacyImportResult(added = 2, skipped = 0, invalid = 1), result)
        assertEquals(listOf(SECOND, FIRST), readings())
        assertEquals(listOf("Omron, M500"), devices())
    }

    @Test
    fun skipsReadingsAtAStoredMinuteAndMergesDevices() = runBlocking {
        db.readingDao().upsert(FIRST.copy(measuredAt = FIRST.measuredAt.plusSeconds(10), device = null).toEntity())
        db.deviceDao().insert(DeviceEntity("Omron, M500"))
        db.deviceDao().insert(DeviceEntity("Boso"))

        val result = importer.import(importer.read(write(SAMPLE)))

        assertEquals(LegacyImportResult(added = 1, skipped = 1, invalid = 1), result)
        assertEquals(2, readings().size)
        assertEquals(listOf("Boso", "Omron, M500"), devices())
    }

    @Test
    fun importingTwiceAddsNothing() = runBlocking {
        val legacy = importer.read(write(SAMPLE))
        importer.import(legacy)

        assertEquals(LegacyImportResult(added = 0, skipped = 2, invalid = 1), importer.import(legacy))
        assertEquals(2, readings().size)
    }

    @Test
    fun rejectsFilesThatAreTooLargeOrNoLegacyFile() {
        file.writeBytes(ByteArray(MAX_LEGACY_FILE_BYTES + 1))
        assertThrows(InvalidLegacyFileException::class.java) {
            runBlocking { importer.read(Uri.fromFile(file).toString()) }
        }

        val json = write("""{"schemaVersion":1}""")
        assertThrows(InvalidLegacyFileException::class.java) { runBlocking { importer.read(json) } }
    }

    @Test
    fun acceptsFileOfTheMaximumSize() = runBlocking {
        val sample = SAMPLE.toByteArray(Charsets.UTF_16)
        // Padded with UTF-16 spaces, a blank last line.
        val padding = ByteArray(MAX_LEGACY_FILE_BYTES - sample.size) { if (it % 2 == 0) 0 else 0x20 }
        file.writeBytes(sample + padding)

        assertEquals(2, importer.read(Uri.fromFile(file).toString()).readings.size)
    }

    @Test
    fun missingFileFailsToRead() {
        assertThrows(IOException::class.java) {
            runBlocking { importer.read(Uri.fromFile(File(context.cacheDir, "missing.bpc")).toString()) }
        }
    }

    private companion object {
        val FIRST = Reading(
            measuredAt = Instant.parse("2014-03-03T07:15:42.123Z"),
            systolic = 135,
            diastolic = 85,
            pulse = 72,
            site = MeasurementSite.LEFT_ARM,
            position = BodyPosition.SITTING,
            device = "Omron, M500",
            sleep = 450.minutes,
            comment = "Nach dem Frühstück, \"müde\"\nzweite Zeile",
        )
        val SECOND = Reading(measuredAt = Instant.parse("2019-01-05T23:30:00Z"), systolic = 118, diastolic = 76, pulse = 64)

        val SAMPLE = """
            |Timestamp,Systolic,Diastolic,Pulse rate,Pulse pressure,Location of measurement,Position,Device,Duration of sleep,Comment,
            |${FIRST.measuredAt.toEpochMilli()},135,85,72.0,50.0,LA,SI,"Omron, M500",7.5,"Nach dem Frühstück, ""müde""
            |zweite Zeile",$$$
            |${SECOND.measuredAt.toEpochMilli()},118,76,64.0,42.0,--,--,-,-1.0,-,$$$
            |1546731000000,500,76,64.0,424.0,--,--,-,-1.0,-,$$$
            |
        """.trimMargin()
    }
}
