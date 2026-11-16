package de.medando.bloodpressure.ui.settings

import android.app.LocaleManager
import android.content.Context
import android.icu.text.DateFormat as IcuDateFormat
import android.icu.util.TimeZone
import android.provider.Settings
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.domain.model.TimesOfDay
import de.medando.bloodpressure.domain.model.systemFirstDayOfWeek
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

/** `null` is "System default". Locales start their week on one of these days (except the Maldives' Friday). */
private val FIRST_DAY_OPTIONS = listOf(null, DayOfWeek.MONDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

/** Stateful entry point: wires the ViewModel to [SettingsContent]. */
@Composable
fun SettingsScreen(viewModel: SettingsViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    SettingsContent(
        uiState = uiState,
        onFirstDayOfWeekChange = viewModel::onFirstDayOfWeekChange,
        onTimeOfDayStartChange = viewModel::onTimeOfDayStartChange,
    )
}

/** Add further preferences as rows (and section headers) to the column. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    uiState: SettingsUiState,
    onFirstDayOfWeekChange: (DayOfWeek?) -> Unit,
    onTimeOfDayStartChange: (TimeOfDay, LocalTime) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Pinned: the bar stays in place and takes on a container colour while the rows scroll beneath it.
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.nav_settings)) }, scrollBehavior = scrollBehavior)
        },
    ) { innerPadding ->
        if (!uiState.isLoaded) return@Scaffold
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            FirstDayOfWeekPreference(uiState.settings.firstDayOfWeek, onFirstDayOfWeekChange)
            TimesOfDayPreferences(uiState.settings.timesOfDay, onTimeOfDayStartChange)
        }
    }
}

@Composable
private fun FirstDayOfWeekPreference(day: DayOfWeek?, onChange: (DayOfWeek?) -> Unit) {
    // Read from the configuration, so a locale change updates the names.
    val locale = LocalConfiguration.current.locales[0]
    val systemFirstDay = systemFirstDayOfWeek(systemLocale(LocalContext.current))
    val title = stringResource(R.string.settings_first_day_of_week)
    var showDialog by rememberSaveable { mutableStateOf(false) }
    // A stored day outside the offered ones (e.g. from a backup) is listed too, so one option is always selected.
    val options = if (day in FIRST_DAY_OPTIONS) FIRST_DAY_OPTIONS else FIRST_DAY_OPTIONS + day

    PreferenceRow(title = title, value = firstDayLabel(day, systemFirstDay, locale), onClick = { showDialog = true })

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(title) },
            text = {
                Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                    options.forEach { option ->
                        RadioOption(
                            label = firstDayLabel(option, systemFirstDay, locale),
                            selected = option == day,
                            onClick = {
                                showDialog = false
                                onChange(option)
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun TimesOfDayPreferences(timesOfDay: TimesOfDay, onChange: (TimeOfDay, LocalTime) -> Unit) {
    val context = LocalContext.current
    // The 12/24-hour choice is no configuration change, so it's read again whenever the screen resumes.
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val is24Hour = remember(lifecycleState) { is24HourFormat(context) }
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale, is24Hour) { timeFormatter(locale, is24Hour) }
    var editing by rememberSaveable { mutableStateOf<TimeOfDay?>(null) }

    SectionHeader(stringResource(R.string.settings_times_of_day))
    TimeOfDay.entries.forEach { timeOfDay ->
        PreferenceRow(
            title = stringResource(timeOfDay.startTitle),
            value = formatter(timesOfDay.start(timeOfDay)),
            onClick = { editing = timeOfDay },
        )
    }

    editing?.let { timeOfDay ->
        TimeOfDayStartDialog(
            timeOfDay = timeOfDay,
            timesOfDay = timesOfDay,
            is24Hour = is24Hour,
            formatter = formatter,
            onConfirm = {
                editing = null
                onChange(timeOfDay, it)
            },
            onDismiss = { editing = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeOfDayStartDialog(
    timeOfDay: TimeOfDay,
    timesOfDay: TimesOfDay,
    is24Hour: Boolean,
    formatter: (LocalTime) -> String,
    onConfirm: (LocalTime) -> Unit,
    onDismiss: () -> Unit,
) {
    val current = timesOfDay.start(timeOfDay)
    val state = rememberTimePickerState(current.hour, current.minute, is24Hour)
    var textInput by rememberSaveable { mutableStateOf(false) }
    val picked = LocalTime.of(state.hour, state.minute)
    val valid = timesOfDay.withStart(timeOfDay, picked).isValid

    TimePickerDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(timeOfDay.startTitle)) },
        confirmButton = {
            TextButton(onClick = { onConfirm(picked) }, enabled = valid) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        // Not TimePickerDialogDefaults.DisplayModeToggle: its content description names the current mode, not the target.
        modeToggleButton = {
            IconButton(onClick = { textInput = !textInput }) {
                if (textInput) {
                    Icon(painterResource(R.drawable.ic_schedule), stringResource(R.string.action_time_picker_dial))
                } else {
                    Icon(painterResource(R.drawable.ic_keyboard), stringResource(R.string.action_time_picker_text_input))
                }
            }
        },
    ) {
        if (textInput) TimeInput(state) else TimePicker(state)
        if (!valid) {
            val entries = TimeOfDay.entries
            val previous = timesOfDay.start(entries[(timeOfDay.ordinal + entries.size - 1) % entries.size])
            val next = timesOfDay.start(entries[(timeOfDay.ordinal + 1) % entries.size])
            Text(
                text = stringResource(
                    R.string.settings_time_of_day_start_range,
                    formatter(previous),
                    formatter(next),
                ),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        modifier = Modifier
            .padding(start = 16.dp, top = 24.dp, end = 16.dp, bottom = 8.dp)
            .semantics { heading() },
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmall,
    )
}

@Composable
private fun PreferenceRow(title: String, value: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        modifier = Modifier.clickable(onClick = onClick),
        supportingContent = { Text(value) },
    )
}

@Composable
private fun RadioOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The row handles clicks and semantics.
        RadioButton(selected = selected, onClick = null)
        Text(label, modifier = Modifier.padding(start = 16.dp))
    }
}

@Composable
private fun firstDayLabel(day: DayOfWeek?, systemFirstDay: DayOfWeek, locale: Locale): String =
    if (day == null) {
        stringResource(R.string.settings_first_day_of_week_system, systemFirstDay.displayName(locale))
    } else {
        day.displayName(locale)
    }

/**
 * The device's locale with its regional preferences. With a per-app language the configuration locale is
 * the app's, which says nothing about the user's calendar.
 */
internal fun systemLocale(context: Context): Locale =
    context.getSystemService(LocaleManager::class.java).systemLocales[0]

/**
 * The device's 12/24-hour choice. Its "use locale default" follows the system locale, not a per-app language,
 * like [systemLocale] for the first day of week.
 */
internal fun is24HourFormat(context: Context): Boolean =
    Settings.System.getString(context.contentResolver, Settings.System.TIME_12_24)?.let { it == "24" }
        ?: DateFormat.getBestDateTimePattern(systemLocale(context), "jm").contains('H')

/** Short time in the locale's style. ICU, as its patterns may use letters java.time doesn't know. */
internal fun timeFormatter(locale: Locale, is24Hour: Boolean): (LocalTime) -> String {
    val format = IcuDateFormat.getInstanceForSkeleton(if (is24Hour) "Hm" else "hm", locale)
        .apply { timeZone = TimeZone.GMT_ZONE }
    return { time -> format.format(Date(time.toSecondOfDay() * 1000L)) }
}

@get:StringRes
private val TimeOfDay.startTitle: Int
    get() = when (this) {
        TimeOfDay.MORNING -> R.string.settings_morning_start
        TimeOfDay.AFTERNOON -> R.string.settings_afternoon_start
        TimeOfDay.EVENING -> R.string.settings_evening_start
        TimeOfDay.NIGHT -> R.string.settings_night_start
    }

/** Capitalised, as standalone weekday names are lowercase in many languages. */
internal fun DayOfWeek.displayName(locale: Locale): String =
    getDisplayName(TextStyle.FULL_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) }
