package de.medando.bloodpressure.ui.export

import androidx.lifecycle.SavedStateHandle
import de.medando.bloodpressure.domain.model.Period
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.ReadingFilter
import de.medando.bloodpressure.domain.model.Settings
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.domain.model.TimesOfDay
import de.medando.bloodpressure.domain.repository.ExportedFile
import de.medando.bloodpressure.domain.repository.ReadingExporter
import de.medando.bloodpressure.domain.repository.ReadingRepository
import de.medando.bloodpressure.domain.repository.SettingsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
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
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class ExportViewModelTest {

    private class FakeSettingsRepository(initial: Settings) : SettingsRepository {
        override val settings = MutableStateFlow(initial)
        override suspend fun update(transform: (Settings) -> Settings) = settings.update(transform)
    }

    private class FakeReadingRepository(readings: List<Reading>) : ReadingRepository {
        val all = MutableStateFlow(readings)
        override fun observeAll(): Flow<List<Reading>> = all
        override fun observeLatest(): Flow<Reading?> = emptyFlow()
        override fun observe(id: Long): Flow<Reading?> = emptyFlow()
        override suspend fun get(id: Long): Reading? = null
        override suspend fun save(reading: Reading): Long = 0
        override suspend fun delete(id: Long) = Unit
    }

    private class FakeExporter : ReadingExporter {
        val exported = mutableListOf<List<Reading>>()
        var result: suspend () -> ExportedFile = { FILE }
        override suspend fun exportCsv(readings: List<Reading>): ExportedFile {
            exported += readings
            return result()
        }

        var clears = 0
        override suspend fun clear() {
            clears++
        }
    }

    /** Follows the test's virtual time, so a delay until midnight lands on it. */
    private inner class VirtualClock(private val start: Instant) : Clock() {
        override fun instant(): Instant = start.plusMillis(scope.testScheduler.currentTime)
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?): Clock = this
    }

    private val zone = ZoneId.of("Europe/Berlin")
    private fun at(local: String) = LocalDateTime.parse(local).atZone(zone).toInstant()
    private fun reading(id: Long, local: String) =
        Reading(id = id, measuredAt = at(local), systolic = 120, diastolic = 80, pulse = 70)

    // Saturday 2026-11-28, 22:00 in Berlin; newest first, like the repository.
    private val tonight = reading(1, "2026-11-28T21:30")
    private val thisMorning = reading(2, "2026-11-28T07:00")
    private val sunday = reading(3, "2026-11-22T07:00")
    private val lastMonth = reading(4, "2026-10-15T07:00")

    private val dispatcher = UnconfinedTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val settings = FakeSettingsRepository(Settings())
    private val readings = FakeReadingRepository(listOf(tonight, thisMorning, sunday, lastMonth))
    private val exporter = FakeExporter()
    private val savedStateHandle = SavedStateHandle()
    private lateinit var viewModel: ExportViewModel

    private fun newViewModel(handle: SavedStateHandle = savedStateHandle) = ExportViewModel(
        handle, settings, readings, exporter, VirtualClock(at("2026-11-28T22:00")), { zone }, { Locale.GERMANY },
        dispatcher,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = newViewModel()
        viewModel.onOpen()
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val state get() = viewModel.uiState.value

    private fun test(body: suspend TestScope.() -> Unit) = scope.runTest {
        backgroundScope.launch { viewModel.uiState.collect {} }
        body()
    }

    @Test
    fun `nothing is loaded before collection`() {
        assertFalse(state.isLoaded)
        assertFalse(state.canExport)
    }

    @Test
    fun `defaults to the last 30 days at any time of day`() = test {
        assertTrue(state.isLoaded)
        assertEquals(ReadingFilter(Period.LAST_30_DAYS, null), state.filter)
        assertEquals(listOf(tonight, thisMorning, sunday), state.readings)
        assertTrue(state.canExport)
    }

    @Test
    fun `changing the filter selects the readings it covers`() = test {
        viewModel.onPeriodChange(Period.ALL)
        assertEquals(listOf(tonight, thisMorning, sunday, lastMonth), state.readings)

        viewModel.onTimeOfDayChange(TimeOfDay.EVENING)
        assertEquals(ReadingFilter(Period.ALL, TimeOfDay.EVENING), state.filter)
        assertEquals(listOf(tonight), state.readings)
    }

    @Test
    fun `filter survives process death but leaves the analysis filter alone`() = test {
        viewModel.onPeriodChange(Period.TODAY)
        viewModel.onTimeOfDayChange(TimeOfDay.MORNING)

        viewModel = newViewModel(SavedStateHandle(savedStateHandle.keys().associateWith { savedStateHandle[it] }))
        backgroundScope.launch { viewModel.uiState.collect {} }

        assertEquals(ReadingFilter(Period.TODAY, TimeOfDay.MORNING), state.filter)
        assertEquals(listOf(thisMorning), state.readings)
        assertEquals(ReadingFilter(), settings.settings.value.analysis.filter)
    }

    @Test
    fun `filter follows the stored first day of week and time-of-day boundaries`() = test {
        viewModel.onPeriodChange(Period.CURRENT_WEEK)
        // German weeks start on Monday, so Sunday the 22nd is last week.
        assertEquals(listOf(tonight, thisMorning), state.readings)

        settings.update { it.copy(firstDayOfWeek = DayOfWeek.SUNDAY) }
        assertEquals(listOf(tonight, thisMorning, sunday), state.readings)

        viewModel.onTimeOfDayChange(TimeOfDay.NIGHT)
        assertEquals(emptyList<Reading>(), state.readings)
        settings.update { it.copy(timesOfDay = TimesOfDay(night = LocalTime.of(21, 0))) }
        assertEquals(listOf(tonight), state.readings)
    }

    @Test
    fun `today moves on at midnight`() = test {
        viewModel.onPeriodChange(Period.TODAY)
        advanceTimeBy(2.hours + 1.minutes)

        assertEquals(emptyList<Reading>(), state.readings)
        assertFalse(state.canExport)
    }

    @Test
    fun `exports the selected readings and offers the file once`() = test {
        viewModel.onExportCsv()

        assertEquals(listOf(listOf(tonight, thisMorning, sunday)), exporter.exported)
        assertEquals(FILE, state.share)
        assertFalse(state.isExporting)

        viewModel.onShared()
        assertNull(state.share)
    }

    @Test
    fun `cannot export again while exporting`() = test {
        val done = CompletableDeferred<ExportedFile>()
        exporter.result = { done.await() }

        viewModel.onExportCsv()
        assertTrue(state.isExporting)
        assertFalse(state.canExport)
        viewModel.onExportCsv()

        done.complete(FILE)
        assertEquals(1, exporter.exported.size)
        assertFalse(state.isExporting)
        assertTrue(state.canExport)
    }

    @Test
    fun `does not export an empty selection`() = test {
        viewModel.onPeriodChange(Period.ALL)
        viewModel.onTimeOfDayChange(TimeOfDay.AFTERNOON)

        viewModel.onExportCsv()

        assertTrue(exporter.exported.isEmpty())
        assertNull(state.share)
    }

    @Test
    fun `opening the screen deletes earlier exports once per visit`() = test {
        assertEquals(1, exporter.clears)

        // Recreated, e.g. on rotation: same visit.
        viewModel.onOpen()
        assertEquals(1, exporter.clears)

        viewModel.onLeave()
        viewModel.onOpen()
        assertEquals(2, exporter.clears)
    }

    @Test
    fun `an export finishing after the user left is not offered on return`() = test {
        val done = CompletableDeferred<ExportedFile>()
        exporter.result = { done.await() }
        viewModel.onExportCsv()

        viewModel.onLeave()
        viewModel.onOpen()
        done.complete(FILE)

        assertNull(state.share)
        assertFalse(state.isExporting)
        // The new visit clears too; the exporter defers it until the file is written.
        assertEquals(2, exporter.clears)
    }

    @Test
    fun `leaving drops a file not yet shared`() = test {
        exporter.result = { FILE }
        viewModel.onExportCsv()

        viewModel.onLeave()

        assertNull(state.share)
    }

    @Test
    fun `reports a failed export until shown`() = test {
        exporter.result = { throw IOException("disk full") }

        viewModel.onExportCsv()
        assertTrue(state.isFailed)
        assertNull(state.share)
        assertTrue(state.canExport)

        viewModel.onFailureShown()
        assertFalse(state.isFailed)
    }

    @Test
    fun `leaving drops a failure not yet shown`() = test {
        exporter.result = { throw IOException("disk full") }
        viewModel.onExportCsv()

        viewModel.onLeave()
        viewModel.onOpen()

        assertFalse(state.isFailed)
    }

    @Test
    fun `an export failing after the user left is not reported on return`() = test {
        val done = CompletableDeferred<ExportedFile>()
        exporter.result = { done.await() }
        viewModel.onExportCsv()

        viewModel.onLeave()
        viewModel.onOpen()
        done.completeExceptionally(IOException("disk full"))

        assertFalse(state.isFailed)
        assertFalse(state.isExporting)
    }

    private companion object {
        val FILE = ExportedFile("content://test/readings.csv", "text/csv")
    }
}
