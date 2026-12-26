package de.medando.bloodpressure.data.backup

import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.InvalidLegacyFileException
import de.medando.bloodpressure.domain.model.LegacyFile
import de.medando.bloodpressure.domain.model.MeasurementSite
import de.medando.bloodpressure.domain.model.Reading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant
import kotlin.time.Duration.Companion.minutes

/** Fixtures are `.bpc` files: UTF-16 with a big-endian byte order mark, `\n` line ends. */
class LegacyBpcTest {

    private val header = "Timestamp,Systolic,Diastolic,Pulse rate,Pulse pressure,Location of measurement,Position," +
        "Device,Duration of sleep,Comment,"

    private fun row(
        millis: Long = MILLIS,
        systolic: String = "135",
        diastolic: String = "85",
        pulse: String = "72.0",
        site: String = "--",
        position: String = "--",
        device: String = "-",
        sleep: String = "-1.0",
        comment: String = "-",
    ) = "$millis,$systolic,$diastolic,$pulse,50.0,$site,$position,$device,$sleep,$comment,$$$"

    private fun bpc(vararg rows: String) = (listOf(header) + rows).joinToString("\n", postfix = "\n")

    private fun parse(text: String) = parseLegacyBpc(text.toByteArray(Charsets.UTF_16))

    private fun parseRow(row: String) = parse(bpc(row))

    private val bare = Reading(measuredAt = Instant.ofEpochMilli(MILLIS), systolic = 135, diastolic = 85, pulse = 72)

    @Test
    fun `reads every column`() {
        val file = parseRow(
            row(
                site = "LW",
                position = "LT",
                device = "\"Omron, M500\"",
                sleep = "7.5",
                comment = "\"Nach dem Frühstück, \"\"müde\"\"\nzweite Zeile, $$$\nletzte\"",
            ),
        )

        assertEquals(
            LegacyFile(
                listOf(
                    bare.copy(
                        site = MeasurementSite.LEFT_WRIST,
                        position = BodyPosition.LYING_TILTED_LEFT,
                        device = "Omron, M500",
                        sleep = 450.minutes,
                        comment = "Nach dem Frühstück, \"müde\"\nzweite Zeile, $$$\nletzte",
                    ),
                ),
                invalid = 0,
            ),
            file,
        )
    }

    @Test
    fun `placeholders read as none`() {
        assertEquals(LegacyFile(listOf(bare), 0), parseRow(row()))
        assertEquals(LegacyFile(listOf(bare), 0), parseRow(row(sleep = "0.0", device = "", comment = " ")))
        assertEquals(LegacyFile(listOf(bare), 0), parseRow(row(sleep = "0")))
    }

    @Test
    fun `reads every site and position code`() {
        val sites = mapOf(
            "RA" to MeasurementSite.RIGHT_ARM, "LA" to MeasurementSite.LEFT_ARM,
            "RT" to MeasurementSite.RIGHT_THIGH, "LT" to MeasurementSite.LEFT_THIGH,
            "RW" to MeasurementSite.RIGHT_WRIST, "LW" to MeasurementSite.LEFT_WRIST,
            "RN" to MeasurementSite.RIGHT_ANKLE, "LN" to MeasurementSite.LEFT_ANKLE,
            "FI" to MeasurementSite.FINGER, "TO" to MeasurementSite.TOE, "IA" to MeasurementSite.INTRA_ARTERIAL,
        )
        val positions = mapOf(
            "SI" to BodyPosition.SITTING, "ST" to BodyPosition.STANDING, "RE" to BodyPosition.RECLINING,
            "LY" to BodyPosition.LYING, "LT" to BodyPosition.LYING_TILTED_LEFT,
        )
        assertEquals(MeasurementSite.entries.toSet(), sites.values.toSet())
        assertEquals(BodyPosition.entries.toSet(), positions.values.toSet())

        sites.forEach { (code, site) -> assertEquals(site, parseRow(row(site = code)).readings.single().site) }
        positions.forEach { (code, position) ->
            assertEquals(position, parseRow(row(position = code)).readings.single().position)
        }
    }

