package de.medando.bloodpressure.data.export

import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.ColorRes
import androidx.annotation.StringRes
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.CHART_MIN_READINGS
import de.medando.bloodpressure.domain.model.CHART_VALUES
import de.medando.bloodpressure.domain.model.ClassificationBasis
import de.medando.bloodpressure.domain.model.DateRange
import de.medando.bloodpressure.domain.model.Distribution
import de.medando.bloodpressure.domain.model.GroupStatistics
import de.medando.bloodpressure.domain.model.Period
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.ReportRequest
import de.medando.bloodpressure.domain.model.Statistics
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.domain.model.ValueStatistics
import de.medando.bloodpressure.domain.model.bands
import de.medando.bloodpressure.domain.model.isAboveTarget
import de.medando.bloodpressure.domain.model.periodMaxima
import de.medando.bloodpressure.domain.model.weekFrom
import de.medando.bloodpressure.ui.analysis.label
import de.medando.bloodpressure.ui.analysis.shortName
import de.medando.bloodpressure.ui.chart.TimeAxis
import de.medando.bloodpressure.ui.chart.ValueAxis
import de.medando.bloodpressure.ui.chart.instantFormatter
import de.medando.bloodpressure.ui.chart.labelLefts
import de.medando.bloodpressure.ui.chart.labelsFit
import de.medando.bloodpressure.ui.chart.timeLabelFormatter
import de.medando.bloodpressure.ui.dateRangeFormatter
import de.medando.bloodpressure.ui.reading.label
import de.medando.bloodpressure.ui.reading.list.band
import de.medando.bloodpressure.ui.settings.label
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws a PDF report on [PdfDocument] pages, in PostScript points. [resources] give texts in the report's language
 * and the light theme's colors, as the report is printed on white; dates and times are local to [zone].
 */
