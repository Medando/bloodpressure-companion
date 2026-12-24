package de.medando.bloodpressure.ui.analysis

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.AnalysisSelection
import de.medando.bloodpressure.domain.model.AnalysisTab
import de.medando.bloodpressure.domain.model.Period
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.ReadingFilter
import de.medando.bloodpressure.domain.model.Statistics
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.domain.model.TimesOfDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Tests the stateless screen. Strings come from resources, so the device language doesn't matter. */
@RunWith(AndroidJUnit4::class)
class AnalysisContentTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<String>()

    private fun string(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)
    private fun readings(count: Int) = List(count) {
        Reading(measuredAt = Instant.EPOCH, systolic = 120, diastolic = 80, pulse = 70)
    }
    private fun count(n: Int) = compose.activity.resources.getQuantityString(R.plurals.analysis_reading_count, n, n)

    private fun menuItem(@StringRes label: Int) = compose.onNode(hasText(string(label)) and hasAnyAncestor(isPopup()))
    private fun tab(@StringRes label: Int) = compose.onNode(hasText(string(label)) and isSelectable())

    /** Changeable after [setContent], like a rotation. */
    private var contentWidth by mutableStateOf<Dp?>(null)

    /** Applies changes back to the state, like the ViewModel does. */
    private fun setContent(initial: AnalysisUiState, width: Dp? = null, fontScale: Float? = null) {
        contentWidth = width
        var uiState by mutableStateOf(initial)
        fun select(transform: (AnalysisSelection) -> AnalysisSelection) {
            uiState = uiState.copy(selection = transform(uiState.selection))
        }
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale ?: density.fontScale),
            ) {
                MaterialTheme {
                    AnalysisContent(
                        modifier = contentWidth?.let { Modifier.requiredWidth(it) } ?: Modifier,
                        uiState = uiState,
                        onPeriodChange = {
                            events += "period $it"
                            select { s -> s.copy(filter = s.filter.copy(period = it)) }
                        },
                        onTimeOfDayChange = {
                            events += "time of day $it"
                            select { s -> s.copy(filter = s.filter.copy(timeOfDay = it)) }
                        },
                        onTabChange = {
                            events += "tab $it"
                            select { s -> s.copy(tab = it) }
                        },
                    )
                }
            }
        }
    }

    private val loaded = AnalysisUiState(isLoaded = true)

    @Test
    fun showsNoSelectionUntilLoaded() {
        setContent(AnalysisUiState())

        compose.onNodeWithText(string(R.string.nav_analysis)).assertExists()
        compose.onNodeWithText(string(R.string.analysis_period)).assertDoesNotExist()
        tab(R.string.analysis_tab_chart).assertDoesNotExist()
    }

    @Test
    fun showsStoredSelection() {
        setContent(
            loaded.copy(
                selection = AnalysisSelection(ReadingFilter(Period.CURRENT_WEEK, TimeOfDay.NIGHT), AnalysisTab.STATISTICS),
                readings = readings(3),
            ),
        )

        compose.onNodeWithText(string(R.string.analysis_period)).assertExists()
        compose.onNodeWithText(string(R.string.period_current_week)).assertExists()
        compose.onNodeWithText(string(R.string.analysis_time_of_day)).assertExists()
        compose.onNodeWithText(string(R.string.time_of_day_night)).assertExists()
        tab(R.string.analysis_tab_statistics).assertIsSelected()
        tab(R.string.analysis_tab_chart).assertIsNotSelected()
        tab(R.string.analysis_tab_distribution).assertIsNotSelected()
        compose.onNodeWithText(count(3)).assertExists()
    }

    @Test
    fun defaultsShowLast30DaysAtAnyTime() {
        setContent(loaded)

        compose.onNodeWithText(string(R.string.period_last_30_days)).assertExists()
        compose.onNodeWithText(string(R.string.time_of_day_all)).assertExists()
        tab(R.string.analysis_tab_chart).assertIsSelected()
        compose.onNodeWithText(count(0)).assertExists()
    }

    @Test
    fun periodMenuOffersAllPeriodsAndForwardsChoice() {
        setContent(loaded)

        compose.onNodeWithText(string(R.string.analysis_period)).performClick()
        listOf(
            R.string.period_today, R.string.period_current_week, R.string.period_last_7_days,
            R.string.period_current_month, R.string.period_last_30_days, R.string.period_current_year,
            R.string.period_last_365_days, R.string.period_all,
        ).forEach { menuItem(it).assertExists() }
        menuItem(R.string.period_last_30_days).assertIsSelected()
        menuItem(R.string.period_today).assertIsNotSelected()
        menuItem(R.string.period_current_year).performClick()

        assertEquals(listOf("period CURRENT_YEAR"), events)
        compose.onNode(isPopup()).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.period_current_year)).assertExists()
    }

    @Test
    fun timeOfDayMenuOffersAllAndEachTimeOfDay() {
        setContent(loaded)

        compose.onNodeWithText(string(R.string.analysis_time_of_day)).performClick()
        listOf(
            R.string.time_of_day_all, R.string.time_of_day_morning, R.string.time_of_day_afternoon,
            R.string.time_of_day_evening, R.string.time_of_day_night,
        ).forEach { menuItem(it).assertExists() }
        menuItem(R.string.time_of_day_all).assertIsSelected()
        menuItem(R.string.time_of_day_morning).performClick()
        compose.onNodeWithText(string(R.string.analysis_time_of_day)).performClick()
        menuItem(R.string.time_of_day_morning).assertIsSelected()
        menuItem(R.string.time_of_day_all).performClick()

        assertEquals(listOf("time of day MORNING", "time of day null"), events)
    }

    private fun fieldBounds(@StringRes label: Int) =
        compose.onNodeWithText(string(label)).fetchSemanticsNode().boundsInRoot

    @Test
    fun fieldsSitSideBySideWhenTheyFit() {
        setContent(loaded, width = 600.dp)

        val period = fieldBounds(R.string.analysis_period)
        val timeOfDay = fieldBounds(R.string.analysis_time_of_day)
        assertTrue(period.right <= timeOfDay.left)
        assertEquals(period.top, timeOfDay.top, 1f)
    }

    @Test
    fun fieldsStackWhenTheLongestOptionDoesNotFit() {
        setContent(loaded, width = 320.dp)

        assertTrue(fieldBounds(R.string.analysis_period).bottom <= fieldBounds(R.string.analysis_time_of_day).top)
    }

    @Test
    fun openMenuStaysOpenWhenTheFieldsRearrange() {
        setContent(loaded, width = 600.dp)

        compose.onNodeWithText(string(R.string.analysis_period)).performClick()
        menuItem(R.string.period_today).assertExists()
        contentWidth = 320.dp
        compose.waitForIdle()
        assertTrue(fieldBounds(R.string.analysis_period).bottom <= fieldBounds(R.string.analysis_time_of_day).top)
        menuItem(R.string.period_today).assertExists()
    }

    private fun scrollableTabs() =
        compose.onNode(hasScrollAction() and hasAnyDescendant(hasText(string(R.string.analysis_tab_chart))))

    @Test
    fun tabsAreFixedWhileTheirLabelsFit() {
        setContent(loaded, width = 600.dp, fontScale = 1f)

        scrollableTabs().assertDoesNotExist()
        tab(R.string.analysis_tab_chart).assertExists()
    }

    @Test
    fun tabsScrollWhenTheirLabelsDoNotFit() {
        setContent(loaded.copy(selection = AnalysisSelection(tab = AnalysisTab.DISTRIBUTION)), width = 320.dp, fontScale = 2f)

        scrollableTabs().assertExists()
        tab(R.string.analysis_tab_distribution).assertIsSelected()
        tab(R.string.analysis_tab_chart).performScrollTo().performClick()
        assertEquals(listOf("tab CHART"), events)
    }

    @Test
    fun tabsForwardChoice() {
        setContent(loaded)

        tab(R.string.analysis_tab_distribution).performClick()
        tab(R.string.analysis_tab_distribution).assertIsSelected()
        tab(R.string.analysis_tab_chart).assertIsNotSelected()
        tab(R.string.analysis_tab_statistics).performClick()

        assertEquals(listOf("tab DISTRIBUTION", "tab STATISTICS"), events)
    }

    private val zone = ZoneId.of("Europe/Berlin")
    private fun reading(local: String, systolic: Int, diastolic: Int, pulse: Int) = Reading(
        measuredAt = LocalDateTime.parse(local).atZone(zone).toInstant(),
        systolic = systolic,
        diastolic = diastolic,
        pulse = pulse,
    )

    /** A morning and an evening reading, values distinct across tables. */
    private val withStatistics = listOf(
        reading("2026-11-28T07:00", 131, 81, 61),
        reading("2026-11-28T19:00", 151, 91, 71),
    ).let { readings ->
        loaded.copy(
            selection = AnalysisSelection(tab = AnalysisTab.STATISTICS),
            readings = readings,
            statistics = Statistics.of(readings, zone, TimesOfDay()),
        )
    }

    private val statistics = loaded.copy(selection = AnalysisSelection(tab = AnalysisTab.STATISTICS))
    private fun tableTitle(@StringRes value: Int, @StringRes unit: Int) =
        string(R.string.statistics_table_title, string(value), string(unit))
    private fun fullScreenButton() = compose.onNodeWithContentDescription(string(R.string.action_full_screen))

    @Test
    fun statisticsShowTablesPerValueByTimeOfDayAndTotal() {
        setContent(withStatistics)

        compose.onNodeWithText(tableTitle(R.string.field_systolic, R.string.unit_mmhg)).assertExists()
        compose.onNodeWithText(tableTitle(R.string.field_diastolic, R.string.unit_mmhg)).assertExists()
        compose.onNodeWithText(tableTitle(R.string.field_pulse, R.string.unit_pulse)).assertExists()
        compose.onAllNodesWithText(string(R.string.statistics_max)).assertCountEquals(3)
        compose.onAllNodesWithText(string(R.string.statistics_mean)).assertCountEquals(3)
        compose.onAllNodesWithText(string(R.string.statistics_min)).assertCountEquals(3)
        // Only times of day with readings get a row.
        compose.onAllNodesWithText(string(R.string.time_of_day_morning)).assertCountEquals(3)
        compose.onAllNodesWithText(string(R.string.time_of_day_evening)).assertCountEquals(3)
        compose.onAllNodesWithText(string(R.string.time_of_day_afternoon)).assertCountEquals(0)
        compose.onAllNodesWithText(string(R.string.statistics_total)).assertCountEquals(3)
        // Means of the totals, each only in its table.
        listOf("141", "86", "66").forEach { compose.onAllNodesWithText(it).assertCountEquals(1) }
        // Morning row and total min of systolic.
        compose.onAllNodesWithText("131").assertCountEquals(4)
        compose.onNodeWithText(string(R.string.statistics_by_weekday)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(string(R.string.statistics_chart_explanation)).assertExists()
        compose.onNodeWithText(string(R.string.placeholder_not_implemented)).assertDoesNotExist()
    }

    @Test
    fun statisticsWithoutReadingsShowEmptyStateAndNoFullScreen() {
        setContent(statistics)

        compose.onNodeWithText(string(R.string.statistics_empty_title)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.statistics_empty_text)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.statistics_total)).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.statistics_by_weekday)).assertDoesNotExist()
        fullScreenButton().assertDoesNotExist()
    }

    @Test
    fun otherTabsStayPlaceholders() {
        setContent(withStatistics.copy(selection = AnalysisSelection(tab = AnalysisTab.CHART)))

        compose.onNodeWithText(string(R.string.placeholder_not_implemented)).assertExists()
        compose.onNodeWithText(string(R.string.statistics_total)).assertDoesNotExist()
        fullScreenButton().assertDoesNotExist()

        tab(R.string.analysis_tab_distribution).performClick()
        compose.onNodeWithText(string(R.string.placeholder_not_implemented)).assertExists()
    }

    private fun inDialog(text: String) = compose.onNode(hasText(text) and hasAnyAncestor(isDialog()))

    @Test
    fun fullScreenShowsStatisticsWithTheSelectionAndCloses() {
        setContent(
            withStatistics.copy(
                selection = AnalysisSelection(ReadingFilter(Period.CURRENT_MONTH, TimeOfDay.EVENING), AnalysisTab.STATISTICS),
            ),
        )

        fullScreenButton().assertHasClickAction().performClick()
        inDialog(string(R.string.analysis_tab_statistics)).assertIsDisplayed()
        inDialog(string(R.string.analysis_selection, string(R.string.period_current_month), string(R.string.time_of_day_evening)))
            .assertIsDisplayed()
        inDialog(string(R.string.statistics_by_weekday)).assertIsDisplayed()
        inDialog(tableTitle(R.string.field_pulse, R.string.unit_pulse)).assertExists()

        compose.onNode(hasContentDescription(string(R.string.action_close)) and hasAnyAncestor(isDialog()))
            .performClick()
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun fullScreenSurvivesRecreation() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            MaterialTheme {
                AnalysisContent(uiState = withStatistics, onPeriodChange = {}, onTimeOfDayChange = {}, onTabChange = {})
            }
        }

        fullScreenButton().performClick()
        restoration.emulateSavedInstanceStateRestore()
        inDialog(string(R.string.statistics_by_weekday)).assertIsDisplayed()
    }
}
