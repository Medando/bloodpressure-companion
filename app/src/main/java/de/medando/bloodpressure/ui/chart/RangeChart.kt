package de.medando.bloodpressure.ui.chart

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import de.medando.bloodpressure.common.ValueAxis
import de.medando.bloodpressure.domain.model.ValueStatistics

/** One value per category, `null` where the category has none. */
data class RangeSeries(val color: Color, val values: List<ValueStatistics?>)

/**
 * Per category, a bar from min to max with a dot at the mean for each series, side by side. Draws nothing
 * without values.
 */
@Composable
fun RangeChart(categories: List<String>, series: List<RangeSeries>, modifier: Modifier = Modifier) {
    val values = series.flatMap { it.values.filterNotNull() }
    val axis = remember(values) {
        if (values.isEmpty()) null else ValueAxis.covering(values.minOf { it.min }, values.maxOf { it.max })
    }
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val ringColor = MaterialTheme.colorScheme.surface
    Canvas(modifier) {
        if (axis == null || categories.isEmpty()) return@Canvas
        val gap = 8.dp.toPx()
        val tickLabels = axis.ticks.map { measurer.measure(it.toString(), labelStyle) }
        val plotLeft = tickLabels.maxOf { it.size.width } + gap
        val slot = (size.width - plotLeft) / categories.size
        val categoryLabels = categories.map {
            measurer.measure(
                it, labelStyle, overflow = TextOverflow.Ellipsis, maxLines = 1,
                constraints = Constraints(maxWidth = slot.toInt().coerceAtLeast(0)),
            )
        }
        val plotTop = tickLabels.first().size.height / 2f
        val plotBottom = size.height - categoryLabels.maxOf { it.size.height } - gap
        fun y(value: Int) = plotBottom - axis.fraction(value) * (plotBottom - plotTop)

        axis.ticks.zip(tickLabels).forEach { (tick, label) ->
            val tickY = y(tick)
            drawLine(gridColor, Offset(plotLeft, tickY), Offset(size.width, tickY), GRID_WIDTH.toPx())
            drawText(label, topLeft = Offset(plotLeft - gap - label.size.width, tickY - label.size.height / 2f))
        }
        val barWidth = minOf(BAR_WIDTH.toPx(), slot / (series.size * 2))
        val ringWidth = RING_WIDTH.toPx()
        categoryLabels.forEachIndexed { index, label ->
            val slotLeft = plotLeft + index * slot
            drawText(label, topLeft = Offset(slotLeft + (slot - label.size.width) / 2f, plotBottom + gap))
            series.forEachIndexed { position, s ->
                val value = s.values[index] ?: return@forEachIndexed
                val x = slotLeft + slot * (position + 1) / (series.size + 1)
                drawLine(
                    s.color.copy(alpha = RANGE_ALPHA), Offset(x, y(value.max)), Offset(x, y(value.min)),
                    barWidth, StrokeCap.Round,
                )
                drawCircle(ringColor, barWidth / 2 + ringWidth, Offset(x, y(value.mean)))
                drawCircle(s.color, barWidth / 2, Offset(x, y(value.mean)))
            }
        }
    }
}

/** How a legend shows a series' color, mirroring its mark. */
enum class LegendKey { DOT, LINE }

/** Names each series by its color. */
@Composable
fun ChartLegend(items: List<Pair<String, Color>>, modifier: Modifier = Modifier, key: LegendKey = LegendKey.DOT) {
    FlowRow(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items.forEach { (label, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (key) {
                    LegendKey.DOT -> Box(Modifier.size(12.dp).background(color, CircleShape))
                    LegendKey.LINE -> Box(Modifier.size(16.dp, 2.dp).background(color, CircleShape))
                }
                Text(
                    label,
                    modifier = Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private val GRID_WIDTH = 1.dp
private val BAR_WIDTH = 12.dp

/** Separates the mean dot from its own bar. */
private val RING_WIDTH = 2.dp

/** The bar stays behind its mean dot. */
private const val RANGE_ALPHA = 0.4f
