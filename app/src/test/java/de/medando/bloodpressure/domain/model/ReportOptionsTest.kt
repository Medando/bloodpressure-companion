package de.medando.bloodpressure.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ReportOptionsTest {

    @Test
    fun `paper size follows the region`() {
        assertEquals(PaperSize.LETTER, systemPaperSize(Locale.US))
        assertEquals(PaperSize.LETTER, systemPaperSize(Locale.CANADA_FRENCH))
        assertEquals(PaperSize.A4, systemPaperSize(Locale.GERMANY))
        assertEquals(PaperSize.A4, systemPaperSize(Locale.UK))
        assertEquals(PaperSize.A4, systemPaperSize(Locale.ENGLISH))
    }

    @Test
    fun `a report needs some content`() {
        assertTrue(ReportOptions().hasContent)
        val none = ReportOptions(
            values = false,
            statistics = false,
            distribution = false,
            readingsChart = false,
            meansChart = false,
            distributionChart = false,
        )
        assertFalse(none.hasContent)
        // Details belong to the values table.
        assertFalse(none.copy(details = true).hasContent)
        assertTrue(none.copy(meansChart = true).hasContent)
    }
}
