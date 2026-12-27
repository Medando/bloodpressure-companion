package de.medando.bloodpressure.ui.reading.list

import android.icu.text.DateFormat
import android.icu.util.TimeZone
import androidx.annotation.ColorRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.Category
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.ui.TopBarTitle
import de.medando.bloodpressure.ui.rememberIs24HourFormat
import de.medando.bloodpressure.ui.timeFormatter
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale

/**
 * Stateful entry point: wires the ViewModel to [ReadingsContent].
 * [deletionRequest] is the id of a reading to delete with undo, e.g. from the detail screen; [onDeletionRequestTaken] clears it.
 */
@Composable
fun ReadingsScreen(
    onAddReading: () -> Unit,
    onOpenReading: (Long) -> Unit,
    deletionRequest: Long?,
    onDeletionRequestTaken: () -> Unit,
    viewModel: ReadingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnDeletionRequestTaken by rememberUpdatedState(onDeletionRequestTaken)
    LaunchedEffect(deletionRequest) {
        val id = deletionRequest ?: return@LaunchedEffect
        viewModel.delete(id)
        currentOnDeletionRequestTaken()
    }
    ReadingsContent(
        uiState = uiState,
        onAddReading = onAddReading,
        onOpenReading = onOpenReading,
        onDeleteReading = viewModel::delete,
        onUndoDelete = viewModel::undo,
        onUndoDismissed = viewModel::dismissUndo,
        onDeleteYear = viewModel::deleteYear,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingsContent(
    uiState: ReadingsUiState,
    onAddReading: () -> Unit,
    onOpenReading: (Long) -> Unit,
    onDeleteReading: (Reading) -> Unit,
    onUndoDelete: (Long) -> Unit,
    onUndoDismissed: (Long) -> Unit,
    onDeleteYear: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }
    val deletedMessage = stringResource(R.string.reading_deleted)
    val undoLabel = stringResource(R.string.action_undo)
    val currentOnUndoDelete by rememberUpdatedState(onUndoDelete)
    val currentOnUndoDismissed by rememberUpdatedState(onUndoDismissed)
    // Restarts per deletion; leaving the screen or a newer deletion cancels it without a result.
    LaunchedEffect(uiState.undoableId) {
        val id = uiState.undoableId ?: return@LaunchedEffect
        when (snackbarHostState.showSnackbar(deletedMessage, undoLabel, duration = SnackbarDuration.Long)) {
            SnackbarResult.ActionPerformed -> currentOnUndoDelete(id)
            SnackbarResult.Dismissed -> currentOnUndoDismissed(id)
        }
    }
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { TopBarTitle(stringResource(R.string.nav_readings)) },
                actions = { if (uiState.years.isNotEmpty()) DeleteYearMenu(uiState.years, onDeleteYear) },
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddReading) {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.action_add_reading))
            }
        },
    ) { innerPadding ->
        if (!uiState.isLoaded) return@Scaffold
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .consumeWindowInsets(innerPadding)
        if (uiState.months.isEmpty()) {
            EmptyState(contentModifier)
        } else {
            ReadingList(uiState.months, onOpenReading, onDeleteReading, contentModifier)
        }
    }
}

