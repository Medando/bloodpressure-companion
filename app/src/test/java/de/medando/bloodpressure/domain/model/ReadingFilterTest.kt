package de.medando.bloodpressure.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

class ReadingFilterTest {

    private val berlin = ZoneId.of("Europe/Berlin")

    private fun date(text: String) = LocalDate.parse(text)
    private fun range(first: String, last: String) = DateRange(date(first), date(last))
    private fun reading(at: Instant) = Reading(measuredAt = at, systolic = 120, diastolic = 80, pulse = 70)
    private fun readingAt(local: String, zone: ZoneId = berlin) =
        reading(LocalDateTime.parse(local).atZone(zone).toInstant())

    private fun ReadingFilter.matches(
        reading: Reading,
        today: String,
        zone: ZoneId = berlin,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
        timesOfDay: TimesOfDay = TimesOfDay(),
    ) = matcher(date(today), zone, firstDayOfWeek, timesOfDay)(reading)

    @Test
    fun `date range includes both ends`() {
        val range = range("2026-11-02", "2026-11-08")
        assertTrue(date("2026-11-02") in range)
        assertTrue(date("2026-11-08") in range)
        assertFalse(date("2026-11-01") in range)
        assertFalse(date("2026-11-09") in range)
    }

    @Test
    fun `periods on an ordinary day`() {
        // Saturday
        val today = date("2026-11-28")
        mapOf(
            Period.TODAY to range("2026-11-28", "2026-11-28"),
            Period.CURRENT_WEEK to range("2026-11-23", "2026-11-29"),
            Period.LAST_7_DAYS to range("2026-11-22", "2026-11-28"),
            Period.CURRENT_MONTH to range("2026-11-01", "2026-11-30"),
            Period.LAST_30_DAYS to range("2026-10-30", "2026-11-28"),
            Period.CURRENT_YEAR to range("2026-01-01", "2026-12-31"),
            Period.LAST_365_DAYS to range("2025-11-29", "2026-11-28"),
        ).forEach { (period, expected) -> assertEquals("$period", expected, period.dates(today, DayOfWeek.MONDAY)) }
        assertNull(Period.ALL.dates(today, DayOfWeek.MONDAY))
    }

    @Test
    fun `current week starts on the first day of week`() {
        val saturday = date("2026-11-28")
        assertEquals(range("2026-11-23", "2026-11-29"), Period.CURRENT_WEEK.dates(saturday, DayOfWeek.MONDAY))
        assertEquals(range("2026-11-22", "2026-11-28"), Period.CURRENT_WEEK.dates(saturday, DayOfWeek.SUNDAY))
        assertEquals(range("2026-11-28", "2026-12-04"), Period.CURRENT_WEEK.dates(saturday, DayOfWeek.SATURDAY))
        // On the last day of the week
        assertEquals(range("2026-11-21", "2026-11-27"), Period.CURRENT_WEEK.dates(date("2026-11-27"), DayOfWeek.SATURDAY))
    }

    @Test
    fun `current week spans month and year boundaries`() {
        // Thursday
        assertEquals(range("2026-12-28", "2027-01-03"), Period.CURRENT_WEEK.dates(date("2026-12-31"), DayOfWeek.MONDAY))
        assertEquals(range("2026-12-27", "2027-01-02"), Period.CURRENT_WEEK.dates(date("2027-01-01"), DayOfWeek.SUNDAY))
    }

    @Test
    fun `current month and year at their first and last day`() {
        listOf("2026-02-01", "2026-02-28").forEach {
            assertEquals(range("2026-02-01", "2026-02-28"), Period.CURRENT_MONTH.dates(date(it), DayOfWeek.MONDAY))
        }
        assertEquals(range("2028-02-01", "2028-02-29"), Period.CURRENT_MONTH.dates(date("2028-02-29"), DayOfWeek.MONDAY))
        listOf("2028-01-01", "2028-12-31").forEach {
            assertEquals(range("2028-01-01", "2028-12-31"), Period.CURRENT_YEAR.dates(date(it), DayOfWeek.MONDAY))
        }
    }

    @Test
    fun `last days end today and cross month, year and leap days`() {
        val newYear = date("2027-01-01")
        assertEquals(range("2026-12-26", "2027-01-01"), Period.LAST_7_DAYS.dates(newYear, DayOfWeek.MONDAY))
        assertEquals(range("2026-12-03", "2027-01-01"), Period.LAST_30_DAYS.dates(newYear, DayOfWeek.MONDAY))
        assertEquals(range("2026-01-02", "2027-01-01"), Period.LAST_365_DAYS.dates(newYear, DayOfWeek.MONDAY))
        assertEquals(range("2028-02-25", "2028-03-02"), Period.LAST_7_DAYS.dates(date("2028-03-02"), DayOfWeek.MONDAY))
        // The leap day counts as one of the 365.
        assertEquals(range("2027-03-03", "2028-03-01"), Period.LAST_365_DAYS.dates(date("2028-03-01"), DayOfWeek.MONDAY))
    }

