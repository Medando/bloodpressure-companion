package de.medando.bloodpressure.domain.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

enum class Period {
    TODAY, CURRENT_WEEK, LAST_7_DAYS, CURRENT_MONTH, LAST_30_DAYS, CURRENT_YEAR, LAST_365_DAYS, ALL,

    /** The days of [ReadingFilter.custom]. */
    CUSTOM,
}

/** Calendar days from [first] to [last], both inclusive. */
data class DateRange(val first: LocalDate, val last: LocalDate) {
    operator fun contains(date: LocalDate): Boolean = !date.isBefore(first) && !date.isAfter(last)
}

/**
 * The days this period covers on [today], or `null` for no limit. "Current" periods are whole calendar periods,
 * so they include days after today; "last n days" end today. [Period.CUSTOM] has no days of its own, see
 * [ReadingFilter.dates].
 */
fun Period.dates(today: LocalDate, firstDayOfWeek: DayOfWeek): DateRange? = when (this) {
    Period.TODAY -> DateRange(today, today)
    Period.CURRENT_WEEK -> today.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
        .let { DateRange(it, it.plusDays(6)) }
    Period.LAST_7_DAYS -> lastDays(today, 7)
    Period.CURRENT_MONTH -> DateRange(today.withDayOfMonth(1), today.with(TemporalAdjusters.lastDayOfMonth()))
    Period.LAST_30_DAYS -> lastDays(today, 30)
    Period.CURRENT_YEAR -> DateRange(today.withDayOfYear(1), today.with(TemporalAdjusters.lastDayOfYear()))
    Period.LAST_365_DAYS -> lastDays(today, 365)
    Period.ALL, Period.CUSTOM -> null
}

private fun lastDays(today: LocalDate, days: Long) = DateRange(today.minusDays(days - 1), today)

/** Readings measured in [period] at [timeOfDay]; `null` is any time of day. */
data class ReadingFilter(
    val period: Period = Period.LAST_30_DAYS,
    val timeOfDay: TimeOfDay? = null,
    /** The days of [Period.CUSTOM]; kept while another period is selected, so the picker can start from it. */
    val custom: DateRange? = null,
) {
    /** The days [period] covers on [today], or `null` for no limit. */
    fun dates(today: LocalDate, firstDayOfWeek: DayOfWeek): DateRange? =
        if (period == Period.CUSTOM) custom else period.dates(today, firstDayOfWeek)

    /** Selects [Period.CUSTOM] with [range]. */
    fun withCustom(range: DateRange): ReadingFilter = copy(period = Period.CUSTOM, custom = range)

    /**
     * Each reading is placed by its own local date and time in [zone], so a DST change moves none of them to
     * another day, and a night spanning midnight is split between the two dates.
     */
    fun matcher(
        today: LocalDate,
        zone: ZoneId,
        firstDayOfWeek: DayOfWeek,
        timesOfDay: TimesOfDay,
    ): (Reading) -> Boolean {
        val dates = dates(today, firstDayOfWeek)
        return { reading ->
            val local = reading.measuredAt.atZone(zone)
            (dates == null || local.toLocalDate() in dates) &&
                (timeOfDay == null || timesOfDay.timeOfDayAt(local.toLocalTime()) == timeOfDay)
        }
    }
}

enum class AnalysisTab { CHART, STATISTICS, DISTRIBUTION }

/** What the analysis screen shows; remembered between visits. */
data class AnalysisSelection(
    val filter: ReadingFilter = ReadingFilter(),
    val tab: AnalysisTab = AnalysisTab.CHART,
    /** What the distribution categorizes on. */
    val basis: ClassificationBasis = ClassificationBasis.BOTH,
)

/** A line needs two points. */
const val CHART_MIN_READINGS = 2

/** Systolic, diastolic and pulse, in the order of the chart's series. */
val CHART_VALUES = listOf(Reading::systolic, Reading::diastolic, Reading::pulse)

/** Highest systolic, diastolic and pulse of [readings]. */
fun periodMaxima(readings: List<Reading>): List<Int> = CHART_VALUES.map { readings.maxOf(it) }
