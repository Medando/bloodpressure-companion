package de.medando.bloodpressure.data.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.DateRange
import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.MeasurementSite
import de.medando.bloodpressure.domain.model.PaperSize
import de.medando.bloodpressure.domain.model.Period
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.ReadingFilter
import de.medando.bloodpressure.domain.model.ReportOptions
import de.medando.bloodpressure.domain.model.ReportRequest
import de.medando.bloodpressure.domain.model.TimesOfDay
import de.medando.bloodpressure.domain.model.defaultTargetRange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.minutes

/** Writes real reports; the content is checked by eye, the pages here. */
@RunWith(AndroidJUnit4::class)
class CacheReadingExporterTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val zone = ZoneId.of("Europe/Berlin")
    private val now = Instant.parse("2026-12-25T10:00:00Z")
    private val exporter = CacheReadingExporter(context, Clock.fixed(now, ZoneOffset.UTC), { zone }, ShareCache(context, Dispatchers.IO))

    private fun readings(count: Int) = List(count) { index ->
        Reading(
            id = index + 1L,
            measuredAt = now.minusSeconds(index * 6L * 3600),
            systolic = 110 + index % 50,
            diastolic = 65 + index % 30,
            pulse = 60 + index % 25,
            site = MeasurementSite.LEFT_ARM,
            position = BodyPosition.SITTING,
            device = "Cuff",
            sleep = (400 + index).minutes,
            comment = "Reading $index".repeat(index % 4 + 1),
        )
    }

    private fun request(readings: List<Reading>, paperSize: PaperSize, options: ReportOptions = ReportOptions()) =
        ReportRequest(
            readings = readings,
            filter = ReadingFilter(Period.ALL),
            dates = null,
            options = options,
            paperSize = paperSize,
            name = "Ada Lovelace",
            dateOfBirth = LocalDate.of(1960, 2, 29),
            guideline = Guideline.ESC_2024,
            targetRange = Guideline.ESC_2024.defaultTargetRange,
            timesOfDay = TimesOfDay(),
            firstDayOfWeek = DayOfWeek.MONDAY,
            is24Hour = true,
        )

    /** Page count and the first page's size in points. */
    private fun pages(uri: String): Pair<Int, Pair<Int, Int>> =
        context.contentResolver.openFileDescriptor(uri.toUri(), "r")!!.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                renderer.openPage(0).use { renderer.pageCount to (it.width to it.height) }
            }
        }

    /** Whether anything is drawn on page [index] in the bottom margin, above the footer. */
    private fun drawsIntoBottomMargin(uri: String, index: Int): Boolean =
        context.contentResolver.openFileDescriptor(uri.toUri(), "r")!!.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                renderer.openPage(index).use { page ->
                    val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    // The content ends 42 pt above the bottom, the footer text starts about 28 pt above it.
                    (page.height - 40 until page.height - 30).any { y ->
                        (0 until page.width).any { x -> Color.red(bitmap.getPixel(x, y)) < 200 }
                    }
                }
            }
        }

    @After
    fun tearDown() = runTest { exporter.clear() }

    @Test
    fun writesA4AndLetterPages() = runTest {
        val a4 = exporter.exportPdf(request(readings(3), PaperSize.A4))
        assertEquals("application/pdf", a4.mimeType)
        assertEquals(595 to 842, pages(a4.uri).second)

        val letter = exporter.exportPdf(request(readings(3), PaperSize.LETTER))
        assertEquals(612 to 792, pages(letter.uri).second)
    }

    @Test
    fun longValuesTableContinuesOnMorePages() = runTest {
        val short = pages(exporter.exportPdf(request(readings(10), PaperSize.A4)).uri).first
        val long = pages(exporter.exportPdf(request(readings(300), PaperSize.A4, ReportOptions(details = true))).uri).first

        assertTrue("$short < $long", long > short + 3)
    }

    @Test
    fun cutsACommentTallerThanAPage() = runTest {
        val options = ReportOptions(
            details = true,
            statistics = false,
            distribution = false,
            readingsChart = false,
            meansChart = false,
            distributionChart = false,
        )
        val reading = readings(1).single().copy(comment = "A long comment. ".repeat(2_000))
        val uri = exporter.exportPdf(request(listOf(reading), PaperSize.A4, options)).uri

        // The header, then the table on a page of its own.
        assertEquals(2, pages(uri).first)
        assertFalse(drawsIntoBottomMargin(uri, 1))
    }

    @Test
    fun writesASingleReadingWithOnlyOneSection() = runTest {
        val options = ReportOptions(
            values = false,
            statistics = false,
            distribution = false,
            readingsChart = true,
            meansChart = false,
            distributionChart = false,
        )
        val request = request(readings(1), PaperSize.A4, options)
            .copy(filter = ReadingFilter().withCustom(DateRange(LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 25))))

        assertEquals(1, pages(exporter.exportPdf(request).uri).first)
    }
}
