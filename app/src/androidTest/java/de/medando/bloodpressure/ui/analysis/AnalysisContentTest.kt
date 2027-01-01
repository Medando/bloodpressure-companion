package de.medando.bloodpressure.ui.analysis

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.medando.bloodpressure.R
import de.medando.bloodpressure.common.TimeLabel
import de.medando.bloodpressure.common.label
import de.medando.bloodpressure.common.timeLabelFormatter
import de.medando.bloodpressure.domain.model.AnalysisSelection
import de.medando.bloodpressure.domain.model.AnalysisTab
import de.medando.bloodpressure.domain.model.ClassificationBasis
import de.medando.bloodpressure.domain.model.DateRange
import de.medando.bloodpressure.domain.model.Distribution
import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.Period
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.domain.model.ReadingFilter
import de.medando.bloodpressure.domain.model.Statistics
import de.medando.bloodpressure.domain.model.TargetRange
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.domain.model.TimesOfDay
import de.medando.bloodpressure.ui.is24HourFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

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
    private fun setContent(
        initial: AnalysisUiState,
        width: Dp? = null,
        fontScale: Float? = null,
        height: Dp? = null,
        top: Dp = 0.dp,
    ) {
        contentWidth = width
        var uiState by mutableStateOf(initial)
        fun select(transform: (AnalysisSelection) -> AnalysisSelection) {
            uiState = uiState.copy(selection = transform(uiState.selection))
        }
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale ?: density.fontScale),
                // Its stretch past the top runs on wall-clock time, so it doesn't settle under the test clock.
                LocalOverscrollFactory provides null,
            ) {
                MaterialTheme {
                    AnalysisContent(
                        modifier = Modifier
                            .padding(top = top)
                            .then(contentWidth?.let { Modifier.requiredWidth(it) } ?: Modifier)
                            .then(height?.let { Modifier.requiredHeight(it) } ?: Modifier),
                        uiState = uiState,
                        onPeriodChange = {
                            events += "period $it"
                            select { s -> s.copy(filter = s.filter.copy(period = it)) }
                        },
                        onTimeOfDayChange = {
                            events += "time of day $it"
                            select { s -> s.copy(filter = s.filter.copy(timeOfDay = it)) }
                        },
                        onCustomPeriodChange = {
                            events += "custom ${it.first}..${it.last}"
                            select { s -> s.copy(filter = s.filter.withCustom(it)) }
                        },
                        onTabChange = {
                            events += "tab $it"
                            select { s -> s.copy(tab = it) }
                        },
                        onBasisChange = {
                            events += "basis $it"
                            select { s -> s.copy(basis = it) }
                        },
                        onOpenHelp = { events += "help" },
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
            R.string.period_last_365_days, R.string.period_all, R.string.period_custom,
        ).forEach { menuItem(it).assertExists() }
        menuItem(R.string.period_last_30_days).assertIsSelected()
        menuItem(R.string.period_today).assertIsNotSelected()
        menuItem(R.string.period_current_year).performClick()

        assertEquals(listOf("period CURRENT_YEAR"), events)
        compose.onNode(isPopup()).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.period_current_year)).assertExists()
    }

    @Test
    fun periodMenuShowsAllPeriodsWithTooLittleRoomAboveAndBelowTheField() {
        // Moves the field to the middle of the window, as in landscape.
        setContent(loaded, top = (compose.activity.resources.configuration.screenHeightDp / 2).dp - 120.dp)

        compose.onNodeWithText(string(R.string.analysis_period)).performClick()
        Period.entries.forEach { menuItem(it.label).assertIsDisplayed() }
        assertEquals(
            fieldBounds(R.string.analysis_period).width,
            menuItem(R.string.period_today).fetchSemanticsNode().size.width.toFloat(),
            1f,
        )
    }

    @Test
    fun customPeriodAsksForDaysAndCancelKeepsPeriod() {
        setContent(loaded)

        compose.onNodeWithText(string(R.string.analysis_period)).performClick()
        menuItem(R.string.period_custom).performClick()

        compose.onNodeWithText(string(R.string.period_custom_title)).assertIsDisplayed()
        // No days chosen yet.
        compose.onNode(hasText(string(R.string.action_ok)) and hasClickAction()).assertIsNotEnabled()
        compose.onNodeWithText(string(R.string.action_cancel)).performClick()

        compose.onNodeWithText(string(R.string.period_custom_title)).assertDoesNotExist()
        assertEquals(emptyList<String>(), events)
        compose.onNodeWithText(string(R.string.period_last_30_days)).assertExists()
    }

    @Test
    fun customPeriodShowsItsDaysAndStartsFromThem() {
        val days = DateRange(LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 8))
        setContent(loaded.copy(selection = AnalysisSelection(ReadingFilter(Period.CUSTOM, custom = days))))
        val locale = compose.activity.resources.configuration.locales[0]
        fun range(style: FormatStyle): String {
            val format = DateTimeFormatter.ofLocalizedDate(style).withLocale(locale)
            return compose.activity.getString(R.string.period_custom_range, format.format(days.first), format.format(days.last))
        }

        compose.onNodeWithText(range(FormatStyle.MEDIUM)).assertExists()
        compose.onNodeWithText(string(R.string.analysis_period)).performClick()
        menuItem(R.string.period_custom).assertIsSelected().performClick()
        // The picker's headline, short to fit one line.
        compose.onNodeWithText(range(FormatStyle.SHORT)).assertExists()
        compose.onNode(hasText(string(R.string.action_ok)) and hasClickAction()).assertIsEnabled().performClick()

        assertEquals(listOf("custom 2026-11-02..2026-11-08"), events)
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
    }

    @Test
    fun scrollingTheContentScrollsTheHeaderAwayAndBack() {
        setContent(withStatistics, height = 480.dp)
        val expanded = fieldBounds(R.string.analysis_period).top
        val content = compose.onNode(
            hasScrollAction() and hasAnyDescendant(hasText(tableTitle(R.string.field_systolic, R.string.unit_mmhg))),
        )

        content.performTouchInput { swipeUp() }
        assertTrue(fieldBounds(R.string.analysis_period).top < expanded)

        repeat(3) { content.performTouchInput { swipeDown() } }
        assertEquals(expanded, fieldBounds(R.string.analysis_period).top, 1f)
    }

    @Test
    fun draggingTheHeaderMakesRoomForContentThatDoesNotScroll() {
        // Below the app bars of a phone in landscape, where the header takes all the height.
        setContent(loaded, height = 240.dp)
        compose.onNodeWithText(string(R.string.statistics_empty_title)).assertIsNotDisplayed()

        compose.onNodeWithText(string(R.string.analysis_period))
            .performTouchInput { swipe(center, center - Offset(0f, 1000f)) }
        compose.onNodeWithText(string(R.string.statistics_empty_title)).assertIsDisplayed()
    }

    @Test
    fun headerTallerThanTheWindowCanBeDraggedToItsTabs() {
        setContent(loaded, height = 240.dp, fontScale = 1.5f)
        val chartTab = tab(R.string.analysis_tab_chart)
        chartTab.assertIsNotDisplayed()

        // Just far enough to bring the tabs where the field's center was, which is in view.
        val field = compose.onNodeWithText(string(R.string.analysis_period))
        val fieldCenter = field.fetchSemanticsNode().let { it.positionInRoot.y + it.size.height / 2f }
        val distance = chartTab.fetchSemanticsNode().positionInRoot.y - fieldCenter
        field.performTouchInput { swipe(center, center - Offset(0f, distance + viewConfiguration.touchSlop)) }
        chartTab.assertIsDisplayed()
    }

    private fun SemanticsNodeInteraction.hasPixel(color: Color): Boolean {
        val pixels = captureToImage().toPixelMap()
        return (0 until pixels.width).any { x -> (0 until pixels.height).any { y -> pixels[x, y] == color } }
    }

    @Test
    fun selectedTabStandsOutWithoutItsIndicator() {
        setContent(loaded.copy(selection = AnalysisSelection(tab = AnalysisTab.STATISTICS)))
        val colors = lightColorScheme()

        val selected = tab(R.string.analysis_tab_statistics)
        val unselected = tab(R.string.analysis_tab_chart)
        assertTrue(selected.hasPixel(colors.primary))
        assertFalse(selected.hasPixel(colors.onSurfaceVariant))
        assertTrue(unselected.hasPixel(colors.onSurfaceVariant))
        assertFalse(unselected.hasPixel(colors.primary))
    }

    private fun tabRow() = compose.onNode(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup) and
            hasAnyDescendant(hasText(string(R.string.analysis_tab_chart))),
    )

    /** At font scale 2 below the app bars of a phone in landscape, the indicator at the row's bottom can be uncovered. */
    private fun assertTabRowCanBeDraggedFullyIntoView(width: Dp) {
        setContent(loaded, width = width, fontScale = 2f, height = 240.dp)
        val row = tabRow().fetchSemanticsNode()
        assertTrue(row.boundsInRoot.height < row.size.height)

        // Brings the row's top where the field's center was, which leaves room below for the whole row.
        val field = compose.onNodeWithText(string(R.string.analysis_period))
        val fieldCenter = field.fetchSemanticsNode().let { it.positionInRoot.y + it.size.height / 2f }
        val distance = row.positionInRoot.y - fieldCenter
        field.performTouchInput { swipe(center, center - Offset(0f, distance + viewConfiguration.touchSlop)) }
        val dragged = tabRow().fetchSemanticsNode()
        assertEquals(dragged.size.height.toFloat(), dragged.boundsInRoot.height, 1f)
    }

    @Test
    fun fixedTabRowCanBeDraggedFullyIntoViewAtLargeFont() {
        // A landscape phone beside a navigation rail.
        assertTabRowCanBeDraggedFullyIntoView(728.dp)
        scrollableTabs().assertDoesNotExist()
    }

    @Test
    fun scrollableTabRowCanBeDraggedFullyIntoViewAtLargeFont() {
        assertTabRowCanBeDraggedFullyIntoView(320.dp)
        scrollableTabs().assertExists()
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

    /** Under ESC 2024: two non-elevated, one elevated, one hypertension. */
    private fun withDistribution(basis: ClassificationBasis = ClassificationBasis.BOTH) = listOf(
        reading("2026-11-28T07:00", 110, 65, 60),
        reading("2026-11-28T08:00", 115, 68, 60),
        reading("2026-11-28T19:00", 130, 75, 60),
        reading("2026-11-28T20:00", 150, 95, 60),
    ).let { readings ->
        loaded.copy(
            selection = AnalysisSelection(tab = AnalysisTab.DISTRIBUTION, basis = basis),
            readings = readings,
            distribution = Distribution.of(readings, Guideline.ESC_2024, basis),
        )
    }

    private fun percent(value: Int) = string(R.string.distribution_percent, value)
    private fun chip(@StringRes label: Int) = compose.onNodeWithText(string(label))

    @Test
    fun distributionShowsEveryCategoryWithCountAndPercent() {
        setContent(withDistribution())

        listOf(R.string.distribution_category, R.string.distribution_count, R.string.distribution_share)
            .forEach { compose.onNodeWithText(string(it)).assertExists() }
        listOf(
            R.string.category_name_low, R.string.category_name_non_elevated,
            R.string.category_name_elevated, R.string.category_name_hypertension,
        ).forEach { compose.onNodeWithText(string(it)).assertExists() }
        compose.onNodeWithText(string(R.string.category_name_optimal)).assertDoesNotExist()
        compose.onNodeWithText("0").assertExists()
        compose.onNodeWithText("2").assertExists()
        compose.onAllNodesWithText("1").assertCountEquals(2)
        compose.onNodeWithText(percent(0)).assertExists()
        compose.onNodeWithText(percent(50)).assertExists()
        compose.onAllNodesWithText(percent(25)).assertCountEquals(2)
        compose.onNodeWithText(string(R.string.statistics_total)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("4").assertExists()
        compose.onNodeWithText(percent(100)).assertExists()
        fullScreenButton().assertDoesNotExist()
    }

    @Test
    fun shareRoundedDownToZeroShowsBelowOnePercent() {
        // 1 of 250 hypertension is 0.4 %.
        val readings = List(249) { reading("2026-11-28T07:00", 110, 65, 60) } + reading("2026-11-28T19:00", 150, 95, 60)
        setContent(
            loaded.copy(
                selection = AnalysisSelection(tab = AnalysisTab.DISTRIBUTION),
                readings = readings,
                distribution = Distribution.of(readings, Guideline.ESC_2024, ClassificationBasis.BOTH),
            ),
        )

        compose.onNodeWithText(string(R.string.distribution_percent_below, 1)).assertExists()
        compose.onAllNodesWithText(percent(0)).assertCountEquals(2)
        // Non-elevated and the total.
        compose.onAllNodesWithText(percent(100)).assertCountEquals(2)
    }

    @Test
    fun distributionWithoutReadingsShowsEmptyState() {
        setContent(loaded.copy(selection = AnalysisSelection(tab = AnalysisTab.DISTRIBUTION)))

        compose.onNodeWithText(string(R.string.statistics_empty_title)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.statistics_empty_text)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.distribution_category)).assertDoesNotExist()
        chip(R.string.field_systolic).assertDoesNotExist()
    }

    @Test
    fun basisTogglesForwardChoiceAndKeepOneOn() {
        setContent(withDistribution())

        chip(R.string.field_systolic).assertIsSelected().assertIsEnabled()
        chip(R.string.field_diastolic).assertIsSelected().assertIsEnabled()

        chip(R.string.field_systolic).performClick()
        chip(R.string.field_systolic).assertIsNotSelected().assertIsEnabled()
        // The only one on stays on.
        chip(R.string.field_diastolic).assertIsEnabled().performClick()
        chip(R.string.field_diastolic).assertIsSelected().assertIsEnabled()
        compose.onNodeWithText(percent(50)).assertExists()

        chip(R.string.field_systolic).performClick()
        chip(R.string.field_diastolic).performClick()
        chip(R.string.field_diastolic).assertIsNotSelected()
        chip(R.string.field_systolic).assertIsEnabled().performClick()
        chip(R.string.field_systolic).assertIsSelected()

        assertEquals(listOf("basis DIASTOLIC", "basis BOTH", "basis SYSTOLIC"), events)
    }

    @Test
    fun distributionShowsTheStoredBasis() {
        setContent(withDistribution(ClassificationBasis.SYSTOLIC))

        chip(R.string.field_systolic).assertIsSelected()
        chip(R.string.field_diastolic).assertIsNotSelected()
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
                AnalysisContent(
                    uiState = withStatistics,
                    onPeriodChange = {},
                    onTimeOfDayChange = {},
                    onCustomPeriodChange = {},
                    onTabChange = {},
                    onBasisChange = {},
                    onOpenHelp = {},
                )
            }
        }

        fullScreenButton().performClick()
        restoration.emulateSavedInstanceStateRestore()
        inDialog(string(R.string.statistics_by_weekday)).assertIsDisplayed()
    }

    /** Oldest first here; the state holds them newest first, like the repository. */
    private val chartReadings = listOf(
        reading("2026-11-20T07:00", 125, 75, 60).copy(id = 1, comment = "After coffee"),
        reading("2026-11-24T19:00", 151, 91, 71).copy(id = 2),
        reading("2026-11-28T07:00", 118, 68, 64).copy(id = 3, comment = "Relaxed"),
    )
    private val chart = loaded.copy(readings = chartReadings.reversed(), zone = zone)
    private fun chartNode() = compose.onNodeWithContentDescription(string(R.string.chart_description))

    @Test
    fun chartWithoutReadingsShowsEmptyStateAndNoFullScreen() {
        setContent(loaded)

        compose.onNodeWithText(string(R.string.statistics_empty_title)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.statistics_empty_text)).assertIsDisplayed()
        chartNode().assertDoesNotExist()
        fullScreenButton().assertDoesNotExist()
    }

    @Test
    fun chartWithOneReadingAsksForMore() {
        setContent(chart.copy(readings = chartReadings.take(1)))

        compose.onNodeWithText(string(R.string.chart_too_few_title)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.chart_too_few_text)).assertIsDisplayed()
        chartNode().assertDoesNotExist()
        fullScreenButton().assertDoesNotExist()
    }

    @Test
    fun chartWithTwoReadingsShowsLinesLegendAndExplanation() {
        setContent(chart.copy(readings = chartReadings.take(2).reversed()))

        chartNode().assertIsDisplayed()
        listOf(R.string.field_systolic, R.string.field_diastolic, R.string.field_pulse)
            .forEach { compose.onNodeWithText(string(it)).assertIsDisplayed() }
        compose.onNodeWithText(string(R.string.chart_explanation)).assertIsDisplayed()
        fullScreenButton().assertIsDisplayed()
        compose.onNodeWithText(string(R.string.chart_too_few_title)).assertDoesNotExist()
    }

    @Test
    fun tappingSelectsTheNearestReadingAndShowsItsComment() {
        setContent(chart)
        compose.onNodeWithText("After coffee").assertDoesNotExist()

        chartNode().performTouchInput { click(centerLeft) }
        compose.onNodeWithText("After coffee").assertIsDisplayed()
        compose.onNodeWithText(string(R.string.readings_pressure, 125, 75)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.readings_pulse, 60)).assertIsDisplayed()

        chartNode().performTouchInput { click(centerRight) }
        compose.onNodeWithText("After coffee").assertDoesNotExist()
        compose.onNodeWithText("Relaxed").assertIsDisplayed()
    }

    @Test
    fun readingWithoutCommentSaysSo() {
        setContent(chart)

        // Halfway in time between the first and last reading is nearer the second than either.
        chartNode().performTouchInput { click(Offset(width * 0.55f, centerY)) }
        compose.onNodeWithText(string(R.string.readings_pressure, 151, 91)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.readings_no_comment)).assertIsDisplayed()
    }

    @Test
    fun tappingTheSelectedReadingAgainClearsIt() {
        setContent(chart)

        chartNode().performTouchInput { click(centerRight) }
        compose.onNodeWithText("Relaxed").assertIsDisplayed()
        chartNode().performTouchInput { click(centerRight) }
        compose.onNodeWithText("Relaxed").assertDoesNotExist()
    }

    @Test
    fun selectedReadingIsMarkedAboveTargetByTheEffectiveRange() {
        setContent(chart)

        // 125/75 is above the ESC 2024 default of 119/69.
        chartNode().performTouchInput { click(centerLeft) }
        compose.onNodeWithText(string(R.string.readings_above_target)).assertIsDisplayed()
    }

    @Test
    fun selectedReadingWithinAUserTargetIsNotMarked() {
        setContent(chart.copy(targetRange = TargetRange(135, 85)))

        chartNode().performTouchInput { click(centerLeft) }
        compose.onNodeWithText("After coffee").assertIsDisplayed()
        compose.onNodeWithText(string(R.string.readings_above_target)).assertDoesNotExist()
    }

    @Test
    fun selectionSurvivesRecreation() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            MaterialTheme {
                AnalysisContent(
                    uiState = chart,
                    onPeriodChange = {},
                    onTimeOfDayChange = {},
                    onCustomPeriodChange = {},
                    onTabChange = {},
                    onBasisChange = {},
                    onOpenHelp = {},
                )
            }
        }

        chartNode().performTouchInput { click(centerLeft) }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("After coffee").assertIsDisplayed()
    }

    @Test
    fun chartFullScreenShowsTheSelectionAndCloses() {
        setContent(chart.copy(selection = AnalysisSelection(ReadingFilter(Period.CURRENT_MONTH, TimeOfDay.EVENING))))

        fullScreenButton().assertHasClickAction().performClick()
        inDialog(string(R.string.analysis_tab_chart)).assertIsDisplayed()
        inDialog(string(R.string.analysis_selection, string(R.string.period_current_month), string(R.string.time_of_day_evening)))
            .assertIsDisplayed()
        val fullScreenChart = compose.onNode(
            hasContentDescription(string(R.string.chart_description)) and hasAnyAncestor(isDialog()),
        )
        fullScreenChart.assertIsDisplayed()
        fullScreenChart.performTouchInput { click(centerRight) }
        inDialog("Relaxed").assertIsDisplayed()

        compose.onNode(hasContentDescription(string(R.string.action_close)) and hasAnyAncestor(isDialog()))
            .performClick()
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun chartFullScreenSurvivesRecreation() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            MaterialTheme {
                AnalysisContent(
                    uiState = chart,
                    onPeriodChange = {},
                    onTimeOfDayChange = {},
                    onCustomPeriodChange = {},
                    onTabChange = {},
                    onBasisChange = {},
                    onOpenHelp = {},
                )
            }
        }

        fullScreenButton().performClick()
        restoration.emulateSavedInstanceStateRestore()
        inDialog(string(R.string.analysis_tab_chart)).assertIsDisplayed()
    }

    private fun fullScreenChart() =
        compose.onNode(hasContentDescription(string(R.string.chart_description)) and hasAnyAncestor(isDialog()))

    @Test
    fun fullScreenChartKeepsItsHeightWhenAReadingIsSelected() {
        setContent(chart)
        fullScreenButton().performClick()
        val before = fullScreenChart().fetchSemanticsNode().size.height.toFloat()

        fullScreenChart().performTouchInput { click(centerLeft) }
        inDialog("After coffee").assertExists()
        assertEquals(before, fullScreenChart().fetchSemanticsNode().size.height.toFloat(), 1f)
    }

    @Test
    fun fullScreenTapScrollsTheCardIntoView() {
        setContent(chart)
        fullScreenButton().performClick()

        // The card starts below the screen-filling chart.
        fullScreenChart().performTouchInput { click(centerLeft) }
        inDialog("After coffee").assertIsDisplayed()
        inDialog(string(R.string.readings_pressure, 125, 75)).assertIsDisplayed()
    }

    @Test
    fun selectionCarriesOverBetweenTabAndFullScreen() {
        setContent(chart)

        chartNode().performTouchInput { click(centerLeft) }
        fullScreenButton().performClick()
        inDialog("After coffee").assertExists()

        fullScreenChart().performTouchInput { click(centerRight) }
        compose.onNode(hasContentDescription(string(R.string.action_close)) and hasAnyAncestor(isDialog()))
            .performClick()
        compose.onNodeWithText("Relaxed").assertIsDisplayed()
        compose.onNodeWithText("After coffee").assertDoesNotExist()
    }

    @Test
    fun filterChangeThatRemovesTheSelectedReadingClearsTheCard() {
        var uiState by mutableStateOf(chart)
        compose.setContent {
            MaterialTheme {
                AnalysisContent(
                    uiState = uiState,
                    onPeriodChange = {},
                    onTimeOfDayChange = {},
                    onCustomPeriodChange = {},
                    onTabChange = {},
                    onBasisChange = {},
                    onOpenHelp = {},
                )
            }
        }
        chartNode().performTouchInput { click(centerLeft) }
        compose.onNodeWithText("After coffee").assertIsDisplayed()

        // Like choosing a shorter period: the oldest reading drops out.
        uiState = chart.copy(readings = chartReadings.drop(1).reversed())
        compose.onNodeWithText("After coffee").assertDoesNotExist()
        compose.onNodeWithText(string(R.string.readings_pressure, 125, 75)).assertDoesNotExist()
        chartNode().assertIsDisplayed()
    }

    private fun top(node: SemanticsNodeInteraction) = node.fetchSemanticsNode().positionInRoot.y
    private fun closeFullScreen() =
        compose.onNode(hasContentDescription(string(R.string.action_close)) and hasAnyAncestor(isDialog())).performClick()

    @Test
    fun fullScreenOpensAtTheTopWithAnExistingSelection() {
        setContent(chart)
        fullScreenButton().performClick()
        val unscrolled = top(fullScreenChart())
        closeFullScreen()

        chartNode().performTouchInput { click(centerLeft) }
        fullScreenButton().performClick()
        inDialog("After coffee").assertExists()
        assertEquals(unscrolled, top(fullScreenChart()), 1f)
    }

    @Test
    fun tabKeepsItsScrollWhenASelectionComesBack() {
        setContent(chart)
        val unscrolled = top(chartNode())

        // A selection made in full screen.
        fullScreenButton().performClick()
        fullScreenChart().performTouchInput { click(centerLeft) }
        closeFullScreen()
        compose.onNodeWithText("After coffee").assertExists()
        assertEquals(unscrolled, top(chartNode()), 1f)

        // Back from another tab.
        tab(R.string.analysis_tab_statistics).performClick()
        tab(R.string.analysis_tab_chart).performClick()
        compose.onNodeWithText("After coffee").assertExists()
        assertEquals(unscrolled, top(chartNode()), 1f)
    }

    @Test
    fun selectedReadingTimeFollowsTheDevicesHourFormat() {
        setContent(chart)

        chartNode().performTouchInput { click(centerLeft) }
        val locale = compose.activity.resources.configuration.locales[0]
        val expected = readingTimeFormatter(locale, zone, is24HourFormat(compose.activity))(chartReadings.first().measuredAt)
        compose.onNodeWithText(expected).assertIsDisplayed()
    }

    @Test
    fun chartTimesUse24Or12Hours() {
        val evening = LocalDateTime.parse("2026-11-28T17:05").atZone(zone)
        val tick = TimeLabel.TIME
        assertEquals("17:05", timeLabelFormatter(Locale.US, zone, is24Hour = true)(evening, tick))
        assertEquals("5:05PM", timeLabelFormatter(Locale.US, zone, is24Hour = false)(evening, tick).filterNot { it.isWhitespace() })
        assertEquals("17:05", timeLabelFormatter(Locale.GERMANY, zone, is24Hour = true)(evening, tick))

        val card24 = readingTimeFormatter(Locale.US, zone, is24Hour = true)(evening.toInstant())
        val card12 = readingTimeFormatter(Locale.US, zone, is24Hour = false)(evening.toInstant())
        assertTrue(card24, card24.contains("17:05") && card24.contains("2026"))
        assertTrue(card12, card12.filterNot { it.isWhitespace() }.contains("5:05PM"))
    }

    @Test
    fun helpIsOpenedFromTheTopBar() {
        setContent(AnalysisUiState(isLoaded = true))

        compose.onNodeWithContentDescription(string(R.string.action_help)).performClick()

        assertEquals(listOf("help"), events)
    }
}
