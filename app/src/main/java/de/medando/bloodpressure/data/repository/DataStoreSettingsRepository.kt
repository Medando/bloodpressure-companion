package de.medando.bloodpressure.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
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
import de.medando.bloodpressure.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

class DataStoreSettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : SettingsRepository {

    override val settings: Flow<Settings> = dataStore.data.map { it.toSettings() }

    override suspend fun update(transform: (Settings) -> Settings) {
        dataStore.edit { prefs -> prefs.write(transform(prefs.toSettings())) }
    }

    private companion object {
        val DEFAULTS = Settings()
        val DEFAULT_FILTER = ReadingFilter()
        const val MINUTES_PER_DAY = 24 * 60
        /** From the date picker's first year to the last year its text input can show. */
        val DATE_DAYS = LocalDate.of(1900, 1, 1).toEpochDay()..LocalDate.of(9999, 12, 31).toEpochDay()
    }

    private object Keys {
        val firstDayOfWeek = intPreferencesKey("first_day_of_week")
        val morning = intPreferencesKey("time_of_day_morning")
        val afternoon = intPreferencesKey("time_of_day_afternoon")
        val evening = intPreferencesKey("time_of_day_evening")
        val night = intPreferencesKey("time_of_day_night")
        val guideline = stringPreferencesKey("guideline")
        val targetSystolic = intPreferencesKey("target_systolic")
        val targetDiastolic = intPreferencesKey("target_diastolic")
        val name = stringPreferencesKey("name")
        val dateOfBirth = longPreferencesKey("date_of_birth_epoch_day")
        val disclaimerAccepted = booleanPreferencesKey("disclaimer_accepted")
        val analysisFilter = FilterKeys("analysis")
        val analysisTab = stringPreferencesKey("analysis_tab")
        val analysisBasis = stringPreferencesKey("analysis_basis")
        val exportFilter = FilterKeys("export")
        val reportPaperSize = stringPreferencesKey("report_paper_size")
        val reportValues = booleanPreferencesKey("report_values")
        val reportDetails = booleanPreferencesKey("report_details")
        val reportStatistics = booleanPreferencesKey("report_statistics")
        val reportDistribution = booleanPreferencesKey("report_distribution")
        val reportDistributionBasis = stringPreferencesKey("report_distribution_basis")
        val reportReadingsChart = booleanPreferencesKey("report_readings_chart")
        val reportMeansChart = booleanPreferencesKey("report_means_chart")
        val reportDistributionChart = booleanPreferencesKey("report_distribution_chart")
    }

    private class FilterKeys(prefix: String) {
        val period = stringPreferencesKey("${prefix}_period")
        val timeOfDay = stringPreferencesKey("${prefix}_time_of_day")
        val customFrom = longPreferencesKey("${prefix}_custom_from_epoch_day")
        val customTo = longPreferencesKey("${prefix}_custom_to_epoch_day")
    }

    private fun Preferences.toSettings(): Settings {
        val defaults = DEFAULTS.timesOfDay
        // Out-of-range values (e.g. from a foreign backup) fall back to the default,
        // out-of-order times of day to all defaults, an invalid target range to the guideline's.
        fun time(key: Preferences.Key<Int>, fallback: LocalTime) =
            this[key]?.takeIf { it in 0 until MINUTES_PER_DAY }?.let { LocalTime.ofSecondOfDay(it * 60L) } ?: fallback
        val sys = this[Keys.targetSystolic]
        val dia = this[Keys.targetDiastolic]
        val report = DEFAULTS.report
        return Settings(
            firstDayOfWeek = this[Keys.firstDayOfWeek]?.let { DayOfWeek.entries.getOrNull(it - 1) },
            timesOfDay = TimesOfDay(
                morning = time(Keys.morning, defaults.morning),
                afternoon = time(Keys.afternoon, defaults.afternoon),
                evening = time(Keys.evening, defaults.evening),
                night = time(Keys.night, defaults.night),
            ).takeIf { it.isValid } ?: defaults,
            guideline = enum<Guideline>(Keys.guideline) ?: DEFAULTS.guideline,
            targetRange = if (sys != null && dia != null) TargetRange(sys, dia).takeIf { it.isValid } else null,
            name = this[Keys.name],
            dateOfBirth = this[Keys.dateOfBirth]?.takeIf { it in DATE_DAYS }?.let(LocalDate::ofEpochDay),
            disclaimerAccepted = this[Keys.disclaimerAccepted] ?: DEFAULTS.disclaimerAccepted,
            analysis = AnalysisSelection(
                filter = filter(Keys.analysisFilter),
                tab = enum<AnalysisTab>(Keys.analysisTab) ?: DEFAULTS.analysis.tab,
                basis = enum<ClassificationBasis>(Keys.analysisBasis) ?: DEFAULTS.analysis.basis,
            ),
            exportFilter = filter(Keys.exportFilter),
            report = ReportOptions(
                paperSize = enum<PaperSize>(Keys.reportPaperSize),
                values = this[Keys.reportValues] ?: report.values,
                details = this[Keys.reportDetails] ?: report.details,
                statistics = this[Keys.reportStatistics] ?: report.statistics,
                distribution = this[Keys.reportDistribution] ?: report.distribution,
                distributionBasis = enum<ClassificationBasis>(Keys.reportDistributionBasis) ?: report.distributionBasis,
                readingsChart = this[Keys.reportReadingsChart] ?: report.readingsChart,
                meansChart = this[Keys.reportMeansChart] ?: report.meansChart,
                distributionChart = this[Keys.reportDistributionChart] ?: report.distributionChart,
            ),
        )
    }

