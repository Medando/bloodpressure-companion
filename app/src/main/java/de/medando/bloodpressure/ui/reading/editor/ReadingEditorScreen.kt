package de.medando.bloodpressure.ui.reading.editor

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.TimePickerDialogDefaults
import androidx.compose.material3.TimePickerDisplayMode
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.MeasurementSite
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.ui.TimePickerModeToggle
import de.medando.bloodpressure.ui.rememberIs24HourFormat
import de.medando.bloodpressure.ui.timeFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Stateful entry point: wires the ViewModel to [ReadingEditorContent]. */
@Composable
fun ReadingEditorScreen(
    onDone: () -> Unit,
    onManageDevices: () -> Unit,
    viewModel: ReadingEditorViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnDone by rememberUpdatedState(onDone)
    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved) currentOnDone()
    }
    ReadingEditorContent(
        uiState = uiState,
        onValueChange = viewModel::onValueChange,
        onStep = viewModel::onStep,
        onDateChange = viewModel::onDateChange,
        onTimeChange = viewModel::onTimeChange,
        onSiteChange = viewModel::onSiteChange,
        onPositionChange = viewModel::onPositionChange,
        onDeviceChange = viewModel::onDeviceChange,
        onManageDevices = onManageDevices,
        onSleepChange = viewModel::onSleepChange,
        onCommentChange = viewModel::onCommentChange,
        onSave = viewModel::save,
        onCancel = onDone,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingEditorContent(
    uiState: ReadingEditorUiState,
    onValueChange: (ValueField, String) -> Unit,
    onStep: (ValueField, Int) -> Unit,
    onDateChange: (LocalDate) -> Unit,
    onTimeChange: (LocalTime) -> Unit,
    onSiteChange: (MeasurementSite?) -> Unit,
    onPositionChange: (BodyPosition?) -> Unit,
    onDeviceChange: (String?) -> Unit,
    onManageDevices: () -> Unit,
    onSleepChange: (SleepField, String) -> Unit,
    onCommentChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.reading_editor_title_new)) },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_cancel))
                    }
                },
                actions = {
                    TextButton(onClick = onSave, enabled = uiState.canSave) {
                        Text(stringResource(R.string.action_save))
                    }
                },
            )
        },
    ) { innerPadding ->
        if (uiState.isLoading) return@Scaffold
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            // Capped so the form doesn't stretch across large windows.
            Column(modifier = Modifier.widthIn(max = 600.dp)) {
                ValueField.entries.forEach { field ->
                    ValueInput(
                        field = field,
                        text = uiState.values.getValue(field),
                        isError = !uiState.isValid(field),
                        isLast = field == ValueField.entries.last(),
                        onValueChange = { onValueChange(field, it) },
                        onStep = { onStep(field, it) },
                        onDone = onSave,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    DateField(uiState.measuredAt.toLocalDate(), onDateChange, Modifier.weight(1f))
                    TimeField(uiState.measuredAt.toLocalTime(), onTimeChange, Modifier.weight(1f))
                }
                ChoiceInput(
                    label = stringResource(R.string.field_site),
                    selected = uiState.site,
                    options = MeasurementSite.entries,
                    optionLabel = { stringResource(it.label) },
                    onSelect = onSiteChange,
                )
                ChoiceInput(
                    label = stringResource(R.string.field_position),
                    selected = uiState.position,
                    options = BodyPosition.entries,
                    optionLabel = { stringResource(it.label) },
                    onSelect = onPositionChange,
                )
                ChoiceInput(
                    label = stringResource(R.string.field_device),
                    selected = uiState.device,
                    options = uiState.deviceOptions,
                    optionLabel = { it },
                    onSelect = onDeviceChange,
                    action = stringResource(R.string.action_manage_devices),
                    onAction = onManageDevices,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    SleepField.entries.forEach { field ->
                        SleepInput(
                            field = field,
                            text = uiState.sleep.getValue(field),
                            error = when {
                                !uiState.isValid(field) ->
                                    stringResource(R.string.error_value_range, field.range.first, field.range.last)
                                // Shown once, under the minutes, and only when both parts are valid on their own.
                                field == SleepField.MINUTES && SleepField.entries.all(uiState::isValid) &&
                                    !uiState.isSleepWithinDay ->
                                    ReadingEditorUiState.MAX_SLEEP.inWholeHours.toInt()
                                        .let { pluralStringResource(R.plurals.error_sleep_total, it, it) }
                                else -> null
                            },
                            onValueChange = { onSleepChange(field, it) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                OutlinedTextField(
                    value = uiState.comment,
                    onValueChange = onCommentChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.field_comment)) },
                    minLines = 3,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            }
        }
    }
}

@Composable
private fun ValueInput(
    field: ValueField,
    text: String,
    isError: Boolean,
    isLast: Boolean,
    onValueChange: (String) -> Unit,
    onStep: (Int) -> Unit,
    onDone: () -> Unit,
) {
    val label = stringResource(field.label)

    // The whole value is selected on focus, so typing replaces the pre-filled number.
    var value by remember { mutableStateOf(TextFieldValue(text)) }
    if (value.text != text) value = TextFieldValue(text, TextRange(text.length))
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(isFocused) {
        if (isFocused) value = value.copy(selection = TextRange(0, value.text.length))
    }

    // TalkBack keeps focus on a stepper, so it announces the new value as the stepper's state.
    val stepperSemantics = Modifier.semantics { stateDescription = text }

    OutlinedTextField(
        value = value,
        onValueChange = {
            value = it
            if (it.text != text) onValueChange(it.text)
        },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        leadingIcon = {
            IconButton(onClick = { onStep(-1) }, modifier = stepperSemantics) {
                Icon(painterResource(R.drawable.ic_remove), stringResource(R.string.action_decrease, label))
            }
        },
        trailingIcon = {
            IconButton(onClick = { onStep(1) }, modifier = stepperSemantics) {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.action_increase, label))
            }
        },
        suffix = { Text(stringResource(field.unit)) },
        isError = isError,
        colors = OutlinedTextFieldDefaults.colors(errorLeadingIconColor = MaterialTheme.colorScheme.error),
        // Always present, so the layout doesn't jump while a field is briefly empty.
        supportingText = {
            Text(
                if (isError) {
                    stringResource(R.string.error_value_range, Reading.VALUE_RANGE.first, Reading.VALUE_RANGE.last)
                } else {
                    ""
                },
            )
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = if (isLast) ImeAction.Done else ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        interactionSource = interactionSource,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(date: LocalDate, onDateChange: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    PickerField(
        label = stringResource(R.string.field_date),
        value = date.format(formatter),
        icon = R.drawable.ic_calendar,
        onClick = { showPicker = true },
        modifier = modifier,
    )
    if (!showPicker) return
    // The picker works with UTC midnight of the selected day.
    val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = { showPicker = false },
        confirmButton = {
            TextButton(
                onClick = {
                    showPicker = false
                    state.selectedDateMillis?.let { onDateChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                },
                // Null while the text input is empty or incomplete.
                enabled = state.selectedDateMillis != null,
            ) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = {
            TextButton(onClick = { showPicker = false }) { Text(stringResource(R.string.action_cancel)) }
        },
    ) {
        DatePicker(state)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeField(time: LocalTime, onTimeChange: (LocalTime) -> Unit, modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val is24Hour = rememberIs24HourFormat()
    val formatter = remember(locale, is24Hour) { timeFormatter(locale, is24Hour) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    PickerField(
        label = stringResource(R.string.field_time),
        value = formatter(time),
        icon = R.drawable.ic_schedule,
        onClick = { showPicker = true },
        modifier = modifier,
    )
    if (!showPicker) return
    val state = rememberTimePickerState(initialHour = time.hour, initialMinute = time.minute, is24Hour = is24Hour)
    var isKeyboardInput by rememberSaveable { mutableStateOf(false) }
    val displayMode = if (isKeyboardInput) TimePickerDisplayMode.Input else TimePickerDisplayMode.Picker
    TimePickerDialog(
        onDismissRequest = { showPicker = false },
        confirmButton = {
            TextButton(
                onClick = {
                    showPicker = false
                    onTimeChange(LocalTime.of(state.hour, state.minute))
                },
            ) { Text(stringResource(R.string.action_ok)) }
        },
        title = { TimePickerDialogDefaults.Title(displayMode) },
        modeToggleButton = { TimePickerModeToggle(isKeyboardInput) { isKeyboardInput = !isKeyboardInput } },
        dismissButton = {
            TextButton(onClick = { showPicker = false }) { Text(stringResource(R.string.action_cancel)) }
        },
    ) {
        if (isKeyboardInput) TimeInput(state) else TimePicker(state)
    }
}

/** A read-only field that opens a picker. TalkBack announces it as one button with label and value. */
@Composable
private fun PickerField(
    label: String,
    value: String,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.padding(bottom = 16.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            modifier = Modifier
                .fillMaxWidth()
                .focusProperties { canFocus = false }
                .clearAndSetSemantics {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { Icon(painterResource(icon), contentDescription = null) },
            singleLine = true,
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                // Leaves out the space above the outline that holds the floating label.
                .padding(top = 8.dp)
                .clip(OutlinedTextFieldDefaults.shape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics {
                    contentDescription = label
                    stateDescription = value
                },
        )
    }
}

/** Single choice with a leading "none" entry; an empty field means none. An optional [action] ends the menu. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> ChoiceInput(
    label: String,
    selected: T?,
    options: List<T>,
    optionLabel: @Composable (T) -> String,
    onSelect: (T?) -> Unit,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier.padding(bottom = 16.dp),
    ) {
        OutlinedTextField(
            value = selected?.let { optionLabel(it) }.orEmpty(),
            onValueChange = {},
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            singleLine = true,
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            val noneDescription = stringResource(R.string.option_none_description)
            ChoiceItem(
                text = {
                    Text(
                        stringResource(R.string.option_none),
                        Modifier.clearAndSetSemantics { contentDescription = noneDescription },
                    )
                },
                isSelected = selected == null,
                onClick = {
                    expanded = false
                    onSelect(null)
                },
            )
            options.forEach { option ->
                ChoiceItem(
                    text = { Text(optionLabel(option)) },
                    isSelected = option == selected,
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
            if (action != null) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(action) },
                    onClick = {
                        expanded = false
                        onAction()
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceItem(text: @Composable () -> Unit, isSelected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = text,
        onClick = onClick,
        modifier = Modifier.semantics { selected = isSelected },
        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
    )
}

@Composable
private fun SleepInput(
    field: SleepField,
    text: String,
    error: String?,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = text,
        onValueChange = onValueChange,
        modifier = modifier,
        label = { Text(stringResource(field.label)) },
        isError = error != null,
        // Always present, so the layout doesn't jump while a value is out of range.
        supportingText = { Text(error.orEmpty()) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
    )
}

@get:StringRes
private val ValueField.label: Int
    get() = when (this) {
        ValueField.SYSTOLIC -> R.string.field_systolic
        ValueField.DIASTOLIC -> R.string.field_diastolic
        ValueField.PULSE -> R.string.field_pulse
    }

@get:StringRes
private val ValueField.unit: Int
    get() = when (this) {
        ValueField.SYSTOLIC, ValueField.DIASTOLIC -> R.string.unit_mmhg
        ValueField.PULSE -> R.string.unit_pulse
    }

@get:StringRes
private val SleepField.label: Int
    get() = when (this) {
        SleepField.HOURS -> R.string.field_sleep_hours
        SleepField.MINUTES -> R.string.field_sleep_minutes
    }

@get:StringRes
private val MeasurementSite.label: Int
    get() = when (this) {
        MeasurementSite.RIGHT_ARM -> R.string.site_right_arm
        MeasurementSite.LEFT_ARM -> R.string.site_left_arm
        MeasurementSite.RIGHT_THIGH -> R.string.site_right_thigh
        MeasurementSite.LEFT_THIGH -> R.string.site_left_thigh
        MeasurementSite.RIGHT_WRIST -> R.string.site_right_wrist
        MeasurementSite.LEFT_WRIST -> R.string.site_left_wrist
        MeasurementSite.RIGHT_ANKLE -> R.string.site_right_ankle
        MeasurementSite.LEFT_ANKLE -> R.string.site_left_ankle
        MeasurementSite.FINGER -> R.string.site_finger
        MeasurementSite.TOE -> R.string.site_toe
        MeasurementSite.INTRA_ARTERIAL -> R.string.site_intra_arterial
    }

@get:StringRes
private val BodyPosition.label: Int
    get() = when (this) {
        BodyPosition.SITTING -> R.string.position_sitting
        BodyPosition.STANDING -> R.string.position_standing
        BodyPosition.RECLINING -> R.string.position_reclining
        BodyPosition.LYING -> R.string.position_lying
        BodyPosition.LYING_TILTED_LEFT -> R.string.position_lying_tilted_left
    }
