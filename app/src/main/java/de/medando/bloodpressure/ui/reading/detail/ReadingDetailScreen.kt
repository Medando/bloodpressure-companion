package de.medando.bloodpressure.ui.reading.detail

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.medando.bloodpressure.R
import de.medando.bloodpressure.ui.reading.label
import de.medando.bloodpressure.ui.reading.list.ReadingItem
import de.medando.bloodpressure.ui.reading.list.band
import de.medando.bloodpressure.ui.rememberIs24HourFormat
import de.medando.bloodpressure.ui.timeFormatter
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.time.Duration

/** Stateful entry point: wires the ViewModel for reading [id] to [ReadingDetailContent]. */
@Composable
fun ReadingDetailScreen(
    id: Long,
    onEdit: () -> Unit,
    onDone: () -> Unit,
    viewModel: ReadingDetailViewModel = hiltViewModel<ReadingDetailViewModel, ReadingDetailViewModel.Factory> { it.create(id) },
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnDone by rememberUpdatedState(onDone)
    LaunchedEffect(uiState.isGone) {
        if (uiState.isGone) currentOnDone()
    }
    ReadingDetailContent(uiState = uiState, onEdit = onEdit, onDelete = viewModel::delete, onBack = onDone)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingDetailContent(
    uiState: ReadingDetailUiState,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val item = uiState.item

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.reading_detail_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (item != null) {
                        IconButton(onClick = onEdit) {
                            Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.action_edit_reading))
                        }
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.action_delete_reading))
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (item == null) return@Scaffold
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            // Capped so the details don't stretch across large windows.
            Column(modifier = Modifier.widthIn(max = 600.dp).padding(vertical = 8.dp)) {
                Summary(item)
                Details(item)
            }
        }
    }

    if (confirmDelete && item != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.reading_delete_title)) },
            text = { Text(stringResource(R.string.reading_delete_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

/** Date and time, the values and the category, banded like the list row. */
@Composable
private fun Summary(item: ReadingItem) {
    val locale = LocalConfiguration.current.locales[0]
    val is24Hour = rememberIs24HourFormat()
    val dateFormat = remember(locale) { detailDateFormatter(locale) }
    val timeFormat = remember(locale, is24Hour) { timeFormatter(locale, is24Hour) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Box(
            Modifier
                .width(6.dp)
                .fillMaxHeight()
                .background(colorResource(item.category.band), RoundedCornerShape(3.dp)),
        )
        Column(modifier = Modifier.weight(1f).padding(start = 16.dp)) {
            Text(
                stringResource(R.string.readings_date_time, dateFormat(item.measuredAt), timeFormat(item.measuredAt.toLocalTime())),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    stringResource(R.string.reading_detail_pressure, item.reading.systolic, item.reading.diastolic),
                    style = MaterialTheme.typography.displayMedium,
                    color = if (item.isAboveTarget) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
                Text(
                    stringResource(R.string.unit_mmhg),
                    modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Text(stringResource(item.category.label), style = MaterialTheme.typography.titleMedium)
            if (item.isAboveTarget) {
                Text(
                    stringResource(R.string.readings_above_target),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun Details(item: ReadingItem) {
    val reading = item.reading
    val locale = LocalConfiguration.current.locales[0]
    val sleepFormat = remember(locale) { sleepFormatter(locale) }
    val none = stringResource(R.string.option_none)
    Detail(R.string.field_pulse, stringResource(R.string.readings_pulse, reading.pulse))
    Detail(R.string.field_pulse_pressure, stringResource(R.string.reading_detail_mmhg, reading.pulsePressure))
    Detail(R.string.field_site, reading.site?.let { stringResource(it.label) } ?: none)
    Detail(R.string.field_position, reading.position?.let { stringResource(it.label) } ?: none)
    Detail(R.string.field_device, reading.device ?: none)
    Detail(R.string.field_sleep, reading.sleep?.let(sleepFormat) ?: none)
    reading.comment?.let { Detail(R.string.field_comment, it) }
}

@Composable
private fun Detail(@StringRes label: Int, value: String) {
    ListItem(
        overlineContent = { Text(stringResource(label)) },
        headlineContent = { Text(value) },
    )
}

/** Weekday and full date with the year, e.g. "Saturday, November 14, 2026". */
internal fun detailDateFormatter(locale: Locale): (LocalDateTime) -> String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale).let { format -> { format.format(it) } }

/** Hours and minutes in the locale's short units, leaving out a zero part, e.g. "7 hr, 30 min". */
internal fun sleepFormatter(locale: Locale): (Duration) -> String {
    val format = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT)
    return { duration ->
        duration.toComponents { hours, minutes, _, _ ->
            val parts = listOfNotNull(
                Measure(hours, MeasureUnit.HOUR).takeIf { hours > 0 },
                Measure(minutes, MeasureUnit.MINUTE).takeIf { minutes > 0 || hours == 0L },
            )
            format.formatMeasures(*parts.toTypedArray())
        }
    }
}
