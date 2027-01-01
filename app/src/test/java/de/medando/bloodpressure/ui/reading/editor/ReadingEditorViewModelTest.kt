package de.medando.bloodpressure.ui.reading.editor

import androidx.lifecycle.SavedStateHandle
import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.MeasurementSite
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.repository.DeviceRepository
import de.medando.bloodpressure.domain.repository.ReadingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class ReadingEditorViewModelTest {

    private class FakeReadingRepository : ReadingRepository {
        val saved = mutableListOf<Reading>()
        var latest: Reading? = null
        /** Stored readings by id, for editing. */
        val stored = MutableStateFlow<Map<Long, Reading>>(emptyMap())
        override fun observeAll(): Flow<List<Reading>> = emptyFlow()
        override fun observeLatest(): Flow<Reading?> = flowOf(latest)
        override fun observe(id: Long): Flow<Reading?> = stored.map { it[id] }.distinctUntilChanged()
        override suspend fun get(id: Long): Reading? = stored.value[id]
        override suspend fun delete(id: Long) {
            stored.value -= id
        }
        override suspend fun deleteBetween(from: Instant, until: Instant) = Unit
        override suspend fun save(reading: Reading): Long {
            saved += reading
            val id = reading.id.takeIf { it != 0L } ?: saved.size.toLong()
            stored.value += id to reading.copy(id = id)
            return id
        }
    }

    private class FakeDeviceRepository : DeviceRepository {
        /** `null` until the stored list is read. */
        val names = MutableStateFlow<List<String>?>(emptyList())
        override fun observeAll(): Flow<List<String>> = names.filterNotNull()
        override suspend fun add(name: String) {
            names.value = (names.value.orEmpty() + name).distinct().sorted()
        }
        override suspend fun delete(name: String) {
            names.value = names.value.orEmpty() - name
        }
    }

    private var now = Instant.parse("2026-11-14T07:30:00Z")
    private var zone: ZoneId = ZoneId.of("Europe/Berlin")
    private val latest = Reading(
        id = 7,
        measuredAt = Instant.parse("2026-11-13T21:00:00Z"),
        systolic = 142,
        diastolic = 91,
        pulse = 58,
        site = MeasurementSite.LEFT_WRIST,
        position = BodyPosition.STANDING,
        device = "Cuff",
        sleep = 7.hours,
        comment = "after coffee",
    )
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeReadingRepository()
    private val devices = FakeDeviceRepository()
    private val savedStateHandle = SavedStateHandle()
    private lateinit var viewModel: ReadingEditorViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = createViewModel()
    }

    /** Creates the ViewModel without running the pre-fill; [id] edits that reading. */
    private fun newViewModel(handle: SavedStateHandle = savedStateHandle, id: Long? = null) =
        ReadingEditorViewModel(id, handle, repository, devices, Clock.fixed(now, ZoneOffset.UTC)) { zone }

    /** Creates the ViewModel and lets the pre-fill complete. */
    private fun createViewModel(handle: SavedStateHandle = savedStateHandle, id: Long? = null) =
        newViewModel(handle, id).also { dispatcher.scheduler.advanceUntilIdle() }

    /** Stores [latest] as the newest reading and opens it for editing. */
    private fun editLatest(handle: SavedStateHandle = SavedStateHandle()): ReadingEditorViewModel {
        repository.latest = latest
        repository.stored.value = mapOf(latest.id to latest)
        return createViewModel(handle, latest.id)
    }

    private fun enterValues() {
        viewModel.onValueChange(ValueField.SYSTOLIC, "120")
        viewModel.onValueChange(ValueField.DIASTOLIC, "80")
        viewModel.onValueChange(ValueField.PULSE, "70")
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val state get() = viewModel.uiState.value

    @Test
    fun `starts with empty values that block saving but aren't flagged`() {
        assertEquals(mapOf(ValueField.SYSTOLIC to "", ValueField.DIASTOLIC to "", ValueField.PULSE to ""), state.values)
        assertFalse(state.canSave)
        ValueField.entries.forEach { assertFalse(state.showsError(it)) }

        enterValues()
        assertTrue(state.canSave)
    }

    @Test
    fun `saving is blocked until the initial values are loaded`() {
        viewModel = newViewModel(SavedStateHandle())
        enterValues()
        assertTrue(state.isLoading)
        assertFalse(state.canSave)

        dispatcher.scheduler.advanceUntilIdle()

        assertFalse(state.isLoading)
        assertTrue(state.canSave)
    }

    @Test
    fun `pre-fills site, position and device but not values from the latest reading`() {
        devices.names.value = listOf("Cuff")
        repository.latest = latest
        viewModel = createViewModel(SavedStateHandle())

        assertEquals(mapOf(ValueField.SYSTOLIC to "", ValueField.DIASTOLIC to "", ValueField.PULSE to ""), state.values)
        assertEquals(MeasurementSite.LEFT_WRIST, state.site)
        assertEquals(BodyPosition.STANDING, state.position)
        assertEquals("Cuff", state.device)
    }

    @Test
    fun `save copies context of the latest reading but not comment, sleep and time`() = runTest {
        devices.names.value = listOf("Cuff")
        repository.latest = latest
        viewModel = createViewModel(SavedStateHandle())
        enterValues()

        viewModel.save()
        advanceUntilIdle()

        assertEquals(
            listOf(
                Reading(
                    measuredAt = now,
                    systolic = 120,
                    diastolic = 80,
                    pulse = 70,
                    site = MeasurementSite.LEFT_WRIST,
                    position = BodyPosition.STANDING,
                    device = "Cuff",
                ),
            ),
            repository.saved,
        )
    }

    @Test
    fun `a completed load is not repeated after restore`() {
        val handle = SavedStateHandle()
        devices.names.value = listOf("Cuff")
        repository.latest = latest
        viewModel = createViewModel(handle)
        viewModel.onValueChange(ValueField.SYSTOLIC, "130")
        repository.latest = latest.copy(systolic = 100, site = null, position = BodyPosition.LYING, device = "Other")

        val restored = createViewModel(handle).uiState.value

        assertFalse(restored.isLoading)
        assertEquals(mapOf(ValueField.SYSTOLIC to "130", ValueField.DIASTOLIC to "", ValueField.PULSE to ""), restored.values)
        assertEquals(MeasurementSite.LEFT_WRIST, restored.site)
        assertEquals(BodyPosition.STANDING, restored.position)
        assertEquals("Cuff", restored.device)
    }

    @Test
    fun `restore before the load finished loads again`() {
        devices.names.value = listOf("Cuff")
        repository.latest = latest
        val handle = SavedStateHandle(mapOf(ValueField.SYSTOLIC.name to "130"))

        viewModel = createViewModel(handle)

        assertFalse(state.isLoading)
        assertEquals(mapOf(ValueField.SYSTOLIC to "130", ValueField.DIASTOLIC to "", ValueField.PULSE to ""), state.values)
        assertEquals(MeasurementSite.LEFT_WRIST, state.site)
        assertEquals(BodyPosition.STANDING, state.position)
        assertEquals("Cuff", state.device)
    }

    @Test
    fun `input keeps at most three digits`() {
        viewModel.onValueChange(ValueField.SYSTOLIC, "1a3 5,7")

        assertEquals("135", state.values[ValueField.SYSTOLIC])
    }

    @Test
    fun `empty or out-of-range value is invalid and blocks saving`() {
        enterValues()
        viewModel.onValueChange(ValueField.PULSE, "")
        assertFalse(state.isValid(ValueField.PULSE))
        assertFalse(state.showsError(ValueField.PULSE))
        assertFalse(state.canSave)

        viewModel.onValueChange(ValueField.PULSE, "301")
        assertFalse(state.isValid(ValueField.PULSE))
        assertTrue(state.showsError(ValueField.PULSE))
        assertFalse(state.canSave)

        viewModel.onValueChange(ValueField.PULSE, "300")
        assertTrue(state.canSave)
    }

    @Test
    fun `step changes the value within the range`() {
        enterValues()
        viewModel.onStep(ValueField.DIASTOLIC, 1)
        assertEquals("81", state.values[ValueField.DIASTOLIC])

        viewModel.onValueChange(ValueField.DIASTOLIC, "300")
        viewModel.onStep(ValueField.DIASTOLIC, 1)
        assertEquals("300", state.values[ValueField.DIASTOLIC])

        viewModel.onValueChange(ValueField.DIASTOLIC, "0")
        viewModel.onStep(ValueField.DIASTOLIC, -1)
        assertEquals("0", state.values[ValueField.DIASTOLIC])
    }

    @Test
    fun `step on an empty field starts from a typical value`() {
        viewModel.onStep(ValueField.SYSTOLIC, -1)
        viewModel.onStep(ValueField.PULSE, 1)

        assertEquals("119", state.values[ValueField.SYSTOLIC])
        assertEquals("71", state.values[ValueField.PULSE])
    }

    @Test
    fun `save stores the reading with the current time`() = runTest {
        viewModel.onValueChange(ValueField.SYSTOLIC, "135")
        viewModel.onValueChange(ValueField.DIASTOLIC, "85")
        viewModel.onValueChange(ValueField.PULSE, "64")

        viewModel.save()
        assertTrue(state.isSaving)
        advanceUntilIdle()

        assertEquals(listOf(Reading(measuredAt = now, systolic = 135, diastolic = 85, pulse = 64)), repository.saved)
        assertTrue(state.isSaved)
        assertFalse(state.isSaving)
    }

    @Test
    fun `a second save after completion does not store a duplicate`() = runTest {
        enterValues()
        viewModel.save()
        advanceUntilIdle()
        assertFalse(state.canSave)

        viewModel.save()
        advanceUntilIdle()

        assertEquals(1, repository.saved.size)
    }

    @Test
    fun `typed values are restored from saved state`() {
        viewModel.onValueChange(ValueField.SYSTOLIC, "135")
        viewModel.onStep(ValueField.PULSE, -1)
        viewModel.onValueChange(ValueField.DIASTOLIC, "")

        val restored = createViewModel().uiState.value

        assertEquals(mapOf(ValueField.SYSTOLIC to "135", ValueField.DIASTOLIC to "", ValueField.PULSE to "69"), restored.values)
    }

    @Test
    fun `save does nothing while invalid or already saving`() = runTest {
        enterValues()
        viewModel.onValueChange(ValueField.SYSTOLIC, "")
        viewModel.save()
        advanceUntilIdle()
        assertTrue(repository.saved.isEmpty())

        viewModel.onValueChange(ValueField.SYSTOLIC, "120")
        viewModel.save()
        viewModel.save()
        advanceUntilIdle()
        assertEquals(1, repository.saved.size)
    }

    @Test
    fun `starts at the current local date and time without sleep and comment`() {
        assertEquals(LocalDateTime.of(2026, 11, 14, 8, 30), state.measuredAt)
        assertEquals(mapOf(SleepField.HOURS to "", SleepField.MINUTES to ""), state.sleep)
        assertEquals("", state.comment)
    }

    @Test
    fun `save stores picked date and time in the device time zone`() = runTest {
        enterValues()
        viewModel.onDateChange(LocalDate.of(2026, 7, 1))
        viewModel.onTimeChange(LocalTime.of(22, 15))

        viewModel.save()
        advanceUntilIdle()

        assertEquals(Instant.parse("2026-07-01T20:15:00Z"), repository.saved.single().measuredAt)
    }

    @Test
    fun `save stores site, position, sleep and trimmed comment`() = runTest {
        enterValues()
        viewModel.onSiteChange(MeasurementSite.RIGHT_ANKLE)
        viewModel.onPositionChange(BodyPosition.LYING_TILTED_LEFT)
        viewModel.onSleepChange(SleepField.HOURS, "6")
        viewModel.onSleepChange(SleepField.MINUTES, "45")
        viewModel.onCommentChange("  dizzy \n")

        viewModel.save()
        advanceUntilIdle()

        val saved = repository.saved.single()
        assertEquals(MeasurementSite.RIGHT_ANKLE, saved.site)
        assertEquals(BodyPosition.LYING_TILTED_LEFT, saved.position)
        assertEquals(6.hours + 45.minutes, saved.sleep)
        assertEquals("dizzy", saved.comment)
    }

    @Test
    fun `site and position can be cleared`() {
        repository.latest = latest
        viewModel = createViewModel(SavedStateHandle())

        viewModel.onSiteChange(null)
        viewModel.onPositionChange(null)

        assertNull(state.site)
        assertNull(state.position)
    }

    @Test
    fun `empty sleep and blank comment are stored as none`() = runTest {
        enterValues()
        viewModel.onCommentChange("   ")

        viewModel.save()
        advanceUntilIdle()

        assertNull(repository.saved.single().sleep)
        assertNull(repository.saved.single().comment)
    }

    @Test
    fun `an empty sleep part counts as zero`() {
        viewModel.onSleepChange(SleepField.HOURS, "7")
        assertEquals(7.hours, state.sleepDuration)

        viewModel.onSleepChange(SleepField.HOURS, "")
        viewModel.onSleepChange(SleepField.MINUTES, "30")
        assertEquals(30.minutes, state.sleepDuration)
    }

    @Test
    fun `sleep input keeps at most two digits`() {
        viewModel.onSleepChange(SleepField.MINUTES, "4a5 6")

        assertEquals("45", state.sleep[SleepField.MINUTES])
    }

    @Test
    fun `out-of-range sleep is invalid and blocks saving`() {
        enterValues()
        viewModel.onSleepChange(SleepField.MINUTES, "60")
        assertFalse(state.isValid(SleepField.MINUTES))
        assertFalse(state.canSave)

        viewModel.onSleepChange(SleepField.MINUTES, "59")
        viewModel.onSleepChange(SleepField.HOURS, "25")
        assertFalse(state.isValid(SleepField.HOURS))

        viewModel.onSleepChange(SleepField.HOURS, "23")
        assertTrue(state.canSave)
    }

    @Test
    fun `sleep above 24 hours in total blocks saving`() {
        enterValues()
        viewModel.onSleepChange(SleepField.HOURS, "24")
        viewModel.onSleepChange(SleepField.MINUTES, "59")
        assertTrue(state.isValid(SleepField.MINUTES))
        assertFalse(state.isSleepWithinDay)
        assertFalse(state.canSave)

        viewModel.onSleepChange(SleepField.MINUTES, "0")
        assertTrue(state.isSleepWithinDay)
        assertTrue(state.canSave)
        assertEquals(24.hours, state.sleepDuration)
    }

    @Test
    fun `zero sleep counts as none`() {
        enterValues()
        viewModel.onSleepChange(SleepField.HOURS, "0")
        viewModel.onSleepChange(SleepField.MINUTES, "00")

        assertNull(state.sleepDuration)
        assertTrue(state.canSave)
    }

    @Test
    fun `save resolves the local time in the time zone current at saving`() = runTest {
        zone = ZoneId.of("America/New_York")
        enterValues()

        viewModel.save()
        advanceUntilIdle()

        // Opened at 08:30 in Berlin; that wall-clock time is kept in the new zone.
        assertEquals(Instant.parse("2026-11-14T13:30:00Z"), repository.saved.single().measuredAt)
    }

    @Test
    fun `an untouched time in the DST overlap keeps its instant, also after restore`() = runTest {
        // 02:30 CET, the second 02:30 of the night the clocks go back.
        val openedAt = Instant.parse("2026-10-25T01:30:00Z")
        now = openedAt
        val handle = SavedStateHandle()
        newViewModel(handle)
        // Restored while daylight saving time was still on: the offset of opening must come from saved state.
        now = Instant.parse("2026-10-24T12:00:00Z")
        viewModel = createViewModel(handle)
        enterValues()

        viewModel.save()
        advanceUntilIdle()

        assertEquals(LocalDateTime.of(2026, 10, 25, 2, 30), state.measuredAt)
        assertEquals(openedAt, repository.saved.single().measuredAt)
    }

    @Test
    fun `context details are restored from saved state`() {
        viewModel.onDateChange(LocalDate.of(2026, 11, 10))
        viewModel.onTimeChange(LocalTime.of(6, 5))
        viewModel.onSiteChange(MeasurementSite.FINGER)
        viewModel.onPositionChange(BodyPosition.RECLINING)
        viewModel.onSleepChange(SleepField.HOURS, "8")
        viewModel.onCommentChange("before breakfast")

        val restored = newViewModel().uiState.value

        assertEquals(LocalDateTime.of(2026, 11, 10, 6, 5), restored.measuredAt)
        assertEquals(MeasurementSite.FINGER, restored.site)
        assertEquals(BodyPosition.RECLINING, restored.position)
        assertEquals(mapOf(SleepField.HOURS to "8", SleepField.MINUTES to ""), restored.sleep)
        assertEquals("before breakfast", restored.comment)
    }

    @Test
    fun `offers the device list`() {
        devices.names.value = listOf("Beurer", "Omron")
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("Beurer", "Omron"), state.devices)
        assertEquals(listOf("Beurer", "Omron"), state.deviceOptions)
    }

    @Test
    fun `pre-fill skips a device no longer on the list`() {
        devices.names.value = listOf("Beurer", "Omron")
        repository.latest = latest
        viewModel = createViewModel(SavedStateHandle())

        assertNull(state.device)
        assertEquals(listOf("Beurer", "Omron"), state.deviceOptions)
        assertEquals(MeasurementSite.LEFT_WRIST, state.site)
    }

    @Test
    fun `pre-fill waits for the device list`() {
        devices.names.value = null
        repository.latest = latest
        viewModel = createViewModel(SavedStateHandle())
        assertTrue(state.isLoading)

        devices.names.value = listOf("Cuff")
        dispatcher.scheduler.advanceUntilIdle()

        assertFalse(state.isLoading)
        assertEquals("Cuff", state.device)
    }

    @Test
    fun `a device missing from the list is offered, kept and added on save`() = runTest {
        // As for an edited reading (IN-5) whose device is not on the list.
        devices.names.value = listOf("Omron")
        dispatcher.scheduler.advanceUntilIdle()
        viewModel.onDeviceChange("Cuff")
        assertEquals(listOf("Cuff", "Omron"), state.deviceOptions)

        devices.names.value = emptyList()
        advanceUntilIdle()
        assertEquals("Cuff", state.device)
        enterValues()

        viewModel.save()
        advanceUntilIdle()

        assertEquals(listOf("Cuff"), devices.names.value)
        assertEquals("Cuff", repository.saved.single().device)
    }

    @Test
    fun `save without a device leaves the list unchanged`() = runTest {
        enterValues()
        viewModel.save()
        advanceUntilIdle()

        assertEquals(emptyList<String>(), devices.names.value)
        assertNull(repository.saved.single().device)
    }

    @Test
    fun `device can be selected, cleared and is restored from saved state`() {
        devices.names.value = listOf("Omron")
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.onDeviceChange("Omron")
        assertEquals("Omron", state.device)
        assertEquals("Omron", newViewModel().uiState.value.device)

        viewModel.onDeviceChange(null)
        assertNull(state.device)
        assertNull(newViewModel().uiState.value.device)
    }

    @Test
    fun `deleting the selected device clears the selection`() {
        devices.names.value = listOf("Beurer", "Omron")
        dispatcher.scheduler.advanceUntilIdle()
        viewModel.onDeviceChange("Omron")

        devices.names.value = listOf("Beurer")
        dispatcher.scheduler.advanceUntilIdle()

        assertNull(state.device)
        assertEquals(listOf("Beurer"), state.deviceOptions)
    }

    @Test
    fun `deleting another device keeps the selection`() {
        devices.names.value = listOf("Beurer", "Omron")
        dispatcher.scheduler.advanceUntilIdle()
        viewModel.onDeviceChange("Omron")

        devices.names.value = listOf("Omron")
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("Omron", state.device)
    }

    @Test
    fun `deleting the selected device clears it also after restore`() {
        devices.names.value = listOf("Beurer", "Omron")
        dispatcher.scheduler.advanceUntilIdle()
        viewModel.onDeviceChange("Omron")

        viewModel = newViewModel()
        devices.names.value = listOf("Beurer")
        dispatcher.scheduler.advanceUntilIdle()

        assertNull(state.device)
    }

    @Test
    fun `deleting a pre-filled device clears it, also after restore`() {
        devices.names.value = listOf("Cuff")
        repository.latest = latest
        val handle = SavedStateHandle()
        viewModel = createViewModel(handle)
        assertEquals("Cuff", state.device)

        viewModel = newViewModel(handle)
        devices.names.value = emptyList()
        dispatcher.scheduler.advanceUntilIdle()

        assertNull(state.device)
    }

    @Test
    fun `a new reading is not in edit mode`() {
        assertFalse(state.isEditing)
    }

    @Test
    fun `editing loads all fields of the reading, also a device no longer listed`() {
        devices.names.value = listOf("Omron")
        viewModel = editLatest()

        assertTrue(state.isEditing)
        assertFalse(state.isLoading)
        assertEquals(mapOf(ValueField.SYSTOLIC to "142", ValueField.DIASTOLIC to "91", ValueField.PULSE to "58"), state.values)
        assertEquals(LocalDateTime.of(2026, 11, 13, 22, 0), state.measuredAt)
        assertEquals(MeasurementSite.LEFT_WRIST, state.site)
        assertEquals(BodyPosition.STANDING, state.position)
        assertEquals("Cuff", state.device)
        assertEquals(listOf("Cuff", "Omron"), state.deviceOptions)
        assertEquals(mapOf(SleepField.HOURS to "7", SleepField.MINUTES to ""), state.sleep)
        assertEquals("after coffee", state.comment)
        assertTrue(state.canSave)
    }

    @Test
    fun `editing loads the reading, not the latest one`() {
        val older = latest.copy(id = 3, systolic = 110, site = null, device = null, sleep = 30.minutes, comment = null)
        repository.latest = latest
        repository.stored.value = mapOf(latest.id to latest, older.id to older)

        viewModel = createViewModel(SavedStateHandle(), older.id)

        assertEquals("110", state.values[ValueField.SYSTOLIC])
        assertNull(state.site)
        assertNull(state.device)
        assertEquals(mapOf(SleepField.HOURS to "", SleepField.MINUTES to "30"), state.sleep)
        assertEquals("", state.comment)
    }

    @Test
    fun `save overwrites the edited reading under its id`() = runTest {
        viewModel = editLatest()
        viewModel.onValueChange(ValueField.SYSTOLIC, "128")
        viewModel.onCommentChange("")

        viewModel.save()
        advanceUntilIdle()

        val expected = latest.copy(systolic = 128, comment = null)
        assertEquals(listOf(expected), repository.saved)
        assertEquals(mapOf(latest.id to expected), repository.stored.value)
        assertTrue(state.isSaved)
        assertFalse(state.isGone)
    }

    @Test
    fun `an untouched edited reading keeps its instant, also in the DST overlap`() = runTest {
        // 02:30 CET, the second 02:30 of the night the clocks go back; opened while summer time was on.
        val reading = latest.copy(measuredAt = Instant.parse("2026-10-25T01:30:00Z"))
        now = Instant.parse("2026-10-24T12:00:00Z")
        repository.stored.value = mapOf(reading.id to reading)
        viewModel = createViewModel(SavedStateHandle(), reading.id)

        viewModel.save()
        advanceUntilIdle()

        assertEquals(reading, repository.saved.single())
    }

    @Test
    fun `editing validates like a new reading`() {
        viewModel = editLatest()

        viewModel.onValueChange(ValueField.DIASTOLIC, "301")
        assertFalse(state.canSave)

        viewModel.onValueChange(ValueField.DIASTOLIC, "90")
        viewModel.onSleepChange(SleepField.HOURS, "25")
        assertFalse(state.canSave)
    }

    @Test
    fun `edits survive process death without reloading the reading`() = runTest {
        val handle = SavedStateHandle()
        viewModel = editLatest(handle)
        viewModel.onValueChange(ValueField.PULSE, "66")
        viewModel.onCommentChange("")
        repository.stored.value = mapOf(latest.id to latest.copy(pulse = 99, comment = "changed"))

        viewModel = createViewModel(handle, latest.id)
        assertTrue(state.isEditing)
        assertEquals("66", state.values[ValueField.PULSE])
        assertEquals("", state.comment)

        viewModel.save()
        advanceUntilIdle()

        assertEquals(latest.copy(pulse = 66, comment = null), repository.saved.single())
    }

    @Test
    fun `a reading deleted before loading closes the editor`() {
        viewModel = createViewModel(SavedStateHandle(), 42)

        assertTrue(state.isGone)
        assertFalse(state.canSave)
    }

    @Test
    fun `a reading deleted while editing closes the editor without saving`() = runTest {
        viewModel = editLatest()
        viewModel.onValueChange(ValueField.SYSTOLIC, "128")

        repository.delete(latest.id)
        advanceUntilIdle()
        assertTrue(state.isGone)

        viewModel.save()
        advanceUntilIdle()

        assertTrue(repository.saved.isEmpty())
        assertTrue(repository.stored.value.isEmpty())
    }

    @Test
    fun `a deletion just before saving does not revive the reading`() = runTest {
        viewModel = editLatest()

        viewModel.save()
        repository.delete(latest.id)
        advanceUntilIdle()

        assertTrue(repository.saved.isEmpty())
        assertTrue(state.isGone)
        assertFalse(state.isSaved)
    }

    @Test
    fun `initial values are no input`() {
        assertFalse(state.hasInput)

        repository.latest = latest
        devices.names.value = listOf("Cuff")
        assertFalse(createViewModel(SavedStateHandle()).uiState.value.hasInput)

        assertFalse(editLatest().uiState.value.hasInput)
    }

    @Test
    fun `each changed field is input, for a new and an edited reading`() {
        val changes = listOf<ReadingEditorViewModel.() -> Unit>(
            { onValueChange(ValueField.PULSE, "71") },
            { onStep(ValueField.SYSTOLIC, 1) },
            { onDateChange(LocalDate.of(2026, 1, 2)) },
            { onTimeChange(LocalTime.of(3, 4)) },
            { onSiteChange(MeasurementSite.FINGER) },
            { onPositionChange(BodyPosition.SITTING) },
            { onDeviceChange("Omron") },
            { onSleepChange(SleepField.MINUTES, "5") },
            { onCommentChange("dizzy") },
        )
        changes.forEachIndexed { index, change ->
            listOf(createViewModel(SavedStateHandle()), editLatest()).forEach {
                it.change()
                assertTrue("change $index", it.uiState.value.hasInput)
            }
        }
    }

    @Test
    fun `picking the current value again is no input`() {
        viewModel = editLatest()

        viewModel.onDateChange(state.measuredAt.toLocalDate())
        viewModel.onTimeChange(state.measuredAt.toLocalTime())
        viewModel.onSiteChange(state.site)

        assertFalse(state.hasInput)
    }

    @Test
    fun `a device cleared by its deletion is no input`() {
        devices.names.value = listOf("Cuff")
        viewModel = editLatest()

        devices.names.value = emptyList()
        dispatcher.scheduler.advanceUntilIdle()

        assertNull(state.device)
        assertFalse(state.hasInput)
    }

    @Test
    fun `input is restored from saved state`() {
        val handle = SavedStateHandle()
        editLatest(handle)
        assertFalse(createViewModel(handle, latest.id).uiState.value.hasInput)

        createViewModel(handle, latest.id).onCommentChange("dizzy")

        assertTrue(createViewModel(handle, latest.id).uiState.value.hasInput)
    }
}
