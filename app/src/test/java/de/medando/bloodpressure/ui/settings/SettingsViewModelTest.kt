package de.medando.bloodpressure.ui.settings

import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.Settings
import de.medando.bloodpressure.domain.model.TargetRange
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.domain.model.TimesOfDay
import de.medando.bloodpressure.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private class FakeSettingsRepository(initial: Settings) : SettingsRepository {
        override val settings = MutableStateFlow(initial)
        override suspend fun update(transform: (Settings) -> Settings) = settings.update(transform)
    }

    private val repository = FakeSettingsRepository(Settings(firstDayOfWeek = DayOfWeek.SUNDAY))
    private var locale = Locale.GERMANY
    private lateinit var viewModel: SettingsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        // Already 2026-11-29 in Berlin.
        val clock = Clock.fixed(Instant.parse("2026-11-28T23:30:00Z"), ZoneOffset.UTC)
        viewModel = SettingsViewModel(repository, clock, { ZoneId.of("Europe/Berlin") }, { locale })
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val state get() = viewModel.uiState.value

    @Test
    fun `exposes the stored settings`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        assertTrue(state.isLoaded)
        assertEquals(DayOfWeek.SUNDAY, state.settings.firstDayOfWeek)
    }

    @Test
    fun `changing the first day of week stores it`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.onFirstDayOfWeekChange(DayOfWeek.SATURDAY)
        assertEquals(DayOfWeek.SATURDAY, repository.settings.value.firstDayOfWeek)
        assertEquals(DayOfWeek.SATURDAY, state.settings.firstDayOfWeek)

        viewModel.onFirstDayOfWeekChange(null)
        assertNull(repository.settings.value.firstDayOfWeek)
        assertNull(state.settings.firstDayOfWeek)
    }

    @Test
    fun `system first day of week is read from the locale again on resume`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        assertEquals(DayOfWeek.MONDAY, state.systemFirstDayOfWeek)

        locale = Locale.US
        viewModel.onResume()

        assertEquals(DayOfWeek.SUNDAY, state.systemFirstDayOfWeek)
    }

    @Test
    fun `changing a time of day start stores it`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.onTimeOfDayStartChange(TimeOfDay.NIGHT, LocalTime.of(0, 30))

        assertEquals(TimesOfDay(night = LocalTime.of(0, 30)), repository.settings.value.timesOfDay)
        assertEquals(TimesOfDay(night = LocalTime.of(0, 30)), state.settings.timesOfDay)
    }

    @Test
    fun `a start that breaks the order is ignored`() = runTest {
        viewModel.onTimeOfDayStartChange(TimeOfDay.MORNING, LocalTime.of(12, 0))
        viewModel.onTimeOfDayStartChange(TimeOfDay.EVENING, LocalTime.of(11, 0))

        assertEquals(TimesOfDay(), repository.settings.value.timesOfDay)
    }

    @Test
    fun `changing the guideline stores it and keeps a range the user set`() = runTest {
        viewModel.onGuidelineChange(Guideline.ESH_2023)
        assertEquals(Guideline.ESH_2023, repository.settings.value.guideline)
        assertNull(repository.settings.value.targetRange)

        viewModel.onTargetRangeChange(TargetRange(135, 85))
        viewModel.onGuidelineChange(Guideline.AHA_ACC_2025)

        assertEquals(Guideline.AHA_ACC_2025, repository.settings.value.guideline)
        assertEquals(TargetRange(135, 85), repository.settings.value.targetRange)
    }

    @Test
    fun `changing the target range stores it, none follows the guideline`() = runTest {
        viewModel.onTargetRangeChange(TargetRange(90, 60))
        assertEquals(TargetRange(90, 60), repository.settings.value.targetRange)

        viewModel.onTargetRangeChange(null)
        assertNull(repository.settings.value.targetRange)
    }

    @Test
    fun `an invalid target range is ignored`() = runTest {
        viewModel.onTargetRangeChange(TargetRange(135, 85))

        viewModel.onTargetRangeChange(TargetRange(89, 60))
        viewModel.onTargetRangeChange(TargetRange(120, 120))

        assertEquals(TargetRange(135, 85), repository.settings.value.targetRange)
    }

    @Test
    fun `changing the name stores it trimmed`() = runTest {
        viewModel.onNameChange("  Ada Lovelace ")

        assertEquals("Ada Lovelace", repository.settings.value.name)
    }

    @Test
    fun `a long name is cut to the maximum length`() = runTest {
        viewModel.onNameChange(" " + "a".repeat(SettingsViewModel.MAX_NAME_LENGTH + 1))

        assertEquals("a".repeat(SettingsViewModel.MAX_NAME_LENGTH), repository.settings.value.name)
    }

    @Test
    fun `changing the date of birth stores it, null clears it`() = runTest {
        viewModel.onDateOfBirthChange(LocalDate.of(1960, 2, 29))
        assertEquals(LocalDate.of(1960, 2, 29), repository.settings.value.dateOfBirth)

        viewModel.onDateOfBirthChange(null)
        assertNull(repository.settings.value.dateOfBirth)
    }

    @Test
    fun `a date of birth after today is ignored`() = runTest {
        viewModel.onDateOfBirthChange(LocalDate.of(2026, 11, 29))
        assertEquals(LocalDate.of(2026, 11, 29), repository.settings.value.dateOfBirth)

        viewModel.onDateOfBirthChange(LocalDate.of(2026, 11, 30))
        assertEquals(LocalDate.of(2026, 11, 29), repository.settings.value.dateOfBirth)
    }
}
