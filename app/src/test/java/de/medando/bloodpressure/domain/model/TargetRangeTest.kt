package de.medando.bloodpressure.domain.model

import de.medando.bloodpressure.domain.model.ClassificationBasis.DIASTOLIC
import de.medando.bloodpressure.domain.model.ClassificationBasis.SYSTOLIC
import de.medando.bloodpressure.domain.model.Guideline.ACC_AHA_2017
import de.medando.bloodpressure.domain.model.Guideline.ESC_2024
import de.medando.bloodpressure.domain.model.Guideline.ESH_2023
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class TargetRangeTest {

    @Test
    fun `default is the upper normal bound of each guideline`() {
        assertEquals(TargetRange(119, 69), ESC_2024.defaultTargetRange)
        assertEquals(TargetRange(129, 84), ESH_2023.defaultTargetRange)
        assertEquals(TargetRange(119, 79), ACC_AHA_2017.defaultTargetRange)
    }

    @Test
    fun `default limits are the last normal values on each axis`() {
        val normal = mapOf(ESC_2024 to Category.NON_ELEVATED, ESH_2023 to Category.NORMAL, ACC_AHA_2017 to Category.NORMAL)
        Guideline.entries.forEach { guideline ->
            val range = guideline.defaultTargetRange
            val expected = normal.getValue(guideline)
            assertEquals(expected, guideline.categorize(range.maxSystolic, 0, SYSTOLIC))
            assertNotEquals(expected, guideline.categorize(range.maxSystolic + 1, 0, SYSTOLIC))
            assertEquals(expected, guideline.categorize(0, range.maxDiastolic, DIASTOLIC))
            assertNotEquals(expected, guideline.categorize(0, range.maxDiastolic + 1, DIASTOLIC))
        }
    }

    @Test
    fun `limits are inclusive`() {
        val range = TargetRange(135, 85)

        assertFalse(range.isExceededBy(135, 85))
        assertTrue(range.isExceededBy(136, 85))
        assertTrue(range.isExceededBy(135, 86))
        assertFalse(range.isExceededBy(80, 50))
    }

    @Test
    fun `reading is above target if either value exceeds its limit`() {
        fun reading(systolic: Int, diastolic: Int) =
            Reading(measuredAt = Instant.EPOCH, systolic = systolic, diastolic = diastolic, pulse = 60)
        val range = TargetRange(119, 69)

        assertFalse(reading(119, 69).isAboveTarget(range))
        assertTrue(reading(120, 60).isAboveTarget(range))
        assertTrue(reading(110, 70).isAboveTarget(range))
    }

    @Test
    fun `effective range is the user's, else the guideline's default`() {
        assertEquals(TargetRange(119, 69), Settings().effectiveTargetRange)
        assertEquals(TargetRange(129, 84), Settings(guideline = ESH_2023).effectiveTargetRange)
        assertEquals(TargetRange(140, 90), Settings(guideline = ESH_2023, targetRange = TargetRange(140, 90)).effectiveTargetRange)
    }

    @Test
    fun `valid limits start at the low thresholds, diastolic below systolic`() {
        assertTrue(TargetRange(90, 60).isValid)
        assertTrue(TargetRange(300, 299).isValid)
        assertFalse(TargetRange(89, 60).isValid)
        assertFalse(TargetRange(120, 59).isValid)
        assertFalse(TargetRange(301, 80).isValid)
        assertFalse(TargetRange(120, 120).isValid)
        assertTrue(TargetRange(120, 119).isValid)
    }

    @Test
    fun `every guideline default is valid`() {
        Guideline.entries.forEach { assertTrue(it.name, it.defaultTargetRange.isValid) }
    }
}
