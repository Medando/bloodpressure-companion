package de.medando.bloodpressure.ui.export

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.DateRange
import de.medando.bloodpressure.domain.model.PaperSize
import de.medando.bloodpressure.domain.model.Period
import de.medando.bloodpressure.domain.model.ReportOptions
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.ui.analysis.BasisToggles
import de.medando.bloodpressure.ui.analysis.ReadingFilterFields
import de.medando.bloodpressure.ui.rememberIs24HourFormat

/** Stateful entry point: wires the ViewModel to [ExportContent] and hands exported files to the share sheet. */
@Composable
fun ExportScreen(viewModel: ExportViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val is24Hour = rememberIs24HourFormat()
    val context = LocalContext.current
    val activity = LocalActivity.current
    DisposableEffect(viewModel) {
        viewModel.onOpen()
        // A rotation recreates the screen within the same visit.
        onDispose { if (activity?.isChangingConfigurations != true) viewModel.onLeave() }
    }
    LaunchedEffect(uiState.share) {
        val file = uiState.share ?: return@LaunchedEffect
        val uri = file.uri.toUri()
        val send = Intent(Intent.ACTION_SEND)
            .setType(file.mimeType)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // Lets the share sheet preview the file.
        send.clipData = ClipData.newRawUri(null, uri)
        context.startActivity(Intent.createChooser(send, null))
        viewModel.onShared()
    }
    ExportContent(
        uiState = uiState,
        onPeriodChange = viewModel::onPeriodChange,
        onTimeOfDayChange = viewModel::onTimeOfDayChange,
        onCustomPeriodChange = viewModel::onCustomPeriodChange,
        onReportOptionsChange = viewModel::onReportOptionsChange,
        onExportCsv = viewModel::onExportCsv,
        onExportPdf = { viewModel.onExportPdf(is24Hour) },
        onFailureShown = viewModel::onFailureShown,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportContent(
    uiState: ExportUiState,
    onPeriodChange: (Period) -> Unit,
    onTimeOfDayChange: (TimeOfDay?) -> Unit,
    onCustomPeriodChange: (DateRange) -> Unit,
    onReportOptionsChange: ((ReportOptions) -> ReportOptions) -> Unit,
    onExportCsv: () -> Unit,
    onExportPdf: () -> Unit,
    onFailureShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val failure = stringResource(R.string.export_failed)
    val currentOnFailureShown by rememberUpdatedState(onFailureShown)
    LaunchedEffect(uiState.isFailed) {
        if (uiState.isFailed) {
            snackbarHostState.showSnackbar(failure)
            currentOnFailureShown()
        }
    }
    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.nav_export)) }) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        if (!uiState.isLoaded) return@Scaffold
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            // Capped so the content doesn't stretch across large windows.
            Column(
                modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ReadingFilterFields(uiState.filter, onPeriodChange, onTimeOfDayChange, onCustomPeriodChange)
                Text(
                    text = uiState.readings.size.let { pluralStringResource(R.plurals.analysis_reading_count, it, it) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (uiState.readings.isEmpty()) {
                    Text(
                        text = stringResource(R.string.statistics_empty_text),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                // One card per format.
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    ExportCard(
                        title = stringResource(R.string.export_csv_title),
                        text = stringResource(R.string.export_csv_text),
                        action = stringResource(R.string.action_export_csv),
                        enabled = uiState.canExport,
                        onClick = onExportCsv,
                    )
                    ExportCard(
                        title = stringResource(R.string.export_pdf_title),
                        text = stringResource(R.string.export_pdf_text),
                        action = stringResource(R.string.action_export_pdf),
                        enabled = uiState.canExportPdf,
                        onClick = onExportPdf,
                    ) {
                        ReportOptionsFields(uiState.report, uiState.paperSize, onReportOptionsChange)
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportCard(
    title: String,
    text: String,
    action: String,
    enabled: Boolean,
    onClick: () -> Unit,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text,
                modifier = Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            content()
            Button(
                onClick = onClick,
                modifier = Modifier.align(Alignment.End).padding(top = 16.dp),
                enabled = enabled,
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            ) {
                Icon(
                    painterResource(R.drawable.ic_share),
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize),
                )
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text(action)
            }
        }
    }
}

/** Paper size, then a checkbox per part of the report; details belong to the values table. */
@Composable
private fun ReportOptionsFields(
    options: ReportOptions,
    paperSize: PaperSize,
    onChange: ((ReportOptions) -> ReportOptions) -> Unit,
) {
    OptionsLabel(stringResource(R.string.export_paper_size))
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        PaperSize.entries.forEachIndexed { index, size ->
            SegmentedButton(
                selected = size == paperSize,
                onClick = { onChange { it.copy(paperSize = size) } },
                shape = SegmentedButtonDefaults.itemShape(index, PaperSize.entries.size),
                label = { Text(stringResource(size.label)) },
            )
        }
    }
    OptionsLabel(stringResource(R.string.export_content))
    OptionCheckbox(R.string.report_values, options.values) { on -> onChange { it.copy(values = on) } }
    OptionCheckbox(R.string.report_details, options.details, enabled = options.values, indented = true) { on ->
        onChange { it.copy(details = on) }
    }
    OptionCheckbox(R.string.report_statistics, options.statistics) { on -> onChange { it.copy(statistics = on) } }
    OptionCheckbox(R.string.report_distribution, options.distribution) { on -> onChange { it.copy(distribution = on) } }
    OptionCheckbox(R.string.report_readings_chart, options.readingsChart) { on -> onChange { it.copy(readingsChart = on) } }
    OptionCheckbox(R.string.report_means_chart, options.meansChart) { on -> onChange { it.copy(meansChart = on) } }
    OptionCheckbox(R.string.report_distribution_chart, options.distributionChart) { on ->
        onChange { it.copy(distributionChart = on) }
    }
    if (options.distribution || options.distributionChart) {
        Spacer(Modifier.size(8.dp))
        BasisToggles(options.distributionBasis) { basis -> onChange { it.copy(distributionBasis = basis) } }
    }
    if (!options.hasContent) {
        Text(
            stringResource(R.string.export_content_empty),
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun OptionsLabel(text: String) {
    Text(
        text,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The whole row toggles, so the target spans the label. */
@Composable
private fun OptionCheckbox(
    @StringRes label: Int,
    checked: Boolean,
    enabled: Boolean = true,
    indented: Boolean = false,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange)
            .padding(start = if (indented) 32.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(
            stringResource(label),
            modifier = Modifier.padding(start = 16.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        )
    }
}

@get:StringRes
private val PaperSize.label: Int
    get() = when (this) {
        PaperSize.A4 -> R.string.paper_size_a4
        PaperSize.LETTER -> R.string.paper_size_letter
    }
