package de.medando.bloodpressure.domain.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale

/** Page sizes in PostScript points (1/72 inch), portrait. */
enum class PaperSize(val width: Int, val height: Int) {
    A4(595, 842),
    LETTER(612, 792),
}

/** What a PDF report contains; remembered between exports. */
data class ReportOptions(
    /** `null` follows the locale, see [systemPaperSize]. */
    val paperSize: PaperSize? = null,
    val values: Boolean = true,
    /** Site, position, device, sleep and comment in the values table. */
    val details: Boolean = false,
    val statistics: Boolean = true,
    val distribution: Boolean = true,
    /** What the distribution and its chart categorize on. */
    val distributionBasis: ClassificationBasis = ClassificationBasis.BOTH,
    val readingsChart: Boolean = true,
    /** Max, mean and min per weekday. */
    val meansChart: Boolean = true,
    val distributionChart: Boolean = true,
) {
    /** Whether the report would show more than its header. */
    val hasContent: Boolean
        get() = values || statistics || distribution || readingsChart || meansChart || distributionChart
}

/** CLDR's regions using US Letter; everywhere else uses A4. */
private val LETTER_REGIONS = setOf("US", "BZ", "CA", "CL", "CO", "CR", "GT", "MX", "NI", "PA", "PH", "PR", "SV", "VE")

fun systemPaperSize(locale: Locale): PaperSize = if (locale.country in LETTER_REGIONS) PaperSize.LETTER else PaperSize.A4

/** Everything a PDF report shows besides its creation time. */
data class ReportRequest(
    /** Newest first, like the repository. */
    val readings: List<Reading>,
    val filter: ReadingFilter,
    /** The days the filter covered when the readings were selected; `null` for no limit. */
    val dates: DateRange?,
    val options: ReportOptions,
    val paperSize: PaperSize,
    val name: String?,
    val dateOfBirth: LocalDate?,
    val guideline: Guideline,
    val targetRange: TargetRange,
    val timesOfDay: TimesOfDay,
    val firstDayOfWeek: DayOfWeek,
    /** The device's 12/24-hour choice, for times. */
    val is24Hour: Boolean,
)
