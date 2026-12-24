package de.medando.bloodpressure.ui.analysis

import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.TargetRange
import de.medando.bloodpressure.domain.model.defaultTargetRange
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class ChartValuesTest {

    private fun reading(systolic: Int, diastolic: Int, pulse: Int) =
        Reading(measuredAt = Instant.EPOCH, systolic = systolic, diastolic = diastolic, pulse = pulse)

    @Test
    fun `maxima are taken per value, not from one reading`() {
        val readings = listOf(reading(151, 81, 61), reading(131, 91, 58), reading(128, 79, 88))

        assertEquals(listOf(151, 91, 88), periodMaxima(readings))
    }

    @Test
    fun `bands rise from the low thresholds to the target limits`() {
        assertEquals(listOf(90..135, 60..85), TargetRange(135, 85).bands())
    }

    @Test
    fun `bands of the guideline default`() {
        assertEquals(listOf(90..119, 60..69), Guideline.ESC_2024.defaultTargetRange.bands())
        assertEquals(listOf(90..129, 60..84), Guideline.ESH_2023.defaultTargetRange.bands())
    }
}