    @Test
    fun `period bounds are local midnights`() {
        val filter = ReadingFilter(Period.TODAY)
        assertFalse(filter.matches(readingAt("2026-11-27T23:59:59"), today = "2026-11-28"))
        assertTrue(filter.matches(readingAt("2026-11-28T00:00"), today = "2026-11-28"))
        assertTrue(filter.matches(readingAt("2026-11-28T23:59:59"), today = "2026-11-28"))
        assertFalse(filter.matches(readingAt("2026-11-29T00:00"), today = "2026-11-28"))
    }

    @Test
    fun `readings are placed by their date in the given zone`() {
        // 23:30 UTC is already the next day in Berlin.
        val reading = reading(Instant.parse("2026-11-27T23:30:00Z"))
        assertTrue(ReadingFilter(Period.TODAY).matches(reading, today = "2026-11-28", zone = berlin))
        assertFalse(ReadingFilter(Period.TODAY).matches(reading, today = "2026-11-28", zone = ZoneOffset.UTC))
    }

    @Test
    fun `current week, month and year include later days in them, last days don't`() {
        val tomorrow = readingAt("2026-11-29T08:00")
        listOf(Period.CURRENT_WEEK, Period.CURRENT_MONTH, Period.CURRENT_YEAR, Period.ALL).forEach {
            assertTrue("$it", ReadingFilter(it).matches(tomorrow, today = "2026-11-28"))
        }
        listOf(Period.TODAY, Period.LAST_7_DAYS, Period.LAST_30_DAYS, Period.LAST_365_DAYS).forEach {
            assertFalse("$it", ReadingFilter(it).matches(tomorrow, today = "2026-11-28"))
        }
    }

    @Test
    fun `days shortened by DST are covered completely`() {
        // Berlin springs forward on 2026-03-29 from 02:00 to 03:00: a 23-hour day.
        val filter = ReadingFilter(Period.TODAY)
        assertTrue(filter.matches(readingAt("2026-03-29T00:00"), today = "2026-03-29"))
        assertTrue(filter.matches(readingAt("2026-03-29T03:00"), today = "2026-03-29"))
        assertTrue(filter.matches(readingAt("2026-03-29T23:59"), today = "2026-03-29"))
        assertFalse(filter.matches(readingAt("2026-03-30T00:00"), today = "2026-03-29"))
        // Seven days across the change are 167 hours; the first one starts at midnight all the same.
        val week = ReadingFilter(Period.LAST_7_DAYS)
        assertTrue(week.matches(readingAt("2026-03-27T00:00"), today = "2026-04-02"))
        assertFalse(week.matches(readingAt("2026-03-26T23:59"), today = "2026-04-02"))
    }

    @Test
    fun `days lengthened by DST are covered completely`() {
        // Berlin falls back on 2026-10-25 from 03:00 to 02:00: 02:30 happens twice in a 25-hour day.
        val filter = ReadingFilter(Period.TODAY, TimeOfDay.NIGHT)
        val first = reading(Instant.parse("2026-10-25T00:30:00Z"))
        val second = reading(Instant.parse("2026-10-25T01:30:00Z"))
        listOf(first, second).forEach { assertTrue(filter.matches(it, today = "2026-10-25")) }
        assertTrue(ReadingFilter(Period.TODAY).matches(readingAt("2026-10-25T23:59"), today = "2026-10-25"))
        assertFalse(ReadingFilter(Period.TODAY).matches(readingAt("2026-10-24T23:59"), today = "2026-10-25"))
    }

    @Test
    fun `a day whose midnight is skipped by DST starts at its first hour`() {
        // São Paulo sprang forward on 2018-11-04 from 00:00 to 01:00.
        val saoPaulo = ZoneId.of("America/Sao_Paulo")
        val firstInstant = reading(Instant.parse("2018-11-04T03:00:00Z"))
        val lastBefore = reading(Instant.parse("2018-11-04T02:59:59Z"))
        val filter = ReadingFilter(Period.TODAY)
        assertTrue(filter.matches(firstInstant, today = "2018-11-04", zone = saoPaulo))
        assertFalse(filter.matches(lastBefore, today = "2018-11-04", zone = saoPaulo))
    }

