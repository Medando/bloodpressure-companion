package de.medando.bloodpressure.ui.export

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.medando.bloodpressure.di.DefaultDispatcher
import de.medando.bloodpressure.di.SystemLocale
import de.medando.bloodpressure.domain.model.DateRange
import de.medando.bloodpressure.domain.model.PaperSize
import de.medando.bloodpressure.domain.model.Period
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.ReadingFilter
import de.medando.bloodpressure.domain.model.ReportOptions
import de.medando.bloodpressure.domain.model.ReportRequest
import de.medando.bloodpressure.domain.model.Settings
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.domain.model.effectiveTargetRange
import de.medando.bloodpressure.domain.model.systemFirstDayOfWeek
import de.medando.bloodpressure.domain.model.systemPaperSize
import de.medando.bloodpressure.domain.repository.ExportedFile
import de.medando.bloodpressure.domain.repository.ReadingExporter
import de.medando.bloodpressure.domain.repository.ReadingRepository
import de.medando.bloodpressure.domain.repository.SettingsRepository
import de.medando.bloodpressure.ui.dayChanges
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import javax.inject.Provider

data class ExportUiState(
    val filter: ReadingFilter = ReadingFilter(),
    /** The readings [filter] covers, newest first. */
    val readings: List<Reading> = emptyList(),
    val report: ReportOptions = ReportOptions(),
    /** The stored paper size, else the locale's. */
    val paperSize: PaperSize = PaperSize.A4,
    /** False until the readings arrive, so an empty selection doesn't flash. */
    val isLoaded: Boolean = false,
    val isExporting: Boolean = false,
    /** A written file waiting to be handed to the share sheet. */
    val share: ExportedFile? = null,
    val isFailed: Boolean = false,
) {
    val canExport: Boolean get() = isLoaded && readings.isNotEmpty() && !isExporting

    /** A report needs some content besides its header. */
    val canExportPdf: Boolean get() = canExport && report.hasContent
}

/** The readings selected and what a report about them needs. */
private data class Selection(
    val filter: ReadingFilter,
    val readings: List<Reading>,
    val settings: Settings,
    val firstDayOfWeek: DayOfWeek,
    val dates: DateRange?,
    val paperSize: PaperSize,
)

private data class ExportProgress(
    val isExporting: Boolean = false,
    val share: ExportedFile? = null,
    val isFailed: Boolean = false,
)

