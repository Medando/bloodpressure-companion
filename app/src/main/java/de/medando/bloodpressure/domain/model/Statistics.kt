package de.medando.bloodpressure.domain.model

import java.time.DayOfWeek
import java.time.ZoneId
import kotlin.math.roundToInt

/** Max, mean and min of one value. The mean is rounded half up to a whole number, like the readings themselves. */
data class ValueStatistics(val max: Int, val mean: Int, val min: Int)

/** Statistics of at least one reading. */
data class GroupStatistics(
    val count: Int,
    val systolic: ValueStatistics,
    val diastolic: ValueStatistics,
    val pulse: ValueStatistics,
) {
    companion object {
        fun of(readings: List<Reading>): GroupStatistics {
            require(readings.isNotEmpty()) { "No readings" }
            return GroupStatistics(
                count = readings.size,
                systolic = readings.map { it.systolic }.statistics(),
                diastolic = readings.map { it.diastolic }.statistics(),
                pulse = readings.map { it.pulse }.statistics(),
            )
        }

        private fun List<Int>.statistics() = ValueStatistics(max(), average().roundToInt(), min())
    }
}

/** Groups hold only the times of day and weekdays that have readings. */
data class Statistics(
    /** `null` without readings. */
    val total: GroupStatistics? = null,
    val byTimeOfDay: Map<TimeOfDay, GroupStatistics> = emptyMap(),
    val byWeekday: Map<DayOfWeek, GroupStatistics> = emptyMap(),
) {
    companion object {
        /** Each reading is placed by its own local date and time in [zone], like [ReadingFilter] does. */
        fun of(readings: List<Reading>, zone: ZoneId, timesOfDay: TimesOfDay): Statistics = Statistics(
            total = readings.takeIf { it.isNotEmpty() }?.let(GroupStatistics::of),
            byTimeOfDay = readings.groupBy { timesOfDay.timeOfDayAt(it.measuredAt.atZone(zone).toLocalTime()) }
                .mapValues { GroupStatistics.of(it.value) },
            byWeekday = readings.groupBy { it.measuredAt.atZone(zone).dayOfWeek }
                .mapValues { GroupStatistics.of(it.value) },
        )
    }
}

/** The seven days of a week starting on [first]. */
fun weekFrom(first: DayOfWeek): List<DayOfWeek> = List(7) { first.plus(it.toLong()) }
