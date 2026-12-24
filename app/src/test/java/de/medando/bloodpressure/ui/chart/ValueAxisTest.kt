package de.medando.bloodpressure.ui.chart

import org.junit.Assert.assertEquals
import org.junit.Test

class ValueAxisTest {

    private fun ticks(min: Int, max: Int, maxTicks: Int = 6) = ValueAxis.covering(min, max, maxTicks).ticks

    @Test
    fun `ticks are round and cover the values`() {
        assertEquals(listOf(60, 80, 100, 120, 140, 160), ticks(62, 158))
        assertEquals(listOf(70, 75, 80, 85, 90, 95), ticks(72, 95))
        assertEquals(listOf(0, 50, 100, 150, 200, 250, 300), ticks(0, 300, 7))
    }

    @Test
    fun `step grows to keep within the tick limit`() {
        assertEquals(listOf(0, 100, 200, 300), ticks(0, 300, 4))
        assertEquals(listOf(100, 105, 110, 115, 120), ticks(101, 118))
    }

    @Test
    fun `a single value still spans an axis`() {
        assertEquals(listOf(120, 121), ticks(120, 120))
        assertEquals(listOf(0, 1), ticks(0, 0))
    }

    @Test
    fun `values on a tick need no extra tick`() {
        assertEquals(listOf(80, 100, 120), ticks(80, 120, 3))
    }

    @Test
    fun `fraction places values between start and end`() {
        val axis = ValueAxis(listOf(60, 80, 100))

        assertEquals(0f, axis.fraction(60))
        assertEquals(0.5f, axis.fraction(80))
        assertEquals(1f, axis.fraction(100))
    }
}
