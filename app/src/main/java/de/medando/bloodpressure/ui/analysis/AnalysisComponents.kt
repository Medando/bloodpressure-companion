package de.medando.bloodpressure.ui.analysis

import android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
import android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.DateRange
import de.medando.bloodpressure.domain.model.Period
import de.medando.bloodpressure.domain.model.ReadingFilter
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.ui.TopBarTitle
import de.medando.bloodpressure.ui.dateRangeFormatter
import de.medando.bloodpressure.ui.pickerMillisToDate
import de.medando.bloodpressure.ui.toPickerMillis
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** A tab's content filling the screen, titled with the tab and the [selection]; [content] gets the area below the bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AnalysisFullScreen(
    title: String,
    selection: String,
    onClose: () -> Unit,
    content: @Composable (Modifier) -> Unit,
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
                            TopBarTitle(title)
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
            content(Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding))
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

/** Why a tab has nothing to show. */
@Composable
internal fun AnalysisEmptyState(title: String, text: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            text,
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

internal val CHART_HEIGHT = 240.dp

/** Of a full-screen chart section, so the chart itself keeps about [CHART_HEIGHT] in landscape. */
internal val FULL_SCREEN_CHART_MIN_HEIGHT = 360.dp

/** `null` is any time of day. */
private val TIME_OF_DAY_OPTIONS = listOf(null) + TimeOfDay.entries

/**
 * Period and time-of-day fields: side by side where the longest option fits into both, else stacked. Choosing
 * the custom period asks for its days first.
 */
@Composable
internal fun ReadingFilterFields(
    filter: ReadingFilter,
    onPeriodChange: (Period) -> Unit,
    onTimeOfDayChange: (TimeOfDay?) -> Unit,
    onCustomPeriodChange: (DateRange) -> Unit,
) {
    val periodText = periodText(filter)
    val labels = (Period.entries.map { it.label } + TIME_OF_DAY_OPTIONS.map { it.label }).map { stringResource(it) } +
        periodText
    val fieldWidth = widestText(labels, MaterialTheme.typography.bodyLarge) + FIELD_CHROME
    // Held here, so an open menu stays open when the fields move between side by side and stacked.
    var periodExpanded by rememberSaveable { mutableStateOf(false) }
    var timeOfDayExpanded by rememberSaveable { mutableStateOf(false) }
    var pickingCustom by rememberSaveable { mutableStateOf(false) }
    val period = @Composable { modifier: Modifier ->
        SelectionField(
            label = stringResource(R.string.analysis_period),
            value = periodText,
            selected = filter.period,
            options = Period.entries,
            optionLabel = { stringResource(it.label) },
            onSelect = { if (it == Period.CUSTOM) pickingCustom = true else onPeriodChange(it) },
            expanded = periodExpanded,
            onExpandedChange = { periodExpanded = it },
            modifier = modifier,
        )
    }
    val timeOfDay = @Composable { modifier: Modifier ->
        SelectionField(
            label = stringResource(R.string.analysis_time_of_day),
            value = stringResource(filter.timeOfDay.label),
            selected = filter.timeOfDay,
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
    if (pickingCustom) {
        CustomPeriodDialog(
            initial = filter.custom,
            onConfirm = {
                pickingCustom = false
                onCustomPeriodChange(it)
            },
            onDismiss = { pickingCustom = false },
        )
    }
}

/** The period's name; a custom period's days. */
@Composable
internal fun periodText(filter: ReadingFilter): String {
    val custom = filter.custom
    if (filter.period != Period.CUSTOM || custom == null) return stringResource(filter.period.label)
    val locale = LocalConfiguration.current.locales[0]
    val join = stringResource(R.string.period_custom_range)
    val format = remember(locale, join) { dateRangeFormatter(locale) { from, to -> join.format(from, to) } }
    return format(custom)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomPeriodDialog(initial: DateRange?, onConfirm: (DateRange) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initial?.first?.toPickerMillis(),
        initialSelectedEndDateMillis = initial?.last?.toPickerMillis(),
    )
    val start = state.selectedStartDateMillis
    val end = state.selectedEndDateMillis
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    if (start != null && end != null) {
                        onConfirm(DateRange(pickerMillisToDate(start), pickerMillisToDate(end)))
                    }
                },
                // Null until both days are chosen.
                enabled = start != null && end != null,
            ) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    ) {
        DateRangePicker(
            state = state,
            // Bounded, so the scrolling calendar leaves room for the buttons.
            modifier = Modifier.weight(1f),
            title = {
                Text(
                    stringResource(R.string.period_custom_title),
                    // As the picker's default title.
                    Modifier.padding(start = 64.dp, end = 12.dp, top = 16.dp),
                )
            },
            // Short dates, so both fit on one line; the default's medium format wraps, e.g. in German.
            headline = {
                val locale = LocalConfiguration.current.locales[0]
                val format = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale) }
                val none = stringResource(R.string.option_none)
                Text(
                    stringResource(
                        R.string.period_custom_range,
                        start?.let { format.format(pickerMillisToDate(it)) } ?: none,
                        end?.let { format.format(pickerMillisToDate(it)) } ?: none,
                    ),
                    // As the picker's default headline.
                    Modifier.padding(start = 64.dp, end = 12.dp, bottom = 12.dp),
                    style = MaterialTheme.typography.headlineSmall,
                )
            },
        )
    }
}

/** Width of the widest of [texts] on one line. */
@Composable
internal fun widestText(texts: List<String>, style: TextStyle): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(texts, style, density) {
        with(density) { texts.maxOf { measurer.measure(it, style, softWrap = false).size.width }.toDp() }
    }
}

private val FIELD_SPACING = 16.dp

/** An outlined field's start padding plus its trailing icon slot, around the value text. */
private val FIELD_CHROME = 72.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> SelectionField(
    label: String,
    value: String,
    selected: T,
    options: List<T>,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var fieldWidth by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = onExpandedChange, modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { fieldWidth = with(density) { it.width.toDp() } }
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            singleLine = true,
        )
        // Not ExposedDropdownMenu: that gets only the room above or below the field, a sliver in a short window such
        // as a phone in landscape. This one may cover the field.
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            modifier = Modifier.width(fieldWidth),
        ) {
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
internal val Period.label: Int
    get() = when (this) {
        Period.TODAY -> R.string.period_today
        Period.CURRENT_WEEK -> R.string.period_current_week
        Period.LAST_7_DAYS -> R.string.period_last_7_days
        Period.CURRENT_MONTH -> R.string.period_current_month
        Period.LAST_30_DAYS -> R.string.period_last_30_days
        Period.CURRENT_YEAR -> R.string.period_current_year
        Period.LAST_365_DAYS -> R.string.period_last_365_days
        Period.ALL -> R.string.period_all
        Period.CUSTOM -> R.string.period_custom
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
