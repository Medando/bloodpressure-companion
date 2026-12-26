@file:UseSerializers(InstantSerializer::class, LocalDateSerializer::class, LocalTimeSerializer::class)

package de.medando.bloodpressure.data.backup

import de.medando.bloodpressure.domain.model.Backup
import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.ClassificationBasis
import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.InvalidBackupException
import de.medando.bloodpressure.domain.model.MeasurementSite
import de.medando.bloodpressure.domain.model.PaperSize
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.ReportOptions
import de.medando.bloodpressure.domain.model.Settings
import de.medando.bloodpressure.domain.model.TargetRange
import de.medando.bloodpressure.domain.model.TimesOfDay
import de.medando.bloodpressure.domain.model.UnsupportedBackupVersionException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Duration.Companion.minutes

/** Raised when the format changes incompatibly; [decodeBackup] rejects newer ones. */
const val BACKUP_SCHEMA_VERSION = 1

/**
 * Every value is written; `null` ones are left out, and a missing key reads as none or the default, so files keep
 * working when fields are added. Unknown keys and enum codes (from a newer app) are ignored.
 */
private val json = Json {
    encodeDefaults = true
    explicitNulls = false
    ignoreUnknownKeys = true
    prettyPrint = true
}

/** The backup as JSON, readings oldest first. */
fun encodeBackup(backup: Backup): String = json.encodeToString(backup.toDto())

/**
 * Reads a file written by [encodeBackup] of this or an earlier schema version.
 * @throws UnsupportedBackupVersionException for a newer schema version
 * @throws InvalidBackupException for anything else that isn't a backup
 */
fun decodeBackup(text: String): Backup {
    val version = parse { json.decodeFromString<VersionDto>(text).schemaVersion }
    if (version > BACKUP_SCHEMA_VERSION) throw UnsupportedBackupVersionException(version)
    if (version < 1) throw InvalidBackupException(SerializationException("Schema version $version"))
    return parse { json.decodeFromString<BackupDto>(text).toDomain() }
}

private inline fun <T> parse(block: () -> T): T = try {
    block()
} catch (e: IllegalArgumentException) {
    // Includes SerializationException.
    throw InvalidBackupException(e)
}

// The DTOs are the file format: their property names are its keys, the codes below its enum values.

@Serializable
private class VersionDto(val schemaVersion: Int)

@Serializable
private class BackupDto(
    val schemaVersion: Int,
    val createdAt: Instant,
    val readings: List<ReadingDto> = emptyList(),
    val devices: List<String> = emptyList(),
    val settings: SettingsDto = SettingsDto(),
)

@Serializable
private class ReadingDto(
    val measuredAt: Instant,
    val systolic: Int,
    val diastolic: Int,
    val pulse: Int,
    val site: String? = null,
    val position: String? = null,
    val device: String? = null,
    val sleepMinutes: Long? = null,
    val comment: String? = null,
)

/**
 * To add a setting: a nullable field defaulting to `null` (older files lack it), mapped in [toDto] and [toDomain],
 * and covered by the golden sample in `BackupJsonTest`.
 */
@Serializable
private class SettingsDto(
    /** `null` follows the device locale. */
    val firstDayOfWeek: String? = null,
    val timesOfDay: TimesOfDayDto? = null,
    val guideline: String? = null,
    /** `null` follows the guideline's default. */
    val targetRange: TargetRangeDto? = null,
    val name: String? = null,
    val dateOfBirth: LocalDate? = null,
    val report: ReportOptionsDto? = null,
)

@Serializable
private class TimesOfDayDto(val morning: LocalTime, val afternoon: LocalTime, val evening: LocalTime, val night: LocalTime)

@Serializable
private class TargetRangeDto(val maxSystolic: Int, val maxDiastolic: Int)

