package de.medando.bloodpressure.domain.model

import de.medando.bloodpressure.domain.model.TimeOfDay.AFTERNOON
import de.medando.bloodpressure.domain.model.TimeOfDay.EVENING
import de.medando.bloodpressure.domain.model.TimeOfDay.MORNING
import de.medando.bloodpressure.domain.model.TimeOfDay.NIGHT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class TimesOfDayTest {

    private fun time(text: String) = LocalTime.parse(text)

    @Test
    fun `defaults start at 5, 11, 17 and 23 o'clock`() {
        val defaults = TimesOfDay()
        assertEquals(
            listOf("05:00", "11:00", "17:00", "23:00").map(::time),
            TimeOfDay.entries.map(defaults::start),
        )
        assertTrue(defaults.isValid)
    }

    @Test
    fun `withStart changes only the given time of day`() {
        TimeOfDay.entries.forEach { timeOfDay ->
            val changed = TimesOfDay().withStart(timeOfDay, time("12:34"))
            TimeOfDay.entries.forEach {
                val expected = if (it == timeOfDay) time("12:34") else TimesOfDay().start(it)
                assertEquals("$timeOfDay/$it", expected, changed.start(it))
            }
        }
    }

    @Test
    fun `each time of day starts inclusively and ends exclusively at the next start`() {
        val defaults = TimesOfDay()
        mapOf(
            "05:00" to MORNING, "10:59" to MORNING,
            "11:00" to AFTERNOON, "16:59" to AFTERNOON,
            "17:00" to EVENING, "22:59" to EVENING,
            "23:00" to NIGHT, "23:59" to NIGHT, "00:00" to NIGHT, "04:59" to NIGHT,
        ).forEach { (text, expected) -> assertEquals(text, expected, defaults.timeOfDayAt(time(text))) }
    }

    @Test
    fun `night starting after midnight runs until morning`() {
        val timesOfDay = TimesOfDay(night = time("00:30"))
        mapOf(
            "23:59" to EVENING, "00:00" to EVENING, "00:29" to EVENING,
            "00:30" to NIGHT, "04:59" to NIGHT, "05:00" to MORNING,
        ).forEach { (text, expected) -> assertEquals(text, expected, timesOfDay.timeOfDayAt(time(text))) }
    }

    @Test
    fun `morning starting before midnight runs from then`() {
        val timesOfDay = TimesOfDay(
            morning = time("23:30"),
            afternoon = time("06:00"),
            evening = time("12:00"),
            night = time("18:00"),
        )
        assertTrue(timesOfDay.isValid)
        mapOf(
            "23:29" to NIGHT, "23:30" to MORNING, "00:00" to MORNING,
            "05:59" to MORNING, "06:00" to AFTERNOON, "18:00" to NIGHT,
        ).forEach { (text, expected) -> assertEquals(text, expected, timesOfDay.timeOfDayAt(time(text))) }
    }

    @Test
    fun `minutes count`() {
        val timesOfDay = TimesOfDay(morning = time("06:15"))
        assertEquals(NIGHT, timesOfDay.timeOfDayAt(time("06:14")))
        assertEquals(MORNING, timesOfDay.timeOfDayAt(time("06:15")))
    }

    @Test
    fun `starts keeping the order around the clock are valid`() {
        listOf(
            TimesOfDay(night = time("00:00")),
            TimesOfDay(night = time("04:59")),
            TimesOfDay(morning = time("00:00")),
            TimesOfDay(morning = time("23:30"), night = time("23:29")),
            TimesOfDay(morning = time("10:59")),
            TimesOfDay(evening = time("11:01")),
        ).forEach { assertTrue(it.toString(), it.isValid) }
    }

    @Test
    fun `equal or out-of-order starts are invalid`() {
        listOf(
            TimesOfDay(morning = time("11:00")),
            TimesOfDay(night = time("05:00")),
            TimesOfDay(evening = time("23:00")),
            TimesOfDay(morning = time("12:00")),
            TimesOfDay(afternoon = time("04:00")),
            TimesOfDay(evening = time("10:00")),
            TimesOfDay(night = time("16:00")),
            TimesOfDay(time("05:00"), time("05:00"), time("05:00"), time("05:00")),
            TimesOfDay(time("05:00"), time("17:00"), time("11:00"), time("23:00")),
        ).forEach { assertFalse(it.toString(), it.isValid) }
    }
}
