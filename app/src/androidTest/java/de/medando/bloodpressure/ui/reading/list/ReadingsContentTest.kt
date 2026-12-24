package de.medando.bloodpressure.ui.reading.list

import androidx.activity.ComponentActivity
import androidx.annotation.ColorRes
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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
    private val opened = mutableListOf<Long>()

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
                listOf(item(2, november, 182, 95, Category.CRISIS, comment = "after coffee", isAboveTarget = true)),
            ),
            MonthGroup(YearMonth.of(2026, 10), listOf(item(1, october, 85, 55, Category.LOW))),
        ),
        isLoaded = true,
    )

    private fun setContent(uiState: ReadingsUiState) {
        compose.setContent {
            MaterialTheme {
                ReadingsContent(uiState = uiState, onAddReading = { addClicks++ }, onOpenReading = { opened += it })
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
    }

    private val SemanticsNodeInteraction.top get() = getBoundsInRoot().top

    private fun SemanticsNodeInteraction.hasPixel(color: Color): Boolean {
        val pixels = captureToImage().toPixelMap()
        return (0 until pixels.width).any { x -> (0 until pixels.height).any { y -> pixels[x, y] == color } }
    }
}