    @Test
    fun `unknown codes read as none`() {
        assertEquals(LegacyFile(listOf(bare), 0), parseRow(row(site = "XX", position = "RA")))
        assertEquals(LegacyFile(listOf(bare), 0), parseRow(row(site = "", position = "")))
    }

    @Test
    fun `rounds sleep to whole minutes`() {
        assertEquals(440.minutes, parseRow(row(sleep = "7.333333333333333")).readings.single().sleep)
        assertEquals(1440.minutes, parseRow(row(sleep = "24.0")).readings.single().sleep)
        assertEquals(null, parseRow(row(sleep = "0.001")).readings.single().sleep)
    }

    @Test
    fun `accepts values at the limits, whole or with a decimal place`() {
        val reading = parseRow(row(systolic = "300", diastolic = "0.0", pulse = "0")).readings.single()

        assertEquals(Triple(300, 0, 0), Triple(reading.systolic, reading.diastolic, reading.pulse))
    }

    @Test
    fun `trims unquoted fields and keeps quoted ones but the device and comment are trimmed`() {
        val file = parseRow(" $MILLIS , 135,85 ,72.0,50.0, LA ,SI,\" Omron \", 7.5 ,\" a, b \" ,$$$")

        assertEquals(
            bare.copy(
                site = MeasurementSite.LEFT_ARM,
                position = BodyPosition.SITTING,
                device = "Omron",
                sleep = 450.minutes,
                comment = "a, b",
            ),
            file.readings.single(),
        )
    }

    @Test
    fun `counts rows that cannot be read as invalid and reads the others`() {
        val invalid = listOf(
            row(systolic = "301"),
            row(diastolic = "-1"),
            row(pulse = "72.5"),
            row(pulse = "NaN"),
            row(systolic = "abc"),
            row(millis = 0),
            "x" + row(),
            row(sleep = "24.5"),
            row(sleep = "-2.0"),
            row(sleep = "-"),
            row(comment = "\"closed\" and more"),
            "$MILLIS,135,85,72.0,50.0,--,--,-,-1.0,$$$",
            "$MILLIS,135,85,72.0,50.0,--,--,-,-1.0,-,extra,$$$",
        )
        invalid.forEach { assertEquals(it, LegacyFile(emptyList(), 1), parseRow(it)) }

        val file = parse(bpc(row(millis = 1_000), *invalid.toTypedArray(), row(millis = 2_000)))
        assertEquals(listOf(1_000L, 2_000L), file.readings.map { it.measuredAt.toEpochMilli() })
        assertEquals(invalid.size, file.invalid)
    }

    @Test
    fun `an unclosed quote only spoils its own row`() {
        assertEquals(LegacyFile(emptyList(), 1), parseRow(row(comment = "\"unterminated")))

        val file = parse(
            bpc(
                row(millis = 1_000),
                row(millis = 2_000, comment = "\"oops"),
                row(millis = 3_000),
                row(millis = 4_000, comment = "\"zwei\nZeilen\""),
            ),
        )

        assertEquals(listOf(1_000L, 3_000L, 4_000L), file.readings.map { it.measuredAt.toEpochMilli() })
        assertEquals(1, file.invalid)
    }

    @Test
    fun `a damaged row followed by a cut off last row`() {
        val file = parse(
            header + "\n" + row(millis = 1_000) + "\n" + row(millis = 2_000, comment = "\"oops") + "\n" +
                row(millis = 3_000) + "\n" + row(millis = 4_000).dropLast(3),
        )

        assertEquals(listOf(1_000L, 3_000L), file.readings.map { it.measuredAt.toEpochMilli() })
        assertEquals(2, file.invalid)
    }

    @Test
    fun `recovers from an unclosed quote with windows line ends`() {
        val text = bpc(
            row(millis = 1_000),
            row(millis = 2_000, comment = "\"oops"),
            row(millis = 3_000, comment = "\"zwei\nZeilen\""),
        ).replace("\n", "\r\n")

        val file = parse(text)

        assertEquals(listOf(1_000L, 3_000L), file.readings.map { it.measuredAt.toEpochMilli() })
        assertEquals("zwei\nZeilen", file.readings.last().comment)
        assertEquals(1, file.invalid)
    }