internal class ReportPdf(
    private val resources: Resources,
    private val locale: Locale,
    private val zone: ZoneId,
) {

    private class Section(val block: ReportBlock, val draw: Canvas.(Placement) -> Unit)

    private val textColor = color(R.color.report_text)
    private val secondaryColor = color(R.color.report_secondary)
    private val gridColor = color(R.color.report_grid)
    private val ruleColor = color(R.color.report_rule)

    private val text = textPaint(BODY_SIZE)
    private val bold = textPaint(BODY_SIZE, bold = true)
    private val secondary = textPaint(BODY_SIZE, color = secondaryColor)
    private val small = textPaint(SMALL_SIZE, color = secondaryColor)
    private val heading = textPaint(HEADING_SIZE, bold = true)
    private val title = textPaint(TITLE_SIZE, bold = true)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    private val dateRange = dateRangeFormatter(locale) { from, to -> string(R.string.period_custom_range, from, to) }

    private val systolicColor = color(R.color.chart_systolic)
    private val diastolicColor = color(R.color.chart_diastolic)
    private val pulseColor = color(R.color.chart_pulse)

    fun write(request: ReportRequest, createdAt: Instant, out: OutputStream) {
        val paper = request.paperSize
        val width = paper.width - 2 * MARGIN
        // Oldest first, as read top to bottom.
        val readings = request.readings.sortedBy { it.measuredAt }
        val options = request.options
        val sections = buildList {
            add(header(request, readings, createdAt, width))
            if (options.readingsChart) add(readingsChart(request, readings, width))
            val statistics = Statistics.of(readings, zone, request.timesOfDay)
            if (options.statistics) statistics.total?.let { add(statisticsTable(statistics, it, width)) }
            if (options.meansChart && statistics.total != null) add(meansChart(request, statistics, width))
            if (options.distribution || options.distributionChart) {
                val distribution = Distribution.of(readings, request.guideline, options.distributionBasis)
                if (distribution.total > 0) add(distribution(request, distribution, width))
            }
            if (options.values) add(valuesTable(request, readings, width, paper.height - 2 * MARGIN))
        }
        val pages = paginate(
            sections.map { it.block },
            top = MARGIN,
            bottom = paper.height - MARGIN,
            spacing = SECTION_SPACING,
        )
        val document = PdfDocument()
        try {
            pages.forEachIndexed { index, placements ->
                val page = document.startPage(PdfDocument.PageInfo.Builder(paper.width, paper.height, index + 1).create())
                val canvas = page.canvas
                placements.forEach { placement ->
                    canvas.withTranslation(MARGIN, placement.top) { sections[placement.block].draw(this, placement) }
                }
                canvas.footer(request, index + 1, pages.size, paper.width.toFloat(), paper.height.toFloat())
                document.finishPage(page)
            }
            document.writeTo(out)
        } finally {
            document.close()
        }
    }

    private fun Canvas.footer(request: ReportRequest, page: Int, pages: Int, pageWidth: Float, pageHeight: Float) {
        val baseline = pageHeight - MARGIN / 2
        val number = string(R.string.report_page, page, pages)
        val numberWidth = small.measureText(number)
        drawText(number, pageWidth - MARGIN - numberWidth, baseline, small)
        val left = request.name?.let { string(R.string.report_footer, string(R.string.report_title), it) }
            ?: string(R.string.report_title)
        val leftWidth = (pageWidth - 2 * MARGIN - numberWidth - COLUMN_GAP).coerceAtLeast(0f)
        drawText(TextUtils.ellipsize(left, small, leftWidth, TextUtils.TruncateAt.END).toString(), MARGIN, baseline, small)
    }

    // Header

    private fun header(request: ReportRequest, readings: List<Reading>, createdAt: Instant, width: Float): Section {
        val columnWidth = (width - COLUMN_GAP) / 2
        val created = instantFormatter(if (request.is24Hour) "yMMMdHm" else "yMMMdhm", locale, zone)(createdAt)
        val personal = listOfNotNull(
            request.name?.let { R.string.settings_name to it },
            request.dateOfBirth?.let { R.string.settings_date_of_birth to date.format(it) },
            R.string.report_created to created,
        )
        val selection = listOf(
            R.string.analysis_period to periodText(request, readings),
            R.string.analysis_time_of_day to string(request.filter.timeOfDay.label),
            R.string.settings_guideline to string(request.guideline.label),
            R.string.settings_target_range to string(
                R.string.settings_target_range_value,
                request.targetRange.maxSystolic,
                request.targetRange.maxDiastolic,
            ),
        )
        val labelWidth = (personal + selection).maxOf { secondary.measureText(string(it.first)) } + LABEL_GAP
        fun rows(items: List<Pair<Int, String>>) = items.map { (label, value) ->
            layout(string(label), secondary, labelWidth) to layout(value, text, columnWidth - labelWidth)
        }
        val left = rows(personal)
        val right = rows(selection)
        fun height(rows: List<Pair<StaticLayout, StaticLayout>>) =
            rows.sumOf { (maxOf(it.first.height, it.second.height) + ROW_GAP).toDouble() }.toFloat()
        val titleLayout = layout(string(R.string.report_title), title, width)
        val bodyTop = titleLayout.height + TITLE_GAP
        val total = bodyTop + maxOf(height(left), height(right)) + RULE_GAP
        return Section(ReportBlock.Whole(total)) {
            draw(titleLayout, 0f, 0f)
            listOf(left to 0f, right to columnWidth + COLUMN_GAP).forEach { (rows, x) ->
                var y = bodyTop
                rows.forEach { (label, value) ->
                    draw(label, x, y)
                    draw(value, x + labelWidth, y)
                    y += maxOf(label.height, value.height) + ROW_GAP
                }
            }
            stroke.set(color = ruleColor, width = RULE_WIDTH)
            drawLine(0f, total - RULE_WIDTH, width, total - RULE_WIDTH, stroke)
        }
    }

    /** The period's name and its days; a custom period by its days only, all readings by their first and last. */
    private fun periodText(request: ReportRequest, readings: List<Reading>): String {
        val filter = request.filter
        val days = request.dates ?: readings.takeIf { it.isNotEmpty() }?.let {
            DateRange(localDate(it.first().measuredAt), localDate(it.last().measuredAt))
        }
        return when {
            filter.period == Period.CUSTOM && days != null -> dateRange(days)
            days != null -> string(R.string.report_period_dates, string(filter.period.label), dateRange(days))
            else -> string(filter.period.label)
        }
    }

    // Charts

    private fun readingsChart(request: ReportRequest, readings: List<Reading>, width: Float): Section {
        val headingLayout = layout(string(R.string.chart_description), heading, width)
        if (readings.size < CHART_MIN_READINGS) {
            val note = layout(string(R.string.chart_too_few_text), secondary, width)
            return Section(ReportBlock.Whole(headingLayout.height + HEADING_GAP + note.height)) {
                draw(headingLayout, 0f, 0f)
                draw(note, 0f, headingLayout.height + HEADING_GAP)
            }
        }
        val colors = listOf(systolicColor, diastolicColor, pulseColor)
        val legend = legend(
            listOf(R.string.field_systolic, R.string.field_diastolic, R.string.field_pulse).map(::string).zip(colors),
            dots = false,
        )
        val explanation = layout(string(R.string.report_chart_explanation), small, width)
        val chartTop = headingLayout.height + HEADING_GAP
        val legendTop = chartTop + CHART_HEIGHT + LEGEND_GAP
        val total = legendTop + LEGEND_HEIGHT + explanation.height
        return Section(ReportBlock.Whole(total)) {
            draw(headingLayout, 0f, 0f)
            withTranslation(0f, chartTop) { timeChart(readings, request, colors, width, CHART_HEIGHT) }
            legend(this, 0f, legendTop)
            draw(explanation, 0f, legendTop + LEGEND_HEIGHT)
        }
    }

    /** Like the readings chart in the app: lines over time, target bands, dashed period maxima. */
    private fun Canvas.timeChart(readings: List<Reading>, request: ReportRequest, colors: List<Int>, width: Float, height: Float) {
        val series = CHART_VALUES.map { value -> readings.map(value) }
        val bands = request.targetRange.bands()
        val maxima = periodMaxima(readings)
        val values = series.flatten() + bands.flatMap { listOf(it.first, it.last) } + maxima
        val valueAxis = ValueAxis.covering(values.min(), values.max(), maxTicks = 8)
        val labelHeight = small.fontMetrics.let { it.descent - it.ascent }
        val plotLeft = valueAxis.ticks.maxOf { small.measureText(it.toString()) } + AXIS_GAP
        val plotTop = labelHeight / 2
        val plotBottom = height - labelHeight - AXIS_GAP
        val plotWidth = width - plotLeft
        fun y(value: Int) = plotBottom - valueAxis.fraction(value) * (plotBottom - plotTop)

        // As many time ticks as fit without their labels overlapping, as in the app.
        val times = readings.map { it.measuredAt }
        val formatTick = timeLabelFormatter(locale, zone, request.is24Hour)
        var maxTicks = (plotWidth / MIN_TICK_SPACING).toInt().coerceAtLeast(1)
        var timeAxis: TimeAxis
        var labels: List<String>
        var lefts: List<Float>
        while (true) {
            val axis = TimeAxis.covering(times.first(), times.last(), zone, request.firstDayOfWeek, maxTicks)
            labels = axis.ticks.map { formatTick(it, axis.labelOf(it)) }
            val widths = labels.map(small::measureText)
            val centers = axis.ticks.map { plotLeft + axis.fraction(it.toInstant()) * plotWidth }
            lefts = labelLefts(centers, widths, width)
            timeAxis = axis
            if (labelsFit(lefts, widths, AXIS_GAP) || maxTicks == 1) break
            maxTicks = minOf(maxTicks, axis.ticks.size) - 1
        }
        fun x(time: Instant) = plotLeft + timeAxis.fraction(time) * plotWidth

        withClip(plotLeft, plotTop, width, plotBottom) {
            bands.zip(colors).forEach { (band, color) ->
                fill.color = withAlpha(color, BAND_ALPHA)
                drawRect(plotLeft, y(band.last), width, y(band.first), fill)
            }
        }
        stroke.set(color = gridColor, width = GRID_WIDTH)
        valueAxis.ticks.forEach { tick ->
            drawLine(plotLeft, y(tick), width, y(tick), stroke)
            val label = tick.toString()
            drawText(label, plotLeft - AXIS_GAP - small.measureText(label), y(tick) - (small.ascent() + small.descent()) / 2, small)
        }
        timeAxis.ticks.forEachIndexed { index, tick ->
            val tickX = x(tick.toInstant())
            drawLine(tickX, plotTop, tickX, plotBottom, stroke)
            drawText(labels[index], lefts[index], plotBottom + AXIS_GAP - small.ascent(), small)
        }
        maxima.zip(colors).forEach { (max, color) ->
            stroke.set(color = color, width = MAX_LINE_WIDTH, dash = DASH)
            drawLine(plotLeft, y(max), width, y(max), stroke)
        }
        val xs = times.map(::x)
        val showPoints = plotWidth / times.size >= MIN_POINT_SPACING
        series.zip(colors).forEach { (values, color) ->
            val path = Path()
            values.forEachIndexed { index, value ->
                if (index == 0) path.moveTo(xs[index], y(value)) else path.lineTo(xs[index], y(value))
            }
            stroke.set(color = color, width = LINE_WIDTH)
            drawPath(path, stroke)
            if (showPoints) values.forEachIndexed { index, value -> dot(xs[index], y(value), POINT_RADIUS, color) }
        }
    }

    private fun meansChart(request: ReportRequest, statistics: Statistics, width: Float): Section {
        val headingLayout = layout(string(R.string.report_means_heading), heading, width)
        val colors = listOf(systolicColor, diastolicColor)
        val legend = legend(listOf(R.string.field_systolic, R.string.field_diastolic).map(::string).zip(colors), dots = true)
        val explanation = layout(string(R.string.statistics_chart_explanation), small, width)
        val chartTop = headingLayout.height + HEADING_GAP
        val legendTop = chartTop + MEANS_CHART_HEIGHT + LEGEND_GAP
        val total = legendTop + LEGEND_HEIGHT + explanation.height
        val days = weekFrom(request.firstDayOfWeek)
        val series = listOf(GroupStatistics::systolic, GroupStatistics::diastolic).map { value ->
            days.map { day -> statistics.byWeekday[day]?.let(value) }
        }
        return Section(ReportBlock.Whole(total)) {
            draw(headingLayout, 0f, 0f)
            withTranslation(0f, chartTop) {
                rangeChart(days.map { it.shortName(locale) }, series, colors, width, MEANS_CHART_HEIGHT)
            }
            legend(this, 0f, legendTop)
            draw(explanation, 0f, legendTop + LEGEND_HEIGHT)
        }
    }

    /** Like the weekday chart in the app: per category a bar from min to max per series, a dot at the mean. */
    private fun Canvas.rangeChart(
        categories: List<String>,
        series: List<List<ValueStatistics?>>,
        colors: List<Int>,
        width: Float,
        height: Float,
    ) {
        val values = series.flatten().filterNotNull()
        val axis = ValueAxis.covering(values.minOf { it.min }, values.maxOf { it.max })
        val labelHeight = small.fontMetrics.let { it.descent - it.ascent }
        val plotLeft = axis.ticks.maxOf { small.measureText(it.toString()) } + AXIS_GAP
        val plotTop = labelHeight / 2
        val plotBottom = height - labelHeight - AXIS_GAP
        val slot = (width - plotLeft) / categories.size
        fun y(value: Int) = plotBottom - axis.fraction(value) * (plotBottom - plotTop)

        stroke.set(color = gridColor, width = GRID_WIDTH)
        axis.ticks.forEach { tick ->
            drawLine(plotLeft, y(tick), width, y(tick), stroke)
            val label = tick.toString()
            drawText(label, plotLeft - AXIS_GAP - small.measureText(label), y(tick) - (small.ascent() + small.descent()) / 2, small)
        }
        val barWidth = minOf(BAR_WIDTH, slot / (series.size * 2))
        categories.forEachIndexed { index, category ->
            val slotLeft = plotLeft + index * slot
            drawText(category, slotLeft + (slot - small.measureText(category)) / 2, plotBottom + AXIS_GAP - small.ascent(), small)
            series.zip(colors).forEachIndexed { position, (values, color) ->
                val value = values[index] ?: return@forEachIndexed
                val x = slotLeft + slot * (position + 1) / (series.size + 1)
                stroke.set(color = withAlpha(color, RANGE_ALPHA), width = barWidth, cap = Paint.Cap.ROUND)
                drawLine(x, y(value.max), x, y(value.min), stroke)
                dot(x, y(value.mean), barWidth / 2, color)
            }
        }
    }

    /** A point with a white ring, separating it from the marks behind it. */
    private fun Canvas.dot(x: Float, y: Float, radius: Float, color: Int) {
        fill.color = Color.WHITE
        drawCircle(x, y, radius + RING_WIDTH, fill)
        fill.color = color
        drawCircle(x, y, radius, fill)
    }

    /** Draws the series' names in one row, each after a key mirroring its mark. */
    private fun legend(items: List<Pair<String, Int>>, dots: Boolean): (Canvas, Float, Float) -> Unit = { canvas, x0, top ->
        var x = x0
        val center = top + LEGEND_HEIGHT / 2
        items.forEach { (label, color) ->
            if (dots) {
                fill.color = color
                canvas.drawCircle(x + KEY_SIZE / 2, center, KEY_SIZE / 2, fill)
            } else {
                stroke.set(color = color, width = LINE_WIDTH)
                canvas.drawLine(x, center, x + KEY_SIZE * 1.5f, center, stroke)
            }
            x += (if (dots) KEY_SIZE else KEY_SIZE * 1.5f) + KEY_GAP
            canvas.drawText(label, x, center - (small.ascent() + small.descent()) / 2, small)
            x += small.measureText(label) + LEGEND_ITEM_GAP
        }
    }

    // Tables

    /** Count and max, mean and min of each value, a row per time of day with readings, then the total. */
    private fun statisticsTable(statistics: Statistics, total: GroupStatistics, width: Float): Section {
        val headingLayout = layout(string(R.string.report_statistics), heading, width)
        val rows = TimeOfDay.entries.mapNotNull { tod -> statistics.byTimeOfDay[tod]?.let { string(tod.label) to it } } +
            (string(R.string.statistics_total) to total)
        val labelWidth = width * 0.2f
        val countWidth = width * 0.1f
        val valueWidth = (width - labelWidth - countWidth) / 9
        val groups = listOf(
            string(R.string.statistics_table_title, string(R.string.field_systolic), string(R.string.unit_mmhg)),
            string(R.string.statistics_table_title, string(R.string.field_diastolic), string(R.string.unit_mmhg)),
            string(R.string.statistics_table_title, string(R.string.field_pulse), string(R.string.unit_pulse)),
        ).map { layout(it, bold, valueWidth * 3 - CELL_PADDING * 2, Layout.Alignment.ALIGN_CENTER) }
        val groupHeight = groups.maxOf { it.height } + CELL_PADDING
        val headerHeight = groupHeight + rowHeight()
        val tableTop = headingLayout.height + HEADING_GAP
        val total = tableTop + headerHeight + rows.size * rowHeight()
        return Section(ReportBlock.Whole(total)) {
            draw(headingLayout, 0f, 0f)
            var y = tableTop
            groups.forEachIndexed { index, group ->
                draw(group, labelWidth + countWidth + valueWidth * 3 * index + CELL_PADDING, y)
            }
            y += groupHeight
            val columns = listOf(labelWidth, countWidth) + List(9) { valueWidth }
            val subheader = listOf(string(R.string.analysis_time_of_day), string(R.string.distribution_count)) +
                List(3) { listOf(R.string.statistics_max, R.string.statistics_mean, R.string.statistics_min).map(::string) }.flatten()
            row(subheader, columns, y, bold, firstStart = true)
            y += rowHeight()
            rule(y, width, ruleColor)
            rows.forEachIndexed { index, (label, group) ->
                val isTotal = index == rows.lastIndex
                if (isTotal) rule(y, width, ruleColor)
                val cells = listOf(label, group.count.toString()) +
                    listOf(group.systolic, group.diastolic, group.pulse).flatMap { listOf(it.max, it.mean, it.min) }.map { it.toString() }
                row(cells, columns, y, if (isTotal) bold else text, firstStart = true)
                y += rowHeight()
                if (!isTotal) rule(y, width, gridColor)
            }
        }
    }

    /** A table of every category of the guideline and, with [ReportRequest.options]' chart, a pie beside it. */
    private fun distribution(request: ReportRequest, distribution: Distribution, width: Float): Section {
        val options = request.options
        val headingLayout = layout(string(R.string.report_distribution), heading, width)
        val subtitle = layout(string(options.distributionBasis.text, string(request.guideline.label)), secondary, width)
        val withPie = options.distributionChart
        // Without the table, the pie still needs its legend: categories and shares.
        val withCount = options.distribution
        val tableWidth = if (withPie) minOf(width - PIE_SIZE - COLUMN_GAP, MAX_DISTRIBUTION_WIDTH) else MAX_DISTRIBUTION_WIDTH
        val labelWidth = tableWidth - SWATCH_SIZE - CELL_PADDING - NUMBER_WIDTH * (if (withCount) 2 else 1)
        val colors = distribution.shares.map { color(it.category.band) }
        val rowCount = distribution.shares.size + if (withCount) 2 else 0
        val tableTop = headingLayout.height + HEADING_GAP + subtitle.height + HEADING_GAP
        val tableHeight = rowCount * rowHeight()
        val total = tableTop + maxOf(tableHeight, if (withPie) PIE_SIZE else 0f)
        return Section(ReportBlock.Whole(total)) {
            draw(headingLayout, 0f, 0f)
            draw(subtitle, 0f, headingLayout.height + HEADING_GAP)
            val columns = listOf(SWATCH_SIZE + CELL_PADDING, labelWidth) +
                List(if (withCount) 2 else 1) { NUMBER_WIDTH }
            var y = tableTop
            if (withCount) {
                val header = listOf("", string(R.string.distribution_category), string(R.string.distribution_count), string(R.string.distribution_share))
                row(header, columns, y, bold, firstStart = true, secondStart = true)
                y += rowHeight()
                rule(y, tableWidth, ruleColor)
            }
            distribution.shares.zip(colors).forEach { (share, color) ->
                fill.color = color
                drawCircle(SWATCH_SIZE / 2, y + rowHeight() / 2, SWATCH_SIZE / 2, fill)
                val percent = when {
                    share.count > 0 && share.percent == 0 -> string(R.string.distribution_percent_below, 1)
                    else -> string(R.string.distribution_percent, share.percent)
                }
                val cells = listOf("", string(share.category.label)) +
                    (if (withCount) listOf(share.count.toString(), percent) else listOf(percent))
                row(cells, columns, y, text, firstStart = true, secondStart = true)
                y += rowHeight()
                if (withCount) rule(y, tableWidth, gridColor)
            }
            if (withCount) {
                rule(y, tableWidth, ruleColor)
                val cells = listOf("", string(R.string.statistics_total), distribution.total.toString(), string(R.string.distribution_percent, 100))
                row(cells, columns, y, bold, firstStart = true, secondStart = true)
            }
            if (withPie) pie(distribution.shares.map { it.count }, colors, tableWidth + COLUMN_GAP * 2, tableTop, PIE_SIZE)
        }
    }

    /** Clockwise from twelve o'clock, slices separated by white lines, as in the app. */
    private fun Canvas.pie(values: List<Int>, colors: List<Int>, left: Float, top: Float, size: Float) {
        val sum = values.sum()
        if (sum == 0) return
        val oval = RectF(left, top, left + size, top + size)
        val drawn = values.indices.filter { values[it] > 0 }
        var start = -90f
        drawn.forEach { index ->
            val sweep = values[index] * 360f / sum
            fill.color = colors[index]
            drawArc(oval, start, sweep, true, fill)
            start += sweep
        }
        if (drawn.size < 2) return
        stroke.set(color = Color.WHITE, width = PIE_SEPARATOR_WIDTH)
        val radius = size / 2
        val cx = left + radius
        val cy = top + radius
        start = -90f
        drawn.forEach { index ->
            val radians = Math.toRadians(start.toDouble())
            drawLine(cx, cy, cx + cos(radians).toFloat() * radius, cy + sin(radians).toFloat() * radius, stroke)
            start += values[index] * 360f / sum
        }
    }

    /**
     * Oldest first; continues on the next pages under a repeated header. Rows are cut to fit one page of
     * [pageHeight] with title and header, e.g. a very long comment.
     */
    private fun valuesTable(request: ReportRequest, readings: List<Reading>, width: Float, pageHeight: Float): Section {
        val details = request.options.details
        val headingLayout = layout(string(R.string.report_values), heading, width)
        val note = layout(string(R.string.report_values_note), secondary, width)
        val titleHeight = headingLayout.height + HEADING_GAP + note.height + HEADING_GAP
        val headers = listOf(
            string(R.string.field_date),
            string(R.string.field_time),
            string(R.string.report_column_pressure),
            string(R.string.statistics_table_title, string(R.string.field_pulse), string(R.string.unit_pulse)),
        ) + if (details) {
            listOf(R.string.field_site, R.string.field_position, R.string.field_device, R.string.report_column_sleep, R.string.field_comment)
                .map(::string)
        } else {
            emptyList()
        }
        val formatDate = instantFormatter("EEEyMMdd", locale, zone)
        val formatTime = instantFormatter(if (request.is24Hour) "Hm" else "hm", locale, zone)
        val values = readings.map { reading ->
            listOf(
                formatDate(reading.measuredAt),
                formatTime(reading.measuredAt),
                "${reading.systolic}/${reading.diastolic}",
                reading.pulse.toString(),
            ) + if (details) {
                listOf(
                    reading.site?.let { string(it.label) }.orEmpty(),
                    reading.position?.let { string(it.label) }.orEmpty(),
                    reading.device.orEmpty(),
                    reading.sleep?.inWholeMinutes?.let { string(R.string.report_sleep, it / 60, it % 60) }.orEmpty(),
                    reading.comment.orEmpty(),
                )
            } else {
                emptyList()
            }
        }
        // As wide as the widest value, so dates and numbers don't wrap, and as the longest word of the header.
        fun fitted(column: Int): Float = maxOf(
            values.maxOfOrNull { bold.measureText(it[column]) } ?: 0f,
            longestWord(headers[column]),
        ) + CELL_PADDING * 2 + FIT_SLACK
        fun longestWordOf(column: Int): Float =
            (values.map { it[column] } + headers[column]).maxOf(::longestWord) + CELL_PADDING * 2 + FIT_SLACK
        val numbers = listOf(0, 1, 2, 3).map(::fitted)
        val columns = if (details) {
            val sleep = fitted(7)
            val rest = width - numbers.sum() - sleep
            // Texts wrap; the comment gets what the others leave, at least its minimum.
            // Never narrower than their longest word, which would break mid-word, unless that leaves the comment too little.
            val wanted = listOf(4, 5, 6).map { minOf(fitted(it), maxOf(rest * MAX_TEXT_SHARE, longestWordOf(it))) }
            val scale = minOf(1f, (rest - MIN_COMMENT_WIDTH).coerceAtLeast(0f) / wanted.sum())
            val texts = wanted.map { it * scale }
            numbers + texts + sleep + (rest - texts.sum())
        } else {
            numbers.map { it + PLAIN_COLUMN_EXTRA }
        }
        val tableWidth = columns.sum()
        // Numbers align at the end, texts at the start.
        val numeric = listOf(false, false, true, true, false, false, false, true, false)
        // Units on a line of their own, so a narrow column doesn't break inside them, e.g. after "/" in "(/min)".
        val headerCells = cells(headers.map { it.replace(" (", "\n(") }, columns, numeric) { bold }
        val headerHeight = headerCells.height
        val maxCellHeight = pageHeight - titleHeight - headerHeight - CELL_PADDING * 2
        val rows = readings.zip(values) { reading, cells ->
            val above = reading.isAboveTarget(request.targetRange)
            cells(cells, columns, numeric, maxCellHeight) { column -> if (above && column == PRESSURE_COLUMN) bold else text }
        }
        return Section(ReportBlock.Table(titleHeight, headerHeight, rows.map { it.height })) { placement ->
            var y = 0f
            if (placement.rows.first == 0 || placement.rows.isEmpty()) {
                draw(headingLayout, 0f, 0f)
                draw(note, 0f, headingLayout.height + HEADING_GAP)
                y = titleHeight
            }
            headerCells.draw(this, y)
            y += headerHeight
            rule(y, tableWidth, ruleColor)
            placement.rows.forEach { index ->
                rows[index].draw(this, y)
                y += rows[index].height
                if (index != placement.rows.last) rule(y, tableWidth, gridColor)
            }
        }
    }

    /** A row of wrapped cells, as high as its highest. */
    private class Cells(val layouts: List<StaticLayout>, val lefts: List<Float>) {
        val height: Float = layouts.maxOf { it.height } + CELL_PADDING * 2

        fun draw(canvas: Canvas, top: Float) = layouts.zip(lefts).forEach { (layout, left) ->
            canvas.withTranslation(left, top + CELL_PADDING) { layout.draw(this) }
        }
    }

    private fun cells(
        values: List<String>,
        columns: List<Float>,
        numeric: List<Boolean>,
        maxHeight: Float = Float.MAX_VALUE,
        paint: (Int) -> TextPaint,
    ): Cells {
        val lefts = columns.runningFold(0f) { left, column -> left + column }
        return Cells(
            layouts = values.mapIndexed { column, value ->
                val alignment = if (numeric[column]) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
                layout(value, paint(column), columns[column] - CELL_PADDING * 2, alignment, maxHeight)
            },
            lefts = values.indices.map { lefts[it] + CELL_PADDING },
        )
    }

    /** One line per cell; the first column (and with [secondStart] the second) at the start, numbers at the end. */
    private fun Canvas.row(
        cells: List<String>,
        columns: List<Float>,
        top: Float,
        paint: TextPaint,
        firstStart: Boolean = false,
        secondStart: Boolean = false,
    ) {
        val baseline = top + CELL_PADDING - paint.ascent()
        var left = 0f
        cells.zip(columns).forEachIndexed { index, (cell, column) ->
            val start = (index == 0 && firstStart) || (index == 1 && secondStart)
            val x = if (start) left + CELL_PADDING else left + column - CELL_PADDING - paint.measureText(cell)
            drawText(cell, x, baseline, paint)
            left += column
        }
    }

    private fun rowHeight(): Float = text.fontMetrics.let { it.descent - it.ascent } + CELL_PADDING * 2

    private fun Canvas.rule(y: Float, width: Float, color: Int) {
        stroke.set(color = color, width = GRID_WIDTH)
        drawLine(0f, y, width, y, stroke)
    }

    // Helpers

    private fun Canvas.draw(layout: StaticLayout, x: Float, y: Float) = withTranslation(x, y) { layout.draw(this) }

    /** Wrapped to [width]; lines beyond [maxHeight] are cut, the last one kept ending in an ellipsis. */
    private fun layout(
        value: String,
        paint: TextPaint,
        width: Float,
        alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
        maxHeight: Float = Float.MAX_VALUE,
    ): StaticLayout {
        fun builder() = StaticLayout.Builder.obtain(value, 0, value.length, paint, width.toInt().coerceAtLeast(1))
            .setAlignment(alignment)
            .setIncludePad(false)
        val layout = builder().build()
        if (layout.height <= maxHeight) return layout
        val lines = (0 until layout.lineCount).count { layout.getLineBottom(it) <= maxHeight }.coerceAtLeast(1)
        return builder().setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).build()
    }

    private fun longestWord(text: String): Float = text.split(' ', '\n').maxOf(bold::measureText)

    private fun localDate(instant: Instant): LocalDate = LocalDate.ofInstant(instant, zone)

    private fun string(@StringRes id: Int, vararg args: Any): String = resources.getString(id, *args)

    private fun color(@ColorRes id: Int): Int = resources.getColor(id, null)

    private fun textPaint(size: Float, bold: Boolean = false, color: Int = textColor) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        this.color = color
    }

    private fun Paint.set(color: Int, width: Float, dash: Float? = null, cap: Paint.Cap = Paint.Cap.BUTT) {
        this.color = color
        strokeWidth = width
        strokeCap = cap
        strokeJoin = Paint.Join.ROUND
        pathEffect = dash?.let { DashPathEffect(floatArrayOf(it, it), 0f) }
    }

    private val ClassificationBasis.text: Int
        get() = when (this) {
            ClassificationBasis.BOTH -> R.string.report_basis_both
            ClassificationBasis.SYSTOLIC -> R.string.report_basis_systolic
            ClassificationBasis.DIASTOLIC -> R.string.report_basis_diastolic
        }

    private companion object {
        const val MARGIN = 42f
        const val BODY_SIZE = 9f
        const val SMALL_SIZE = 7.5f
        const val HEADING_SIZE = 12f
        const val TITLE_SIZE = 18f
        const val SECTION_SPACING = 22f
        const val TITLE_GAP = 10f
        const val HEADING_GAP = 6f
        const val RULE_GAP = 8f
        const val ROW_GAP = 3f
        const val LABEL_GAP = 8f
        const val COLUMN_GAP = 24f
        const val CELL_PADDING = 4f
        /** Keeps a measured value from wrapping at its layout's rounded width. */
        const val FIT_SLACK = 2f

        const val CHART_HEIGHT = 200f
        const val MEANS_CHART_HEIGHT = 160f
        const val AXIS_GAP = 5f
        const val MIN_TICK_SPACING = 40f
        const val MIN_POINT_SPACING = 8f
        const val LINE_WIDTH = 1.5f
        const val MAX_LINE_WIDTH = 1f
        const val DASH = 3f
        const val GRID_WIDTH = 0.5f
        const val RULE_WIDTH = 0.75f
        const val POINT_RADIUS = 2f
        const val RING_WIDTH = 1f
        const val BAR_WIDTH = 8f
        const val BAND_ALPHA = 0.1f
        const val RANGE_ALPHA = 0.4f
        const val LEGEND_GAP = 6f
        const val LEGEND_HEIGHT = 14f
        const val KEY_SIZE = 8f
        const val KEY_GAP = 4f
        const val LEGEND_ITEM_GAP = 14f

        const val PIE_SIZE = 140f
        const val PIE_SEPARATOR_WIDTH = 1.5f
        const val SWATCH_SIZE = 8f
        const val NUMBER_WIDTH = 50f
        const val MAX_DISTRIBUTION_WIDTH = 320f

        /** Of the width left by dates, numbers and sleep, for each of site, position and device. */
        const val MAX_TEXT_SHARE = 0.2f
        /** Spaces out the four columns of a table without details. */
        const val PLAIN_COLUMN_EXTRA = 24f
        const val MIN_COMMENT_WIDTH = 80f
        const val PRESSURE_COLUMN = 2

        fun withAlpha(color: Int, alpha: Float): Int = Color.argb((alpha * 255).toInt(), Color.red(color), Color.green(color), Color.blue(color))
    }
}
