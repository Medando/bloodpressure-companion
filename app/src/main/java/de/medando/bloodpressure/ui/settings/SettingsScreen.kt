package de.medando.bloodpressure.ui.settings

import android.content.res.Resources
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import de.medando.bloodpressure.R
import de.medando.bloodpressure.common.label
import de.medando.bloodpressure.domain.model.BACKUP_MIME_TYPE
import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.Settings
import de.medando.bloodpressure.domain.model.TargetRange
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.domain.model.TimesOfDay
import de.medando.bloodpressure.domain.model.defaultTargetRange
import de.medando.bloodpressure.domain.model.effectiveTargetRange
import de.medando.bloodpressure.ui.HelpAction
import de.medando.bloodpressure.ui.TimePickerModeToggle
import de.medando.bloodpressure.ui.TopBarTitle
import de.medando.bloodpressure.ui.openShareSheet
import de.medando.bloodpressure.ui.pickerMillisToDate
import de.medando.bloodpressure.ui.rememberIs24HourFormat
import de.medando.bloodpressure.ui.timeFormatter
import de.medando.bloodpressure.ui.toPickerMillis
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** `null` is "System default". Locales start their week on one of these days (except the Maldives' Friday). */
private val FIRST_DAY_OPTIONS = listOf(null, DayOfWeek.MONDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

private const val MAX_LIMIT_DIGITS = 3

/** Material's opacity for disabled content. */
private const val DISABLED_ALPHA = 0.38f

/** The date picker's default first year. The repository drops a stored date of birth before it. */
private const val MIN_BIRTH_YEAR = 1900

/** `.bpc` files have no registered MIME type; providers report them differently. */
private val LEGACY_MIME_TYPES = arrayOf("*/*")

/**
 * Stateful entry point: wires the ViewModels to [SettingsContent], hands backups to the file picker or share sheet
 * and picks a legacy file to import.
 */
@Composable
fun SettingsScreen(
    onManageDevices: () -> Unit,
    onOpenHelp: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
    backupViewModel: BackupViewModel = hiltViewModel(),
    legacyImportViewModel: LegacyImportViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val backup by backupViewModel.uiState.collectAsStateWithLifecycle()
    val legacyImport by legacyImportViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose {}
    }
    // Before the launchers, so a file picked before process death reaches a started visit.
    DisposableEffect(backupViewModel, legacyImportViewModel) {
        backupViewModel.onOpen()
        legacyImportViewModel.onOpen()
        // A rotation recreates the screen within the same visit.
        onDispose {
            if (activity?.isChangingConfigurations != true) {
                backupViewModel.onLeave()
                legacyImportViewModel.onLeave()
            }
        }
    }
    val createDocument = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_MIME_TYPE)) {
        it?.let { uri -> backupViewModel.onSaveToFile(uri.toString()) }
    }
    val openLegacyFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let { uri -> legacyImportViewModel.onPick(uri.toString()) }
    }
    LaunchedEffect(backup.share) {
        val file = backup.share ?: return@LaunchedEffect
        context.openShareSheet(file)
        backupViewModel.onShared()
    }
    SettingsContent(
        uiState = uiState,
        onFirstDayOfWeekChange = viewModel::onFirstDayOfWeekChange,
        onTimeOfDayStartChange = viewModel::onTimeOfDayStartChange,
        onGuidelineChange = viewModel::onGuidelineChange,
        onTargetRangeChange = viewModel::onTargetRangeChange,
        onNameChange = viewModel::onNameChange,
        onDateOfBirthChange = viewModel::onDateOfBirthChange,
        onManageDevices = onManageDevices,
        onOpenHelp = onOpenHelp,
        backup = backup,
        onSaveBackup = { createDocument.launch(backupViewModel.fileName()) },
        onShareBackup = backupViewModel::onShare,
        onBackupMessageShown = backupViewModel::onMessageShown,
        legacyImport = legacyImport,
        onImportLegacy = { openLegacyFile.launch(LEGACY_MIME_TYPES) },
        onConfirmLegacyImport = legacyImportViewModel::onConfirm,
        onCancelLegacyImport = legacyImportViewModel::onCancel,
        onLegacyImportShown = legacyImportViewModel::onResultShown,
    )
}