/** Overflow menu that deletes all readings of one of [years], once picked and confirmed. */
@Composable
private fun DeleteYearMenu(years: List<YearCount>, onDeleteYear: (Int) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var confirming by rememberSaveable { mutableStateOf<Int?>(null) }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.action_more_options))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_delete_year)) },
                onClick = {
                    expanded = false
                    picking = true
                },
            )
        }
    }

    if (picking) {
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text(stringResource(R.string.delete_year_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    years.forEach { (year) ->
                        Text(
                            year.toString(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    picking = false
                                    confirming = year
                                }
                                .wrapContentHeight(Alignment.CenterVertically),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { picking = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    val confirmed = years.find { it.year == confirming }
    if (confirmed != null) {
        AlertDialog(
            onDismissRequest = { confirming = null },
            title = {
                Text(pluralStringResource(R.plurals.delete_year_confirm_title, confirmed.readings, confirmed.readings, confirmed.year))
            },
            text = { Text(stringResource(R.string.delete_year_confirm_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = null
                        onDeleteYear(confirmed.year)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirming = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.readings_empty_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.readings_empty_text),
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ReadingList(
    months: List<MonthGroup>,
    onOpenReading: (Long) -> Unit,
    onDeleteReading: (Reading) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val is24Hour = rememberIs24HourFormat()
    val monthFormat = remember(locale) { monthFormatter(locale) }
    val dateFormat = remember(locale) { dateFormatter(locale) }
    val timeFormat = remember(locale, is24Hour) { timeFormatter(locale, is24Hour) }

    Box(modifier, contentAlignment = Alignment.TopCenter) {
        // Capped so rows don't stretch across large windows; the bottom padding keeps the last row clear of the FAB.
        LazyColumn(
            modifier = Modifier.widthIn(max = 600.dp).fillMaxSize(),
            contentPadding = PaddingValues(bottom = 88.dp),
        ) {
            months.forEach { group ->
                stickyHeader(key = group.month, contentType = "month") {
                    MonthHeader(monthFormat(group.month))
                }
                items(group.readings, key = { it.reading.id }, contentType = { "reading" }) { item ->
                    SwipeToDelete(onDelete = { onDeleteReading(item.reading) }) {
                        ReadingRow(
                            item = item,
                            dateTime = stringResource(
                                R.string.readings_date_time,
                                dateFormat(item.measuredAt),
                                timeFormat(item.measuredAt.toLocalTime()),
                            ),
                            onClick = { onOpenReading(item.reading.id) },
                        )
                    }
                }
            }
        }
    }
}

/** Swiping towards the end (right, unless RTL) deletes. */
@Composable
private fun SwipeToDelete(onDelete: () -> Unit, content: @Composable () -> Unit) {
    // Not saveable: the lazy list would restore a dismissed state when an undo brings the row back under its key.
    val positionalThreshold = SwipeToDismissBoxDefaults.positionalThreshold
    val state = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, positionalThreshold) }
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Icon(
                    painterResource(R.drawable.ic_delete),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        },
        enableDismissFromEndToStart = false,
        onDismiss = { onDelete() },
    ) {
        Box(Modifier.background(MaterialTheme.colorScheme.background)) { content() }
    }
}

@Composable
private fun MonthHeader(text: String) {
    Text(
        text,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun ReadingRow(item: ReadingItem, dateTime: String, onClick: () -> Unit) {
    val reading = item.reading
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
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
            Row {
                Text(
                    dateTime,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (item.isAboveTarget) {
                    Text(
                        stringResource(R.string.readings_above_target),
                        modifier = Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    stringResource(R.string.readings_pressure, reading.systolic, reading.diastolic),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(stringResource(R.string.readings_pulse, reading.pulse), style = MaterialTheme.typography.bodyLarge)
            }
            if (reading.comment != null) {
                Text(
                    reading.comment,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    stringResource(R.string.readings_no_comment),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Month and year, e.g. "November 2026". */
internal fun monthFormatter(locale: Locale): (YearMonth) -> String =
    skeletonFormatter("yMMMM", locale).let { format -> { month -> format(month.atDay(1).atStartOfDay()) } }

/** Weekday, day and month without the year, which the month header shows, e.g. "Sat, Nov 14". */
internal fun dateFormatter(locale: Locale): (LocalDateTime) -> String = skeletonFormatter("EEEdMMM", locale)

/** ICU skeletons, so field order and punctuation follow the locale. */
private fun skeletonFormatter(skeleton: String, locale: Locale): (LocalDateTime) -> String {
    val format = DateFormat.getInstanceForSkeleton(skeleton, locale).apply { timeZone = TimeZone.GMT_ZONE }
    return { dateTime -> format.format(Date.from(dateTime.toInstant(ZoneOffset.UTC))) }
}

/**
 * Bands group categories of similar severity across guidelines, e.g. ESH grade 1 and AHA/ACC stage 1 share one,
 * though their thresholds differ. Within a guideline every category has its own band.
 */
@get:ColorRes
internal val Category.band: Int
    get() = when (this) {
        Category.LOW -> R.color.category_low
        Category.OPTIMAL -> R.color.category_optimal
        Category.NON_ELEVATED, Category.NORMAL -> R.color.category_normal
        Category.ELEVATED, Category.HIGH_NORMAL -> R.color.category_elevated
        Category.GRADE_1, Category.STAGE_1 -> R.color.category_raised
        Category.HYPERTENSION, Category.GRADE_2, Category.STAGE_2 -> R.color.category_high
        Category.GRADE_3, Category.SEVERE -> R.color.category_severe
    }
