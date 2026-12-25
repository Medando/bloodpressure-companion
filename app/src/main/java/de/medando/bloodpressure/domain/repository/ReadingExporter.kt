package de.medando.bloodpressure.domain.repository

import de.medando.bloodpressure.domain.model.Reading

/** A written file other apps can read through [uri]. */
data class ExportedFile(val uri: String, val mimeType: String)

interface ReadingExporter {
    /** Writes [readings] to a CSV file, replacing earlier exports. */
    suspend fun exportCsv(readings: List<Reading>): ExportedFile

    /** Deletes earlier exports, so no health data lingers once they are no longer shared. */
    suspend fun clear()
}