@Serializable
private class ReportOptionsDto(
    /** `null` follows the locale. */
    val paperSize: String? = null,
    val values: Boolean? = null,
    val details: Boolean? = null,
    val statistics: Boolean? = null,
    val distribution: Boolean? = null,
    val distributionBasis: String? = null,
    val readingsChart: Boolean? = null,
    val meansChart: Boolean? = null,
    val distributionChart: Boolean? = null,
)

private fun Backup.toDto() = BackupDto(
    schemaVersion = BACKUP_SCHEMA_VERSION,
    createdAt = createdAt,
    readings = readings.sortedBy { it.measuredAt }.map { it.toDto() },
    devices = devices,
    settings = settings.toDto(),
)

private fun BackupDto.toDomain() = Backup(
    createdAt = createdAt,
    readings = readings.map { it.toDomain() },
    devices = devices,
    settings = settings.toDomain(),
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

private fun ReadingDto.toDomain() = Reading(
    measuredAt = measuredAt,
    systolic = systolic,
    diastolic = diastolic,
    pulse = pulse,
    site = decode(site, MeasurementSite::code),
    position = decode(position, BodyPosition::code),
    device = device,
    sleep = sleepMinutes?.minutes,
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

/** Values are taken as they are; the settings repository sanitizes them when they are stored. */
private fun SettingsDto.toDomain(): Settings {
    val defaults = Settings()
    return Settings(
        firstDayOfWeek = decode(firstDayOfWeek, DayOfWeek::name),
        timesOfDay = timesOfDay?.let { TimesOfDay(it.morning, it.afternoon, it.evening, it.night) }
            ?: defaults.timesOfDay,
        guideline = decode(guideline, Guideline::code) ?: defaults.guideline,
        targetRange = targetRange?.let { TargetRange(it.maxSystolic, it.maxDiastolic) },
        name = name,
        dateOfBirth = dateOfBirth,
        report = report?.toDomain() ?: defaults.report,
    )
}

private fun ReportOptionsDto.toDomain(): ReportOptions {
    val defaults = ReportOptions()
    return ReportOptions(
        paperSize = decode(paperSize, PaperSize::code),
        values = values ?: defaults.values,
        details = details ?: defaults.details,
        statistics = statistics ?: defaults.statistics,
        distribution = distribution ?: defaults.distribution,
        distributionBasis = decode(distributionBasis, ClassificationBasis::code) ?: defaults.distributionBasis,
        readingsChart = readingsChart ?: defaults.readingsChart,
        meansChart = meansChart ?: defaults.meansChart,
        distributionChart = distributionChart ?: defaults.distributionChart,
    )
}

/** `null` for none or an unknown code. */
private inline fun <reified E : Enum<E>> decode(code: String?, encode: (E) -> String): E? =
    code?.let { enumValues<E>().firstOrNull { value -> encode(value) == it } }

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
        Guideline.ACC_AHA_2017 -> "ACC_AHA_2017"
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
private object InstantSerializer : TextSerializer<Instant>("Instant", DateTimeFormatter.ISO_INSTANT::format, Instant::parse)

/** ISO 8601, e.g. `1960-05-01`. */
private object LocalDateSerializer : TextSerializer<LocalDate>("LocalDate", LocalDate::toString, LocalDate::parse)

/** 24-hour `HH:mm`. */
private object LocalTimeSerializer : TextSerializer<LocalTime>(
    "LocalTime",
    { HH_MM.format(it) },
    { LocalTime.parse(it, HH_MM) },
)

private val HH_MM = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

private abstract class TextSerializer<T : Any>(
    name: String,
    private val format: (T) -> String,
    private val parse: (String) -> T,
) : KSerializer<T> {
    override val descriptor = PrimitiveSerialDescriptor("de.medando.bloodpressure.backup.$name", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: T) = encoder.encodeString(format(value))
    override fun deserialize(decoder: Decoder): T {
        val text = decoder.decodeString()
        return try {
            parse(text)
        } catch (e: DateTimeException) {
            throw SerializationException("Invalid ${descriptor.serialName}: $text", e)
        }
    }
}