    private fun Preferences.filter(keys: FilterKeys): ReadingFilter {
        val from = this[keys.customFrom]?.takeIf { it in DATE_DAYS }
        val to = this[keys.customTo]?.takeIf { it in DATE_DAYS }
        val custom = if (from != null && to != null && from <= to) {
            DateRange(LocalDate.ofEpochDay(from), LocalDate.ofEpochDay(to))
        } else {
            null
        }
        // A custom period without its days falls back to the default.
        val period = enum<Period>(keys.period)?.takeIf { it != Period.CUSTOM || custom != null }
        return ReadingFilter(period ?: DEFAULT_FILTER.period, enum<TimeOfDay>(keys.timeOfDay), custom)
    }

    /** `null` if absent or unknown. */
    private inline fun <reified E : Enum<E>> Preferences.enum(key: Preferences.Key<String>): E? =
        this[key]?.let { stored -> enumValues<E>().firstOrNull { it.name == stored } }

    private fun MutablePreferences.write(s: Settings) {
        fun <T> set(key: Preferences.Key<T>, value: T?) {
            if (value == null) remove(key) else this[key] = value
        }
        // Defaults are not persisted, so a changed default reaches users who never chose a value.
        fun minutes(t: LocalTime, default: LocalTime) = t.takeIf { it != default }?.let { it.toSecondOfDay() / 60 }
        val defaults = DEFAULTS.timesOfDay
        set(Keys.firstDayOfWeek, s.firstDayOfWeek?.value)
        set(Keys.morning, minutes(s.timesOfDay.morning, defaults.morning))
        set(Keys.afternoon, minutes(s.timesOfDay.afternoon, defaults.afternoon))
        set(Keys.evening, minutes(s.timesOfDay.evening, defaults.evening))
        set(Keys.night, minutes(s.timesOfDay.night, defaults.night))
        set(Keys.guideline, s.guideline.takeIf { it != DEFAULTS.guideline }?.name)
        set(Keys.targetSystolic, s.targetRange?.maxSystolic)
        set(Keys.targetDiastolic, s.targetRange?.maxDiastolic)
        set(Keys.name, s.name?.trim()?.takeIf { it.isNotEmpty() })
        set(Keys.dateOfBirth, s.dateOfBirth?.toEpochDay())
        set(Keys.disclaimerAccepted, s.disclaimerAccepted.takeIf { it != DEFAULTS.disclaimerAccepted })
        fun filter(keys: FilterKeys, f: ReadingFilter) {
            set(keys.period, f.period.takeIf { it != DEFAULT_FILTER.period }?.name)
            set(keys.timeOfDay, f.timeOfDay?.name)
            set(keys.customFrom, f.custom?.first?.toEpochDay())
            set(keys.customTo, f.custom?.last?.toEpochDay())
        }
        filter(Keys.analysisFilter, s.analysis.filter)
        set(Keys.analysisTab, s.analysis.tab.takeIf { it != DEFAULTS.analysis.tab }?.name)
        set(Keys.analysisBasis, s.analysis.basis.takeIf { it != DEFAULTS.analysis.basis }?.name)
        filter(Keys.exportFilter, s.exportFilter)
        val report = DEFAULTS.report
        fun flag(value: Boolean, default: Boolean) = value.takeIf { it != default }
        set(Keys.reportPaperSize, s.report.paperSize?.name)
        set(Keys.reportValues, flag(s.report.values, report.values))
        set(Keys.reportDetails, flag(s.report.details, report.details))
        set(Keys.reportStatistics, flag(s.report.statistics, report.statistics))
        set(Keys.reportDistribution, flag(s.report.distribution, report.distribution))
        set(Keys.reportDistributionBasis, s.report.distributionBasis.takeIf { it != report.distributionBasis }?.name)
        set(Keys.reportReadingsChart, flag(s.report.readingsChart, report.readingsChart))
        set(Keys.reportMeansChart, flag(s.report.meansChart, report.meansChart))
        set(Keys.reportDistributionChart, flag(s.report.distributionChart, report.distributionChart))
    }
}
