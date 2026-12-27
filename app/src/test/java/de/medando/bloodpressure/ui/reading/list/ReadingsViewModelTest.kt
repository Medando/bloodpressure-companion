package de.medando.bloodpressure.ui.reading.list

import androidx.lifecycle.SavedStateHandle
import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.Category
import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.MeasurementSite
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.Settings
import de.medando.bloodpressure.domain.model.TargetRange
import de.medando.bloodpressure.domain.repository.ReadingRepository
import de.medando.bloodpressure.domain.repository.SettingsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class ReadingsViewModelTest {

    private class FakeReadingRepository : ReadingRepository {
        /** `null` until the first load. */
        val all = MutableStateFlow<List<Reading>?>(null)
        override fun observeAll(): Flow<List<Reading>> = all.filterNotNull()
        override fun observeLatest(): Flow<Reading?> = emptyFlow()
        override fun observe(id: Long): Flow<Reading?> = emptyFlow()
        override suspend fun get(id: Long): Reading? = all.value?.find { it.id == id }
        /** Saves and deletions in the order they finished. */
        val writes = mutableListOf<Pair<String, Reading?>>()
        /** Completed by a test to hold deletions back. */
        var deletionDone: CompletableDeferred<Unit>? = null

        override suspend fun save(reading: Reading): Long {
            writes += "save" to reading
            return reading.id
        }

        override suspend fun delete(id: Long) {
            deletionDone?.await()
            writes += "delete $id" to null
        }

        override suspend fun deleteBetween(from: Instant, until: Instant) {
            writes += "delete $from until $until" to null
        }
    }

    private class FakeSettingsRepository : SettingsRepository {
        override val settings = MutableStateFlow(Settings())
        override suspend fun update(transform: (Settings) -> Settings) = settings.update(transform)
    }

    private val readings = FakeReadingRepository()
    private val settings = FakeSettingsRepository()
    private val zone: ZoneId = ZoneId.of("Europe/Berlin")
    private val savedStateHandle = SavedStateHandle()
    private lateinit var viewModel: ReadingsViewModel

    private fun reading(id: Long, measuredAt: String, systolic: Int = 118, diastolic: Int = 68) =
        Reading(id = id, measuredAt = Instant.parse(measuredAt), systolic = systolic, diastolic = diastolic, pulse = 60)

    @Before
    fun setUp() {
        val dispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(dispatcher)
        viewModel = newViewModel(savedStateHandle)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun newViewModel(handle: SavedStateHandle) =
        ReadingsViewModel(handle, readings, settings, { zone }, Dispatchers.Main)

    private val state get() = viewModel.uiState.value

    @Test
    fun `is not loaded until the readings arrive`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        assertFalse(state.isLoaded)

        readings.all.value = emptyList()

        assertTrue(state.isLoaded)
        assertEquals(emptyList<MonthGroup>(), state.months)
    }

    @Test
    fun `groups by local month and keeps the newest first`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        readings.all.value = listOf(
            reading(4, "2026-11-14T07:30:00Z"),
            // November 1st, 00:30 in Berlin.
            reading(3, "2026-10-31T23:30:00Z"),
            reading(2, "2026-10-31T22:30:00Z"),
            reading(1, "2026-08-02T10:00:00Z"),
        )

        assertEquals(
            listOf(YearMonth.of(2026, 11) to listOf(4L, 3L), YearMonth.of(2026, 10) to listOf(2L), YearMonth.of(2026, 8) to listOf(1L)),
            state.months.map { group -> group.month to group.readings.map { it.reading.id } },
        )
        assertEquals(LocalDateTime.of(2026, 11, 1, 0, 30), state.months[0].readings[1].measuredAt)
    }

    @Test
    fun `categorizes with the selected guideline`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        readings.all.value = listOf(reading(1, "2026-11-14T07:30:00Z", systolic = 125, diastolic = 82))

        assertEquals(Category.ELEVATED, state.months.single().readings.single().category)

        settings.update { it.copy(guideline = Guideline.ESH_2023) }

        assertEquals(Category.NORMAL, state.months.single().readings.single().category)
    }

    @Test
    fun `follows changes of the stored readings`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        readings.all.value = listOf(reading(1, "2026-11-14T07:30:00Z"))

        readings.all.value = listOf(reading(2, "2026-12-01T07:30:00Z"), reading(1, "2026-11-14T07:30:00Z"))

        assertEquals(listOf(YearMonth.of(2026, 12), YearMonth.of(2026, 11)), state.months.map { it.month })
    }

    @Test
    fun `flags readings above the guideline's default target`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        readings.all.value = listOf(
            reading(3, "2026-11-14T09:00:00Z", systolic = 119, diastolic = 70),
            reading(2, "2026-11-14T08:00:00Z", systolic = 120, diastolic = 69),
            reading(1, "2026-11-14T07:00:00Z", systolic = 119, diastolic = 69),
        )

        assertEquals(listOf(true, true, false), aboveTarget())

        settings.update { it.copy(guideline = Guideline.ESH_2023) }

        assertEquals(listOf(false, false, false), aboveTarget())
    }

    @Test
    fun `flags readings above the user's target`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        readings.all.value = listOf(
            reading(2, "2026-11-14T08:00:00Z", systolic = 136, diastolic = 80),
            reading(1, "2026-11-14T07:00:00Z", systolic = 135, diastolic = 85),
        )

        settings.update { it.copy(targetRange = TargetRange(135, 85)) }

        assertEquals(listOf(true, false), aboveTarget())
    }

    private val detailed = reading(7, "2026-11-14T07:30:00Z").copy(
        site = MeasurementSite.LEFT_WRIST,
        position = BodyPosition.LYING,
        device = "Cuff",
        sleep = 450.minutes,
        comment = "after coffee",
    )

    @Test
    fun `deleting offers to undo`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        readings.all.value = listOf(reading(1, "2026-11-14T07:30:00Z"))

        viewModel.delete(reading(1, "2026-11-14T07:30:00Z"))

        assertEquals(listOf("delete 1"), readings.writes.map { it.first })
        assertEquals(1L, state.undoableId)
    }

    @Test
    fun `deleting by id offers to undo with every field`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        readings.all.value = listOf(detailed)

        viewModel.delete(7L)
        assertEquals(7L, state.undoableId)
        viewModel.undo(7)

        assertEquals(listOf("delete 7" to null, "save" to detailed), readings.writes)
    }

    @Test
    fun `deleting a missing id does nothing`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        readings.all.value = emptyList()

        viewModel.delete(7L)

        assertEquals(emptyList<String>(), readings.writes.map { it.first })
        assertNull(state.undoableId)
    }

    @Test
    fun `undo restores every field under the same id`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        readings.all.value = emptyList()
        viewModel.delete(detailed)

        viewModel.undo(7)

        assertEquals(listOf("delete 7" to null, "save" to detailed), readings.writes)
        assertNull(state.undoableId)
    }

    @Test
    fun `undo waits for the deletion`() = runTest {
        readings.deletionDone = CompletableDeferred()
        viewModel.delete(reading(1, "2026-11-14T07:30:00Z"))
        viewModel.undo(1)
        assertEquals(emptyList<String>(), readings.writes.map { it.first })

        readings.deletionDone?.complete(Unit)

        assertEquals(listOf("delete 1", "save"), readings.writes.map { it.first })
    }

    @Test
    fun `nothing to undo once dismissed`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        readings.all.value = emptyList()
        viewModel.delete(reading(1, "2026-11-14T07:30:00Z"))

        viewModel.dismissUndo(1)
        viewModel.undo(1)

        assertNull(state.undoableId)
        assertEquals(listOf("delete 1"), readings.writes.map { it.first })
    }

    @Test
    fun `only the latest deletion can be undone`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        readings.all.value = emptyList()
        viewModel.delete(reading(1, "2026-11-14T07:30:00Z"))
        viewModel.delete(reading(2, "2026-11-15T07:30:00Z"))

        assertEquals(2L, state.undoableId)
        viewModel.undo(2)

        assertEquals(listOf(2L), readings.writes.mapNotNull { it.second?.id })
    }

    @Test
    fun `a stale undo or dismissal leaves the latest deletion alone`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        readings.all.value = emptyList()
        viewModel.delete(reading(1, "2026-11-14T07:30:00Z"))
        viewModel.delete(reading(2, "2026-11-15T07:30:00Z"))

        viewModel.dismissUndo(1)
        viewModel.undo(1)

        assertEquals(2L, state.undoableId)
        assertEquals(listOf("delete 1", "delete 2"), readings.writes.map { it.first })
    }

    @Test
    fun `undo survives process death`() = runTest {
        viewModel.delete(detailed)

        // Serialized as a Bundle would on process death.
        val restored = SavedStateHandle(savedStateHandle.keys().associateWith { serializedCopy(savedStateHandle.get<Any>(it)) })
        viewModel = newViewModel(restored)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        readings.all.value = emptyList()
        assertEquals(7L, state.undoableId)
        viewModel.undo(7)

        assertEquals(detailed, readings.writes.last().second)
    }

    @Test
    fun `lists years by local time with their counts, newest first`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        readings.all.value = listOf(
            // January 1st, 00:30 in Berlin.
            reading(4, "2025-12-31T23:30:00Z"),
            reading(3, "2025-12-31T22:30:00Z"),
            reading(2, "2025-06-01T10:00:00Z"),
            reading(1, "2023-06-01T10:00:00Z"),
        )

        assertEquals(listOf(YearCount(2026, 1), YearCount(2025, 2), YearCount(2023, 1)), state.years)
    }

    @Test
    fun `deleting a year deletes its local time range`() = runTest {
        viewModel.deleteYear(2025)

        assertEquals(listOf("delete 2024-12-31T23:00:00Z until 2025-12-31T23:00:00Z"), readings.writes.map { it.first })
    }

    @Test
    fun `deleting a year drops the undo of a reading in it`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        readings.all.value = emptyList()
        viewModel.delete(reading(1, "2025-12-31T22:30:00Z"))

        viewModel.deleteYear(2026)
        assertEquals(1L, state.undoableId)
        viewModel.deleteYear(2025)

        assertNull(state.undoableId)
    }

    private fun serializedCopy(value: Any?): Any? {
        val bytes = ByteArrayOutputStream().also { ObjectOutputStream(it).use { out -> out.writeObject(value) } }.toByteArray()
        return ObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() }
    }

    private fun aboveTarget() = state.months.flatMap { it.readings }.map { it.isAboveTarget }
}
