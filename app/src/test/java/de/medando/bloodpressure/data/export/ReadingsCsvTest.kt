package de.medando.bloodpressure.data.export

import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.MeasurementSite
import de.medando.bloodpressure.domain.model.Reading
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class ReadingsCsvTest {

    private val zone = ZoneId.of("Europe/Berlin")
    private val labels = CsvLabels(
        header = { it.name.lowercase() },
        site = { "site:${it.name}" },
        position = { "position:${it.name}" },
    )
    private val header = "date,time,systolic,diastolic,pulse,site,position,device,sleep,comment\r\n"

    private fun reading(local: String, comment: String? = null) = Reading(
        measuredAt = LocalDateTime.parse(local).atZone(zone).toInstant(),
        systolic = 120,
        diastolic = 80,
        pulse = 70,
        comment = comment,
    )

    private fun csv(vararg readings: Reading) = readingsCsv(readings.toList(), zone, labels)

    @Test
    fun `has only the header without readings`() {
        assertEquals(header, csv())
    }

    @Test
    fun `writes every column with localized labels`() {
        val reading = Reading(
            measuredAt = LocalDateTime.parse("2026-03-05T07:04").atZone(zone).toInstant(),
            systolic = 135,
            diastolic = 85,
            pulse = 62,
            site = MeasurementSite.LEFT_WRIST,
            position = BodyPosition.SITTING,
            device = "Omron M500",
            sleep = 7.hours + 30.minutes,
            comment = "After coffee",
        )

        assertEquals(
            header + "2026-03-05,07:04,135,85,62,site:LEFT_WRIST,position:SITTING,Omron M500,450,After coffee\r\n",
            csv(reading),
        )
    }

    @Test
    fun `leaves missing details empty`() {
        assertEquals(header + "2026-03-05,19:30,120,80,70,,,,,\r\n", csv(reading("2026-03-05T19:30")))
    }

    @Test
    fun `lists readings oldest first`() {
        val csv = csv(reading("2026-03-06T08:00"), reading("2026-03-05T21:00"), reading("2026-03-06T07:00"))

        assertEquals(
            listOf("2026-03-05,21:00", "2026-03-06,07:00", "2026-03-06,08:00"),
            csv.lines().drop(1).filter { it.isNotEmpty() }.map { it.substring(0, 16) },
        )
    }

    @Test
    fun `uses local date and time of the zone`() {
        // 23:30 UTC is already the next day in Berlin.
        val reading = Reading(
            measuredAt = LocalDateTime.parse("2026-07-01T23:30").atZone(ZoneId.of("UTC")).toInstant(),
            systolic = 120,
            diastolic = 80,
            pulse = 70,
        )

        assertEquals(header + "2026-07-02,01:30,120,80,70,,,,,\r\n", csv(reading))
    }

    @Test
    fun `quotes fields with commas, quotes and line breaks`() {
        val csv = csv(
            reading("2026-03-05T07:00", "tired, dizzy"),
            reading("2026-03-05T08:00", "said \"again\""),
            reading("2026-03-05T09:00", "line one\nline two"),
            reading("2026-03-05T10:00", "cr\r\nlf"),
        )

        assertEquals(
            header +
                "2026-03-05,07:00,120,80,70,,,,,\"tired, dizzy\"\r\n" +
                "2026-03-05,08:00,120,80,70,,,,,\"said \"\"again\"\"\"\r\n" +
                "2026-03-05,09:00,120,80,70,,,,,\"line one\nline two\"\r\n" +
                "2026-03-05,10:00,120,80,70,,,,,\"cr\r\nlf\"\r\n",
            csv,
        )
    }

    @Test
    fun `quotes labels and devices too`() {
        val labels = CsvLabels(header = { "a,b" }, site = { "" }, position = { "" })
        val reading = reading("2026-03-05T07:00").copy(device = "Brand \"X\"")

        val lines = readingsCsv(listOf(reading), zone, labels).split("\r\n")

        assertEquals(List(10) { "\"a,b\"" }.joinToString(","), lines[0])
        assertEquals("2026-03-05,07:00,120,80,70,,,\"Brand \"\"X\"\"\",,", lines[1])
    }
}