    @Test
    fun `time of day filters by the local time`() {
        mapOf(
            "05:00" to TimeOfDay.MORNING,
            "10:59" to TimeOfDay.MORNING,
            "11:00" to TimeOfDay.AFTERNOON,
            "17:00" to TimeOfDay.EVENING,
            "23:00" to TimeOfDay.NIGHT,
            "04:59" to TimeOfDay.NIGHT,
        ).forEach { (time, timeOfDay) ->
            val reading = readingAt("2026-11-28T$time")
            TimeOfDay.entries.forEach {
                assertEquals("$time/$it", it == timeOfDay, ReadingFilter(Period.ALL, it).matches(reading, "2026-11-28"))
            }
            assertTrue(time, ReadingFilter(Period.ALL, null).matches(reading, "2026-11-28"))
        }
    }

    @Test
    fun `night crossing midnight counts towards the day each reading is on`() {
        val night = ReadingFilter(Period.TODAY, TimeOfDay.NIGHT)
        assertFalse(night.matches(readingAt("2026-11-27T23:30"), today = "2026-11-28"))
        assertTrue(night.matches(readingAt("2026-11-28T00:30"), today = "2026-11-28"))
        assertTrue(night.matches(readingAt("2026-11-28T23:30"), today = "2026-11-28"))
        assertFalse(night.matches(readingAt("2026-11-28T05:00"), today = "2026-11-28"))
    }

    @Test
    fun `time of day follows custom boundaries`() {
        val lateNight = TimesOfDay(night = LocalTime.of(0, 30))
        val evening = ReadingFilter(Period.ALL, TimeOfDay.EVENING)
        assertTrue(evening.matches(readingAt("2026-11-28T00:15"), "2026-11-28", timesOfDay = lateNight))
        assertFalse(evening.matches(readingAt("2026-11-28T00:15"), "2026-11-28"))
        // Morning starting before midnight
        val early = TimesOfDay(
            morning = LocalTime.of(23, 30),
            afternoon = LocalTime.of(6, 0),
            evening = LocalTime.of(12, 0),
            night = LocalTime.of(18, 0),
        )
        val morning = ReadingFilter(Period.TODAY, TimeOfDay.MORNING)
        assertTrue(morning.matches(readingAt("2026-11-28T23:45"), "2026-11-28", timesOfDay = early))
        assertTrue(morning.matches(readingAt("2026-11-28T05:59"), "2026-11-28", timesOfDay = early))
        assertFalse(morning.matches(readingAt("2026-11-28T06:00"), "2026-11-28", timesOfDay = early))
    }

    @Test
    fun `period and time of day combine`() {
        val filter = ReadingFilter(Period.LAST_7_DAYS, TimeOfDay.MORNING)
        assertTrue(filter.matches(readingAt("2026-11-22T07:00"), "2026-11-28"))
        assertFalse(filter.matches(readingAt("2026-11-21T07:00"), "2026-11-28"))
        assertFalse(filter.matches(readingAt("2026-11-22T12:00"), "2026-11-28"))
    }

    @Test
    fun `defaults are the last 30 days at any time of day`() {
        assertEquals(ReadingFilter(Period.LAST_30_DAYS, null), ReadingFilter())
        assertEquals(AnalysisTab.CHART, AnalysisSelection().tab)
    }

    @Test
    fun `custom period covers its days, whatever today is`() {
        val filter = ReadingFilter(timeOfDay = TimeOfDay.MORNING).withCustom(range("2026-11-02", "2026-11-08"))
        assertEquals(Period.CUSTOM, filter.period)
        assertEquals(range("2026-11-02", "2026-11-08"), filter.dates(date("2026-12-25"), DayOfWeek.MONDAY))
        assertTrue(filter.matches(readingAt("2026-11-02T07:00"), "2026-12-25"))
        assertTrue(filter.matches(readingAt("2026-11-08T07:00"), "2026-12-25"))
        assertFalse(filter.matches(readingAt("2026-11-09T07:00"), "2026-12-25"))
        assertFalse(filter.matches(readingAt("2026-11-08T12:00"), "2026-12-25"))
    }

    @Test
    fun `custom days are ignored while another period is selected`() {
        val filter = ReadingFilter(Period.TODAY, custom = range("2026-11-02", "2026-11-08"))
        assertEquals(range("2026-11-28", "2026-11-28"), filter.dates(date("2026-11-28"), DayOfWeek.MONDAY))
        assertFalse(filter.matches(readingAt("2026-11-02T07:00"), "2026-11-28"))
    }
}
