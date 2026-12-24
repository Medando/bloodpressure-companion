package de.medando.bloodpressure.ui.analysis

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.TargetRange
import de.medando.bloodpressure.domain.model.isAboveTarget
import de.medando.bloodpressure.ui.chart.ChartLegend
import de.medando.bloodpressure.ui.chart.LegendKey
import de.medando.bloodpressure.ui.chart.TimeChart
import de.medando.bloodpressure.ui.chart.TimeSeries
import de.medando.bloodpressure.ui.chart.ValueBand
import de.medando.bloodpressure.ui.chart.ValueLine
import de.medando.bloodpressure.ui.chart.instantFormatter
import de.medando.bloodpressure.ui.rememberIs24HourFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** A line needs two points. */
internal const val CHART_MIN_READINGS = 2

/** Systolic, diastolic and pulse, in the order of the chart's series. */
private val CHART_VALUES = listOf(Reading::systolic, Reading::diastolic, Reading::pulse)

/** Highest systolic, diastolic and pulse of [readings]. */
internal fun periodMaxima(readings: List<Reading>): List<Int> = CHART_VALUES.map { readings.maxOf(it) }

/** Systolic and diastolic target bands, up from the "low" thresholds, the lowest limits a target range may have. */
internal fun TargetRange.bands(): List<IntRange> = listOf(
    TargetRange.SYSTOLIC_LIMITS.first..maxSystolic,
    TargetRange.DIASTOLIC_LIMITS.first..maxDiastolic,
)

/**
 * Systolic, diastolic and pulse of [readings] over time, with the target range and the period's maxima.
 * [selectedId] is the tapped reading; one outside [readings] shows no selection.
 */