    @Test
    fun `two damaged rows keep the rows between them`() {
        val file = parse(
            bpc(
                row(millis = 1_000, comment = "\"oops"),
                row(millis = 2_000),
                row(millis = 3_000),
                row(millis = 4_000, comment = "\"oops"),
                row(millis = 5_000),
            ),
        )

        assertEquals(listOf(2_000L, 3_000L, 5_000L), file.readings.map { it.measuredAt.toEpochMilli() })
        assertEquals(2, file.invalid)
    }

    @Test
    fun `hostile files of the maximum size parse`() {
        // An open quote, then short lines: one row without end.
        assertEquals(LegacyFile(emptyList(), 1), parse(header + "\n\"\n" + "a\n".repeat(MAX_LEGACY_FILE_BYTES / 4)))

        // An open quote, then short rows: each is invalid, the first one with the quote's line.
        val rows = MAX_LEGACY_FILE_BYTES / 12
        assertEquals(LegacyFile(emptyList(), rows), parse(header + "\n\"\n" + "x,$$$\n".repeat(rows)))
    }

    @Test
    fun `re-splits an invalid row and recovers at the end of the file in one file`() {
        val file = parse(
            header + "\n" + listOf(
                row(millis = 1_000, comment = "\"oops"),
                row(millis = 2_000),
                row(millis = 3_000, comment = "\"oops"),
                row(millis = 4_000),
                row(millis = 5_000, comment = "\"oops"),
                row(millis = 6_000),
                row(millis = 7_000).dropLast(3),
            ).joinToString("\n"),
        )

        assertEquals(listOf(2_000L, 4_000L, 6_000L), file.readings.map { it.measuredAt.toEpochMilli() })
        assertEquals(4, file.invalid)
    }

    @Test
    fun `an invalid row with a quoted line ending with the row end counts as several`() {
        val file = parse(bpc(row(systolic = "301", comment = "\"a,$$$\nb\""), row(millis = 2_000)))

        assertEquals(listOf(2_000L), file.readings.map { it.measuredAt.toEpochMilli() })
        assertEquals(2, file.invalid)
    }

    @Test
    fun `reads carriage return line ends`() {
        val file = parse(bpc(row(comment = "\"a\nb\""), row(millis = 2_000)).replace("\n", "\r"))

        assertEquals(listOf("a\nb", null), file.readings.map { it.comment })
        assertEquals(0, file.invalid)
    }

    @Test
    fun `rows up to the maximum length are read`() {
        val base = row(comment = "").length
        val longest = row(comment = "a".repeat(MAX_LEGACY_ROW_CHARS - base))
        assertEquals(MAX_LEGACY_ROW_CHARS, longest.length)

        assertEquals(1, parseRow(longest).readings.size)
        assertEquals(LegacyFile(emptyList(), 1), parseRow(row(comment = "a".repeat(MAX_LEGACY_ROW_CHARS - base + 1))))
    }

    @Test
    fun `a giant quoted row is invalid and the next row is read`() {
        val file = parse(bpc(row(comment = "\"" + "x\n".repeat(MAX_LEGACY_ROW_CHARS) + "\""), row(millis = 2_000)))

        assertEquals(listOf(2_000L), file.readings.map { it.measuredAt.toEpochMilli() })
        assertEquals(1, file.invalid)
    }

    @Test
    fun `files with more than the maximum readings are rejected`() {
        val shortest = "1,1,1,1,0,--,--,-,0,-,$$$"

        assertEquals(MAX_LEGACY_READINGS, parse(bpc(*Array(MAX_LEGACY_READINGS) { shortest })).readings.size)
        assertThrows(InvalidLegacyFileException::class.java) {
            parse(bpc(*Array(MAX_LEGACY_READINGS + 1) { shortest }))
        }
    }

