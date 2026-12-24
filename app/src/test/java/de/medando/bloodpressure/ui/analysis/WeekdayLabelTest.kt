package de.medando.bloodpressure.ui.analysis

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.util.Locale

class WeekdayLabelTest {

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

    @Test
    fun `short name is the locale's abbreviation with a capital first letter`() {
        assertEquals("Mon", DayOfWeek.MONDAY.shortName(Locale.US))
        assertEquals("So", DayOfWeek.SUNDAY.shortName(Locale.GERMANY).take(2))
        assertEquals("L", DayOfWeek.MONDAY.shortName(Locale.FRANCE).take(1))
    }
}
