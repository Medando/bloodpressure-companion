package de.medando.bloodpressure.ui.analysis

import org.junit.Assert.assertEquals
import org.junit.Test

class PieChartTest {

    @Test
    fun `sweeps are proportional and add up to a full circle`() {
        assertEquals(listOf(90f, 0f, 270f), sweepAngles(listOf(1, 0, 3)))
        assertEquals(listOf(360f), sweepAngles(listOf(5)))
        assertEquals(360f, sweepAngles(listOf(1, 1, 1)).sum(), 0.001f)
    }

    @Test
    fun `nothing is swept without a positive value`() {
        assertEquals(listOf(0f, 0f), sweepAngles(listOf(0, 0)))
        assertEquals(emptyList<Float>(), sweepAngles(emptyList()))
    }
}
