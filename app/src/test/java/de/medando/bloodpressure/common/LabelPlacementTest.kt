package de.medando.bloodpressure.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelPlacementTest {

    @Test
    fun `labels are centred, but kept within the canvas`() {
        assertEquals(listOf(0f, 40f, 80f), labelLefts(listOf(5f, 50f, 98f), listOf(20f, 20f, 20f), 100f))
        // Wider than the canvas: starts at its left edge.
        assertEquals(listOf(0f), labelLefts(listOf(50f), listOf(120f), 100f))
    }

    @Test
    fun `labels fit only with the gap between neighbours`() {
        assertTrue(labelsFit(listOf(0f, 28f), listOf(20f, 20f), gap = 8f))
        assertFalse(labelsFit(listOf(0f, 27f), listOf(20f, 20f), gap = 8f))
        assertTrue(labelsFit(listOf(0f), listOf(20f), gap = 8f))
    }

    @Test
    fun `a label pushed in from the edge can collide with its neighbour`() {
        val widths = listOf(40f, 40f)
        val centers = listOf(50f, 95f)

        // Unclamped, the centres are 45 apart, enough for two 40-wide labels and a gap of 4.
        assertTrue(centers[1] - centers[0] >= 40f + 4f)
        assertFalse(labelsFit(labelLefts(centers, widths, 100f), widths, gap = 4f))
    }
}
