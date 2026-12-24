package de.medando.bloodpressure.ui.reading.list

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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class ReadingsViewModelTest {

    private class FakeReadingRepository : ReadingRepository {
        /** `null` until the first load. */
        val all = MutableStateFlow<List<Reading>?>(null)
        override fun observeAll(): Flow<List<Reading>> = all.filterNotNull()
        override fun observeLatest(): Flow<Reading?> = emptyFlow()
        override fun observe(id: Long): Flow<Reading?> = emptyFlow()
        override suspend fun get(id: Long): Reading? = null
        override suspend fun save(reading: Reading): Long = reading.id
        override suspend fun delete(id: Long) = Unit
    }

    private class FakeSettingsRepository : SettingsRepository {
        override val settings = MutableStateFlow(Settings())
        override suspend fun update(transform: (Settings) -> Settings) = settings.update(transform)
    }

    private val readings = FakeReadingRepository()
    private val settings = FakeSettingsRepository()
    private val zone: ZoneId = ZoneId.of("Europe/Berlin")
    private lateinit var viewModel: ReadingsViewModel

    private fun reading(id: Long, measuredAt: String, systolic: Int = 118, diastolic: Int = 68) =
        Reading(id = id, measuredAt = Instant.parse(measuredAt), systolic = systolic, diastolic = diastolic, pulse = 60)

    @Before
    fun setUp() {
        val dispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(dispatcher)
        viewModel = ReadingsViewModel(readings, settings, { zone }, dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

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

    private fun aboveTarget() = state.months.flatMap { it.readings }.map { it.isAboveTarget }
}
