package de.medando.bloodpressure.ui.reading.detail

import de.medando.bloodpressure.domain.model.Category
import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.Settings
import de.medando.bloodpressure.domain.model.TargetRange
import de.medando.bloodpressure.domain.repository.ReadingRepository
import de.medando.bloodpressure.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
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
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class ReadingDetailViewModelTest {

    private class FakeReadingRepository : ReadingRepository {
        /** `null` until the first load. */
        val rows = MutableStateFlow<Map<Long, Reading>?>(null)
        val deleted = mutableListOf<Long>()
        override fun observeAll(): Flow<List<Reading>> = emptyFlow()
        override fun observeLatest(): Flow<Reading?> = emptyFlow()
        override fun observe(id: Long): Flow<Reading?> = rows.filterNotNull().map { it[id] }
        override suspend fun get(id: Long): Reading? = rows.value?.get(id)
        override suspend fun save(reading: Reading): Long = reading.id
        override suspend fun delete(id: Long) {
            deleted += id
            rows.update { it.orEmpty() - id }
        }
    }

    private class FakeSettingsRepository : SettingsRepository {
        override val settings = MutableStateFlow(Settings())
        override suspend fun update(transform: (Settings) -> Settings) = settings.update(transform)
    }

    private val readings = FakeReadingRepository()
    private val settings = FakeSettingsRepository()
    private val zone: ZoneId = ZoneId.of("Europe/Berlin")
    private lateinit var viewModel: ReadingDetailViewModel

    private val reading = Reading(id = 7, measuredAt = Instant.parse("2026-10-31T23:30:00Z"), systolic = 125, diastolic = 82, pulse = 64)

    @Before
    fun setUp() {
        val dispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(dispatcher)
        viewModel = ReadingDetailViewModel(reading.id, readings, settings, { zone }, dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val state get() = viewModel.uiState.value

    @Test
    fun `is neither loaded nor gone until the reading arrives`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        assertFalse(state.isLoaded)
        assertFalse(state.isGone)

        readings.rows.value = mapOf(reading.id to reading)

        assertTrue(state.isLoaded)
        assertEquals(reading, state.item?.reading)
        assertFalse(state.isGone)
    }

    @Test
    fun `shows the local time`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        readings.rows.value = mapOf(reading.id to reading)

        assertEquals(LocalDateTime.of(2026, 11, 1, 0, 30), state.item?.measuredAt)
    }

    @Test
    fun `categorizes with the selected guideline`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        readings.rows.value = mapOf(reading.id to reading)

        assertEquals(Category.ELEVATED, state.item?.category)

        settings.update { it.copy(guideline = Guideline.ESH_2023) }

        assertEquals(Category.NORMAL, state.item?.category)
    }

    @Test
    fun `flags a reading above the target`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        readings.rows.value = mapOf(reading.id to reading)

        assertEquals(true, state.item?.isAboveTarget)

        settings.update { it.copy(targetRange = TargetRange(125, 82)) }

        assertEquals(false, state.item?.isAboveTarget)
    }

    @Test
    fun `delete removes the reading and the screen is gone`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        readings.rows.value = mapOf(reading.id to reading, 8L to reading.copy(id = 8))

        viewModel.delete()

        assertEquals(listOf(reading.id), readings.deleted)
        assertEquals(setOf(8L), readings.rows.value?.keys)
        assertNull(state.item)
        assertTrue(state.isGone)
    }

    @Test
    fun `is gone when the reading no longer exists`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        readings.rows.value = emptyMap()

        assertTrue(state.isGone)
    }
}