/** The filter lives in the [SavedStateHandle]: it survives process death but not a new launch. */
@HiltViewModel
class ExportViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val settings: SettingsRepository,
    readings: ReadingRepository,
    private val exporter: ReadingExporter,
    clock: Clock,
    zone: Provider<ZoneId>,
    @SystemLocale locale: Provider<Locale>,
    @DefaultDispatcher dispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val filter = combine(
        savedStateHandle.getStateFlow(KEY_PERIOD, ReadingFilter().period),
        savedStateHandle.getStateFlow<TimeOfDay?>(KEY_TIME_OF_DAY, null),
        savedStateHandle.getStateFlow<Long?>(KEY_CUSTOM_FROM, null),
        savedStateHandle.getStateFlow<Long?>(KEY_CUSTOM_TO, null),
    ) { period, timeOfDay, from, to ->
        val custom = if (from != null && to != null) DateRange(LocalDate.ofEpochDay(from), LocalDate.ofEpochDay(to)) else null
        ReadingFilter(period, timeOfDay, custom)
    }

    private val progress = MutableStateFlow(ExportProgress())

    /** Counts visits of the screen; recreating it, e.g. on rotation, stays within one. */
    private var visit = 0
    private var isVisiting = false

    private val selected =
        combine(filter, settings.settings, readings.observeAll(), dayChanges(clock, zone)) { filter, settings, all, _ ->
            val zone = zone.get()
            val locale = locale.get()
            val today = LocalDate.ofInstant(clock.instant(), zone)
            val firstDayOfWeek = settings.firstDayOfWeek ?: systemFirstDayOfWeek(locale)
            val matches = filter.matcher(today, zone, firstDayOfWeek, settings.timesOfDay)
            Selection(
                filter = filter,
                readings = all.filter(matches),
                settings = settings,
                firstDayOfWeek = firstDayOfWeek,
                dates = filter.dates(today, firstDayOfWeek),
                paperSize = settings.report.paperSize ?: systemPaperSize(locale),
            )
        }.flowOn(dispatcher)

    private val selection = selected.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val uiState: StateFlow<ExportUiState> =
        combine(selection.filterNotNull(), progress) { selection, progress ->
            ExportUiState(
                filter = selection.filter,
                readings = selection.readings,
                report = selection.settings.report,
                paperSize = selection.paperSize,
                isLoaded = true,
                isExporting = progress.isExporting,
                share = progress.share,
                isFailed = progress.isFailed,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExportUiState())

    fun onPeriodChange(period: Period) {
        savedStateHandle[KEY_PERIOD] = period
    }

    /** `null` is any time of day. */
    fun onTimeOfDayChange(timeOfDay: TimeOfDay?) {
        savedStateHandle[KEY_TIME_OF_DAY] = timeOfDay
    }

    /** Selects [Period.CUSTOM] with [range]. */
    fun onCustomPeriodChange(range: DateRange) {
        savedStateHandle[KEY_CUSTOM_FROM] = range.first.toEpochDay()
        savedStateHandle[KEY_CUSTOM_TO] = range.last.toEpochDay()
        savedStateHandle[KEY_PERIOD] = Period.CUSTOM
    }

    /** Applied to the stored options, so quick changes in a row all count. */
    fun onReportOptionsChange(transform: (ReportOptions) -> ReportOptions) {
        viewModelScope.launch { settings.update { it.copy(report = transform(it.report)) } }
    }

    /**
     * The screen was opened. A new visit deletes earlier exports: the app they were shared with has had them
     * since that visit, while this visit's file stays readable until the next one.
     */
    fun onOpen() {
        if (isVisiting) return
        isVisiting = true
        visit++
        viewModelScope.launch { exporter.clear() }
    }

    /** The user left the screen; an export still running then doesn't open the share sheet on return. */
    fun onLeave() {
        isVisiting = false
        progress.update { it.copy(share = null, isFailed = false) }
    }

    /** Exports the readings shown, then offers the file through [ExportUiState.share]. */
    fun onExportCsv() {
        if (uiState.value.canExport) export { exporter.exportCsv(it.readings) }
    }

    /** Writes a report of the readings shown, then offers the file through [ExportUiState.share]. */
    fun onExportPdf(is24Hour: Boolean) {
        if (!uiState.value.canExportPdf) return
        export { selection ->
            val settings = selection.settings
            exporter.exportPdf(
                ReportRequest(
                    readings = selection.readings,
                    filter = selection.filter,
                    dates = selection.dates,
                    options = settings.report,
                    paperSize = selection.paperSize,
                    name = settings.name,
                    dateOfBirth = settings.dateOfBirth,
                    guideline = settings.guideline,
                    targetRange = settings.effectiveTargetRange,
                    timesOfDay = settings.timesOfDay,
                    firstDayOfWeek = selection.firstDayOfWeek,
                    is24Hour = is24Hour,
                ),
            )
        }
    }

    private fun export(write: suspend (Selection) -> ExportedFile) {
        val selection = selection.value
        if (selection == null || progress.value.isExporting) return
        val startedIn = visit
        progress.value = ExportProgress(isExporting = true)
        viewModelScope.launch {
            val result = try {
                Result.success(write(selection))
            } catch (e: IOException) {
                Result.failure(e)
            }
            // Only the visit that started the export hears of its result.
            val current = isVisiting && visit == startedIn
            progress.value = ExportProgress(
                share = result.getOrNull()?.takeIf { current },
                isFailed = result.isFailure && current,
            )
        }
    }

    /** The share sheet was opened for [ExportUiState.share]. */
    fun onShared() = progress.update { it.copy(share = null) }

    fun onFailureShown() = progress.update { it.copy(isFailed = false) }

    private companion object {
        const val KEY_PERIOD = "period"
        const val KEY_TIME_OF_DAY = "timeOfDay"
        const val KEY_CUSTOM_FROM = "customFrom"
        const val KEY_CUSTOM_TO = "customTo"
    }
}
