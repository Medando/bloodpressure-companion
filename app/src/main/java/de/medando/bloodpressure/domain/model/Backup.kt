package de.medando.bloodpressure.domain.model

import java.time.Instant
import java.time.LocalDate

/**
 * The user's data and settings. Not part of it, so a decoded backup has the defaults and a restore keeps the device's
 * own: [Settings.disclaimerAccepted], as whoever uses a restored phone confirms the disclaimer there again, and
 * [Settings.analysis], which is screen state.
 */
data class Backup(
    val createdAt: Instant,
    val readings: List<Reading>,
    val devices: List<String>,
    val settings: Settings,
)

const val BACKUP_MIME_TYPE = "application/json"

fun backupFileName(date: LocalDate): String = "blood-pressure-backup-$date.json"

/** The file is no backup, or it is damaged. */
class InvalidBackupException(cause: Throwable) : Exception(cause)

/** The backup was written by a newer app version in a format this one doesn't know. */
class UnsupportedBackupVersionException(val schemaVersion: Int) : Exception("Schema version $schemaVersion")
