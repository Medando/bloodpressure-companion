package de.medando.bloodpressure.ui.analysis

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.ClassificationBasis
import de.medando.bloodpressure.domain.model.Distribution
import de.medando.bloodpressure.domain.model.classificationBasis
import de.medando.bloodpressure.domain.model.considersDiastolic
import de.medando.bloodpressure.domain.model.considersSystolic
import de.medando.bloodpressure.ui.reading.label
import de.medando.bloodpressure.ui.reading.list.band

/** Toggles for the values to categorize on, then the pie chart and a table of every category of the guideline. */
@Composable
internal fun DistributionTab(
    distribution: Distribution,
    basis: ClassificationBasis,
    onBasisChange: (ClassificationBasis) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (distribution.total == 0) {
        AnalysisEmptyState(
            stringResource(R.string.statistics_empty_title),
            stringResource(R.string.statistics_empty_text),
            modifier,
        )
        return
    }
    val colors = distribution.shares.map { colorResource(it.category.band) }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        // Capped so the table doesn't stretch across large windows.
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasisToggles(basis, onBasisChange)
            PieChart(
                slices = distribution.shares.zip(colors) { share, color -> PieSlice(share.count, color) },
                modifier = Modifier.size(PIE_SIZE),
            )
            DistributionTable(distribution, colors)
        }
    }
}

/** A chip each for systolic and diastolic; tapping the only one on does nothing. */
@Composable
internal fun BasisToggles(basis: ClassificationBasis, onBasisChange: (ClassificationBasis) -> Unit) {
    val systolic = basis.considersSystolic
    val diastolic = basis.considersDiastolic
    Column(Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.distribution_basis),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BasisChip(R.string.field_systolic, systolic) {
                classificationBasis(!systolic, diastolic)?.let(onBasisChange)
            }
            BasisChip(R.string.field_diastolic, diastolic) {
                classificationBasis(systolic, !diastolic)?.let(onBasisChange)
            }
        }
    }
}

@Composable
private fun BasisChip(@StringRes label: Int, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(stringResource(label)) },
        leadingIcon = if (selected) {
            { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
    )
}

/** A row per category, colored like the pie, then the total; a share rounded down to 0 shows as below 1 %. */
@Composable
private fun DistributionTable(distribution: Distribution, colors: List<Color>) {
    Column(Modifier.fillMaxWidth()) {
        TableRow(
            label = stringResource(R.string.distribution_category),
            count = stringResource(R.string.distribution_count),
            percent = stringResource(R.string.distribution_share),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider()
        distribution.shares.zip(colors).forEach { (share, color) ->
            TableRow(
                label = stringResource(share.category.label),
                count = share.count.toString(),
                percent = when {
                    share.count > 0 && share.percent == 0 -> stringResource(R.string.distribution_percent_below, 1)
                    else -> stringResource(R.string.distribution_percent, share.percent)
                },
                swatch = color,
            )
        }
        HorizontalDivider()
        TableRow(
            label = stringResource(R.string.statistics_total),
            count = distribution.total.toString(),
            percent = stringResource(R.string.distribution_percent, 100),
            fontWeight = FontWeight.Bold,
        )
    }
}

/** Rows without [swatch] keep its space, so all labels line up. */
@Composable
private fun TableRow(
    label: String,
    count: String,
    percent: String,
    swatch: Color? = null,
    color: Color = MaterialTheme.colorScheme.onSurface,
    fontWeight: FontWeight? = null,
) {
    val style = MaterialTheme.typography.bodyMedium
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(SWATCH_SIZE).then(if (swatch != null) Modifier.background(swatch, CircleShape) else Modifier))
        Text(
            label,
            Modifier.weight(LABEL_WEIGHT).padding(start = 8.dp),
            color = color,
            fontWeight = fontWeight,
            style = style,
        )
        listOf(count, percent).forEach {
            Text(it, Modifier.weight(1f), color = color, fontWeight = fontWeight, textAlign = TextAlign.End, style = style)
        }
    }
}

private const val LABEL_WEIGHT = 2f
private val PIE_SIZE = 200.dp
private val SWATCH_SIZE = 12.dp
