package de.medando.bloodpressure.domain.model

import java.time.Instant
import java.time.LocalDate

/**
 * The user's data and settings, without [Settings.disclaimerAccepted], which is confirmed on each phone, and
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
