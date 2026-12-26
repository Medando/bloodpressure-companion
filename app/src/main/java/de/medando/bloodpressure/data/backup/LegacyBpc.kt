package de.medando.bloodpressure.data.backup

import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.InvalidLegacyFileException
import de.medando.bloodpressure.domain.model.LegacyFile
import de.medando.bloodpressure.domain.model.MeasurementSite
import de.medando.bloodpressure.domain.model.Reading
import java.time.Instant
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.minutes

/** Larger files are refused, as they are read into memory whole. */
internal const val MAX_LEGACY_FILE_BYTES = 20 * 1024 * 1024

/**
 * Files with more readings are refused, to bound the memory an import takes; ten readings a day for 27 years. A row
 * takes about 100 characters (200 bytes in UTF-16), but much shorter rows fit [MAX_LEGACY_FILE_BYTES] many times over.
 */
internal const val MAX_LEGACY_READINGS = 100_000

/** Longer rows are invalid without being parsed. */
internal const val MAX_LEGACY_ROW_CHARS = 100_000

private const val HEADER_START = "Timestamp,"
private const val ROW_END_MARKER = "$$$"
private const val ROW_END = ",$ROW_END_MARKER"

/** Ten columns and the row end marker. */
private const val FIELD_COUNT = 11
private const val NONE = "-"
private const val NO_SLEEP = -1.0
private const val MAX_SLEEP_HOURS = 24.0
private const val MINUTE_MILLIS = 60_000L
private const val ZERO: Byte = 0
private val TIMESTAMPS = 1..Instant.parse("9999-12-31T23:59:59.999Z").toEpochMilli()

private val SITES = mapOf(
    "RA" to MeasurementSite.RIGHT_ARM,
    "LA" to MeasurementSite.LEFT_ARM,
    "RT" to MeasurementSite.RIGHT_THIGH,
    "LT" to MeasurementSite.LEFT_THIGH,
    "RW" to MeasurementSite.RIGHT_WRIST,
    "LW" to MeasurementSite.LEFT_WRIST,
    "RN" to MeasurementSite.RIGHT_ANKLE,
    "LN" to MeasurementSite.LEFT_ANKLE,
    "FI" to MeasurementSite.FINGER,
    "TO" to MeasurementSite.TOE,
    "IA" to MeasurementSite.INTRA_ARTERIAL,
)

private val POSITIONS = mapOf(
    "SI" to BodyPosition.SITTING,
    "ST" to BodyPosition.STANDING,
    "RE" to BodyPosition.RECLINING,
    "LY" to BodyPosition.LYING,
    "LT" to BodyPosition.LYING_TILTED_LEFT,
)

/**
 * Reads a `.bpc` backup of the old app: UTF-16 text with a header line, then one row per reading of comma-separated
 * columns ending with `,$$$`. Device and comment are quoted when they hold commas, quotes or line breaks, so a row can
 * span lines; a row ends at the first line ending with `,$$$` outside quotes. Rows that can't be read, e.g. with a
 * value out of range, count as invalid. An unknown site or position code reads as none.
 *
 * Damaged rows: if the last row has no end, e.g. as a quote is still open or the file is cut off, the rest from that
 * row on is split at every line ending with `,$$$`, so rows after a damaged one are still read. An invalid row that
 * spans lines ending with `,$$$` is split the same way, as two damaged rows would otherwise take the rows between them
 * along. In both cases a quoted line ending with `,$$$` then ends its row, so such a row counts as several invalid
 * ones. Two damaged rows whose quotes balance into a row that reads can't be told apart from a valid row.
 *
 * @throws InvalidLegacyFileException if the header is missing or the file holds more than [MAX_LEGACY_READINGS]
 */
fun parseLegacyBpc(bytes: ByteArray): LegacyFile {
    val text = decode(bytes)
    val headerEnd = text.indexOfAny(charArrayOf('\n', '\r')).let { if (it < 0) text.length else it }
    if (!text.startsWith(HEADER_START)) throw InvalidLegacyFileException("No .bpc header")
    val rows = Rows(text)
    val unfinished = rows.split(headerEnd, text.length, isQuoteAware = true, rows::readOrSplit)
    if (unfinished != null) {
        // A last row without its end, e.g. from a cut-off file.
        if (rows.split(unfinished, text.length, isQuoteAware = false, rows::read) != null) rows.invalid++
    }
    return LegacyFile(rows.readings, rows.invalid)
}

/** Scans [text] by index, so rows are copied only to be parsed, and only up to [MAX_LEGACY_ROW_CHARS]. */
private class Rows(private val text: String) {
    val readings = mutableListOf<Reading>()
    var invalid = 0

    fun read(start: Int, end: Int) {
        if (!tryRead(start, end)) invalid++
    }

    /** Reads the row in `[start, end)`; if invalid, its lines ending with `,$$$` may end rows of their own. */
    fun readOrSplit(start: Int, end: Int) {
        if (!tryRead(start, end)) split(start, end, isQuoteAware = false, ::read)
    }

    private fun tryRead(start: Int, end: Int): Boolean {
        if (end - start > MAX_LEGACY_ROW_CHARS) return false
        val reading = parseRow(text.substring(start, end).replace("\r\n", "\n").replace('\r', '\n')) ?: return false
        if (readings.size == MAX_LEGACY_READINGS) {
            throw InvalidLegacyFileException("More than $MAX_LEGACY_READINGS readings")
        }
        readings += reading
        return true
    }

