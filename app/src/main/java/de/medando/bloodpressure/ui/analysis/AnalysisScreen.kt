package de.medando.bloodpressure.ui.analysis

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.AnalysisSelection
import de.medando.bloodpressure.domain.model.AnalysisTab
import de.medando.bloodpressure.domain.model.ClassificationBasis
import de.medando.bloodpressure.domain.model.Period
import de.medando.bloodpressure.domain.model.TimeOfDay

/** `null` is any time of day. */
private val TIME_OF_DAY_OPTIONS = listOf(null) + TimeOfDay.entries

/** Stateful entry point: wires the ViewModel to [AnalysisContent]. */
@Composable
fun AnalysisScreen(viewModel: AnalysisViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    AnalysisContent(
        uiState = uiState,
        onPeriodChange = viewModel::onPeriodChange,
        onTimeOfDayChange = viewModel::onTimeOfDayChange,
        onTabChange = viewModel::onTabChange,
        onBasisChange = viewModel::onBasisChange,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalysisContent(
    uiState: AnalysisUiState,
    onPeriodChange: (Period) -> Unit,
    onTimeOfDayChange: (TimeOfDay?) -> Unit,
    onTabChange: (AnalysisTab) -> Unit,
    onBasisChange: (ClassificationBasis) -> Unit,
    modifier: Modifier = Modifier,
) {
    var fullScreen by rememberSaveable { mutableStateOf<AnalysisTab?>(null) }
    // Here, so the tab and its full-screen view share the tapped reading; by id, so it follows the reading.
    var chartSelectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_analysis)) },
                actions = {
                    if (uiState.hasFullScreen) {
                        IconButton(onClick = { fullScreen = uiState.selection.tab }) {
                            Icon(painterResource(R.drawable.ic_fullscreen), stringResource(R.string.action_full_screen))
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (!uiState.isLoaded) return@Scaffold
        val selection = uiState.selection
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SelectionFields(selection, onPeriodChange, onTimeOfDayChange)
            AnalysisTabs(selection.tab, onTabChange)
            Text(
                text = uiState.readings.size.let { pluralStringResource(R.plurals.analysis_reading_count, it, it) },
                modifier = Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            when (selection.tab) {
                AnalysisTab.CHART -> ChartTab(
                    uiState.readings,
                    uiState.targetRange,
                    uiState.zone,
                    uiState.firstDayOfWeek,
                    chartSelectedId,
                    { chartSelectedId = it },
                    Modifier.weight(1f),
                )
                AnalysisTab.STATISTICS -> StatisticsTab(uiState.statistics, uiState.firstDayOfWeek, Modifier.weight(1f))
                AnalysisTab.DISTRIBUTION ->
                    DistributionTab(uiState.distribution, selection.basis, onBasisChange, Modifier.weight(1f))
            }
        }
        val selectionLabel = stringResource(
            R.string.analysis_selection,
            stringResource(selection.filter.period.label),
            stringResource(selection.filter.timeOfDay.label),
        )
        when (fullScreen) {
            AnalysisTab.CHART -> ChartFullScreen(
                readings = uiState.readings,
                targetRange = uiState.targetRange,
                zone = uiState.zone,
                firstDayOfWeek = uiState.firstDayOfWeek,
                selectedId = chartSelectedId,
                onSelect = { chartSelectedId = it },
                selection = selectionLabel,
                onClose = { fullScreen = null },
            )
            AnalysisTab.STATISTICS -> StatisticsFullScreen(
                statistics = uiState.statistics,
                firstDayOfWeek = uiState.firstDayOfWeek,
                selection = selectionLabel,
                onClose = { fullScreen = null },
            )
            else -> Unit
        }
    }
}

private val AnalysisUiState.hasFullScreen: Boolean
    get() = when (selection.tab) {
        AnalysisTab.CHART -> readings.size >= CHART_MIN_READINGS
        AnalysisTab.STATISTICS -> statistics.total != null
        AnalysisTab.DISTRIBUTION -> false
    }

/** Side by side where the longest option fits into both fields, else stacked. */
@Composable
private fun SelectionFields(
    selection: AnalysisSelection,
    onPeriodChange: (Period) -> Unit,
    onTimeOfDayChange: (TimeOfDay?) -> Unit,
) {
    val labels = (Period.entries.map { it.label } + TIME_OF_DAY_OPTIONS.map { it.label }).map { stringResource(it) }
    val fieldWidth = widestText(labels, MaterialTheme.typography.bodyLarge) + FIELD_CHROME
    // Held here, so an open menu stays open when the fields move between side by side and stacked.
    var periodExpanded by rememberSaveable { mutableStateOf(false) }
    var timeOfDayExpanded by rememberSaveable { mutableStateOf(false) }
    val period = @Composable { modifier: Modifier ->
        SelectionField(
            label = stringResource(R.string.analysis_period),
            selected = selection.filter.period,
            options = Period.entries,
            optionLabel = { stringResource(it.label) },
            onSelect = onPeriodChange,
            expanded = periodExpanded,
            onExpandedChange = { periodExpanded = it },
            modifier = modifier,
        )
    }
    val timeOfDay = @Composable { modifier: Modifier ->
        SelectionField(
            label = stringResource(R.string.analysis_time_of_day),
            selected = selection.filter.timeOfDay,
            options = TIME_OF_DAY_OPTIONS,
            optionLabel = { stringResource(it.label) },
            onSelect = onTimeOfDayChange,
            expanded = timeOfDayExpanded,
            onExpandedChange = { timeOfDayExpanded = it },
            modifier = modifier,
        )
    }
    // Capped so the fields don't stretch across large windows.
    BoxWithConstraints(Modifier.padding(16.dp).widthIn(max = 600.dp)) {
        if (fieldWidth * 2 + FIELD_SPACING <= maxWidth) {
            Row(horizontalArrangement = Arrangement.spacedBy(FIELD_SPACING)) {
                period(Modifier.weight(1f))
                timeOfDay(Modifier.weight(1f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                period(Modifier.fillMaxWidth())
                timeOfDay(Modifier.fillMaxWidth())
            }
        }
    }
}

/** Fixed tabs while every label fits on one line, else scrollable, so no label breaks mid-word. */
@Composable
private fun AnalysisTabs(selected: AnalysisTab, onSelect: (AnalysisTab) -> Unit) {
    val tabs = AnalysisTab.entries
    val tabWidth = widestText(tabs.map { stringResource(it.label) }, MaterialTheme.typography.titleSmall) + TAB_PADDING
    val content = @Composable {
        tabs.forEach { tab ->
            Tab(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                text = { Text(stringResource(tab.label)) },
            )
        }
    }
    BoxWithConstraints {
        if (tabWidth * tabs.size <= maxWidth) {
            PrimaryTabRow(selectedTabIndex = selected.ordinal, tabs = content)
        } else {
            PrimaryScrollableTabRow(selectedTabIndex = selected.ordinal, edgePadding = 0.dp, tabs = content)
        }
    }
}

/** Width of the widest of [texts] on one line. */
@Composable
private fun widestText(texts: List<String>, style: TextStyle): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(texts, style, density) {
        with(density) { texts.maxOf { measurer.measure(it, style, softWrap = false).size.width }.toDp() }
    }
}

private val FIELD_SPACING = 16.dp

/** A tab's horizontal padding around its label. */
private val TAB_PADDING = 32.dp

/** An outlined field's start padding plus its trailing icon slot, around the value text. */
private val FIELD_CHROME = 72.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> SelectionField(
    label: String,
    selected: T,
    options: List<T>,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = onExpandedChange, modifier = modifier) {
        OutlinedTextField(
            value = optionLabel(selected),
            onValueChange = {},
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            singleLine = true,
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { onExpandedChange(false) }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        onExpandedChange(false)
                        onSelect(option)
                    },
                    modifier = Modifier.semantics { this.selected = option == selected },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

@get:StringRes
private val Period.label: Int
    get() = when (this) {
        Period.TODAY -> R.string.period_today
        Period.CURRENT_WEEK -> R.string.period_current_week
        Period.LAST_7_DAYS -> R.string.period_last_7_days
        Period.CURRENT_MONTH -> R.string.period_current_month
        Period.LAST_30_DAYS -> R.string.period_last_30_days
        Period.CURRENT_YEAR -> R.string.period_current_year
        Period.LAST_365_DAYS -> R.string.period_last_365_days
        Period.ALL -> R.string.period_all
    }

@get:StringRes
internal val TimeOfDay?.label: Int
    get() = when (this) {
        null -> R.string.time_of_day_all
        TimeOfDay.MORNING -> R.string.time_of_day_morning
        TimeOfDay.AFTERNOON -> R.string.time_of_day_afternoon
        TimeOfDay.EVENING -> R.string.time_of_day_evening
        TimeOfDay.NIGHT -> R.string.time_of_day_night
    }

@get:StringRes
private val AnalysisTab.label: Int
    get() = when (this) {
        AnalysisTab.CHART -> R.string.analysis_tab_chart
        AnalysisTab.STATISTICS -> R.string.analysis_tab_statistics
        AnalysisTab.DISTRIBUTION -> R.string.analysis_tab_distribution
    }
