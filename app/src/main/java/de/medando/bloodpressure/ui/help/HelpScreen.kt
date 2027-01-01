package de.medando.bloodpressure.ui.help

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.medando.bloodpressure.R
import de.medando.bloodpressure.common.band
import de.medando.bloodpressure.common.label
import de.medando.bloodpressure.domain.model.Category
import de.medando.bloodpressure.domain.model.CategoryLimits
import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.LOW_DIASTOLIC
import de.medando.bloodpressure.domain.model.LOW_SYSTOLIC
import de.medando.bloodpressure.domain.model.ValueLimits
import de.medando.bloodpressure.domain.model.categoryLimits
import de.medando.bloodpressure.ui.TopBarTitle

/** Stateful entry point: wires the ViewModel to [HelpContent]. */
@Composable
fun HelpScreen(onBack: () -> Unit, viewModel: HelpViewModel = hiltViewModel()) {
    val guideline by viewModel.guideline.collectAsStateWithLifecycle()
    HelpContent(selectedGuideline = guideline, onBack = onBack)
}

/** Shows nothing until [selectedGuideline] is known, so its mark doesn't shift the tables. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpContent(
    selectedGuideline: Guideline?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { TopBarTitle(stringResource(R.string.help_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        if (selectedGuideline == null) return@Scaffold
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            // Capped so the text doesn't stretch across large windows.
            Column(
                modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Section(R.string.help_values_title) {
                    Paragraph(stringResource(R.string.help_values_systolic))
                    Paragraph(stringResource(R.string.help_values_diastolic))
                    Paragraph(stringResource(R.string.help_values_pulse))
                }
                Section(R.string.help_measuring_title) {
                    MEASURING_STEPS.forEach { Bullet(stringResource(it)) }
                }
                Section(R.string.help_classification_title) {
                    Paragraph(stringResource(R.string.help_classification_severity))
                    Paragraph(stringResource(R.string.help_classification_low, LOW_SYSTOLIC, LOW_DIASTOLIC))
                    Paragraph(stringResource(R.string.help_classification_home))
                    Paragraph(stringResource(R.string.help_classification_guideline))
                }
                Section(R.string.help_tables_title) {
                    Paragraph(stringResource(R.string.help_tables_text))
                }
                Guideline.entries.forEach { GuidelineTable(it, isSelected = it == selectedGuideline) }
                Section(R.string.disclaimer_title) {
                    Paragraph(stringResource(R.string.help_disclaimer_text))
                }
            }
        }
    }
}

@Composable
private fun Section(@StringRes title: Int, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(title),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
        )
        content()
    }
}

@Composable
private fun Paragraph(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun Bullet(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Paragraph(stringResource(R.string.help_bullet))
        Paragraph(text, Modifier.weight(1f))
    }
}

/** A row per category, colored like the distribution; stacked where columns would break inside words. */
@Composable
private fun GuidelineTable(guideline: Guideline, isSelected: Boolean) {
    Column {
        Text(
            stringResource(guideline.label),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        if (isSelected) {
            Row(
                modifier = Modifier.padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    stringResource(R.string.help_guideline_selected),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        BoxWithConstraints {
            val hasColumns = maxWidth / LocalDensity.current.fontScale >= COLUMNS_MIN_WIDTH
            Column {
                if (hasColumns) {
                    ColumnsHeader()
                    HorizontalDivider()
                }
                guideline.categoryLimits.forEach { if (hasColumns) ColumnsRow(it) else StackedRow(it) }
            }
        }
    }
}

@Composable
private fun ColumnsHeader() {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        HeaderCell(stringResource(R.string.distribution_category), Modifier.weight(CATEGORY_WEIGHT), TextAlign.Start)
        HeaderCell(stringResource(R.string.field_systolic), Modifier.weight(VALUE_WEIGHT))
        Box(Modifier.weight(1f))
        HeaderCell(stringResource(R.string.field_diastolic), Modifier.weight(VALUE_WEIGHT))
    }
}

@Composable
private fun HeaderCell(text: String, modifier: Modifier, textAlign: TextAlign = TextAlign.Center) {
    Text(
        text,
        modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = textAlign,
        style = MaterialTheme.typography.labelMedium,
    )
}

@Composable
private fun ColumnsRow(limits: CategoryLimits) {
    val style = MaterialTheme.typography.bodyMedium
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        CategoryLabel(limits.category, Modifier.weight(CATEGORY_WEIGHT))
        Text(limits.systolic.text(), Modifier.weight(VALUE_WEIGHT), textAlign = TextAlign.Center, style = style)
        Text(
            stringResource(limits.conjunction),
            Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall,
        )
        Text(limits.diastolic.text(), Modifier.weight(VALUE_WEIGHT), textAlign = TextAlign.Center, style = style)
    }
}

@Composable
private fun StackedRow(limits: CategoryLimits) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        CategoryLabel(limits.category)
        Text(
            stringResource(
                R.string.help_limits,
                limits.systolic.text(),
                stringResource(limits.conjunction),
                limits.diastolic.text(),
            ),
            modifier = Modifier.padding(start = SWATCH_SIZE + SWATCH_SPACING),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun CategoryLabel(category: Category, modifier: Modifier = Modifier) {
    Row(modifier, Arrangement.spacedBy(SWATCH_SPACING), Alignment.CenterVertically) {
        Box(Modifier.size(SWATCH_SIZE).background(colorResource(category.band), CircleShape))
        Text(stringResource(category.label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ValueLimits.text(): String = when {
    from != null && to != null -> stringResource(R.string.help_limits_range, from, to)
    from != null -> stringResource(R.string.help_limits_from, from)
    to != null -> stringResource(R.string.help_limits_below, to + 1)
    else -> ""
}

@get:StringRes
private val CategoryLimits.conjunction: Int
    get() = if (needsBoth) R.string.help_limits_and else R.string.help_limits_and_or

private val MEASURING_STEPS = listOf(
    R.string.help_measuring_before,
    R.string.help_measuring_rest,
    R.string.help_measuring_posture,
    R.string.help_measuring_cuff,
    R.string.help_measuring_quiet,
    R.string.help_measuring_repeat,
)

/** At font scale 1.0; larger text needs proportionally more. */
private val COLUMNS_MIN_WIDTH = 320.dp
private const val CATEGORY_WEIGHT = 2f
private const val VALUE_WEIGHT = 1.2f
private val SWATCH_SIZE = 12.dp
private val SWATCH_SPACING = 8.dp
