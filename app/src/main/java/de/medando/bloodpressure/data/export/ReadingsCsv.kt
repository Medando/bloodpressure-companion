package de.medando.bloodpressure.data.export

import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.MeasurementSite
import de.medando.bloodpressure.domain.model.Reading
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class CsvColumn { DATE, TIME, SYSTOLIC, DIASTOLIC, PULSE, SITE, POSITION, DEVICE, SLEEP, COMMENT }

/** Localized texts of the CSV. */
class CsvLabels(
    val header: (CsvColumn) -> String,
    val site: (MeasurementSite) -> String,
    val position: (BodyPosition) -> String,
)

/**
 * RFC 4180 CSV of [readings], oldest first, with a header row. Date (ISO 8601) and 24-hour time are local to
 * [zone] and the same in every language, so spreadsheets and scripts parse and sort them; sleep is in minutes.
 */
fun readingsCsv(readings: List<Reading>, zone: ZoneId, labels: CsvLabels): String = buildString {
    appendRow(CsvColumn.entries.map(labels.header))
    readings.sortedBy { it.measuredAt }.forEach { reading ->
        val local = reading.measuredAt.atZone(zone)
        appendRow(
            CsvColumn.entries.map { column ->
                when (column) {
                    CsvColumn.DATE -> DATE.format(local)
                    CsvColumn.TIME -> TIME.format(local)
                    CsvColumn.SYSTOLIC -> reading.systolic.toString()
                    CsvColumn.DIASTOLIC -> reading.diastolic.toString()
                    CsvColumn.PULSE -> reading.pulse.toString()
                    CsvColumn.SITE -> reading.site?.let(labels.site).orEmpty()
                    CsvColumn.POSITION -> reading.position?.let(labels.position).orEmpty()
                    CsvColumn.DEVICE -> reading.device.orEmpty()
                    CsvColumn.SLEEP -> reading.sleep?.inWholeMinutes?.toString().orEmpty()
                    CsvColumn.COMMENT -> reading.comment.orEmpty()
                }
            },
        )
    }
}

private val DATE = DateTimeFormatter.ISO_LOCAL_DATE
private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

private fun StringBuilder.appendRow(fields: List<String>) {
    fields.joinTo(this, separator = ",") { it.quoted() }
    append("\r\n")
}

private fun String.quoted(): String =
    if (any { it == ',' || it == '"' || it == '\r' || it == '\n' }) "\"${replace("\"", "\"\"")}\"" else this
