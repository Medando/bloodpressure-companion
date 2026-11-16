package de.medando.bloodpressure.ui.settings

import de.medando.bloodpressure.domain.model.Settings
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
import java.time.DayOfWeek
import java.time.LocalTime

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private class FakeSettingsRepository(initial: Settings) : SettingsRepository {
        override val settings = MutableStateFlow(initial)
        override suspend fun update(transform: (Settings) -> Settings) = settings.update(transform)
    }

    private val repository = FakeSettingsRepository(Settings(firstDayOfWeek = DayOfWeek.SUNDAY))
    private lateinit var viewModel: SettingsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = SettingsViewModel(repository)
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
}
