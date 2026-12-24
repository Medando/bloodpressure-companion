package de.medando.bloodpressure.ui.chart

import android.icu.text.DateFormat
import android.icu.util.TimeZone
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Date
import java.util.Locale

/** Ticks fall on multiples of [amount] [unit]s in local time, e.g. every third hour of a day or every January. */
enum class TimeStep(val unit: ChronoUnit, val amount: Int) {
    HOUR(ChronoUnit.HOURS, 1), HOURS_2(ChronoUnit.HOURS, 2), HOURS_3(ChronoUnit.HOURS, 3),
    HOURS_6(ChronoUnit.HOURS, 6), HOURS_12(ChronoUnit.HOURS, 12),
    DAY(ChronoUnit.DAYS, 1), DAYS_2(ChronoUnit.DAYS, 2), WEEK(ChronoUnit.DAYS, 7), WEEKS_2(ChronoUnit.DAYS, 14),
    MONTH(ChronoUnit.MONTHS, 1), MONTHS_2(ChronoUnit.MONTHS, 2), MONTHS_3(ChronoUnit.MONTHS, 3),
    MONTHS_6(ChronoUnit.MONTHS, 6),
    YEAR(ChronoUnit.YEARS, 1), YEARS_2(ChronoUnit.YEARS, 2), YEARS_5(ChronoUnit.YEARS, 5),
    YEARS_10(ChronoUnit.YEARS, 10), YEARS_20(ChronoUnit.YEARS, 20), YEARS_50(ChronoUnit.YEARS, 50),
    YEARS_100(ChronoUnit.YEARS, 100);

    /** The first tick at or before [time]; weekly ticks fall on [firstDayOfWeek]. */
    internal fun floor(time: LocalDateTime, firstDayOfWeek: DayOfWeek): LocalDateTime = when (unit) {
        ChronoUnit.HOURS -> time.truncatedTo(ChronoUnit.HOURS).let { it.withHour(it.hour - it.hour % amount) }
        ChronoUnit.DAYS -> time.toLocalDate().let { date ->
            if (amount % 7 == 0) {
                val weekStart = date.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
                weekStart.minusWeeks(Math.floorMod(Math.floorDiv(weekStart.toEpochDay(), 7), amount / 7L))
            } else {
                date.minusDays(Math.floorMod(date.toEpochDay(), amount.toLong()))
            }
        }.atStartOfDay()
        ChronoUnit.MONTHS -> YearMonth.from(time).let { it.minusMonths(Math.floorMod(it.year * 12 + it.monthValue - 1, amount).toLong()) }
            .atDay(1).atStartOfDay()
        else -> LocalDateTime.of(time.year - Math.floorMod(time.year, amount), 1, 1, 0, 0)
    }

    internal fun next(time: LocalDateTime): LocalDateTime = time.plus(amount.toLong(), unit)
}

/** How a tick is labelled: hourly ticks show the time, except at midnight, where they show the date. */
enum class TimeLabel { TIME, DAY, MONTH, YEAR }

/**
 * A time axis from [start] to [end], proportional to time, so uneven gaps between readings stay visible.
 * [ticks] are round local times in between.
 */
data class TimeAxis(val start: Instant, val end: Instant, val step: TimeStep, val ticks: List<ZonedDateTime>) {

    /** Where [time] lies from [start] (0) to [end] (1). */
    fun fraction(time: Instant): Float =
        Duration.between(start, time).toMillis().toFloat() / Duration.between(start, end).toMillis()

    fun labelOf(tick: ZonedDateTime): TimeLabel = when (step.unit) {
        ChronoUnit.HOURS -> if (tick.toLocalTime() == LocalTime.MIDNIGHT) TimeLabel.DAY else TimeLabel.TIME
        ChronoUnit.DAYS -> TimeLabel.DAY
        ChronoUnit.MONTHS -> TimeLabel.MONTH
        else -> TimeLabel.YEAR
    }

    companion object {
        /** Shorter spans are widened around their middle, so there is at least one tick and readings don't collapse. */
        val MIN_SPAN: Duration = Duration.ofHours(1)

        /**
         * The finest [TimeStep] giving at most [maxTicks] ticks from [first] to [last], local to [zone]; weekly
         * ticks fall on [firstDayOfWeek].
         */
        fun covering(first: Instant, last: Instant, zone: ZoneId, firstDayOfWeek: DayOfWeek, maxTicks: Int): TimeAxis {
            require(!last.isBefore(first) && maxTicks >= 1)
            val widen = (MIN_SPAN - Duration.between(first, last)).coerceAtLeast(Duration.ZERO).dividedBy(2)
            val start = first - widen
            val end = last + widen
            val (step, ticks) = TimeStep.entries.asSequence()
                .map { it to ticks(start, end, zone, firstDayOfWeek, it, limit = maxTicks + 1) }
                .firstOrNull { (_, ticks) -> ticks.size <= maxTicks }
                ?: TimeStep.entries.last().let { it to ticks(start, end, zone, firstDayOfWeek, it, limit = Int.MAX_VALUE) }
            return TimeAxis(start, end, step, ticks)
        }

        /** Up to [limit] ticks; a local time skipped by a DST change moves forward, like [ZonedDateTime.of] does. */
        private fun ticks(
            start: Instant,
            end: Instant,
            zone: ZoneId,
            firstDayOfWeek: DayOfWeek,
            step: TimeStep,
            limit: Int,
        ): List<ZonedDateTime> =
            generateSequence(step.floor(LocalDateTime.ofInstant(start, zone), firstDayOfWeek), step::next)
                .map { ZonedDateTime.of(it, zone) }
                .dropWhile { it.toInstant().isBefore(start) }
                .takeWhile { !it.toInstant().isAfter(end) }
                .distinctBy { it.toInstant() }
                .take(limit)
                .toList()
    }
}

/**
 * Formats ticks by their [TimeLabel] in [locale], times in 24 or 12 hours by [is24Hour], like the rest of the app;
 * ICU skeletons, so field order follows the locale.
 */
internal fun timeLabelFormatter(locale: Locale, zone: ZoneId, is24Hour: Boolean): (ZonedDateTime, TimeLabel) -> String {
    val formats = mapOf(
        TimeLabel.TIME to instantFormatter(if (is24Hour) "Hm" else "hm", locale, zone),
        TimeLabel.DAY to instantFormatter("dMMM", locale, zone),
        TimeLabel.MONTH to instantFormatter("yyMMM", locale, zone),
        TimeLabel.YEAR to instantFormatter("y", locale, zone),
    )
    return { tick, label -> formats.getValue(label)(tick.toInstant()) }
}

/** Formats instants local to [zone] with an ICU [skeleton]. */
internal fun instantFormatter(skeleton: String, locale: Locale, zone: ZoneId): (Instant) -> String {
    val format = DateFormat.getInstanceForSkeleton(skeleton, locale).apply { timeZone = TimeZone.getTimeZone(zone.id) }
    return { format.format(Date.from(it)) }
}
