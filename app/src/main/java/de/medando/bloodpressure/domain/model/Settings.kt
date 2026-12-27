package de.medando.bloodpressure.domain.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Locale

/** A new field also belongs in the backup, see `SettingsDto`. */
data class Settings(
    /** `null` follows the device locale. */
    val firstDayOfWeek: DayOfWeek? = null,
    val timesOfDay: TimesOfDay = TimesOfDay(),
    val guideline: Guideline = Guideline.ESC_2024,
    /** `null` follows the guideline's default, see [effectiveTargetRange]. */
    val targetRange: TargetRange? = null,
    val name: String? = null,
    val dateOfBirth: LocalDate? = null,
    val disclaimerAccepted: Boolean = false,
    val analysis: AnalysisSelection = AnalysisSelection(),
    /** The Export tab's filter, separate from [analysis]. */
    val exportFilter: ReadingFilter = ReadingFilter(),
    val report: ReportOptions = ReportOptions(),
)

/**
 * What a `null` [Settings.firstDayOfWeek] resolves to: the locale's `fw` Unicode extension (set by Android's
 * regional preferences), else its region's default. The extension is read here, as libcore may ignore it.
 */
fun systemFirstDayOfWeek(locale: Locale): DayOfWeek =
    locale.getUnicodeLocaleType("fw")?.let(::dayOfFw) ?: WeekFields.of(locale).firstDayOfWeek

/** The day for a `fw` extension value (`mon` … `sun`), or `null` for anything else. */
internal fun dayOfFw(fw: String): DayOfWeek? =
    DayOfWeek.entries.firstOrNull { it.name.take(3).equals(fw, ignoreCase = true) }

enum class Guideline { ESC_2024, ESH_2023, AHA_ACC_2025 }
