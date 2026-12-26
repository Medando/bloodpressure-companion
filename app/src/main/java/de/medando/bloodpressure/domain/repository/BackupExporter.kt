package de.medando.bloodpressure.domain.repository

/** A backup written to a file to share, holding [readings] readings. */
data class SharedBackup(val file: ExportedFile, val readings: Int)

interface BackupExporter {
    /** Writes a backup of all data to [uri], a document the user picked, and returns the number of readings in it. */
    suspend fun saveTo(uri: String): Int

    /** Writes a backup of all data to a file to share, replacing earlier exports. */
    suspend fun share(): SharedBackup

    /** Deletes earlier exports, so no health data lingers once they are no longer shared. */
    suspend fun clear()
}
