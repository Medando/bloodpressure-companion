package de.medando.bloodpressure.ui.settings

import de.medando.bloodpressure.domain.repository.BackupExporter
import de.medando.bloodpressure.domain.repository.ExportedFile
import de.medando.bloodpressure.domain.repository.SharedBackup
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
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class BackupViewModelTest {

    private class FakeExporter : BackupExporter {
        val saved = mutableListOf<String>()
        var shares = 0
        var result: suspend () -> Int = { 3 }
        var clears = 0

        override suspend fun saveTo(uri: String): Int {
            saved += uri
            return result()
        }

        override suspend fun share(): SharedBackup {
            shares++
            return SharedBackup(FILE, result())
        }

        override suspend fun clear() {
            clears++
        }
    }

    private val exporter = FakeExporter()
    private lateinit var viewModel: BackupViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        // Already 2026-12-26 in Berlin.
        viewModel = BackupViewModel(exporter, Clock.fixed(Instant.parse("2026-12-25T23:30:00Z"), ZoneOffset.UTC)) {
            ZoneId.of("Europe/Berlin")
        }
        viewModel.onOpen()
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val state get() = viewModel.uiState.value

    @Test
    fun `suggests a file name with the local date`() {
        assertEquals("blood-pressure-backup-2026-12-26.json", viewModel.fileName())
    }

    @Test
    fun `saving to a file reports the number of readings until shown`() {
        viewModel.onSaveToFile(URI)

        assertEquals(listOf(URI), exporter.saved)
        assertEquals(BackupUiState(savedReadings = 3), state)

        viewModel.onMessageShown()
        assertEquals(BackupUiState(), state)
    }

    @Test
    fun `sharing offers the file once and reports the number of readings`() {
        viewModel.onShare()

        assertEquals(1, exporter.shares)
        assertEquals(BackupUiState(share = FILE, sharedReadings = 3), state)

        viewModel.onShared()
        assertNull(state.share)
        assertEquals(3, state.sharedReadings)
    }

    @Test
    fun `cannot back up again while one is written`() {
        val done = CompletableDeferred<Int>()
        exporter.result = { done.await() }

        viewModel.onSaveToFile(URI)
        assertTrue(state.isWorking)
        viewModel.onShare()
        viewModel.onSaveToFile(URI)

        done.complete(0)
        assertEquals(1, exporter.saved.size)
        assertEquals(0, exporter.shares)
        assertEquals(BackupUiState(savedReadings = 0), state)
    }

    @Test
    fun `reports a failure until shown`() {
        exporter.result = { throw IOException("disk full") }

        viewModel.onSaveToFile(URI)
        assertEquals(BackupUiState(isFailed = true), state)

        viewModel.onMessageShown()
        assertFalse(state.isFailed)

        viewModel.onShare()
        assertEquals(BackupUiState(isFailed = true), state)
    }

    @Test
    fun `opening the screen deletes earlier shared files once per visit`() {
        assertEquals(1, exporter.clears)

        // Recreated, e.g. on rotation: same visit.
        viewModel.onOpen()
        assertEquals(1, exporter.clears)

        viewModel.onLeave()
        viewModel.onOpen()
        assertEquals(2, exporter.clears)
    }

    @Test
    fun `leaving drops a file not yet shared and a message not yet shown`() {
        viewModel.onShare()
        viewModel.onLeave()
        viewModel.onOpen()
        assertEquals(BackupUiState(), state)

        exporter.result = { throw IOException("disk full") }
        viewModel.onSaveToFile(URI)
        viewModel.onLeave()
        assertEquals(BackupUiState(), state)
    }

    @Test
    fun `a backup finishing after the user left shows nothing on return`() {
        val done = CompletableDeferred<Int>()
        exporter.result = { done.await() }
        viewModel.onShare()

        viewModel.onLeave()
        viewModel.onOpen()
        done.complete(3)

        assertEquals(BackupUiState(), state)
    }

    @Test
    fun `a backup failing after the user left shows nothing on return`() {
        val done = CompletableDeferred<Int>()
        exporter.result = { done.await() }
        viewModel.onSaveToFile(URI)

        viewModel.onLeave()
        viewModel.onOpen()
        done.completeExceptionally(IOException("disk full"))

        assertEquals(BackupUiState(), state)
    }

    private companion object {
        const val URI = "content://documents/backup.json"
        val FILE = ExportedFile("content://test/backup.json", "application/json")
    }
}
