package de.medando.bloodpressure.ui.chart

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** One value per time of the chart. */
data class TimeSeries(val color: Color, val values: List<Int>)

/** A shaded range of values, e.g. a target range. */
data class ValueBand(val color: Color, val from: Int, val to: Int)

/** A dashed line across the chart, e.g. a maximum. */
data class ValueLine(val color: Color, val value: Int)

/**
 * Lines over [times] (ascending, at least one), placed proportionally to time in [zone]; weekly ticks fall on
 * [firstDayOfWeek], times are labelled in 24 or 12 hours by [is24Hour]. Tapping selects the index of the time nearest to the tap, see [nextSelection].
 */
@Composable
fun TimeChart(
    times: List<Instant>,
    series: List<TimeSeries>,
    zone: ZoneId,
    firstDayOfWeek: DayOfWeek,
    is24Hour: Boolean,
    modifier: Modifier = Modifier,
    bands: List<ValueBand> = emptyList(),
    lines: List<ValueLine> = emptyList(),
    selected: Int? = null,
    onSelect: (Int?) -> Unit = {},
) {
    val valueAxis = remember(series, bands, lines) {
        val values = series.flatMap { it.values } + bands.flatMap { listOf(it.from, it.to) } + lines.map { it.value }
        ValueAxis.covering(values.min(), values.max(), maxTicks = 8)
    }
    val locale = LocalConfiguration.current.locales[0]
    val formatTick = remember(locale, zone, is24Hour) { timeLabelFormatter(locale, zone, is24Hour) }
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val crosshairColor = MaterialTheme.colorScheme.outline
    val ringColor = MaterialTheme.colorScheme.surface
    // Measuring labels and fitting ticks is too costly for every frame and tap.
    val layoutCache = remember(times, zone, firstDayOfWeek, valueAxis, measurer, labelStyle, formatTick) {
        LayoutCache()
    }
    val layout: Density.(Size) -> TimeChartLayout = { size ->
        layoutCache.get(size, this) {
            timeChartLayout(size, times, zone, firstDayOfWeek, valueAxis, measurer, labelStyle, formatTick)
        }
    }
    val currentLayout by rememberUpdatedState(layout)
    val currentTimes by rememberUpdatedState(times)
    val currentSelected by rememberUpdatedState(selected)
    val currentOnSelect by rememberUpdatedState(onSelect)
    Canvas(
        modifier.pointerInput(Unit) {
            detectTapGestures { tap ->
                val chart = currentLayout(this@pointerInput, size.toSize())
                val positions = currentTimes.map(chart::x)
                currentOnSelect(nextSelection(positions, tap.x, currentSelected, viewConfiguration.touchSlop))
            }
        },
    ) {
        val chart = layout(this, size)
        val gap = GAP.toPx()
        val plotWidth = chart.plotRight - chart.plotLeft

        clipRect(chart.plotLeft, chart.plotTop, chart.plotRight, chart.plotBottom) {
            bands.forEach { band ->
                val top = chart.y(band.to)
                drawRect(band.color.copy(alpha = BAND_ALPHA), Offset(chart.plotLeft, top), Size(plotWidth, chart.y(band.from) - top))
            }
        }
        valueAxis.ticks.zip(chart.valueLabels).forEach { (tick, label) ->
            val y = chart.y(tick)
            drawLine(gridColor, Offset(chart.plotLeft, y), Offset(chart.plotRight, y), GRID_WIDTH.toPx())
            drawText(label, topLeft = Offset(chart.plotLeft - chart.inset - gap - label.size.width, y - label.size.height / 2f))
        }
        chart.timeAxis.ticks.forEachIndexed { index, tick ->
            val x = chart.x(tick.toInstant())
            drawLine(gridColor, Offset(x, chart.plotTop), Offset(x, chart.plotBottom), GRID_WIDTH.toPx())
            drawText(chart.timeLabels[index], topLeft = Offset(chart.timeLabelLefts[index], chart.plotBottom + gap))
        }
        val dash = PathEffect.dashPathEffect(floatArrayOf(DASH.toPx(), DASH.toPx()))
        lines.forEach { line ->
            val y = chart.y(line.value)
            drawLine(line.color, Offset(chart.plotLeft, y), Offset(chart.plotRight, y), MAX_LINE_WIDTH.toPx(), pathEffect = dash)
        }

        val xs = times.map(chart::x)
        selected?.let { drawLine(crosshairColor, Offset(xs[it], chart.plotTop), Offset(xs[it], chart.plotBottom), GRID_WIDTH.toPx()) }
        val showPoints = plotWidth / times.size >= MIN_POINT_SPACING.toPx()
        val points = series.map { s -> s.values.mapIndexed { index, value -> Offset(xs[index], chart.y(value)) } }
        series.zip(points).forEach { (s, points) ->
            val path = Path().apply {
                moveTo(points.first().x, points.first().y)
                points.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(path, s.color, style = Stroke(LINE_WIDTH.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (showPoints) {
                points.forEach {
                    drawCircle(ringColor, POINT_RADIUS.toPx() + RING_WIDTH.toPx(), it)
                    drawCircle(s.color, POINT_RADIUS.toPx(), it)
                }
            }
        }
        // On top of all lines, so no series hides another's selected point.
        selected?.let { index ->
            series.zip(points).forEach { (s, points) ->
                drawCircle(ringColor, SELECTED_RADIUS.toPx() + RING_WIDTH.toPx(), points[index])
                drawCircle(s.color, SELECTED_RADIUS.toPx(), points[index])
            }
        }
    }
}

/** Index of the position nearest to [x]; the first of equally near ones. `null` without positions. */
internal fun nearestIndex(positions: List<Float>, x: Float): Int? =
    positions.indices.minByOrNull { kotlin.math.abs(positions[it] - x) }

/**
 * The selection after a tap at [x]. Positions within [reach] of the one nearest to [x] form a cluster, as they
 * are too close to tap one by one: a tap on it selects its first, further taps the next, and the last clears.
 */
internal fun nextSelection(positions: List<Float>, x: Float, selected: Int?, reach: Float): Int? {
    val nearest = nearestIndex(positions, x) ?: return null
    val cluster = positions.indices.filter { kotlin.math.abs(positions[it] - positions[nearest]) <= reach }
    if (selected !in cluster) return cluster.first()
    return cluster.getOrNull(cluster.indexOf(selected) + 1)
}

/** Left edges of labels centred on [centers], each kept within 0 to [width]. */
internal fun labelLefts(centers: List<Float>, labelWidths: List<Float>, width: Float): List<Float> =
    centers.zip(labelWidths) { center, labelWidth ->
        (center - labelWidth / 2f).coerceIn(0f, (width - labelWidth).coerceAtLeast(0f))
    }

/** Whether labels at [lefts] keep at least [gap] between neighbours. */
internal fun labelsFit(lefts: List<Float>, labelWidths: List<Float>, gap: Float): Boolean =
    lefts.indices.drop(1).all { lefts[it] - (lefts[it - 1] + labelWidths[it - 1]) >= gap }

/** The last layout, reused while size and density stay the same. Not state: reading it causes no recomposition. */
private class LayoutCache {
    private var key: Triple<Size, Float, Float>? = null
    private var layout: TimeChartLayout? = null

    fun get(size: Size, density: Density, compute: () -> TimeChartLayout): TimeChartLayout {
        val key = Triple(size, density.density, density.fontScale)
        if (key != this.key) {
            layout = compute()
            this.key = key
        }
        return layout!!
    }
}

/** Where things go in a chart of a given size; shared by drawing and tapping. */
private class TimeChartLayout(
    val timeAxis: TimeAxis,
    val valueAxis: ValueAxis,
    val valueLabels: List<TextLayoutResult>,
    val timeLabels: List<TextLayoutResult>,
    val timeLabelLefts: List<Float>,
    /** Keeps selected points at the edges inside the chart. */
    val inset: Float,
    val plotLeft: Float,
    val plotRight: Float,
    val plotTop: Float,
    val plotBottom: Float,
) {
    fun x(time: Instant) = plotLeft + timeAxis.fraction(time) * (plotRight - plotLeft)
    fun y(value: Int) = plotBottom - valueAxis.fraction(value) * (plotBottom - plotTop)
}

/** Takes as many time ticks as fit without their labels overlapping. */
private fun Density.timeChartLayout(
    size: Size,
    times: List<Instant>,
    zone: ZoneId,
    firstDayOfWeek: DayOfWeek,
    valueAxis: ValueAxis,
    measurer: TextMeasurer,
    style: TextStyle,
    formatTick: (ZonedDateTime, TimeLabel) -> String,
): TimeChartLayout {
    val gap = GAP.toPx()
    val inset = SELECTED_RADIUS.toPx() + RING_WIDTH.toPx()
    val valueLabels = valueAxis.ticks.map { measurer.measure(it.toString(), style) }
    val labelHeight = valueLabels.first().size.height
    val plotLeft = valueLabels.maxOf { it.size.width } + gap + inset
    val plotRight = (size.width - inset).coerceAtLeast(plotLeft + 1)
    val plotTop = maxOf(labelHeight / 2f, inset)
    val plotBottom = (size.height - labelHeight - gap).coerceAtLeast(plotTop + 1)
    var maxTicks = ((plotRight - plotLeft) / MIN_TICK_SPACING.toPx()).toInt().coerceAtLeast(1)
    while (true) {
        val timeAxis = TimeAxis.covering(times.first(), times.last(), zone, firstDayOfWeek, maxTicks)
        val timeLabels = timeAxis.ticks.map { measurer.measure(formatTick(it, timeAxis.labelOf(it)), style, softWrap = false) }
        val centers = timeAxis.ticks.map { plotLeft + timeAxis.fraction(it.toInstant()) * (plotRight - plotLeft) }
        val widths = timeLabels.map { it.size.width.toFloat() }
        // Clamped like they are drawn, so a label pushed in from an edge doesn't hide its neighbour.
        val lefts = labelLefts(centers, widths, size.width)
        if (labelsFit(lefts, widths, gap) || maxTicks == 1) {
            return TimeChartLayout(
                timeAxis, valueAxis, valueLabels, timeLabels, lefts, inset, plotLeft, plotRight, plotTop, plotBottom,
            )
        }
        maxTicks = minOf(maxTicks, timeAxis.ticks.size) - 1
    }
}

private val GAP = 8.dp
private val GRID_WIDTH = 1.dp
private val LINE_WIDTH = 2.dp
private val MAX_LINE_WIDTH = 1.5.dp
private val DASH = 4.dp
private val POINT_RADIUS = 4.dp
private val SELECTED_RADIUS = 6.dp

/** Separates points from the lines behind them. */
private val RING_WIDTH = 2.dp

/** Below this, points would merge into a thick line, so only the lines are drawn. */
private val MIN_POINT_SPACING = 12.dp

/** Starting point for how many time ticks to try; labels are measured to settle it. */
private val MIN_TICK_SPACING = 40.dp

/** A wash, so lines and points stay readable on top of bands. */
private const val BAND_ALPHA = 0.1f
