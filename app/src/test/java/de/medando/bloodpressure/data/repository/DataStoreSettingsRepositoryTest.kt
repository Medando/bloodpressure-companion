package de.medando.bloodpressure.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import de.medando.bloodpressure.domain.model.AnalysisSelection
import de.medando.bloodpressure.domain.model.AnalysisTab
import de.medando.bloodpressure.domain.model.ClassificationBasis
import de.medando.bloodpressure.domain.model.DateRange
import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.PaperSize
import de.medando.bloodpressure.domain.model.Period
import de.medando.bloodpressure.domain.model.ReadingFilter
import de.medando.bloodpressure.domain.model.ReportOptions
import de.medando.bloodpressure.domain.model.Settings
import de.medando.bloodpressure.domain.model.TargetRange
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.domain.model.TimesOfDay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

@OptIn(ExperimentalCoroutinesApi::class)
class DataStoreSettingsRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = TestScope(UnconfinedTestDispatcher())
    private val dataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(scope = scope.backgroundScope) { tmp.newFile("settings.preferences_pb") }
    }
    private val repository by lazy { DataStoreSettingsRepository(dataStore) }

    private val custom = Settings(
        firstDayOfWeek = DayOfWeek.SUNDAY,
        timesOfDay = TimesOfDay(
            morning = LocalTime.of(6, 30),
            afternoon = LocalTime.of(12, 0),
            evening = LocalTime.of(18, 15),
            night = LocalTime.of(22, 45),
        ),
        guideline = Guideline.AHA_ACC_2025,
        targetRange = TargetRange(maxSystolic = 130, maxDiastolic = 80),
        name = "Ada Lovelace",
        dateOfBirth = LocalDate.of(1960, 2, 29),
        disclaimerAccepted = true,
        analysis = AnalysisSelection(
            ReadingFilter(Period.CUSTOM, TimeOfDay.NIGHT, DateRange(LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 8))),
            AnalysisTab.DISTRIBUTION,
            ClassificationBasis.DIASTOLIC,
        ),
        exportFilter = ReadingFilter(Period.CUSTOM, TimeOfDay.MORNING, DateRange(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31))),
        report = ReportOptions(
            paperSize = PaperSize.LETTER,
            values = false,
            details = true,
            statistics = false,
            distribution = false,
            distributionBasis = ClassificationBasis.SYSTOLIC,
            readingsChart = false,
            meansChart = false,
            distributionChart = false,
        ),
    )

    @Test
    fun `empty store yields defaults`() = scope.runTest {
        assertEquals(Settings(), repository.settings.first())
    }

    @Test
    fun `round trip keeps all fields`() = scope.runTest {
        repository.update { custom }

        assertEquals(custom, repository.settings.first())
    }

    @Test
    fun `update receives the current settings`() = scope.runTest {
        repository.update { custom }
        repository.update { it.copy(guideline = Guideline.ESH_2023) }

        assertEquals(custom.copy(guideline = Guideline.ESH_2023), repository.settings.first())
    }

    @Test
    fun `clearing nullable fields removes them`() = scope.runTest {
        repository.update { custom }
        repository.update { it.copy(firstDayOfWeek = null, targetRange = null, name = null, dateOfBirth = null) }

        val settings = repository.settings.first()
        assertNull(settings.firstDayOfWeek)
        assertNull(settings.targetRange)
        assertNull(settings.name)
        assertNull(settings.dateOfBirth)
        val storedKeys = dataStore.data.first().asMap().keys.map { it.name }
        assertTrue(storedKeys.none { it in setOf("first_day_of_week", "target_systolic", "target_diastolic", "name", "date_of_birth_epoch_day") })
    }

    @Test
    fun `a custom period without valid days falls back to the default period`() = scope.runTest {
        dataStore.edit {
            it[stringPreferencesKey("analysis_period")] = "CUSTOM"
            it[longPreferencesKey("analysis_custom_from_epoch_day")] = LocalDate.of(2026, 11, 8).toEpochDay()
            it[longPreferencesKey("analysis_custom_to_epoch_day")] = LocalDate.of(2026, 11, 2).toEpochDay()
        }
        assertEquals(ReadingFilter(), repository.settings.first().analysis.filter)

        dataStore.edit { it.remove(longPreferencesKey("analysis_custom_to_epoch_day")) }
        assertEquals(ReadingFilter(), repository.settings.first().analysis.filter)
    }

    @Test
    fun `blank name is stored as null and names are trimmed`() = scope.runTest {
        repository.update { it.copy(name = "   ") }
        assertNull(repository.settings.first().name)

        repository.update { it.copy(name = " Ada ") }
        assertEquals("Ada", repository.settings.first().name)
    }

    private suspend fun storedKeys() = dataStore.data.first().asMap().keys.map { it.name }

    @Test
    fun `defaults are not persisted`() = scope.runTest {
        repository.update { it.copy(name = "Ada") }
        assertEquals(listOf("name"), storedKeys())

        repository.update { custom }
        repository.update { Settings(name = "Ada") }
        assertEquals(listOf("name"), storedKeys())
    }

    @Test
    fun `resetting a setting to its default removes its key`() = scope.runTest {
        repository.update { custom }
        repository.update { it.copy(guideline = Guideline.ESC_2024, timesOfDay = it.timesOfDay.copy(morning = LocalTime.of(5, 0))) }

        val keys = storedKeys()
        assertTrue(keys.none { it in setOf("guideline", "time_of_day_morning") })
        assertTrue(keys.containsAll(listOf("time_of_day_afternoon", "name")))
    }

    @Test
    fun `accepted disclaimer is persisted`() = scope.runTest {
        repository.update { it.copy(disclaimerAccepted = true) }

        assertEquals(mapOf("disclaimer_accepted" to true), dataStore.data.first().asMap().mapKeys { it.key.name })
        assertTrue(repository.settings.first().disclaimerAccepted)
    }

    @Test
    fun `out-of-range stored values fall back to defaults`() = scope.runTest {
        dataStore.edit {
            it[intPreferencesKey("first_day_of_week")] = 9
            it[intPreferencesKey("time_of_day_morning")] = 5_000
            it[intPreferencesKey("time_of_day_night")] = -1
        }

        assertEquals(Settings(), repository.settings.first())
    }

    @Test
    fun `out-of-range stored date of birth falls back to none`() = scope.runTest {
        listOf(
            Long.MAX_VALUE,
            Long.MIN_VALUE,
            LocalDate.MIN.toEpochDay(),
            LocalDate.MAX.toEpochDay(),
            LocalDate.of(1899, 12, 31).toEpochDay(),
            LocalDate.of(10000, 1, 1).toEpochDay(),
        ).forEach { day ->
            dataStore.edit { it[longPreferencesKey("date_of_birth_epoch_day")] = day }

            assertNull("$day", repository.settings.first().dateOfBirth)
        }

        listOf(LocalDate.of(1900, 1, 1), LocalDate.of(9999, 12, 31)).forEach { date ->
            dataStore.edit { it[longPreferencesKey("date_of_birth_epoch_day")] = date.toEpochDay() }

            assertEquals(date, repository.settings.first().dateOfBirth)
        }
    }

    @Test
    fun `stored times of day are read in minutes`() = scope.runTest {
        dataStore.edit { it[intPreferencesKey("time_of_day_night")] = 30 }

        assertEquals(TimesOfDay(night = LocalTime.of(0, 30)), repository.settings.first().timesOfDay)
    }

    @Test
    fun `out-of-order stored times of day fall back to all defaults`() = scope.runTest {
        dataStore.edit {
            it[intPreferencesKey("time_of_day_morning")] = 6 * 60
            it[intPreferencesKey("time_of_day_evening")] = 10 * 60
        }

        assertEquals(TimesOfDay(), repository.settings.first().timesOfDay)
    }

    @Test
    fun `unknown stored guideline falls back to the default`() = scope.runTest {
        dataStore.edit { it[stringPreferencesKey("guideline")] = "WHO_1999" }

        assertEquals(Guideline.ESC_2024, repository.settings.first().guideline)
    }

    @Test
    fun `invalid stored target range falls back to the guideline's`() = scope.runTest {
        listOf(89 to 60, 120 to 59, 301 to 80, 120 to 120).forEach { (sys, dia) ->
            dataStore.edit {
                it[intPreferencesKey("target_systolic")] = sys
                it[intPreferencesKey("target_diastolic")] = dia
            }

            assertNull("$sys/$dia", repository.settings.first().targetRange)
        }
    }

    @Test
    fun `target range with only one stored limit falls back to the guideline's`() = scope.runTest {
        dataStore.edit { it[intPreferencesKey("target_systolic")] = 130 }

        assertNull(repository.settings.first().targetRange)
    }

    @Test
    fun `analysis selection is stored by name`() = scope.runTest {
        repository.update { custom }

        assertEquals(
            mapOf(
                "analysis_period" to "CUSTOM",
                "analysis_time_of_day" to "NIGHT",
                "analysis_tab" to "DISTRIBUTION",
                "analysis_basis" to "DIASTOLIC",
                "analysis_custom_from_epoch_day" to LocalDate.of(2026, 11, 2).toEpochDay(),
                "analysis_custom_to_epoch_day" to LocalDate.of(2026, 11, 8).toEpochDay(),
            ),
            dataStore.data.first().asMap().mapKeys { it.key.name }.filterKeys { it.startsWith("analysis_") },
        )
    }

    @Test
    fun `export filter is stored apart from the analysis filter`() = scope.runTest {
        repository.update { custom }

        assertEquals(
            mapOf(
                "export_period" to "CUSTOM",
                "export_time_of_day" to "MORNING",
                "export_custom_from_epoch_day" to LocalDate.of(2026, 10, 1).toEpochDay(),
                "export_custom_to_epoch_day" to LocalDate.of(2026, 10, 31).toEpochDay(),
            ),
            dataStore.data.first().asMap().mapKeys { it.key.name }.filterKeys { it.startsWith("export_") },
        )

        repository.update { it.copy(exportFilter = ReadingFilter()) }
        assertEquals(custom.analysis, repository.settings.first().analysis)
        assertTrue(storedKeys().none { it.startsWith("export_") })
    }

    @Test
    fun `an export custom period without valid days falls back to the default period`() = scope.runTest {
        dataStore.edit {
            it[stringPreferencesKey("export_period")] = "CUSTOM"
            it[longPreferencesKey("export_custom_from_epoch_day")] = LocalDate.of(2026, 11, 8).toEpochDay()
        }
        assertEquals(ReadingFilter(), repository.settings.first().exportFilter)
    }

    @Test
    fun `any time of day removes the stored one`() = scope.runTest {
        repository.update { custom }
        repository.update { it.copy(analysis = it.analysis.copy(filter = it.analysis.filter.copy(timeOfDay = null))) }

        assertNull(repository.settings.first().analysis.filter.timeOfDay)
        assertTrue("analysis_time_of_day" !in storedKeys())
    }

    @Test
    fun `basis on both removes the stored one`() = scope.runTest {
        repository.update { custom }
        repository.update { it.copy(analysis = it.analysis.copy(basis = ClassificationBasis.BOTH)) }

        assertEquals(ClassificationBasis.BOTH, repository.settings.first().analysis.basis)
        assertTrue("analysis_basis" !in storedKeys())
    }

    @Test
    fun `unknown stored analysis selection falls back to the defaults`() = scope.runTest {
        dataStore.edit {
            it[stringPreferencesKey("analysis_period")] = "LAST_YEAR"
            it[stringPreferencesKey("analysis_time_of_day")] = "NOON"
            it[stringPreferencesKey("analysis_tab")] = "WEIGHT"
            it[stringPreferencesKey("analysis_basis")] = "PULSE"
        }

        assertEquals(AnalysisSelection(), repository.settings.first().analysis)
    }
}
