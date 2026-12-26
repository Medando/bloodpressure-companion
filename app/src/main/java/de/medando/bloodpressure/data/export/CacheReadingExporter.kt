package de.medando.bloodpressure.data.export

import android.content.Context
import android.content.res.Configuration
import dagger.hilt.android.qualifiers.ApplicationContext
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.ReportRequest
import de.medando.bloodpressure.domain.repository.ExportedFile
import de.medando.bloodpressure.domain.repository.ReadingExporter
import de.medando.bloodpressure.ui.reading.label
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/** Writes exports to the [ShareCache]. */
@Singleton
class CacheReadingExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: Clock,
    private val zone: Provider<ZoneId>,
    private val cache: ShareCache,
) : ReadingExporter {

    override suspend fun exportCsv(readings: List<Reading>): ExportedFile {
        val zone = zone.get()
        val name = "blood-pressure-${LocalDate.ofInstant(clock.instant(), zone)}.csv"
        return cache.write(name, CSV) { out ->
            // The application's resources follow the per-app language, like the screens.
            val resources = context.resources
            val labels = CsvLabels(
                header = { resources.getString(it.label) },
                site = { resources.getString(it.label) },
                position = { resources.getString(it.label) },
            )
            // Excel reads a CSV without a byte order mark in the system's legacy code page, garbling umlauts.
            out.write((BYTE_ORDER_MARK + readingsCsv(readings, zone, labels)).toByteArray())
        }
    }

    override suspend fun exportPdf(request: ReportRequest): ExportedFile {
        val zone = zone.get()
        val now = clock.instant()
        return cache.write("blood-pressure-report-${LocalDate.ofInstant(now, zone)}.pdf", PDF) { out ->
            // Light colors, as the report is printed on white; the language follows the app's, like the screens.
            val configuration = Configuration(context.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_NO
            }
            val resources = context.createConfigurationContext(configuration).resources
            ReportPdf(resources, configuration.locales[0], zone).write(request, now, out)
        }
    }

    override suspend fun clear() = cache.clear()

    private companion object {
        const val CSV = "text/csv"
        const val PDF = "application/pdf"
        const val BYTE_ORDER_MARK = "\uFEFF"
    }
}

private val CsvColumn.label: Int
    get() = when (this) {
        CsvColumn.DATE -> R.string.field_date
        CsvColumn.TIME -> R.string.field_time
        CsvColumn.SYSTOLIC -> R.string.field_systolic
        CsvColumn.DIASTOLIC -> R.string.field_diastolic
        CsvColumn.PULSE -> R.string.field_pulse
        CsvColumn.SITE -> R.string.field_site
        CsvColumn.POSITION -> R.string.field_position
        CsvColumn.DEVICE -> R.string.field_device
        CsvColumn.SLEEP -> R.string.field_sleep_minutes
        CsvColumn.COMMENT -> R.string.field_comment
    }
