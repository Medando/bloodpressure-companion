package de.medando.bloodpressure.ui.reading.detail

import androidx.activity.ComponentActivity
import androidx.annotation.ColorRes
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.Category
import de.medando.bloodpressure.domain.model.MeasurementSite
import de.medando.bloodpressure.domain.model.Reading
import de.medando.bloodpressure.ui.is24HourFormat
import de.medando.bloodpressure.ui.reading.list.ReadingItem
import de.medando.bloodpressure.ui.timeFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDateTime
import java.util.Locale
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** Tests the stateless screen. Strings come from resources and the platform, so the device language doesn't matter. */
@RunWith(AndroidJUnit4::class)
class ReadingDetailContentTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var edits = 0
    private var deletes = 0
    private var backs = 0

    private fun string(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)
    private fun color(@ColorRes id: Int) = Color(compose.activity.getColor(id))

    private val locale get() = compose.activity.resources.configuration.locales[0]

    private val measuredAt = LocalDateTime.of(2026, 11, 14, 8, 30)

    private val full = Reading(
        id = 3,
        measuredAt = Instant.EPOCH,
        systolic = 182,
        diastolic = 95,
        pulse = 64,
        site = MeasurementSite.LEFT_WRIST,
        position = BodyPosition.LYING_TILTED_LEFT,
        device = "Omron M500",
        sleep = 7.hours + 5.minutes,
        comment = "after coffee",
    )
    private val bare = Reading(id = 4, measuredAt = Instant.EPOCH, systolic = 85, diastolic = 55, pulse = 58)

    private fun loaded(reading: Reading, category: Category, isAboveTarget: Boolean = false) =
        ReadingDetailUiState(ReadingItem(reading, measuredAt, category, isAboveTarget), isLoaded = true)

    private fun setContent(uiState: ReadingDetailUiState) {
        compose.setContent {
            MaterialTheme {
                ReadingDetailContent(uiState = uiState, onEdit = { edits++ }, onDelete = { deletes++ }, onBack = { backs++ })
            }
        }
    }

    private fun assertShown(text: String) = compose.onNodeWithText(text).performScrollTo().assertExists()

    @Test
    fun showsAllDetails() {
        setContent(loaded(full, Category.CRISIS))

        assertShown(
            string(
                R.string.readings_date_time,
                detailDateFormatter(locale)(measuredAt),
                timeFormatter(locale, is24HourFormat(compose.activity))(measuredAt.toLocalTime()),
            ),
        )
        assertShown(string(R.string.reading_detail_pressure, 182, 95))
        assertShown(string(R.string.category_name_crisis))
        assertShown(string(R.string.readings_pulse, 64))
        assertShown(string(R.string.field_pulse_pressure))
        assertShown(string(R.string.reading_detail_mmhg, 87))
        assertShown(string(R.string.site_left_wrist))
        assertShown(string(R.string.position_lying_tilted_left))
        assertShown("Omron M500")
        assertShown(sleepFormatter(locale)(7.hours + 5.minutes))
        assertShown(string(R.string.field_comment))
        assertShown("after coffee")
    }

    @Test
    fun marksAReadingAboveTarget() {
        setContent(loaded(full, Category.CRISIS, isAboveTarget = true))

        assertShown(string(R.string.readings_above_target))
    }

    @Test
    fun missingDetailsShowNoneAndNoComment() {
        setContent(loaded(bare, Category.LOW))

        assertShown(string(R.string.category_name_low))
        assertShown(string(R.string.field_sleep))
        compose.onNodeWithText(string(R.string.field_comment)).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.readings_no_comment)).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.readings_above_target)).assertDoesNotExist()
    }

    @Test
    fun isBandedByCategory() {
        setContent(loaded(full, Category.CRISIS))

        val root = compose.onRoot()
        assertTrue(root.hasPixel(color(R.color.category_severe)))
        assertFalse(root.hasPixel(color(R.color.category_low)))
    }

    @Test
    fun showsNothingUntilLoaded() {
        setContent(ReadingDetailUiState())

        compose.onNodeWithText(string(R.string.reading_detail_title)).assertExists()
        compose.onNodeWithText(string(R.string.field_pulse)).assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.action_edit_reading)).assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.action_delete_reading)).assertDoesNotExist()
    }

    @Test
    fun editButtonForwardsClick() {
        setContent(loaded(full, Category.CRISIS))

        compose.onNodeWithContentDescription(string(R.string.action_edit_reading)).performClick()

        assertEquals(1, edits)
        assertEquals(0, deletes)
    }

    @Test
    fun backButtonForwardsClick() {
        setContent(loaded(full, Category.CRISIS))

        compose.onNodeWithContentDescription(string(R.string.action_back)).performClick()

        assertEquals(1, backs)
    }

    @Test
    fun deleteAsksForConfirmation() {
        setContent(loaded(full, Category.CRISIS))

        compose.onNodeWithContentDescription(string(R.string.action_delete_reading)).performClick()
        compose.onNodeWithText(string(R.string.reading_delete_title)).assertExists()
        assertEquals(0, deletes)

        compose.onNodeWithText(string(R.string.action_delete)).performClick()

        assertEquals(1, deletes)
        compose.onNodeWithText(string(R.string.reading_delete_title)).assertDoesNotExist()
    }

    @Test
    fun cancelKeepsTheReading() {
        setContent(loaded(full, Category.CRISIS))

        compose.onNodeWithContentDescription(string(R.string.action_delete_reading)).performClick()
        compose.onNodeWithText(string(R.string.action_cancel)).performClick()

        assertEquals(0, deletes)
        compose.onNodeWithText(string(R.string.reading_delete_title)).assertDoesNotExist()
    }

    @Test
    fun sleepLeavesOutZeroParts() {
        val format = sleepFormatter(Locale.US)

        assertEquals("7 hr, 5 min", format(7.hours + 5.minutes))
        assertEquals("7 hr", format(7.hours))
        assertEquals("30 min", format(30.minutes))
    }

    private fun SemanticsNodeInteraction.hasPixel(color: Color): Boolean {
        val pixels = captureToImage().toPixelMap()
        return (0 until pixels.width).any { x -> (0 until pixels.height).any { y -> pixels[x, y] == color } }
    }
}
