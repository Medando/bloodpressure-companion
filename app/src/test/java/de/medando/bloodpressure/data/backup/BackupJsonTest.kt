package de.medando.bloodpressure.data.backup

import de.medando.bloodpressure.domain.model.AnalysisSelection
import de.medando.bloodpressure.domain.model.AnalysisTab
import de.medando.bloodpressure.domain.model.Backup
import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.ClassificationBasis
import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.MeasurementSite
import de.medando.bloodpressure.domain.model.PaperSize
import de.medando.bloodpressure.domain.model.Period
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.ReadingFilter
import de.medando.bloodpressure.domain.model.ReportOptions
import de.medando.bloodpressure.domain.model.Settings
import de.medando.bloodpressure.domain.model.TargetRange
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.domain.model.TimesOfDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlin.time.Duration.Companion.minutes

class BackupJsonTest {

    private val full = Reading(
        id = 7,
        measuredAt = Instant.parse("2026-11-28T20:30:00Z"),
        systolic = 135,
        diastolic = 85,
        pulse = 72,
        site = MeasurementSite.LEFT_WRIST,
        position = BodyPosition.LYING_TILTED_LEFT,
        device = "Omron M500",
        sleep = 450.minutes,
        comment = "Nach dem Frühstück, \"müde\"\nzweite Zeile",
    )
    private val bare = Reading(
        id = 3,
        measuredAt = Instant.parse("2026-01-02T06:05:00.123Z"),
        systolic = 0,
        diastolic = 300,
        pulse = 1,
    )
    private val settings = Settings(
        firstDayOfWeek = DayOfWeek.SUNDAY,
        timesOfDay = TimesOfDay(
            morning = LocalTime.of(4, 30),
            afternoon = LocalTime.of(12, 0),
            evening = LocalTime.of(18, 15),
            night = LocalTime.of(0, 5),
        ),
        guideline = Guideline.AHA_ACC_2025,
        targetRange = TargetRange(130, 80),
        name = "Jürgen Müller",
        dateOfBirth = LocalDate.of(1950, 2, 28),
        disclaimerAccepted = true,
        analysis = AnalysisSelection(
            filter = ReadingFilter(Period.CURRENT_YEAR, TimeOfDay.NIGHT),
            tab = AnalysisTab.DISTRIBUTION,
            basis = ClassificationBasis.DIASTOLIC,
        ),
        exportFilter = ReadingFilter(Period.TODAY, TimeOfDay.MORNING),
        // Every value differs from the default.
        report = ReportOptions(
            paperSize = PaperSize.LETTER,
            values = false,
            details = true,
            statistics = false,
            distribution = false,
            distributionBasis = ClassificationBasis.SYSTOLIC,
            readingsChart = false,
            meansChart = false,
            distributionChart = false,
        ),
    )
    // Newest first, as the repository returns them.
    private val backup = Backup(
        createdAt = Instant.parse("2026-12-25T09:00:00Z"),
        readings = listOf(full, bare),
        devices = listOf("Büro", "Omron M500"),
        settings = settings,
    )

    @Test
    fun `encodes every field with stable codes, leaves out nulls and keeps umlauts`() {
        assertEquals(GOLDEN, encodeBackup(backup))
    }

    @Test
    fun `encodes default settings and no data`() {
        val empty = Backup(Instant.parse("2026-12-25T09:00:00Z"), emptyList(), emptyList(), Settings())

        assertEquals(
            """
            {
                "schemaVersion": 1,
                "createdAt": "2026-12-25T09:00:00Z",
                "readings": [],
                "devices": [],
                "settings": {
                    "timesOfDay": {
                        "morning": "05:00",
                        "afternoon": "11:00",
                        "evening": "17:00",
                        "night": "23:00"
                    },
                    "guideline": "ESC_2024",
                    "report": {
                        "values": true,
                        "details": false,
                        "statistics": true,
                        "distribution": true,
                        "distributionBasis": "BOTH",
                        "readingsChart": true,
                        "meansChart": true,
                        "distributionChart": true
                    }
                }
            }
            """.trimIndent(),
            encodeBackup(empty),
        )
    }

    @Test
    fun `leaves out the disclaimer and the analysis and export filters`() {
        val encoded = encodeBackup(backup)

        assertFalse("disclaimer" in encoded)
        assertFalse("analysis" in encoded)
        assertFalse("exportFilter" in encoded)
    }

    private companion object {
        val GOLDEN = """
            {
                "schemaVersion": 1,
                "createdAt": "2026-12-25T09:00:00Z",
                "readings": [
                    {
                        "measuredAt": "2026-01-02T06:05:00.123Z",
                        "systolic": 0,
                        "diastolic": 300,
                        "pulse": 1
                    },
                    {
                        "measuredAt": "2026-11-28T20:30:00Z",
                        "systolic": 135,
                        "diastolic": 85,
                        "pulse": 72,
                        "site": "LEFT_WRIST",
                        "position": "LYING_TILTED_LEFT",
                        "device": "Omron M500",
                        "sleepMinutes": 450,
                        "comment": "Nach dem Frühstück, \"müde\"\nzweite Zeile"
                    }
                ],
                "devices": [
                    "Büro",
                    "Omron M500"
                ],
                "settings": {
                    "firstDayOfWeek": "SUNDAY",
                    "timesOfDay": {
                        "morning": "04:30",
                        "afternoon": "12:00",
                        "evening": "18:15",
                        "night": "00:05"
                    },
                    "guideline": "AHA_ACC_2025",
                    "targetRange": {
                        "maxSystolic": 130,
                        "maxDiastolic": 80
                    },
                    "name": "Jürgen Müller",
                    "dateOfBirth": "1950-02-28",
                    "report": {
                        "paperSize": "LETTER",
                        "values": false,
                        "details": true,
                        "statistics": false,
                        "distribution": false,
                        "distributionBasis": "SYSTOLIC",
                        "readingsChart": false,
                        "meansChart": false,
                        "distributionChart": false
                    }
                }
            }
        """.trimIndent()
    }
}
