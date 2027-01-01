package de.medando.bloodpressure.ui.help

import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.Settings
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
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HelpViewModelTest {

    private class FakeSettingsRepository : SettingsRepository {
        override val settings = MutableStateFlow(Settings(guideline = Guideline.ESH_2023))
        override suspend fun update(transform: (Settings) -> Settings) = settings.update(transform)
    }

    private val repository = FakeSettingsRepository()
    private lateinit var viewModel: HelpViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = HelpViewModel(repository)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `follows the guideline in the settings`() = runTest {
        assertNull(viewModel.guideline.value)

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.guideline.collect {} }
        assertEquals(Guideline.ESH_2023, viewModel.guideline.value)

        repository.update { it.copy(guideline = Guideline.AHA_ACC_2025) }
        assertEquals(Guideline.AHA_ACC_2025, viewModel.guideline.value)
    }
}
