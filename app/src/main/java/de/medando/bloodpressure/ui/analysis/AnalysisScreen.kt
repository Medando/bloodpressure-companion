package de.medando.bloodpressure.ui.analysis

import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.medando.bloodpressure.R
import de.medando.bloodpressure.common.label
import de.medando.bloodpressure.domain.model.AnalysisTab
import de.medando.bloodpressure.domain.model.CHART_MIN_READINGS
import de.medando.bloodpressure.domain.model.ClassificationBasis
import de.medando.bloodpressure.domain.model.DateRange
import de.medando.bloodpressure.domain.model.Period
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.ui.HelpAction
import de.medando.bloodpressure.ui.TopBarTitle
import kotlin.math.roundToInt

/** Stateful entry point: wires the ViewModel to [AnalysisContent]. */
@Composable
fun AnalysisScreen(onOpenHelp: () -> Unit, viewModel: AnalysisViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    AnalysisContent(
        uiState = uiState,
        onPeriodChange = viewModel::onPeriodChange,
        onTimeOfDayChange = viewModel::onTimeOfDayChange,
        onCustomPeriodChange = viewModel::onCustomPeriodChange,
        onTabChange = viewModel::onTabChange,
        onBasisChange = viewModel::onBasisChange,
        onOpenHelp = onOpenHelp,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalysisContent(
    uiState: AnalysisUiState,
    onPeriodChange: (Period) -> Unit,
    onTimeOfDayChange: (TimeOfDay?) -> Unit,
    onCustomPeriodChange: (DateRange) -> Unit,
    onTabChange: (AnalysisTab) -> Unit,
    onBasisChange: (ClassificationBasis) -> Unit,
    onOpenHelp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var fullScreen by rememberSaveable { mutableStateOf<AnalysisTab?>(null) }
    // Here, so the tab and its full-screen view share the tapped reading; by id, so it follows the reading.
    var chartSelectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { TopBarTitle(stringResource(R.string.nav_analysis)) },
                actions = {
                    if (uiState.hasFullScreen) {
                        IconButton(onClick = { fullScreen = uiState.selection.tab }) {
                            Icon(painterResource(R.drawable.ic_fullscreen), stringResource(R.string.action_full_screen))
                        }
                    }
                    HelpAction(onOpenHelp)
                },
            )
        },
    ) { innerPadding ->
        if (!uiState.isLoaded) return@Scaffold
        val selection = uiState.selection
        CollapsingHeader(
            header = {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    ReadingFilterFields(selection.filter, onPeriodChange, onTimeOfDayChange, onCustomPeriodChange)
                    AnalysisTabs(selection.tab, onTabChange)
                    Text(
                        text = uiState.readings.size.let { pluralStringResource(R.plurals.analysis_reading_count, it, it) },
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            when (selection.tab) {
                AnalysisTab.CHART -> ChartTab(
                    uiState.readings,
                    uiState.targetRange,
                    uiState.zone,
                    uiState.firstDayOfWeek,
                    chartSelectedId,
                    { chartSelectedId = it },
                )
                AnalysisTab.STATISTICS -> StatisticsTab(uiState.statistics, uiState.firstDayOfWeek)
                AnalysisTab.DISTRIBUTION -> DistributionTab(uiState.distribution, selection.basis, onBasisChange)
            }
        }
        val selectionLabel = stringResource(
            R.string.analysis_selection,
            periodText(selection.filter),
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

/**
 * [header] above [content], which gets the rest of the height. Scrolling [content] up first scrolls [header] away,
 * so the content has room on short screens such as phones in landscape; scrolling down at its top brings it back.
 * Dragging the header moves it too, so content without room or without scrolling can still be uncovered.
 */
@Composable
private fun CollapsingHeader(
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val state = rememberSaveable(saver = CollapsingHeaderState.Saver) { CollapsingHeaderState() }
    val draggableHeader = @Composable {
        Box(Modifier.draggable(rememberDraggableState { state.scrollBy(it) }, Orientation.Vertical)) { header() }
    }
    Layout(
        contents = listOf(draggableHeader, content),
        modifier = modifier.clipToBounds().nestedScroll(state.connection),
    ) { (headerMeasurables, contentMeasurables), constraints ->
        val headerPlaceable = headerMeasurables.single()
            .measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        state.headerHeight = headerPlaceable.height
        val visibleHeader = headerPlaceable.height + state.offset.roundToInt().coerceAtLeast(-headerPlaceable.height)
        val contentHeight = (constraints.maxHeight - visibleHeader).coerceAtLeast(0)
        val contentPlaceable = contentMeasurables.single()
            .measure(constraints.copy(minHeight = contentHeight, maxHeight = contentHeight))
        layout(constraints.maxWidth, constraints.maxHeight) {
            headerPlaceable.place(0, visibleHeader - headerPlaceable.height)
            contentPlaceable.place(0, visibleHeader)
        }
    }
}

private class CollapsingHeaderState(offset: Float = 0f) {
    /** Set by layout. */
    var headerHeight = 0

    /** How far the header is scrolled away, from 0 to -[headerHeight]; read in layout only. */
    var offset by mutableFloatStateOf(offset)

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            if (available.y < 0) scrollBy(available.y) else Offset.Zero

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            if (available.y > 0) scrollBy(available.y) else Offset.Zero
    }

    fun scrollBy(delta: Float): Offset {
        // Clamped, as the header may have shrunk since the offset was set.
        val previous = offset.coerceIn(-headerHeight.toFloat(), 0f)
        offset = (previous + delta).coerceIn(-headerHeight.toFloat(), 0f)
        return Offset(0f, offset - previous)
    }

    companion object {
        val Saver = Saver<CollapsingHeaderState, Float>(save = { it.offset }, restore = { CollapsingHeaderState(it) })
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
                // Shows the selection also while the indicator is scrolled out of view.
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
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

/** A tab's horizontal padding around its label. */
private val TAB_PADDING = 32.dp

@get:StringRes
private val AnalysisTab.label: Int
    get() = when (this) {
        AnalysisTab.CHART -> R.string.analysis_tab_chart
        AnalysisTab.STATISTICS -> R.string.analysis_tab_statistics
        AnalysisTab.DISTRIBUTION -> R.string.analysis_tab_distribution
    }