/** Add further preferences as rows (and section headers) to the column. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    uiState: SettingsUiState,
    onFirstDayOfWeekChange: (DayOfWeek?) -> Unit,
    onTimeOfDayStartChange: (TimeOfDay, LocalTime) -> Unit,
    onGuidelineChange: (Guideline) -> Unit,
    onTargetRangeChange: (TargetRange?) -> Unit,
    onNameChange: (String) -> Unit,
    onDateOfBirthChange: (LocalDate?) -> Unit,
    onManageDevices: () -> Unit,
    onOpenHelp: () -> Unit,
    backup: BackupUiState,
    onSaveBackup: () -> Unit,
    onShareBackup: () -> Unit,
    onBackupMessageShown: () -> Unit,
    legacyImport: LegacyImportUiState,
    onImportLegacy: () -> Unit,
    onConfirmLegacyImport: () -> Unit,
    onCancelLegacyImport: () -> Unit,
    onLegacyImportShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val backupMessage = when {
        backup.isFailed -> stringResource(R.string.backup_failed)
        backup.savedReadings != null ->
            pluralStringResource(R.plurals.backup_saved, backup.savedReadings, backup.savedReadings)
        backup.sharedReadings != null ->
            pluralStringResource(R.plurals.backup_shared, backup.sharedReadings, backup.sharedReadings)
        else -> null
    }
    val currentOnBackupMessageShown by rememberUpdatedState(onBackupMessageShown)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(backupMessage) {
        if (backupMessage == null) return@LaunchedEffect
        // Starts over once the user is back from the share sheet, so the message isn't missed behind it.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snackbarHostState.showSnackbar(backupMessage)
            currentOnBackupMessageShown()
        }
    }
    // Pinned: the bar stays in place and takes on a container colour while the rows scroll beneath it.
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { TopBarTitle(stringResource(R.string.nav_settings)) },
                actions = { HelpAction(onOpenHelp) },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        if (!uiState.isLoaded) return@Scaffold
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            PreferenceRow(title = stringResource(R.string.devices_title), onClick = onManageDevices)
            FirstDayOfWeekPreference(uiState.settings.firstDayOfWeek, uiState.systemFirstDayOfWeek, onFirstDayOfWeekChange)
            TimesOfDayPreferences(uiState.settings.timesOfDay, onTimeOfDayStartChange)
            SectionHeader(stringResource(R.string.settings_classification))
            GuidelinePreference(uiState.settings.guideline, onGuidelineChange)
            TargetRangePreference(uiState.settings, onTargetRangeChange)
            SectionHeader(stringResource(R.string.settings_personal_data))
            Text(
                text = stringResource(R.string.settings_personal_data_text),
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            NamePreference(uiState.settings.name, onNameChange)
            DateOfBirthPreference(uiState.settings.dateOfBirth, onDateOfBirthChange)
            BackupPreferences(backup, onSaveBackup, onShareBackup)
            PreferenceRow(
                title = stringResource(R.string.legacy_import),
                value = stringResource(R.string.legacy_import_text),
                onClick = onImportLegacy,
                enabled = !legacyImport.isWorking,
            )
        }
    }
    LegacyImportDialog(legacyImport, onConfirmLegacyImport, onCancelLegacyImport, onLegacyImportShown)
}

@Composable
private fun FirstDayOfWeekPreference(day: DayOfWeek?, systemFirstDay: DayOfWeek, onChange: (DayOfWeek?) -> Unit) {
    val locale = LocalResources.current.resolvedLocale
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
private fun GuidelinePreference(guideline: Guideline, onChange: (Guideline) -> Unit) {
    val title = stringResource(R.string.settings_guideline)
    var showDialog by rememberSaveable { mutableStateOf(false) }

    PreferenceRow(title = title, value = stringResource(guideline.label), onClick = { showDialog = true })

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(title) },
            text = {
                Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                    Guideline.entries.forEach { option ->
                        RadioOption(
                            label = stringResource(option.label),
                            selected = option == guideline,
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
private fun TargetRangePreference(settings: Settings, onChange: (TargetRange?) -> Unit) {
    val range = settings.effectiveTargetRange
    var showDialog by rememberSaveable { mutableStateOf(false) }

    PreferenceRow(
        title = stringResource(R.string.settings_target_range),
        value = stringResource(
            if (settings.targetRange == null) R.string.settings_target_range_value_default else R.string.settings_target_range_value,
            range.maxSystolic,
            range.maxDiastolic,
        ),
        onClick = { showDialog = true },
    )

    if (showDialog) {
        TargetRangeDialog(
            range = range,
            // Offered only for a range the user set, as one never set already follows the guideline.
            guidelineDefault = settings.guideline.defaultTargetRange.takeIf { settings.targetRange != null },
            onConfirm = {
                showDialog = false
                // Unchanged, so a range never set keeps following the guideline.
                if (it != range) onChange(it)
            },
            onReset = {
                showDialog = false
                onChange(null)
            },
            onDismiss = { showDialog = false },
        )
    }
}

@Composable
private fun TargetRangeDialog(
    range: TargetRange,
    guidelineDefault: TargetRange?,
    onConfirm: (TargetRange) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    var systolic by rememberSaveable { mutableStateOf(range.maxSystolic.toString()) }
    var diastolic by rememberSaveable { mutableStateOf(range.maxDiastolic.toString()) }
    val sys = systolic.toIntOrNull()?.takeIf { it in TargetRange.SYSTOLIC_LIMITS }
    val dia = diastolic.toIntOrNull()?.takeIf { it in TargetRange.DIASTOLIC_LIMITS }
    val entered = if (sys != null && dia != null) TargetRange(sys, dia).takeIf { it.isValid } else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_target_range)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.settings_target_range_text), Modifier.padding(bottom = 16.dp))
                LimitInput(
                    label = stringResource(R.string.field_systolic),
                    text = systolic,
                    error = if (sys == null) TargetRange.SYSTOLIC_LIMITS.rangeError() else null,
                    imeAction = ImeAction.Next,
                    onValueChange = { systolic = it },
                )
                LimitInput(
                    label = stringResource(R.string.field_diastolic),
                    text = diastolic,
                    error = when {
                        dia == null -> TargetRange.DIASTOLIC_LIMITS.rangeError()
                        // Only once both values are valid on their own.
                        sys != null && entered == null -> stringResource(R.string.error_diastolic_below_systolic)
                        else -> null
                    },
                    imeAction = ImeAction.Done,
                    onValueChange = { diastolic = it },
                    onDone = { entered?.let(onConfirm) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { entered?.let(onConfirm) }, enabled = entered != null) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            if (guidelineDefault != null) {
                TextButton(onClick = onReset) {
                    Text(
                        stringResource(
                            R.string.action_use_guideline_default,
                            guidelineDefault.maxSystolic,
                            guidelineDefault.maxDiastolic,
                        ),
                    )
                }
            }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun LimitInput(
    label: String,
    text: String,
    error: String?,
    imeAction: ImeAction,
    onValueChange: (String) -> Unit,
    onDone: () -> Unit = {},
) {
    OutlinedTextField(
        value = text,
        onValueChange = { onValueChange(it.filter(Char::isDigit).take(MAX_LIMIT_DIGITS)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        suffix = { Text(stringResource(R.string.unit_mmhg)) },
        isError = error != null,
        // Always present, so the dialog doesn't jump when an error appears.
        supportingText = { Text(error.orEmpty()) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
    )
}

@Composable
private fun NamePreference(name: String?, onChange: (String) -> Unit) {
    val title = stringResource(R.string.settings_name)
    var showDialog by rememberSaveable { mutableStateOf(false) }

    PreferenceRow(title = title, value = name ?: stringResource(R.string.settings_not_set), onClick = { showDialog = true })

    if (showDialog) {
        NameDialog(
            name = name,
            onConfirm = {
                showDialog = false
                // Unchanged, so nothing is written.
                if (it.trim() != name.orEmpty()) onChange(it)
            },
            onRemove = {
                showDialog = false
                onChange("")
            },
            onDismiss = { showDialog = false },
        )
    }
}

@Composable
private fun NameDialog(name: String?, onConfirm: (String) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    val initial = name.orEmpty()
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_name)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.copy(text = it.text.take(SettingsViewModel.MAX_NAME_LENGTH)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                label = { Text(stringResource(R.string.settings_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { onConfirm(text.text) }),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text.text) }) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = {
            if (name != null) {
                TextButton(onClick = onRemove) { Text(stringResource(R.string.action_remove)) }
            }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun DateOfBirthPreference(date: LocalDate?, onChange: (LocalDate?) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    var showDialog by rememberSaveable { mutableStateOf(false) }

    PreferenceRow(
        title = stringResource(R.string.settings_date_of_birth),
        value = date?.format(formatter) ?: stringResource(R.string.settings_not_set),
        onClick = { showDialog = true },
    )

    if (showDialog) {
        DateOfBirthDialog(
            date = date,
            onConfirm = {
                showDialog = false
                if (it != date) onChange(it)
            },
            onRemove = {
                showDialog = false
                onChange(null)
            },
            onDismiss = { showDialog = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateOfBirthDialog(
    date: LocalDate?,
    onConfirm: (LocalDate) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val today = remember { LocalDate.now() }
    val selectableDates = remember {
        val todayMillis = today.toPickerMillis()
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayMillis
            override fun isSelectableYear(year: Int) = year <= today.year
        }
    }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = date?.toPickerMillis(),
        // Includes a stored year after today (e.g. from a backup or a clock change), which the picker requires.
        yearRange = MIN_BIRTH_YEAR..maxOf(today.year, date?.year ?: today.year),
        // Typing is quicker than paging back decades.
        initialDisplayMode = DisplayMode.Input,
        selectableDates = selectableDates,
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { state.selectedDateMillis?.let { onConfirm(pickerMillisToDate(it)) } },
                // Null while the text input is empty, incomplete or not allowed.
                enabled = state.selectedDateMillis != null,
            ) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = {
            if (date != null) {
                TextButton(onClick = onRemove) { Text(stringResource(R.string.action_remove)) }
            }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    ) {
        DatePicker(
            state = state,
            title = {
                Text(
                    stringResource(R.string.settings_date_of_birth),
                    // As the picker's default title.
                    Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp),
                )
            },
        )
    }
}

@Composable
private fun BackupPreferences(backup: BackupUiState, onSave: () -> Unit, onShare: () -> Unit) {
    SectionHeader(stringResource(R.string.settings_backup))
    Text(
        text = stringResource(R.string.settings_backup_text),
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
    PreferenceRow(
        title = stringResource(R.string.backup_save_to_file),
        value = stringResource(R.string.backup_save_to_file_text),
        onClick = onSave,
        enabled = !backup.isWorking,
    )
    PreferenceRow(
        title = stringResource(R.string.backup_share),
        value = stringResource(R.string.backup_share_text),
        onClick = onShare,
        enabled = !backup.isWorking,
    )
}

@Composable
private fun LegacyImportDialog(
    state: LegacyImportUiState,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onShown: () -> Unit,
) {
    val preview = state.preview
    val result = state.result
    when {
        preview != null -> LegacyImportPreviewDialog(preview, onConfirm, onCancel)
        result != null -> MessageDialog(
            title = stringResource(R.string.legacy_import_result_title),
            text = listOf(
                pluralStringResource(R.plurals.legacy_import_added, result.added, result.added),
                pluralStringResource(R.plurals.legacy_import_skipped, result.skipped, result.skipped),
                pluralStringResource(R.plurals.legacy_import_invalid, result.invalid, result.invalid),
            ).joinToString("\n"),
            onDismiss = onShown,
        )
        state.error != null -> MessageDialog(
            title = null,
            text = stringResource(
                when (state.error) {
                    LegacyImportError.UNREADABLE -> R.string.legacy_import_unreadable
                    LegacyImportError.FAILED -> R.string.legacy_import_failed
                },
            ),
            onDismiss = onShown,
        )
    }
}

@Composable
private fun LegacyImportPreviewDialog(preview: LegacyImportPreview, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    val invalid = if (preview.invalid > 0) {
        pluralStringResource(R.plurals.legacy_import_preview_invalid, preview.invalid, preview.invalid)
    } else {
        null
    }
    if (preview.first == null || preview.last == null) {
        MessageDialog(
            title = stringResource(R.string.legacy_import_empty_title),
            text = listOfNotNull(stringResource(R.string.legacy_import_empty), invalid).joinToString("\n\n"),
            onDismiss = onCancel,
        )
        return
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.legacy_import_preview_title)) },
        text = {
            val count = pluralStringResource(
                R.plurals.legacy_import_preview,
                preview.readings,
                preview.readings,
                formatter.format(preview.first),
                formatter.format(preview.last),
            )
            Text(listOfNotNull(count, invalid, stringResource(R.string.legacy_import_preview_skip)).joinToString("\n\n"))
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.action_import)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun MessageDialog(title: String?, text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = title?.let { { Text(it) } },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) } },
    )
}

@Composable
private fun IntRange.rangeError(): String = stringResource(R.string.error_value_range, first, last)

@Composable
private fun TimesOfDayPreferences(timesOfDay: TimesOfDay, onChange: (TimeOfDay, LocalTime) -> Unit) {
    val is24Hour = rememberIs24HourFormat()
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
        modeToggleButton = { TimePickerModeToggle(textInput) { textInput = !textInput } },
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
private fun PreferenceRow(title: String, onClick: () -> Unit, value: String? = null, enabled: Boolean = true) {
    ListItem(
        headlineContent = { Text(title) },
        modifier = Modifier
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else DISABLED_ALPHA),
        supportingContent = value?.let { { Text(it) } },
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

@get:StringRes
private val TimeOfDay.startTitle: Int
    get() = when (this) {
        TimeOfDay.MORNING -> R.string.settings_morning_start
        TimeOfDay.AFTERNOON -> R.string.settings_afternoon_start
        TimeOfDay.EVENING -> R.string.settings_evening_start
        TimeOfDay.NIGHT -> R.string.settings_night_start
    }

/**
 * The locale of the language the strings resolved to, with the user's region if they have that language. The first
 * configuration locale may be one the app has no strings for.
 */
internal val Resources.resolvedLocale: Locale
    get() {
        val language = getString(R.string.resources_language)
        val locales = configuration.locales
        return (0 until locales.size()).map(locales::get).firstOrNull { it.language == language } ?: Locale.of(language)
    }

/** Capitalised, as standalone weekday names are lowercase in many languages. */
internal fun DayOfWeek.displayName(locale: Locale): String =
    getDisplayName(TextStyle.FULL_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) }
