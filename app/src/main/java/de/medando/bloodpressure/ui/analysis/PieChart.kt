package de.medando.bloodpressure.ui.analysis

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

internal data class PieSlice(val value: Int, val color: Color)

/**
 * A slice per value in proportion to the sum, clockwise from twelve o'clock, as large as fits centred into
 * [modifier]'s size. Zero values get none; draws nothing if all are zero.
 */
@Composable
internal fun PieChart(slices: List<PieSlice>, modifier: Modifier = Modifier) {
    val separatorColor = MaterialTheme.colorScheme.surface
    Canvas(modifier) {
        val sweeps = sweepAngles(slices.map { it.value })
        val diameter = min(size.width, size.height)
        val topLeft = Offset((size.width - diameter) / 2, (size.height - diameter) / 2)
        val drawn = slices.indices.filter { sweeps[it] > 0f }
        var start = START_ANGLE
        drawn.forEach { index ->
            drawArc(slices[index].color, start, sweeps[index], useCenter = true, topLeft, Size(diameter, diameter))
            start += sweeps[index]
        }
        // Neighbouring slices may share a color, as categories of similar severity do.
        if (drawn.size < 2) return@Canvas
        val radius = diameter / 2
        val center = topLeft + Offset(radius, radius)
        start = START_ANGLE
        drawn.forEach { index ->
            val radians = Math.toRadians(start.toDouble())
            val edge = center + Offset(cos(radians).toFloat(), sin(radians).toFloat()) * radius
            drawLine(separatorColor, center, edge, SEPARATOR_WIDTH.toPx())
            start += sweeps[index]
        }
    }
}

/** Degrees per value, adding up to 360; all zero without a positive value. */
internal fun sweepAngles(values: List<Int>): List<Float> {
    val sum = values.sum()
    return values.map { if (sum > 0) it * 360f / sum else 0f }
}

/** Twelve o'clock; angles grow clockwise. */
private const val START_ANGLE = -90f
private val SEPARATOR_WIDTH = 2.dp