    /**
     * Hands the bounds of each row in `[from, to)` to [onRow], skipping blank lines between rows, and returns the start
     * of a last row without its end. [isQuoteAware] ends a row at `,$$$` only outside quotes.
     */
    fun split(from: Int, to: Int, isQuoteAware: Boolean, onRow: (Int, Int) -> Unit): Int? {
        var rowStart = -1
        // A quote within a quoted field is doubled, so an odd count means a quoted field goes on.
        var isQuoted = false
        var lineStart = from
        while (lineStart < to) {
            var lineEnd = lineStart
            var isBlank = true
            while (lineEnd < to && text[lineEnd] != '\n' && text[lineEnd] != '\r') {
                val c = text[lineEnd++]
                if (c == '"') isQuoted = !isQuoted
                if (!c.isWhitespace()) isBlank = false
            }
            if (rowStart >= 0 || !isBlank) {
                if (rowStart < 0) rowStart = lineStart
                val endsRow = lineEnd - lineStart >= ROW_END.length &&
                    text.startsWith(ROW_END, lineEnd - ROW_END.length) && (!isQuoteAware || !isQuoted)
                if (endsRow) {
                    onRow(rowStart, lineEnd)
                    rowStart = -1
                    isQuoted = false
                }
            }
            val isCrLf = lineEnd + 1 < to && text[lineEnd] == '\r' && text[lineEnd + 1] == '\n'
            lineStart = lineEnd + if (isCrLf) 2 else 1
        }
        return rowStart.takeIf { it >= 0 }
    }
}

/**
 * The readings of [incoming] to add: those not at the same minute as a stored one, whose times are [storedMillis],
 * and each row once. Readings of the file within the same minute are kept, as its times are to the millisecond;
 * the app shows and edits times to the minute.
 */
internal fun newReadings(incoming: List<Reading>, storedMillis: Collection<Long>): List<Reading> {
    val storedMinutes = storedMillis.mapTo(HashSet()) { Math.floorDiv(it, MINUTE_MILLIS) }
    val added = HashSet<Long>()
    return incoming.filter {
        val millis = it.measuredAt.toEpochMilli()
        Math.floorDiv(millis, MINUTE_MILLIS) !in storedMinutes && added.add(millis)
    }
}

/** `.bpc` files are UTF-16 with a big-endian byte order mark; other byte orders and UTF-8 are read too. */
private fun decode(bytes: ByteArray): String {
    fun startsWith(vararg prefix: Int) =
        bytes.size >= prefix.size && prefix.indices.all { bytes[it] == prefix[it].toByte() }
    return when {
        startsWith(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        startsWith(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        startsWith(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        // Without a mark, the zero byte of the first (ASCII) character tells the byte order.
        bytes.size >= 2 && bytes[0] == ZERO && bytes[1] != ZERO -> String(bytes, Charsets.UTF_16BE)
        bytes.size >= 2 && bytes[0] != ZERO && bytes[1] == ZERO -> String(bytes, Charsets.UTF_16LE)
        else -> String(bytes, Charsets.UTF_8)
    }
}

private fun parseRow(row: String): Reading? {
    val fields = splitCsv(row) ?: return null
    if (fields.size != FIELD_COUNT || fields.last() != ROW_END_MARKER) return null
    val millis = fields[0].toLongOrNull()?.takeIf { it in TIMESTAMPS } ?: return null
    // Pulse pressure (fields[4]) is derived.
    val sleepHours = fields[8].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
    return Reading(
        measuredAt = Instant.ofEpochMilli(millis),
        systolic = value(fields[1]) ?: return null,
        diastolic = value(fields[2]) ?: return null,
        pulse = value(fields[3]) ?: return null,
        // `--` and unknown codes are none.
        site = SITES[fields[5]],
        position = POSITIONS[fields[6]],
        device = text(fields[7]),
        sleep = when {
            sleepHours == NO_SLEEP || sleepHours == 0.0 -> null
            sleepHours > 0 && sleepHours <= MAX_SLEEP_HOURS ->
                (sleepHours * 60).roundToInt().takeIf { it > 0 }?.minutes
            else -> return null
        },
        comment = text(fields[9]),
    )
}

/** The pulse comes with a decimal place, e.g. `72.0`. */
private fun value(field: String): Int? = field.toDoubleOrNull()
    ?.takeIf { it.isFinite() && it % 1.0 == 0.0 }
    ?.toInt()
    ?.takeIf { it in Reading.VALUE_RANGE }

private fun text(field: String): String? = field.trim().takeUnless { it.isEmpty() || it == NONE }

/**
 * Splits one row: whitespace around unquoted fields is dropped; a quoted field keeps
 * everything inside, with `""` for a quote. `null` if a quote is not closed or followed by more text.
 */
private fun splitCsv(row: String): List<String>? {
    val fields = mutableListOf<String>()
    var i = 0
    while (true) {
        while (i < row.length && row[i] != ',' && row[i].isWhitespace()) i++
        if (i < row.length && row[i] == '"') {
            val field = StringBuilder()
            i++
            while (true) {
                if (i >= row.length) return null
                val c = row[i++]
                if (c != '"') {
                    field.append(c)
                } else if (i < row.length && row[i] == '"') {
                    field.append('"')
                    i++
                } else {
                    break
                }
            }
            while (i < row.length && row[i] != ',') {
                if (!row[i].isWhitespace()) return null
                i++
            }
            fields += field.toString()
        } else {
            val end = row.indexOf(',', i).let { if (it < 0) row.length else it }
            fields += row.substring(i, end).trim()
            i = end
        }
        if (i >= row.length) return fields
        i++ // The comma.
    }
}
