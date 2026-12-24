package de.medando.bloodpressure.ui.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class TimeAxisTest {

    private val zone = ZoneId.of("Europe/Berlin")
    private fun at(local: String): Instant = LocalDateTime.parse(local).atZone(zone).toInstant()
    private fun axis(first: String, last: String, maxTicks: Int, firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY) =
        TimeAxis.covering(at(first), at(last), zone, firstDayOfWeek, maxTicks)
    private fun TimeAxis.localTicks() = ticks.map { it.toLocalDateTime().toString() }

    @Test
    fun `a day gets round hours`() {
        val axis = axis("2026-11-28T07:10", "2026-11-28T21:30", maxTicks = 6)

        assertEquals(TimeStep.HOURS_3, axis.step)
        assertEquals(listOf("2026-11-28T09:00", "2026-11-28T12:00", "2026-11-28T15:00", "2026-11-28T18:00", "2026-11-28T21:00"), axis.localTicks())
        assertEquals(TimeLabel.TIME, axis.labelOf(axis.ticks.first()))
    }

    @Test
    fun `hourly ticks at midnight are labelled with the date`() {
        val axis = axis("2026-11-27T19:00", "2026-11-29T07:00", maxTicks = 4)

        assertEquals(TimeStep.HOURS_12, axis.step)
        assertEquals(TimeLabel.DAY, axis.labelOf(axis.ticks.first { it.hour == 0 }))
        assertEquals(TimeLabel.TIME, axis.labelOf(axis.ticks.first { it.hour == 12 }))
    }

    @Test
    fun `weeks and months get days`() {
        val week = axis("2026-11-22T07:00", "2026-11-28T21:30", maxTicks = 7)
        assertEquals(TimeStep.DAY, week.step)
        assertEquals(6, week.ticks.size)
        assertEquals(TimeLabel.DAY, week.labelOf(week.ticks.first()))

        val month = axis("2026-10-30T07:00", "2026-11-28T21:30", maxTicks = 5)
        assertEquals(TimeStep.WEEK, month.step)
        month.ticks.zipWithNext().forEach { (a, b) -> assertEquals(7, Duration.between(a, b).toDays()) }
    }

    @Test
    fun `weekly ticks fall on the first day of week`() {
        val monday = axis("2026-10-30T07:00", "2026-11-28T21:30", maxTicks = 5)
        assertEquals(listOf("2026-11-02T00:00", "2026-11-09T00:00", "2026-11-16T00:00", "2026-11-23T00:00"), monday.localTicks())

        val sunday = axis("2026-10-30T07:00", "2026-11-28T21:30", maxTicks = 5, firstDayOfWeek = DayOfWeek.SUNDAY)
        assertEquals(TimeStep.WEEK, sunday.step)
        assertEquals(listOf("2026-11-01T00:00", "2026-11-08T00:00", "2026-11-15T00:00", "2026-11-22T00:00"), sunday.localTicks())
    }

    @Test
    fun `two-weekly ticks fall on the first day of week, two weeks apart`() {
        val axis = axis("2026-09-01T07:00", "2026-11-28T21:30", maxTicks = 7)

        assertEquals(TimeStep.WEEKS_2, axis.step)
        assertTrue(axis.ticks.all { it.dayOfWeek == DayOfWeek.MONDAY })
        axis.ticks.zipWithNext().forEach { (a, b) -> assertEquals(14, Duration.between(a, b).toDays()) }
    }

    @Test
    fun `years get months and long spans get years`() {
        val year = axis("2025-11-29T07:00", "2026-11-28T21:30", maxTicks = 5)
        assertEquals(TimeStep.MONTHS_3, year.step)
        assertEquals(listOf("2026-01-01T00:00", "2026-04-01T00:00", "2026-07-01T00:00", "2026-10-01T00:00"), year.localTicks())
        assertEquals(TimeLabel.MONTH, year.labelOf(year.ticks.first()))

        val decade = axis("2016-03-01T07:00", "2026-11-28T21:30", maxTicks = 6)
        assertEquals(TimeStep.YEARS_2, decade.step)
        assertEquals(TimeLabel.YEAR, decade.labelOf(decade.ticks.first()))
    }

    @Test
    fun `ticks stay within the limit and the span`() {
        listOf(1, 2, 3, 5, 8, 12).forEach { maxTicks ->
            val axis = axis("2024-02-13T06:45", "2026-11-28T21:30", maxTicks)
            assertTrue(axis.ticks.size in 1..maxTicks)
            assertTrue(axis.ticks.all { !it.toInstant().isBefore(axis.start) && !it.toInstant().isAfter(axis.end) })
        }
    }

    @Test
    fun `fewer ticks allowed means a coarser step`() {
        val fine = axis("2026-11-01T07:00", "2026-11-28T21:30", maxTicks = 10)
        val coarse = axis("2026-11-01T07:00", "2026-11-28T21:30", maxTicks = 3)

        assertTrue(fine.step < coarse.step)
    }

    @Test
    fun `short spans widen to an hour around their middle`() {
        val axis = axis("2026-11-28T07:00", "2026-11-28T07:10", maxTicks = 6)

        assertEquals(at("2026-11-28T06:35"), axis.start)
        assertEquals(at("2026-11-28T07:35"), axis.end)
        assertEquals(listOf("2026-11-28T07:00"), axis.localTicks())
        assertEquals(0.5f, axis.fraction(at("2026-11-28T07:05")))
    }

    @Test
    fun `readings at the same time still span an axis`() {
        val axis = axis("2026-11-28T07:00", "2026-11-28T07:00", maxTicks = 6)

        assertEquals(TimeAxis.MIN_SPAN, Duration.between(axis.start, axis.end))
        assertEquals(0.5f, axis.fraction(at("2026-11-28T07:00")))
    }

    @Test
    fun `time is proportional, so gaps between readings keep their length`() {
        val axis = axis("2026-11-01T00:00", "2026-11-11T00:00", maxTicks = 6)

        assertEquals(0f, axis.fraction(at("2026-11-01T00:00")))
        assertEquals(0.1f, axis.fraction(at("2026-11-02T00:00")), 0.0001f)
        assertEquals(0.9f, axis.fraction(at("2026-11-10T00:00")), 0.0001f)
        assertEquals(1f, axis.fraction(at("2026-11-11T00:00")))
    }

    @Test
    fun `hourly ticks follow local time across DST`() {
        // Clocks go back from 03:00 to 02:00 on 2026-10-25 in Berlin.
        val axis = axis("2026-10-24T22:30", "2026-10-25T05:30", maxTicks = 4)

        assertEquals(TimeStep.HOURS_2, axis.step)
        assertEquals(listOf("2026-10-25T00:00", "2026-10-25T02:00", "2026-10-25T04:00"), axis.localTicks())
    }

    @Test
    fun `a local time skipped by DST moves forward without duplicating the next tick`() {
        // Clocks go forward from 02:00 to 03:00 on 2026-03-29 in Berlin.
        val axis = axis("2026-03-29T00:30", "2026-03-29T04:30", maxTicks = 6)

        assertEquals(TimeStep.HOUR, axis.step)
        assertEquals(listOf("2026-03-29T01:00", "2026-03-29T03:00", "2026-03-29T04:00"), axis.localTicks())
    }
}
