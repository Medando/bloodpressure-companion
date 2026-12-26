package de.medando.bloodpressure.ui.settings

import androidx.lifecycle.SavedStateHandle
import de.medando.bloodpressure.domain.model.InvalidLegacyFileException
import de.medando.bloodpressure.domain.model.LegacyFile
import de.medando.bloodpressure.domain.model.LegacyImportResult
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.repository.LegacyImporter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class LegacyImportViewModelTest {

    private class FakeImporter : LegacyImporter {
        val reads = mutableListOf<String>()
        val imports = mutableListOf<LegacyFile>()
        var read: suspend () -> LegacyFile = { FILE }
        var import: suspend () -> LegacyImportResult = { RESULT }

        override suspend fun read(uri: String): LegacyFile {
            reads += uri
            return read()
        }

        override suspend fun import(file: LegacyFile): LegacyImportResult {
            imports += file
            return import()
        }
    }

    private val importer = FakeImporter()
    private val savedState = SavedStateHandle()
    private lateinit var viewModel: LegacyImportViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = newViewModel(savedState)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun newViewModel(handle: SavedStateHandle) =
        LegacyImportViewModel(importer, handle) { ZoneId.of("Europe/Berlin") }.also { it.onOpen() }

    private val state get() = viewModel.uiState.value

    @Test
    fun `a picked file shows its preview with local dates`() {
        viewModel.onPick(URI)

        assertEquals(listOf(URI), importer.reads)
        // The last reading is on the next day in Berlin.
        assertEquals(
            LegacyImportUiState(preview = LegacyImportPreview(3, 2, LocalDate.of(2014, 3, 3), LocalDate.of(2019, 1, 6))),
            state,
        )
    }

    @Test
    fun `a file without readings has no dates`() {
        importer.read = { LegacyFile(emptyList(), 4) }

        viewModel.onPick(URI)

        assertEquals(LegacyImportUiState(preview = LegacyImportPreview(0, 4, null, null)), state)
    }

    @Test
    fun `confirming imports the file and reports the result until shown`() {
        viewModel.onPick(URI)
        viewModel.onConfirm()

        assertEquals(listOf(FILE), importer.imports)
        assertEquals(LegacyImportUiState(result = RESULT), state)
        assertNull(savedState[KEY_URI])

        viewModel.onResultShown()
        assertEquals(LegacyImportUiState(), state)

        viewModel.onConfirm()
        assertEquals(1, importer.imports.size)
    }

    @Test
    fun `cancelling imports nothing`() {
        viewModel.onPick(URI)
        viewModel.onCancel()

        assertEquals(LegacyImportUiState(), state)
        assertNull(savedState[KEY_URI])
        viewModel.onConfirm()
        assertEquals(emptyList<LegacyFile>(), importer.imports)
    }

    @Test
    fun `a file that is no legacy file or cannot be read is reported`() {
        listOf<suspend () -> LegacyFile>(
            { throw InvalidLegacyFileException("No header") },
            { throw IOException("Gone") },
        ).forEach {
            importer.read = it
            viewModel.onPick(URI)

            assertEquals(LegacyImportUiState(error = LegacyImportError.UNREADABLE), state)
            assertNull(savedState[KEY_URI])
            viewModel.onResultShown()
            assertEquals(LegacyImportUiState(), state)
        }
    }

    @Test
    fun `a failed import is reported`() {
        importer.import = { throw IOException("Disk full") }

        viewModel.onPick(URI)
        viewModel.onConfirm()

        assertEquals(LegacyImportUiState(error = LegacyImportError.FAILED), state)
    }

    @Test
    fun `no second file is read or import started while working`() {
        val reading = CompletableDeferred<LegacyFile>()
        importer.read = { reading.await() }

        viewModel.onPick(URI)
        assertEquals(LegacyImportUiState(isWorking = true), state)
        viewModel.onPick("content://other")
        assertEquals(listOf(URI), importer.reads)

        reading.complete(FILE)
        val importing = CompletableDeferred<LegacyImportResult>()
        importer.import = { importing.await() }
        viewModel.onConfirm()
        viewModel.onConfirm()
        assertEquals(LegacyImportUiState(isWorking = true), state)
        importing.complete(RESULT)

        assertEquals(1, importer.imports.size)
        assertEquals(LegacyImportUiState(result = RESULT), state)
    }

    @Test
    fun `the preview is read again after process death`() {
        viewModel.onPick(URI)
        assertEquals(URI, savedState[KEY_URI])

        val restored = newViewModel(SavedStateHandle(mapOf(KEY_URI to URI)))

        assertEquals(listOf(URI, URI), importer.reads)
        assertEquals(state, restored.uiState.value)
    }

    @Test
    fun `recreating the screen keeps the preview without reading again`() {
        viewModel.onPick(URI)
        viewModel.onOpen()

        assertEquals(1, importer.reads.size)
        assertEquals(3, state.preview?.readings)
    }

    @Test
    fun `leaving drops the preview and the picked file`() {
        viewModel.onPick(URI)
        viewModel.onLeave()
        viewModel.onOpen()

        assertEquals(LegacyImportUiState(), state)
        assertNull(savedState[KEY_URI])
        viewModel.onConfirm()
        assertEquals(emptyList<LegacyFile>(), importer.imports)
    }

    @Test
    fun `a file read after leaving is dropped`() {
        val reading = CompletableDeferred<LegacyFile>()
        importer.read = { reading.await() }

        viewModel.onPick(URI)
        viewModel.onLeave()
        viewModel.onOpen()
        reading.complete(FILE)

        assertEquals(LegacyImportUiState(), state)
        viewModel.onConfirm()
        assertEquals(emptyList<LegacyFile>(), importer.imports)
    }

    @Test
    fun `an import finishing after leaving shows nothing on return`() {
        val importing = CompletableDeferred<LegacyImportResult>()
        importer.import = { importing.await() }
        viewModel.onPick(URI)
        viewModel.onConfirm()

        viewModel.onLeave()
        viewModel.onOpen()
        importing.complete(RESULT)

        assertEquals(listOf(FILE), importer.imports)
        assertEquals(LegacyImportUiState(), state)
    }

    private companion object {
        const val URI = "content://downloads/backup.bpc"
        const val KEY_URI = "legacyImportUri"

        fun reading(at: String) = Reading(measuredAt = Instant.parse(at), systolic = 120, diastolic = 80, pulse = 70)

        val FILE = LegacyFile(
            listOf(reading("2016-05-01T08:00:00Z"), reading("2014-03-03T07:15:00Z"), reading("2019-01-05T23:30:00Z")),
            invalid = 2,
        )
        val RESULT = LegacyImportResult(added = 2, skipped = 1, invalid = 2)
    }
}
