package de.medando.bloodpressure.ui.analysis

import de.medando.bloodpressure.domain.model.AnalysisSelection
import de.medando.bloodpressure.domain.model.AnalysisTab
import de.medando.bloodpressure.domain.model.Category
import de.medando.bloodpressure.domain.model.ClassificationBasis
import de.medando.bloodpressure.domain.model.DateRange
import de.medando.bloodpressure.domain.model.Distribution
import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.Period
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.ReadingFilter
import de.medando.bloodpressure.domain.model.Settings
import de.medando.bloodpressure.domain.model.Statistics
import de.medando.bloodpressure.domain.model.TargetRange
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.domain.model.TimesOfDay
import de.medando.bloodpressure.domain.model.defaultTargetRange
import de.medando.bloodpressure.domain.repository.ReadingRepository
import de.medando.bloodpressure.domain.repository.SettingsRepository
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
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class AnalysisViewModelTest {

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
        override suspend fun deleteBetween(from: Instant, until: Instant) = Unit
    }

    /** Follows the test's virtual time, so a delay until midnight lands on it. */
    private inner class VirtualClock(private val start: Instant) : Clock() {
        override fun instant(): Instant = start.plusMillis(scope.testScheduler.currentTime)
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?): Clock = this
    }

    private val zone = ZoneId.of("Europe/Berlin")
    private fun at(local: String) = LocalDateTime.parse(local).atZone(zone).toInstant()
    private fun reading(id: Long, local: String, systolic: Int = 120, diastolic: Int = 80) =
        Reading(id = id, measuredAt = at(local), systolic = systolic, diastolic = diastolic, pulse = 70)

    // Saturday 2026-11-28, 22:00 in Berlin; newest first, like the repository.
    private val tonight = reading(1, "2026-11-28T21:30")
    private val thisMorning = reading(2, "2026-11-28T07:00", systolic = 145, diastolic = 75)
    private val sunday = reading(3, "2026-11-22T07:00", systolic = 110, diastolic = 65)
    private val lastMonth = reading(4, "2026-10-15T07:00")
    private val lastYear = reading(5, "2025-11-28T23:30")

    private val dispatcher = UnconfinedTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val settings = FakeSettingsRepository(Settings())
    private val readings = FakeReadingRepository(listOf(tonight, thisMorning, sunday, lastMonth, lastYear))
    private var locale = Locale.GERMANY
    private lateinit var viewModel: AnalysisViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = AnalysisViewModel(settings, readings, VirtualClock(at("2026-11-28T22:00")), { zone }, { locale }, dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val state get() = viewModel.uiState.value

    private fun test(body: suspend TestScope.() -> Unit) = scope.runTest {
        backgroundScope.launch { viewModel.uiState.collect {} }
        body()
    }

    private fun select(period: Period, timeOfDay: TimeOfDay? = null) {
        viewModel.onPeriodChange(period)
        viewModel.onTimeOfDayChange(timeOfDay)
    }

    @Test
    fun `nothing is loaded before collection`() {
        assertFalse(state.isLoaded)
        assertEquals(emptyList<Reading>(), state.readings)
    }

    @Test
    fun `exposes the stored selection and the readings it covers`() = test {
        settings.settings.value = Settings(analysis = AnalysisSelection(ReadingFilter(Period.LAST_7_DAYS), AnalysisTab.STATISTICS))

        assertTrue(state.isLoaded)
        assertEquals(AnalysisSelection(ReadingFilter(Period.LAST_7_DAYS), AnalysisTab.STATISTICS), state.selection)
        assertEquals(listOf(tonight, thisMorning, sunday), state.readings)
    }

    @Test
    fun `defaults to the last 30 days`() = test {
        assertEquals(listOf(tonight, thisMorning, sunday), state.readings)
    }

    @Test
    fun `changing the period stores it and filters by it`() = test {
        viewModel.onPeriodChange(Period.TODAY)
        assertEquals(Period.TODAY, settings.settings.value.analysis.filter.period)
        assertEquals(listOf(tonight, thisMorning), state.readings)

        viewModel.onPeriodChange(Period.LAST_365_DAYS)
        assertEquals(listOf(tonight, thisMorning, sunday, lastMonth), state.readings)

        viewModel.onPeriodChange(Period.ALL)
        assertEquals(readings.all.value, state.readings)
    }

    @Test
    fun `choosing a custom period stores its days and filters by them`() = test {
        val days = DateRange(LocalDate.parse("2026-11-22"), LocalDate.parse("2026-11-27"))
        viewModel.onTimeOfDayChange(TimeOfDay.MORNING)
        viewModel.onCustomPeriodChange(days)

        assertEquals(ReadingFilter(Period.CUSTOM, TimeOfDay.MORNING, days), settings.settings.value.analysis.filter)
        assertEquals(listOf(sunday), state.readings)
    }

    @Test
    fun `changing the time of day stores it and filters by it`() = test {
        viewModel.onTimeOfDayChange(TimeOfDay.MORNING)
        assertEquals(TimeOfDay.MORNING, settings.settings.value.analysis.filter.timeOfDay)
        assertEquals(listOf(thisMorning, sunday), state.readings)

        viewModel.onTimeOfDayChange(null)
        assertNull(settings.settings.value.analysis.filter.timeOfDay)
        assertEquals(listOf(tonight, thisMorning, sunday), state.readings)
    }

    @Test
    fun `changing the tab stores it and keeps the filter`() = test {
        select(Period.TODAY, TimeOfDay.EVENING)
        viewModel.onTabChange(AnalysisTab.DISTRIBUTION)

        assertEquals(
            AnalysisSelection(ReadingFilter(Period.TODAY, TimeOfDay.EVENING), AnalysisTab.DISTRIBUTION),
            settings.settings.value.analysis,
        )
        assertEquals(AnalysisTab.DISTRIBUTION, state.selection.tab)
    }

    @Test
    fun `time of day follows the stored boundaries`() = test {
        select(Period.ALL, TimeOfDay.NIGHT)
        assertEquals(listOf(lastYear), state.readings)

        settings.update { it.copy(timesOfDay = TimesOfDay(night = LocalTime.of(21, 0))) }
        assertEquals(listOf(tonight, lastYear), state.readings)
    }

    @Test
    fun `current week starts on the stored first day of week, else the locale's`() = test {
        viewModel.onPeriodChange(Period.CURRENT_WEEK)
        // German weeks start on Monday, so Sunday the 22nd is last week.
        assertEquals(listOf(tonight, thisMorning), state.readings)

        settings.update { it.copy(firstDayOfWeek = DayOfWeek.SUNDAY) }
        assertEquals(listOf(tonight, thisMorning, sunday), state.readings)
    }

    @Test
    fun `system first day of week is read from the locale`() = test {
        locale = Locale.US
        viewModel.onPeriodChange(Period.CURRENT_WEEK)

        assertEquals(listOf(tonight, thisMorning, sunday), state.readings)
    }

    @Test
    fun `new readings are filtered too`() = test {
        viewModel.onPeriodChange(Period.TODAY)
        val later = reading(6, "2026-11-28T21:45")
        readings.all.update { listOf(later) + it }

        assertEquals(listOf(later, tonight, thisMorning), state.readings)
    }

    @Test
    fun `today moves on at midnight`() = test {
        viewModel.onPeriodChange(Period.TODAY)
        assertEquals(listOf(tonight, thisMorning), state.readings)

        advanceTimeBy(2.hours - 1.minutes)
        assertEquals(listOf(tonight, thisMorning), state.readings)

        advanceTimeBy(2.minutes)
        assertEquals(emptyList<Reading>(), state.readings)
    }

    @Test
    fun `statistics cover the filtered readings in the device zone`() = test {
        assertEquals(Statistics.of(listOf(tonight, thisMorning, sunday), zone, TimesOfDay()), state.statistics)
        assertEquals(3, state.statistics.total?.count)
        assertEquals(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), state.statistics.byWeekday.keys)

        select(Period.TODAY, TimeOfDay.MORNING)
        assertEquals(1, state.statistics.total?.count)
        assertEquals(setOf(TimeOfDay.MORNING), state.statistics.byTimeOfDay.keys)
    }

    @Test
    fun `statistics follow the stored time-of-day boundaries`() = test {
        assertEquals(setOf(TimeOfDay.MORNING, TimeOfDay.EVENING), state.statistics.byTimeOfDay.keys)

        settings.update { it.copy(timesOfDay = TimesOfDay(night = LocalTime.of(21, 0))) }
        assertEquals(setOf(TimeOfDay.MORNING, TimeOfDay.NIGHT), state.statistics.byTimeOfDay.keys)
    }

    @Test
    fun `statistics are empty without readings in the filter`() = test {
        select(Period.TODAY, TimeOfDay.AFTERNOON)

        assertEquals(Statistics(), state.statistics)
    }

    @Test
    fun `exposes the stored first day of week, else the locale's`() = test {
        assertEquals(DayOfWeek.MONDAY, state.firstDayOfWeek)

        settings.update { it.copy(firstDayOfWeek = DayOfWeek.SATURDAY) }
        assertEquals(DayOfWeek.SATURDAY, state.firstDayOfWeek)
    }

    @Test
    fun `target range follows the guideline default until the user sets one`() = test {
        assertEquals(Guideline.ESC_2024.defaultTargetRange, state.targetRange)

        settings.update { it.copy(guideline = Guideline.ESH_2023) }
        assertEquals(Guideline.ESH_2023.defaultTargetRange, state.targetRange)

        settings.update { it.copy(targetRange = TargetRange(135, 85)) }
        assertEquals(TargetRange(135, 85), state.targetRange)

        settings.update { it.copy(guideline = Guideline.AHA_ACC_2025) }
        assertEquals(TargetRange(135, 85), state.targetRange)
    }

    @Test
    fun `exposes the zone the readings were filtered in`() = test {
        assertEquals(zone, state.zone)
    }

    private fun counts() = state.distribution.shares.associate { it.category to it.count }

    @Test
    fun `distribution covers the filtered readings under the stored guideline`() = test {
        assertEquals(Distribution.of(listOf(tonight, thisMorning, sunday), Guideline.ESC_2024, ClassificationBasis.BOTH), state.distribution)
        assertEquals(
            mapOf(Category.LOW to 0, Category.NON_ELEVATED to 1, Category.ELEVATED to 1, Category.HYPERTENSION to 1),
            counts(),
        )

        settings.update { it.copy(guideline = Guideline.ESH_2023) }
        assertEquals(1, counts()[Category.GRADE_1])

        select(Period.TODAY, TimeOfDay.EVENING)
        assertEquals(1, state.distribution.total)
    }

    @Test
    fun `changing the basis stores it and recounts`() = test {
        viewModel.onBasisChange(ClassificationBasis.DIASTOLIC)

        assertEquals(ClassificationBasis.DIASTOLIC, settings.settings.value.analysis.basis)
        assertEquals(ClassificationBasis.DIASTOLIC, state.selection.basis)
        assertEquals(
            mapOf(Category.LOW to 0, Category.NON_ELEVATED to 1, Category.ELEVATED to 2, Category.HYPERTENSION to 0),
            counts(),
        )

        viewModel.onBasisChange(ClassificationBasis.SYSTOLIC)
        assertEquals(
            mapOf(Category.LOW to 0, Category.NON_ELEVATED to 1, Category.ELEVATED to 1, Category.HYPERTENSION to 1),
            counts(),
        )
    }

    @Test
    fun `distribution is empty without readings in the filter`() = test {
        select(Period.TODAY, TimeOfDay.AFTERNOON)

        assertEquals(Distribution(), state.distribution)
    }
}
