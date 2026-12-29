package de.medando.bloodpressure.ui.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimeChartTest {

    private val positions = listOf(10f, 20f, 100f)

    @Test
    fun `picks the position nearest to the tap`() {
        assertEquals(0, nearestIndex(positions, 12f))
        assertEquals(1, nearestIndex(positions, 50f))
        assertEquals(2, nearestIndex(positions, 61f))
    }

    @Test
    fun `taps beyond either end pick the outermost`() {
        assertEquals(0, nearestIndex(positions, -40f))
        assertEquals(2, nearestIndex(positions, 400f))
    }

    @Test
    fun `equally near picks the first`() {
        assertEquals(0, nearestIndex(positions, 15f))
        assertEquals(0, nearestIndex(listOf(30f, 30f), 30f))
    }

    @Test
    fun `nothing without positions`() {
        assertNull(nearestIndex(emptyList(), 0f))
        assertNull(nextSelection(emptyList(), 0f, null, reach = 0f))
    }

    @Test
    fun `a tap selects the nearest, another one elsewhere moves the selection`() {
        assertEquals(1, nextSelection(positions, 22f, null, reach = 0f))
        assertEquals(2, nextSelection(positions, 90f, 1, reach = 0f))
    }

    @Test
    fun `tapping the selected one again clears it`() {
        assertNull(nextSelection(positions, 22f, 1, reach = 0f))
    }

    @Test
    fun `positions at the same time are selected in turn, then cleared`() {
        val sameTime = listOf(10f, 50f, 50f, 50f, 90f)

        assertEquals(1, nextSelection(sameTime, 52f, null, reach = 0f))
        assertEquals(2, nextSelection(sameTime, 52f, 1, reach = 0f))
        assertEquals(3, nextSelection(sameTime, 52f, 2, reach = 0f))
        assertNull(nextSelection(sameTime, 52f, 3, reach = 0f))
        // A selection elsewhere starts again at the first.
        assertEquals(1, nextSelection(sameTime, 52f, 4, reach = 0f))
    }

    @Test
    fun `a tap anywhere on a cluster of close positions cycles through all of it, then clears`() {
        // E.g. readings minutes apart over a month: fractions of a pixel apart.
        val cluster = listOf(10f, 50f, 50.04f, 50.08f, 90f)

        assertEquals(1, nextSelection(cluster, 50.06f, null, reach = 8f))
        assertEquals(2, nextSelection(cluster, 50.06f, 1, reach = 8f))
        assertEquals(3, nextSelection(cluster, 50.06f, 2, reach = 8f))
        assertNull(nextSelection(cluster, 50.06f, 3, reach = 8f))
        // From a selection outside the cluster, it starts again at its first.
        assertEquals(1, nextSelection(cluster, 50.06f, 4, reach = 8f))
        // Positions further apart than the reach stay apart.
        assertEquals(4, nextSelection(cluster, 88f, null, reach = 8f))
    }
}
