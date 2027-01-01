package de.medando.bloodpressure.ui.export

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.PaperSize
import de.medando.bloodpressure.domain.model.Period
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.ReadingFilter
import de.medando.bloodpressure.domain.model.ReportOptions
import de.medando.bloodpressure.domain.model.TimeOfDay
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/** Tests the stateless screen. Strings come from resources, so the device language doesn't matter. */
@RunWith(AndroidJUnit4::class)
class ExportContentTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<String>()

    private fun string(@StringRes id: Int): String = compose.activity.getString(id)
    private fun readings(count: Int) = List(count) {
        Reading(measuredAt = Instant.EPOCH, systolic = 120, diastolic = 80, pulse = 70)
    }
    private fun count(n: Int) = compose.activity.resources.getQuantityString(R.plurals.analysis_reading_count, n, n)
    private fun menuItem(@StringRes label: Int) = compose.onNode(hasText(string(label)) and hasAnyAncestor(isPopup()))
    private fun exportButton() = compose.onNode(hasText(string(R.string.action_export_csv)) and hasClickAction())
    private fun pdfButton() = compose.onNode(hasText(string(R.string.action_export_pdf)) and hasClickAction())
    private fun option(@StringRes label: Int) = compose.onNode(hasText(string(label)) and hasClickAction())

    private var uiState by mutableStateOf(ExportUiState())

    /** Applies changes back to the state, like the ViewModel does. */
    private fun setContent(initial: ExportUiState) {
        uiState = initial
        compose.setContent {
            MaterialTheme {
                ExportContent(
                    uiState = uiState,
                    onPeriodChange = {
                        events += "period $it"
                        uiState = uiState.copy(filter = uiState.filter.copy(period = it))
                    },
                    onTimeOfDayChange = {
                        events += "time of day $it"
                        uiState = uiState.copy(filter = uiState.filter.copy(timeOfDay = it))
                    },
                    onCustomPeriodChange = { events += "custom $it" },
                    onReportOptionsChange = { transform ->
                        val options = transform(uiState.report)
                        events += "options $options"
                        uiState = uiState.copy(report = options, paperSize = options.paperSize ?: uiState.paperSize)
                    },
                    onExportCsv = { events += "export csv" },
                    onExportPdf = { events += "export pdf" },
                    onFailureShown = {
                        events += "failure shown"
                        uiState = uiState.copy(isFailed = false)
                    },
                    onOpenHelp = { events += "help" },
                )
            }
        }
    }

    private val loaded = ExportUiState(isLoaded = true)

    @Test
    fun showsNothingButTitleUntilLoaded() {
        setContent(ExportUiState())

        compose.onNodeWithText(string(R.string.nav_export)).assertExists()
        compose.onNodeWithText(string(R.string.analysis_period)).assertDoesNotExist()
        exportButton().assertDoesNotExist()
    }

    @Test
    fun showsFilterCountAndCsvExport() {
        setContent(loaded.copy(filter = ReadingFilter(Period.CURRENT_WEEK, TimeOfDay.NIGHT), readings = readings(3)))

        compose.onNodeWithText(string(R.string.period_current_week)).assertExists()
        compose.onNodeWithText(string(R.string.time_of_day_night)).assertExists()
        compose.onNodeWithText(count(3)).assertExists()
        compose.onNodeWithText(string(R.string.statistics_empty_text)).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.export_csv_title)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.export_csv_text)).assertIsDisplayed()
        exportButton().assertIsDisplayed().assertIsEnabled()
    }

    @Test
    fun showsPdfReportWithStoredOptions() {
        setContent(loaded.copy(readings = readings(3), report = ReportOptions(details = true), paperSize = PaperSize.LETTER))

        compose.onNodeWithText(string(R.string.export_pdf_title)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(string(R.string.paper_size_letter)).assertIsSelected()
        compose.onNodeWithText(string(R.string.paper_size_a4)).assertIsNotSelected()
        listOf(
            R.string.report_values, R.string.report_details, R.string.report_statistics, R.string.report_distribution,
            R.string.report_readings_chart, R.string.report_means_chart, R.string.report_distribution_chart,
        ).forEach { option(it).assertIsOn() }
        compose.onNodeWithText(string(R.string.distribution_basis)).assertExists()
        pdfButton().performScrollTo().assertIsEnabled()
    }

    @Test
    fun forwardsReportOptionChanges() {
        setContent(loaded.copy(readings = readings(1)))

        compose.onNodeWithText(string(R.string.paper_size_letter)).performScrollTo().performClick()
        option(R.string.report_details).performScrollTo().performClick()
        option(R.string.report_means_chart).performScrollTo().performClick()

        assertEquals(
            listOf(
                "options ${ReportOptions(paperSize = PaperSize.LETTER)}",
                "options ${ReportOptions(paperSize = PaperSize.LETTER, details = true)}",
                "options ${ReportOptions(paperSize = PaperSize.LETTER, details = true, meansChart = false)}",
            ),
            events,
        )
        option(R.string.report_means_chart).assertIsOff()
    }

    @Test
    fun detailsNeedTheValuesTable() {
        setContent(loaded.copy(readings = readings(1), report = ReportOptions(values = false)))

        option(R.string.report_details).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun basisIsOfferedOnlyWithTheDistribution() {
        setContent(loaded.copy(readings = readings(1), report = ReportOptions(distribution = false, distributionChart = false)))

        compose.onNodeWithText(string(R.string.distribution_basis)).assertDoesNotExist()
    }

    @Test
    fun reportWithoutContentExplainsAndDisablesExport() {
        val none = ReportOptions(
            values = false,
            statistics = false,
            distribution = false,
            readingsChart = false,
            meansChart = false,
            distributionChart = false,
        )
        setContent(loaded.copy(readings = readings(1), report = none))

        compose.onNodeWithText(string(R.string.export_content_empty)).performScrollTo().assertIsDisplayed()
        pdfButton().performScrollTo().assertIsNotEnabled()
        exportButton().assertIsEnabled()
    }

    @Test
    fun forwardsPdfExport() {
        setContent(loaded.copy(readings = readings(1)))

        pdfButton().performScrollTo().performClick()

        assertEquals(listOf("export pdf"), events)
    }

    @Test
    fun forwardsFilterChanges() {
        setContent(loaded)

        compose.onNodeWithText(string(R.string.analysis_period)).performClick()
        menuItem(R.string.period_all).performClick()
        compose.onNodeWithText(string(R.string.analysis_time_of_day)).performClick()
        menuItem(R.string.time_of_day_evening).performClick()

        assertEquals(listOf("period ALL", "time of day EVENING"), events)
        compose.onNodeWithText(string(R.string.period_all)).assertExists()
        compose.onNodeWithText(string(R.string.time_of_day_evening)).assertExists()
    }

    @Test
    fun forwardsExport() {
        setContent(loaded.copy(readings = readings(1)))

        exportButton().performClick()

        assertEquals(listOf("export csv"), events)
    }

    @Test
    fun emptySelectionExplainsAndDisablesExport() {
        setContent(loaded)

        compose.onNodeWithText(count(0)).assertExists()
        compose.onNodeWithText(string(R.string.statistics_empty_text)).assertIsDisplayed()
        exportButton().assertIsNotEnabled()
        pdfButton().assertIsNotEnabled()
    }

    @Test
    fun exportIsDisabledWhileExporting() {
        setContent(loaded.copy(readings = readings(1), isExporting = true))

        exportButton().assertIsNotEnabled()
        pdfButton().assertIsNotEnabled()
    }

    @Test
    fun showsFailureOnce() {
        compose.mainClock.autoAdvance = false
        setContent(loaded.copy(readings = readings(1), isFailed = true))
        compose.mainClock.advanceTimeByFrame()

        compose.onNodeWithText(string(R.string.export_failed)).assertIsDisplayed()

        compose.mainClock.advanceTimeBy(10_000)
        compose.onNodeWithText(string(R.string.export_failed)).assertDoesNotExist()
        assertEquals(listOf("failure shown"), events)
    }

    @Test
    fun helpIsOpenedFromTheTopBar() {
        setContent(loaded)

        compose.onNodeWithContentDescription(string(R.string.action_help)).performClick()

        assertEquals(listOf("help"), events)
    }
}
