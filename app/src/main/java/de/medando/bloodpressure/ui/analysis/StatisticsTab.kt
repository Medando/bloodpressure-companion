package de.medando.bloodpressure.ui.analysis

import android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
import android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.GroupStatistics
import de.medando.bloodpressure.domain.model.Statistics
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.domain.model.ValueStatistics
import de.medando.bloodpressure.ui.chart.ChartLegend
import de.medando.bloodpressure.ui.chart.RangeChart
import de.medando.bloodpressure.ui.chart.RangeSeries
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** Tables of max, mean and min by time of day and in total, then the weekday chart. */
@Composable
internal fun StatisticsTab(statistics: Statistics, firstDayOfWeek: DayOfWeek, modifier: Modifier = Modifier) {
    val total = statistics.total
    if (total == null) {
        StatisticsEmptyState(modifier)
        return
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        // Capped so tables don't stretch across large windows.
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            StatisticsTables(statistics, total)
            WeekdayChart(statistics, firstDayOfWeek)
        }
    }
}

/** The weekday chart filling the screen, then the tables. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StatisticsFullScreen(
    statistics: Statistics,
    firstDayOfWeek: DayOfWeek,
    selection: String,
    onClose: () -> Unit,
) {
    // Edge to edge like the screens; the scaffold keeps content clear of the system bars.
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        LightSystemBarsOnLightSurface()
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(stringResource(R.string.analysis_tab_statistics))
                            Text(
                                selection,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_close))
                        }
                    },
                )
            },
        ) { innerPadding ->
            val contentModifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
            val total = statistics.total
            if (total == null) {
                StatisticsEmptyState(contentModifier)
                return@Scaffold
            }
            BoxWithConstraints(contentModifier) {
                val padding = 16.dp
                val chartSectionHeight = max(maxHeight - padding * 2, FULL_SCREEN_CHART_MIN_HEIGHT)
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()).padding(padding),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    WeekdayChart(
                        statistics,
                        firstDayOfWeek,
                        Modifier.height(chartSectionHeight),
                        fillHeight = true,
                    )
                    StatisticsTables(statistics, total)
                }
            }
        }
    }
}

/** A dialog window doesn't inherit the activity's bar appearance, so its icons would stay light on a light theme. */
@Composable
private fun LightSystemBarsOnLightSurface() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    SideEffect {
        val mask = APPEARANCE_LIGHT_STATUS_BARS or APPEARANCE_LIGHT_NAVIGATION_BARS
        window?.insetsController?.setSystemBarsAppearance(if (light) mask else 0, mask)
    }
}

@Composable
private fun StatisticsEmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.statistics_empty_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.statistics_empty_text),
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** One table per value; a row per time of day with readings, then the total. */
@Composable
private fun StatisticsTables(statistics: Statistics, total: GroupStatistics) {
    val timesOfDay = TimeOfDay.entries.mapNotNull { timeOfDay ->
        statistics.byTimeOfDay[timeOfDay]?.let { timeOfDay.label to it }
    }
    val rows = timesOfDay + (R.string.statistics_total to total)
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        listOf(
            Triple(R.string.field_systolic, R.string.unit_mmhg, GroupStatistics::systolic),
            Triple(R.string.field_diastolic, R.string.unit_mmhg, GroupStatistics::diastolic),
            Triple(R.string.field_pulse, R.string.unit_pulse, GroupStatistics::pulse),
        ).forEach { (value, unit, select) ->
            StatisticsTable(
                title = stringResource(R.string.statistics_table_title, stringResource(value), stringResource(unit)),
                rows = rows.map { (label, group) -> label to select(group) },
            )
        }
    }
}

/** The last row is the total. */
@Composable
private fun StatisticsTable(title: String, rows: List<Pair<Int, ValueStatistics>>) {
    Column {
        Text(
            title,
            modifier = Modifier.padding(bottom = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        TableRow(
            label = stringResource(R.string.analysis_time_of_day),
            cells = listOf(R.string.statistics_max, R.string.statistics_mean, R.string.statistics_min)
                .map { stringResource(it) },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider()
        rows.forEachIndexed { index, (label, values) ->
            val isTotal = index == rows.lastIndex
            if (isTotal) HorizontalDivider()
            TableRow(
                label = stringResource(label),
                cells = listOf(values.max, values.mean, values.min).map { it.toString() },
                fontWeight = if (isTotal) FontWeight.Bold else null,
            )
        }
    }
}

@Composable
private fun TableRow(
    label: String,
    cells: List<String>,
    color: Color = MaterialTheme.colorScheme.onSurface,
    fontWeight: FontWeight? = null,
) {
    val style = MaterialTheme.typography.bodyMedium
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(LABEL_WEIGHT), color = color, fontWeight = fontWeight, style = style)
        cells.forEach {
            Text(
                it,
                Modifier.weight(1f),
                color = color,
                fontWeight = fontWeight,
                textAlign = TextAlign.End,
                style = style,
            )
        }
    }
}

/**
 * Max, mean and min of systolic and diastolic per weekday, starting on [firstDayOfWeek]. With [fillHeight] the
 * chart takes the height [modifier] leaves, else [CHART_HEIGHT].
 */
@Composable
private fun WeekdayChart(
    statistics: Statistics,
    firstDayOfWeek: DayOfWeek,
    modifier: Modifier = Modifier,
    fillHeight: Boolean = false,
) {
    val locale = LocalConfiguration.current.locales[0]
    val days = weekFrom(firstDayOfWeek)
    val systolic = MaterialTheme.colorScheme.primary
    val diastolic = MaterialTheme.colorScheme.tertiary
    Column(modifier) {
        Text(
            stringResource(R.string.statistics_by_weekday),
            modifier = Modifier.padding(bottom = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        RangeChart(
            categories = days.map { it.shortName(locale) },
            series = listOf(
                RangeSeries(systolic, days.map { statistics.byWeekday[it]?.systolic }),
                RangeSeries(diastolic, days.map { statistics.byWeekday[it]?.diastolic }),
            ),
            modifier = Modifier.fillMaxWidth().then(if (fillHeight) Modifier.weight(1f) else Modifier.height(CHART_HEIGHT)),
        )
        ChartLegend(
            items = listOf(
                stringResource(R.string.field_systolic) to systolic,
                stringResource(R.string.field_diastolic) to diastolic,
            ),
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            stringResource(R.string.statistics_chart_explanation),
            modifier = Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The seven days of a week starting on [first]. */
internal fun weekFrom(first: DayOfWeek): List<DayOfWeek> = List(7) { first.plus(it.toLong()) }

/** Capitalised, as standalone weekday names are lowercase in many languages. */
internal fun DayOfWeek.shortName(locale: Locale): String =
    getDisplayName(TextStyle.SHORT_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) }

private const val LABEL_WEIGHT = 1.5f
private val CHART_HEIGHT = 240.dp
/** Of the whole chart section, so the chart itself keeps about [CHART_HEIGHT] in landscape. */
private val FULL_SCREEN_CHART_MIN_HEIGHT = 360.dp
