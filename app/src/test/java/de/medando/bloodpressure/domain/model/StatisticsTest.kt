package de.medando.bloodpressure.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

class StatisticsTest {

    private val berlin = ZoneId.of("Europe/Berlin")

    private fun reading(local: String, systolic: Int = 120, diastolic: Int = 80, pulse: Int = 70, zone: ZoneId = berlin) =
        Reading(
            measuredAt = LocalDateTime.parse(local).atZone(zone).toInstant(),
            systolic = systolic,
            diastolic = diastolic,
            pulse = pulse,
        )

    private fun statistics(vararg readings: Reading, zone: ZoneId = berlin, timesOfDay: TimesOfDay = TimesOfDay()) =
        Statistics.of(readings.toList(), zone, timesOfDay)

    @Test
    fun `no readings give no statistics`() {
        val stats = statistics()

        assertNull(stats.total)
        assertEquals(emptyMap<TimeOfDay, GroupStatistics>(), stats.byTimeOfDay)
        assertEquals(emptyMap<DayOfWeek, GroupStatistics>(), stats.byWeekday)
    }

    @Test
    fun `a single reading is its own max, mean and min`() {
        val stats = statistics(reading("2026-11-28T07:00", 131, 84, 66))

        val expected = GroupStatistics(
            count = 1,
            systolic = ValueStatistics(131, 131, 131),
            diastolic = ValueStatistics(84, 84, 84),
            pulse = ValueStatistics(66, 66, 66),
        )
        assertEquals(expected, stats.total)
        assertEquals(mapOf(TimeOfDay.MORNING to expected), stats.byTimeOfDay)
        assertEquals(mapOf(DayOfWeek.SATURDAY to expected), stats.byWeekday)
    }

    @Test
    fun `total covers max, mean and min of each value`() {
        val total = statistics(
            reading("2026-11-28T07:00", 140, 90, 60),
            reading("2026-11-27T07:00", 120, 70, 80),
            reading("2026-11-26T07:00", 130, 85, 70),
        ).total!!

        assertEquals(3, total.count)
        assertEquals(ValueStatistics(max = 140, mean = 130, min = 120), total.systolic)
        assertEquals(ValueStatistics(max = 90, mean = 82, min = 70), total.diastolic)
        assertEquals(ValueStatistics(max = 80, mean = 70, min = 60), total.pulse)
    }

    @Test
    fun `mean is rounded half up to a whole number`() {
        fun mean(vararg systolic: Int) =
            Statistics.of(systolic.map { reading("2026-11-28T07:00", systolic = it) }, berlin, TimesOfDay())
                .total!!.systolic.mean

        assertEquals(121, mean(120, 121))
        assertEquals(120, mean(120, 120, 121))
        assertEquals(121, mean(120, 121, 121))
        assertEquals(1, mean(0, 1))
        assertEquals(300, mean(299, 300))
    }

    @Test
    fun `readings are grouped by time of day, omitting empty ones`() {
        val morning = reading("2026-11-28T05:00", systolic = 110)
        val lateMorning = reading("2026-11-28T10:59", systolic = 130)
        val evening = reading("2026-11-28T17:00", systolic = 140)
        val stats = statistics(morning, lateMorning, evening)

        assertEquals(setOf(TimeOfDay.MORNING, TimeOfDay.EVENING), stats.byTimeOfDay.keys)
        assertEquals(ValueStatistics(130, 120, 110), stats.byTimeOfDay.getValue(TimeOfDay.MORNING).systolic)
        assertEquals(2, stats.byTimeOfDay.getValue(TimeOfDay.MORNING).count)
        assertEquals(ValueStatistics(140, 140, 140), stats.byTimeOfDay.getValue(TimeOfDay.EVENING).systolic)
    }

    @Test
    fun `night spans midnight and follows the stored boundaries`() {
        val beforeMidnight = reading("2026-11-27T23:30")
        val afterMidnight = reading("2026-11-28T04:59")
        val late = reading("2026-11-28T21:30")

        assertEquals(2, statistics(beforeMidnight, afterMidnight, late).byTimeOfDay.getValue(TimeOfDay.NIGHT).count)
        val earlyNight = TimesOfDay(night = LocalTime.of(21, 0))
        assertEquals(
            3,
            statistics(beforeMidnight, afterMidnight, late, timesOfDay = earlyNight)
                .byTimeOfDay.getValue(TimeOfDay.NIGHT).count,
        )
    }

    @Test
    fun `time of day is the local time in the zone`() {
        // 07:00 in Berlin is 01:00 in New York, which is night.
        val stats = statistics(reading("2026-11-28T07:00"), zone = ZoneId.of("America/New_York"))

        assertEquals(setOf(TimeOfDay.NIGHT), stats.byTimeOfDay.keys)
    }

    @Test
    fun `readings are grouped by their local weekday`() {
        val stats = statistics(
            reading("2026-11-23T00:00", systolic = 110), // Monday
            reading("2026-11-29T23:59", systolic = 150), // Sunday
            reading("2026-11-22T12:00", systolic = 130), // Sunday
        )

        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY), stats.byWeekday.keys)
        assertEquals(ValueStatistics(110, 110, 110), stats.byWeekday.getValue(DayOfWeek.MONDAY).systolic)
        assertEquals(ValueStatistics(150, 140, 130), stats.byWeekday.getValue(DayOfWeek.SUNDAY).systolic)
    }

    @Test
    fun `weekday depends on the zone, not on UTC`() {
        // Sunday 23:30 in Berlin is Sunday 22:30 UTC and Monday 07:30 in Tokyo.
        val reading = reading("2026-11-29T23:30")

        assertEquals(setOf(DayOfWeek.SUNDAY), statistics(reading).byWeekday.keys)
        assertEquals(setOf(DayOfWeek.SUNDAY), statistics(reading, zone = ZoneOffset.UTC).byWeekday.keys)
        assertEquals(setOf(DayOfWeek.MONDAY), statistics(reading, zone = ZoneId.of("Asia/Tokyo")).byWeekday.keys)
        // Monday 00:30 in Berlin is still Sunday in UTC.
        assertEquals(
            setOf(DayOfWeek.SUNDAY),
            statistics(reading("2026-11-30T00:30"), zone = ZoneOffset.UTC).byWeekday.keys,
        )
    }

    @Test
    fun `DST changes move no reading to another weekday`() {
        // Clocks go forward on Sunday 2026-03-29 and back on Sunday 2026-10-25 in Berlin.
        val springEarly = reading("2026-03-29T00:30")
        val springLate = reading("2026-03-29T23:30")
        val autumnRepeated = Instant.parse("2026-10-25T01:30:00Z") // 02:30 for the second time
        val autumnLate = reading("2026-10-25T23:59")
        val stats = Statistics.of(
            listOf(springEarly, springLate, reading("2026-10-25T00:00").copy(measuredAt = autumnRepeated), autumnLate),
            berlin,
            TimesOfDay(),
        )

        assertEquals(mapOf(DayOfWeek.SUNDAY to 4), stats.byWeekday.mapValues { it.value.count })
        assertEquals(4, stats.byTimeOfDay.getValue(TimeOfDay.NIGHT).count)
    }

    @Test
    fun `week starts on the given day`() {
        assertEquals(DayOfWeek.entries, weekFrom(DayOfWeek.MONDAY))
        assertEquals(
            listOf(
                DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY,
            ),
            weekFrom(DayOfWeek.SUNDAY),
        )
        assertEquals(DayOfWeek.FRIDAY, weekFrom(DayOfWeek.SATURDAY).last())
    }
}