@Composable
internal fun ChartTab(
    readings: List<Reading>,
    targetRange: TargetRange,
    zone: ZoneId,
    firstDayOfWeek: DayOfWeek,
    selectedId: Long?,
    onSelect: (Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (readings.size < CHART_MIN_READINGS) {
        ChartEmptyState(readings, modifier)
        return
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        // Capped like the statistics, so the chart doesn't stretch across large windows.
        ReadingsChart(
            readings,
            targetRange,
            zone,
            firstDayOfWeek,
            selectedId,
            onSelect,
            Modifier
                .widthIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        )
    }
}

/** The chart filling the screen, the tapped reading below. */
@Composable
internal fun ChartFullScreen(
    readings: List<Reading>,
    targetRange: TargetRange,
    zone: ZoneId,
    firstDayOfWeek: DayOfWeek,
    selectedId: Long?,
    onSelect: (Long?) -> Unit,
    selection: String,
    onClose: () -> Unit,
) {
    AnalysisFullScreen(stringResource(R.string.analysis_tab_chart), selection, onClose) { contentModifier ->
        if (readings.size < CHART_MIN_READINGS) {
            ChartEmptyState(readings, contentModifier)
            return@AnalysisFullScreen
        }
        BoxWithConstraints(contentModifier) {
            val padding = 16.dp
            ReadingsChart(
                readings,
                targetRange,
                zone,
                firstDayOfWeek,
                selectedId,
                onSelect,
                Modifier.verticalScroll(rememberScrollState()).padding(padding),
                sectionHeight = max(maxHeight - padding * 2, FULL_SCREEN_CHART_MIN_HEIGHT),
            )
        }
    }
}

@Composable
private fun ChartEmptyState(readings: List<Reading>, modifier: Modifier) = if (readings.isEmpty()) {
    AnalysisEmptyState(
        stringResource(R.string.statistics_empty_title),
        stringResource(R.string.statistics_empty_text),
        modifier,
    )
} else {
    AnalysisEmptyState(
        stringResource(R.string.chart_too_few_title),
        stringResource(R.string.chart_too_few_text),
        modifier,
    )
}

/**
 * The chart with its legend, then the tapped reading. With [sectionHeight], chart and legend fill it, else the
 * chart is [CHART_HEIGHT]; the tapped reading comes below either way, so it never takes height from the chart.
 */
@Composable
private fun ReadingsChart(
    readings: List<Reading>,
    targetRange: TargetRange,
    zone: ZoneId,
    firstDayOfWeek: DayOfWeek,
    selectedId: Long?,
    onSelect: (Long?) -> Unit,
    modifier: Modifier = Modifier,
    sectionHeight: Dp? = null,
) {
    val ordered = remember(readings) { readings.sortedBy { it.measuredAt } }
    val is24Hour = rememberIs24HourFormat()
    // Set by a tap only, so opening, recreating or refiltering with a selection keeps the scroll position.
    var scrollToSelection by remember { mutableStateOf(false) }
    val selected = ordered.indexOfFirst { it.id == selectedId }.takeIf { it >= 0 }
    val systolic = colorResource(R.color.chart_systolic)
    val diastolic = colorResource(R.color.chart_diastolic)
    val pulse = colorResource(R.color.chart_pulse)
    val colors = listOf(systolic, diastolic, pulse)
    val description = stringResource(R.string.chart_description)
    Column(modifier) {
        Column(if (sectionHeight != null) Modifier.height(sectionHeight) else Modifier) {
            TimeChart(
                times = ordered.map { it.measuredAt },
                series = CHART_VALUES.zip(colors) { value, color -> TimeSeries(color, ordered.map(value)) },
                zone = zone,
                firstDayOfWeek = firstDayOfWeek,
                is24Hour = is24Hour,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (sectionHeight != null) Modifier.weight(1f) else Modifier.height(CHART_HEIGHT))
                    .semantics { contentDescription = description },
                bands = targetRange.bands().zip(colors) { band, color -> ValueBand(color, band.first, band.last) },
                lines = periodMaxima(ordered).zip(colors) { max, color -> ValueLine(color, max) },
                selected = selected,
                onSelect = { index ->
                    scrollToSelection = index != null
                    onSelect(index?.let { ordered[it].id })
                },
            )
            ChartLegend(
                items = listOf(
                    stringResource(R.string.field_systolic) to systolic,
                    stringResource(R.string.field_diastolic) to diastolic,
                    stringResource(R.string.field_pulse) to pulse,
                ),
                modifier = Modifier.padding(top = 8.dp),
                key = LegendKey.LINE,
            )
            Text(
                stringResource(R.string.chart_explanation),
                modifier = Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        selected?.let { index ->
            val reading = ordered[index]
            // The card may start below the visible part of the scroll, e.g. under a screen-filling chart.
            val bringIntoView = remember { BringIntoViewRequester() }
            LaunchedEffect(reading.id, scrollToSelection) {
                if (scrollToSelection) {
                    bringIntoView.bringIntoView()
                    scrollToSelection = false
                }
            }
            SelectedReading(
                reading,
                targetRange,
                zone,
                is24Hour,
                Modifier.padding(top = 16.dp).bringIntoViewRequester(bringIntoView),
            )
        }
    }
}

/** Weekday, date with the year and time, in 24 or 12 hours by [is24Hour]. */
internal fun readingTimeFormatter(locale: Locale, zone: ZoneId, is24Hour: Boolean): (Instant) -> String =
    instantFormatter(if (is24Hour) "yMMMEdHm" else "yMMMEdhm", locale, zone)

/** The tapped reading's time, values and comment, or that it has none. */
@Composable
private fun SelectedReading(
    reading: Reading,
    targetRange: TargetRange,
    zone: ZoneId,
    is24Hour: Boolean,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val format = remember(locale, zone, is24Hour) { readingTimeFormatter(locale, zone, is24Hour) }
    val aboveTarget = reading.isAboveTarget(targetRange)
    OutlinedCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    format(reading.measuredAt),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (aboveTarget) {
                    Text(
                        stringResource(R.string.readings_above_target),
                        modifier = Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    stringResource(R.string.readings_pressure, reading.systolic, reading.diastolic),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (aboveTarget) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
                Text(stringResource(R.string.readings_pulse, reading.pulse), style = MaterialTheme.typography.bodyLarge)
            }
            if (reading.comment != null) {
                Text(reading.comment, style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(
                    stringResource(R.string.readings_no_comment),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
