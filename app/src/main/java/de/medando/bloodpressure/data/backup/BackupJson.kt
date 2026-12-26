@file:UseSerializers(InstantSerializer::class, LocalDateSerializer::class, LocalTimeSerializer::class)

package de.medando.bloodpressure.data.backup

import de.medando.bloodpressure.domain.model.Backup
import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.ClassificationBasis
import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.MeasurementSite
import de.medando.bloodpressure.domain.model.PaperSize
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.Settings
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Raised when the format changes incompatibly. */
const val BACKUP_SCHEMA_VERSION = 1

/** `null` values are left out. */
private val json = Json {
    explicitNulls = false
    prettyPrint = true
}

/** The backup as JSON, readings oldest first. */
fun encodeBackup(backup: Backup): String = json.encodeToString(backup.toDto())

// The DTOs are the file format: their property names are its keys, the codes below its enum values.

@Serializable
private class BackupDto(
    val schemaVersion: Int,
    val createdAt: Instant,
    val readings: List<ReadingDto>,
    val devices: List<String>,
    val settings: SettingsDto,
)

@Serializable
private class ReadingDto(
    val measuredAt: Instant,
    val systolic: Int,
    val diastolic: Int,
    val pulse: Int,
    val site: String?,
    val position: String?,
    val device: String?,
    val sleepMinutes: Long?,
    val comment: String?,
)

/** To add a setting: a field here, mapped in [toDto] and covered by the golden sample in `BackupJsonTest`. */
@Serializable
private class SettingsDto(
    /** `null` follows the device locale. */
    val firstDayOfWeek: String?,
    val timesOfDay: TimesOfDayDto,
    val guideline: String,
    /** `null` follows the guideline's default. */
    val targetRange: TargetRangeDto?,
    val name: String?,
    val dateOfBirth: LocalDate?,
    val report: ReportOptionsDto,
)

@Serializable
private class TimesOfDayDto(val morning: LocalTime, val afternoon: LocalTime, val evening: LocalTime, val night: LocalTime)

@Serializable
private class TargetRangeDto(val maxSystolic: Int, val maxDiastolic: Int)

@Serializable
private class ReportOptionsDto(
    /** `null` follows the locale. */
    val paperSize: String?,
    val values: Boolean,
    val details: Boolean,
    val statistics: Boolean,
    val distribution: Boolean,
    val distributionBasis: String,
    val readingsChart: Boolean,
    val meansChart: Boolean,
    val distributionChart: Boolean,
)

private fun Backup.toDto() = BackupDto(
    schemaVersion = BACKUP_SCHEMA_VERSION,
    createdAt = createdAt,
    readings = readings.sortedBy { it.measuredAt }.map { it.toDto() },
    devices = devices,
    settings = settings.toDto(),
)

private fun Reading.toDto() = ReadingDto(
    measuredAt = measuredAt,
    systolic = systolic,
    diastolic = diastolic,
    pulse = pulse,
    site = site?.code,
    position = position?.code,
    device = device,
    sleepMinutes = sleep?.inWholeMinutes,
    comment = comment,
)

private fun Settings.toDto() = SettingsDto(
    firstDayOfWeek = firstDayOfWeek?.name,
    timesOfDay = TimesOfDayDto(timesOfDay.morning, timesOfDay.afternoon, timesOfDay.evening, timesOfDay.night),
    guideline = guideline.code,
    targetRange = targetRange?.let { TargetRangeDto(it.maxSystolic, it.maxDiastolic) },
    name = name,
    dateOfBirth = dateOfBirth,
    report = ReportOptionsDto(
        paperSize = report.paperSize?.code,
        values = report.values,
        details = report.details,
        statistics = report.statistics,
        distribution = report.distribution,
        distributionBasis = report.distributionBasis.code,
        readingsChart = report.readingsChart,
        meansChart = report.meansChart,
        distributionChart = report.distributionChart,
    ),
)

// Spelled out, so renaming a domain value doesn't change the file format.

private val MeasurementSite.code: String
    get() = when (this) {
        MeasurementSite.RIGHT_ARM -> "RIGHT_ARM"
        MeasurementSite.LEFT_ARM -> "LEFT_ARM"
        MeasurementSite.RIGHT_THIGH -> "RIGHT_THIGH"
        MeasurementSite.LEFT_THIGH -> "LEFT_THIGH"
        MeasurementSite.RIGHT_WRIST -> "RIGHT_WRIST"
        MeasurementSite.LEFT_WRIST -> "LEFT_WRIST"
        MeasurementSite.RIGHT_ANKLE -> "RIGHT_ANKLE"
        MeasurementSite.LEFT_ANKLE -> "LEFT_ANKLE"
        MeasurementSite.FINGER -> "FINGER"
        MeasurementSite.TOE -> "TOE"
        MeasurementSite.INTRA_ARTERIAL -> "INTRA_ARTERIAL"
    }

private val BodyPosition.code: String
    get() = when (this) {
        BodyPosition.SITTING -> "SITTING"
        BodyPosition.STANDING -> "STANDING"
        BodyPosition.RECLINING -> "RECLINING"
        BodyPosition.LYING -> "LYING"
        BodyPosition.LYING_TILTED_LEFT -> "LYING_TILTED_LEFT"
    }

private val Guideline.code: String
    get() = when (this) {
        Guideline.ESC_2024 -> "ESC_2024"
        Guideline.ESH_2023 -> "ESH_2023"
        Guideline.AHA_ACC_2025 -> "AHA_ACC_2025"
    }

private val PaperSize.code: String
    get() = when (this) {
        PaperSize.A4 -> "A4"
        PaperSize.LETTER -> "LETTER"
    }

private val ClassificationBasis.code: String
    get() = when (this) {
        ClassificationBasis.SYSTOLIC -> "SYSTOLIC"
        ClassificationBasis.DIASTOLIC -> "DIASTOLIC"
        ClassificationBasis.BOTH -> "BOTH"
    }

/** ISO 8601 in UTC, e.g. `2026-11-28T20:30:00Z`. */
private object InstantSerializer : TextSerializer<Instant>("Instant", DateTimeFormatter.ISO_INSTANT::format)

/** ISO 8601, e.g. `1960-05-01`. */
private object LocalDateSerializer : TextSerializer<LocalDate>("LocalDate", LocalDate::toString)

/** 24-hour `HH:mm`. */
private object LocalTimeSerializer : TextSerializer<LocalTime>("LocalTime", { HH_MM.format(it) })

private val HH_MM = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

/** Write-only: backups are never read back. */
private abstract class TextSerializer<T : Any>(name: String, private val format: (T) -> String) : KSerializer<T> {
    override val descriptor = PrimitiveSerialDescriptor("de.medando.bloodpressure.backup.$name", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: T) = encoder.encodeString(format(value))
    override fun deserialize(decoder: Decoder): T = throw UnsupportedOperationException()
}
