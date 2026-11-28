package de.medando.bloodpressure.ui.device

import de.medando.bloodpressure.domain.repository.DeviceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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

@OptIn(ExperimentalCoroutinesApi::class)
class DevicesViewModelTest {

    private class FakeDeviceRepository : DeviceRepository {
        val names = MutableStateFlow(listOf("Omron"))
        override fun observeAll() = names
        override suspend fun add(name: String) {
            names.value = (names.value + name.trim()).distinct().sorted()
        }
        override suspend fun delete(name: String) {
            names.value -= name
        }
    }

    private val repository = FakeDeviceRepository()
    private lateinit var viewModel: DevicesViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = DevicesViewModel(repository)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val state get() = viewModel.uiState.value

    @Test
    fun `is not loaded until the list arrives`() = runTest {
        assertFalse(state.isLoaded)

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        assertTrue(state.isLoaded)
        assertEquals(listOf("Omron"), state.devices)
    }

    @Test
    fun `add and delete update the list`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.add("Beurer")
        assertEquals(listOf("Beurer", "Omron"), state.devices)

        viewModel.delete("Omron")
        assertEquals(listOf("Beurer"), state.devices)
    }

    @Test
    fun `blank and listed names cannot be added`() {
        val uiState = DevicesUiState(devices = listOf("Omron"), isLoaded = true)

        assertFalse(uiState.canAdd("  "))
        assertFalse(uiState.canAdd(" Omron "))
        assertTrue(uiState.isDuplicate(" Omron "))
        assertTrue(uiState.canAdd("omron"))
        assertFalse(uiState.isDuplicate("omron"))
        assertTrue(uiState.canAdd("Beurer"))
    }
}