    @Test
    fun `a quoted line ending with the row end does not end the row`() {
        val file = parse(bpc(row(comment = "\"erste Zeile,$$$\n\"\"zweite\"\",$$$\nletzte\""), row(millis = 2_000)))

        assertEquals(
            listOf(
                bare.copy(comment = "erste Zeile,$$$\n\"zweite\",$$$\nletzte"),
                bare.copy(measuredAt = Instant.ofEpochMilli(2_000)),
            ),
            file.readings,
        )
        assertEquals(0, file.invalid)
    }

    @Test
    fun `a cut off last row is invalid`() {
        val file = parse(header + "\n" + row(millis = 1_000) + "\n" + row(millis = 2_000).dropLast(3))

        assertEquals(listOf(1_000L), file.readings.map { it.measuredAt.toEpochMilli() })
        assertEquals(1, file.invalid)
    }

    @Test
    fun `ignores blank lines between rows and a missing last line end`() {
        val file = parse(header + "\n\n" + row(millis = 1_000) + "\n\n\n" + row(millis = 2_000))

        assertEquals(LegacyFile(listOf(1_000L, 2_000L).map { bare.copy(measuredAt = Instant.ofEpochMilli(it)) }, 0), file)
    }

    @Test
    fun `reads windows line ends`() {
        val file = parse(bpc(row(comment = "\"a\r\nb\"")).replace("\n", "\r\n").replace("\r\r\n", "\r\n"))

        assertEquals(LegacyFile(listOf(bare.copy(comment = "a\nb")), 0), file)
    }

    @Test
    fun `reads other byte orders and utf-8`() {
        val text = bpc(row(comment = "Grüße"))
        val expected = LegacyFile(listOf(bare.copy(comment = "Grüße")), 0)
        val bom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

        assertEquals(expected, parseLegacyBpc(bom + text.toByteArray(Charsets.UTF_16LE)))
        assertEquals(expected, parseLegacyBpc(text.toByteArray(Charsets.UTF_16LE)))
        assertEquals(expected, parseLegacyBpc(text.toByteArray(Charsets.UTF_16BE)))
        assertEquals(expected, parseLegacyBpc(text.toByteArray(Charsets.UTF_8)))
        assertEquals(expected, parseLegacyBpc(utf8Bom + text.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun `a file with just the header has no readings`() {
        assertEquals(LegacyFile(emptyList(), 0), parse(header))
        assertEquals(LegacyFile(emptyList(), 0), parse(bpc()))
    }

    @Test
    fun `rejects files without the header`() {
        listOf(
            ByteArray(0),
            byteArrayOf(0xFE.toByte(), 0xFF.toByte()),
            """{"schemaVersion":1,"readings":[]}""".toByteArray(),
            row().toByteArray(Charsets.UTF_16),
            byteArrayOf(0x00, 0x01, 0x02, 0x03, 0xFF.toByte()),
        ).forEach { bytes -> assertThrows(InvalidLegacyFileException::class.java) { parseLegacyBpc(bytes) } }
    }

    @Test
    fun `new readings skip those at a stored minute and repeated rows`() {
        val minute = Instant.parse("2014-03-03T07:15:00Z").toEpochMilli()
        fun at(millis: Long) = bare.copy(measuredAt = Instant.ofEpochMilli(millis))
        val incoming = listOf(
            at(minute + 59_999), // Same minute as stored, other second.
            at(minute + 60_000), // Next minute.
            at(minute + 90_000), // Same minute as the one before, kept.
            at(minute + 60_000), // Repeated row.
            at(minute - 1), // Minute before.
        )

        assertEquals(
            listOf(at(minute + 60_000), at(minute + 90_000), at(minute - 1)),
            newReadings(incoming, listOf(minute + 12_345)),
        )
        assertEquals(emptyList<Reading>(), newReadings(emptyList(), listOf(minute)))
    }

    private companion object {
        /** 2014-03-03 07:15:42.123 UTC. */
        val MILLIS = Instant.parse("2014-03-03T07:15:42.123Z").toEpochMilli()
    }
}
