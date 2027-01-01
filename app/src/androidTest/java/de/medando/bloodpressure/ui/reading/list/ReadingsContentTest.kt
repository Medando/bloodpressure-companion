package de.medando.bloodpressure.ui.reading.list

import androidx.activity.ComponentActivity
import androidx.annotation.ColorRes
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.Category
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.ui.is24HourFormat
import de.medando.bloodpressure.ui.timeFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDateTime
import java.time.YearMonth

/** Tests the stateless screen. Strings come from resources and the platform, so the device language doesn't matter. */
@RunWith(AndroidJUnit4::class)
class ReadingsContentTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var addClicks = 0
    private var helpClicks = 0
    private val opened = mutableListOf<Long>()
    private val deleted = mutableListOf<Long>()
    private var undos = 0
    private var undoDismissals = 0
    private val deletedYears = mutableListOf<Int>()

    private fun string(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)
    private fun color(@ColorRes id: Int) = Color(compose.activity.getColor(id))

    private val locale get() = compose.activity.resources.configuration.locales[0]

    private fun dateTime(at: LocalDateTime) = string(
        R.string.readings_date_time,
        dateFormatter(locale)(at),
        timeFormatter(locale, is24HourFormat(compose.activity))(at.toLocalTime()),
    )

    private fun item(
        id: Long,
        at: LocalDateTime,
        systolic: Int,
        diastolic: Int,
        category: Category,
        comment: String? = null,
        isAboveTarget: Boolean = false,
    ) = ReadingItem(
        Reading(id = id, measuredAt = Instant.EPOCH, systolic = systolic, diastolic = diastolic, pulse = 60 + id.toInt(), comment = comment),
        at,
        category,
        isAboveTarget,
    )

    private val november = LocalDateTime.of(2026, 11, 14, 8, 30)
    private val october = LocalDateTime.of(2026, 10, 3, 21, 5)
    private val loaded = ReadingsUiState(
        months = listOf(
            MonthGroup(
                YearMonth.of(2026, 11),
                listOf(item(2, november, 182, 95, Category.SEVERE, comment = "after coffee", isAboveTarget = true)),
            ),
            MonthGroup(YearMonth.of(2026, 10), listOf(item(1, october, 85, 55, Category.LOW))),
        ),
        isLoaded = true,
    )

    private fun setContent(uiState: ReadingsUiState) {
        compose.setContent {
            MaterialTheme {
                ReadingsContent(
                    uiState = uiState,
                    onAddReading = { addClicks++ },
                    onOpenReading = { opened += it },
                    onDeleteReading = { deleted += it.id },
                    onUndoDelete = { undos++ },
                    onUndoDismissed = { undoDismissals++ },
                    onDeleteYear = { deletedYears += it },
                    onOpenHelp = { helpClicks++ },
                )
            }
        }
    }

    /** Deletion and undo change the state as the ViewModel would. */
    private fun setStatefulContent() {
        compose.setContent {
            var uiState by remember { mutableStateOf(loaded) }
            MaterialTheme {
                ReadingsContent(
                    uiState = uiState,
                    onAddReading = {},
                    onOpenReading = {},
                    onDeleteReading = { reading ->
                        deleted += reading.id
                        uiState = ReadingsUiState(
                            months = loaded.months
                                .map { group -> group.copy(readings = group.readings.filter { it.reading.id != reading.id }) }
                                .filter { it.readings.isNotEmpty() },
                            isLoaded = true,
                            undoableId = reading.id,
                        )
                    },
                    onUndoDelete = {
                        undos++
                        uiState = loaded
                    },
                    onUndoDismissed = {
                        undoDismissals++
                        uiState = uiState.copy(undoableId = null)
                    },
                    onDeleteYear = {},
                    onOpenHelp = {},
                )
            }
        }
    }

    @Test
    fun emptyStateExplainsHowToAdd() {
        setContent(ReadingsUiState(isLoaded = true))

        compose.onNodeWithText(string(R.string.readings_empty_title)).assertExists()
        compose.onNodeWithText(string(R.string.readings_empty_text)).assertExists()
    }

    @Test
    fun showsNothingUntilLoaded() {
        setContent(ReadingsUiState())

        compose.onNodeWithText(string(R.string.nav_readings)).assertExists()
        compose.onNodeWithText(string(R.string.readings_empty_title)).assertDoesNotExist()
    }

    @Test
    fun addButtonForwardsClick() {
        setContent(ReadingsUiState(isLoaded = true))

        compose.onNodeWithContentDescription(string(R.string.action_add_reading)).performClick()

        assertEquals(1, addClicks)
    }

    @Test
    fun rowsShowValuesAndCommentUnderTheirMonth() {
        setContent(loaded)

        val novemberHeader = compose.onNodeWithText(monthFormatter(locale)(YearMonth.of(2026, 11)))
        val novemberRow = compose.onNodeWithText(dateTime(november))
        val octoberHeader = compose.onNodeWithText(monthFormatter(locale)(YearMonth.of(2026, 10)))
        val octoberRow = compose.onNodeWithText(dateTime(october))
        compose.onNodeWithText(string(R.string.readings_pressure, 182, 95)).assertExists()
        compose.onNodeWithText(string(R.string.readings_pulse, 62)).assertExists()
        compose.onNodeWithText("after coffee").assertExists()
        compose.onNodeWithText(string(R.string.readings_pressure, 85, 55)).assertExists()
        compose.onNodeWithText(string(R.string.readings_pulse, 61)).assertExists()
        compose.onNodeWithText(string(R.string.readings_no_comment)).assertExists()

        val order = listOf(novemberHeader, novemberRow, octoberHeader, octoberRow).map { it.top }
        assertEquals(order.sorted(), order)
        compose.onNodeWithText(string(R.string.readings_empty_title)).assertDoesNotExist()
    }

    @Test
    fun tappingARowOpensThatReading() {
        setContent(loaded)

        compose.onNodeWithText(dateTime(october)).performClick()
        compose.onNodeWithText("after coffee").performClick()

        assertEquals(listOf(1L, 2L), opened)
    }

    @Test
    fun rowsAreBandedByCategory() {
        setContent(loaded)

        val root = compose.onRoot()
        assertTrue(root.hasPixel(color(R.color.category_severe)))
        assertTrue(root.hasPixel(color(R.color.category_low)))
        assertFalse(root.hasPixel(color(R.color.category_normal)))
    }

    @Test
    fun onlyRowsAboveTargetAreMarked() {
        setContent(loaded)

        val label = compose.onNodeWithText(string(R.string.readings_above_target))
        val novemberRow = compose.onNodeWithText(dateTime(november)).top
        val octoberRow = compose.onNodeWithText(dateTime(october)).top
        assertTrue(label.top >= novemberRow && label.top < octoberRow)
        assertFalse(compose.onRoot().hasPixel(lightColorScheme().error))
    }

    @Test
    fun swipingRightDeletesAndUndoRestoresTheRowWithItsMonth() {
        setStatefulContent()
        val octoberHeader = monthFormatter(locale)(YearMonth.of(2026, 10))

        compose.onNodeWithText(dateTime(october)).performTouchInput { swipeRight(endX = right * 3) }
        compose.waitForIdle()

        assertEquals(listOf(1L), deleted)
        compose.onNodeWithText(dateTime(october)).assertDoesNotExist()
        compose.onNodeWithText(octoberHeader).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.reading_deleted)).assertExists()

        compose.onNodeWithText(string(R.string.action_undo)).performClick()
        compose.waitForIdle()

        assertEquals(1, undos)
        compose.onNodeWithText(dateTime(october)).assertIsDisplayed()
        compose.onNodeWithText(octoberHeader).assertExists()
        compose.onNodeWithText(string(R.string.reading_deleted)).assertDoesNotExist()
    }

    @Test
    fun swipingLeftDoesNotDelete() {
        setContent(loaded)

        compose.onNodeWithText(dateTime(october)).performTouchInput { swipeLeft(startX = right, endX = left - right * 2) }
        compose.waitForIdle()

        assertEquals(emptyList<Long>(), deleted)
    }

    @Test
    fun undoExpiresWithTheSnackbar() {
        setStatefulContent()
        compose.onNodeWithText(dateTime(october)).performTouchInput { swipeRight(endX = right * 3) }
        compose.onNodeWithText(string(R.string.reading_deleted)).assertExists()

        compose.mainClock.advanceTimeBy(15_000)
        compose.waitForIdle()

        assertEquals(0, undos)
        assertEquals(1, undoDismissals)
        compose.onNodeWithText(string(R.string.reading_deleted)).assertDoesNotExist()
    }

    @Test
    fun noMenuWithoutReadings() {
        setContent(ReadingsUiState(isLoaded = true))

        compose.onNodeWithContentDescription(string(R.string.action_more_options)).assertDoesNotExist()
    }

    private fun pickYear(year: Int) {
        compose.onNodeWithContentDescription(string(R.string.action_more_options)).performClick()
        compose.onNodeWithText(string(R.string.action_delete_year)).performClick()
        compose.onNodeWithText(year.toString()).performClick()
    }

    @Test
    fun deletingAYearConfirmsItsCountFirst() {
        setContent(loaded.copy(years = listOf(YearCount(2026, 2), YearCount(2024, 123))))
        compose.onNodeWithContentDescription(string(R.string.action_more_options)).performClick()
        compose.onNodeWithText(string(R.string.action_delete_year)).performClick()
        compose.onNodeWithText("2026").assertExists()
        compose.onNodeWithText("2024").performClick()

        compose.onNodeWithText(compose.activity.resources.getQuantityString(R.plurals.delete_year_confirm_title, 123, 123, 2024))
            .assertExists()
        assertEquals(emptyList<Int>(), deletedYears)
        compose.onNodeWithText(string(R.string.action_delete)).performClick()

        assertEquals(listOf(2024), deletedYears)
        compose.onNodeWithText(string(R.string.delete_year_confirm_text)).assertDoesNotExist()
    }

    @Test
    fun cancellingTheConfirmationDeletesNothing() {
        setContent(loaded.copy(years = listOf(YearCount(2026, 2))))
        pickYear(2026)

        compose.onNodeWithText(string(R.string.action_cancel)).performClick()

        assertEquals(emptyList<Int>(), deletedYears)
        compose.onNodeWithText(string(R.string.delete_year_confirm_text)).assertDoesNotExist()
    }

    @Test
    fun helpIsOpenedFromTheTopBar() {
        setContent(loaded)

        compose.onNodeWithContentDescription(string(R.string.action_help)).performClick()

        assertEquals(1, helpClicks)
    }

    private val SemanticsNodeInteraction.top get() = getBoundsInRoot().top

    private fun SemanticsNodeInteraction.hasPixel(color: Color): Boolean {
        val pixels = captureToImage().toPixelMap()
        return (0 until pixels.width).any { x -> (0 until pixels.height).any { y -> pixels[x, y] == color } }
    }
}
