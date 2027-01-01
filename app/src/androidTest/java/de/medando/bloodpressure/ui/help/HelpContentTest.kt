package de.medando.bloodpressure.ui.help

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.medando.bloodpressure.R
import de.medando.bloodpressure.common.label
import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.categories
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests the stateless screen. Strings come from resources, so the device language doesn't matter. */
@RunWith(AndroidJUnit4::class)
class HelpContentTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var backs = 0

    private fun string(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    private fun setContent(selected: Guideline? = Guideline.ESC_2024, fontScale: Float = 1f) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                MaterialTheme {
                    HelpContent(
                        selectedGuideline = selected,
                        onBack = { backs++ },
                        modifier = Modifier.requiredWidth(400.dp),
                    )
                }
            }
        }
    }

    private fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y

    @Test
    fun goesBack() {
        setContent()

        compose.onNodeWithContentDescription(string(R.string.action_back)).performClick()

        assertEquals(1, backs)
    }

    @Test
    fun showsNothingUntilLoaded() {
        setContent(selected = null)

        compose.onNodeWithText(string(R.string.help_title)).assertExists()
        compose.onNodeWithText(string(R.string.help_values_title)).assertDoesNotExist()
    }

    @Test
    fun showsEveryCategoryOfEveryGuideline() {
        setContent()

        Guideline.entries.forEach { compose.onNodeWithText(string(it.label)).assertExists() }
        Guideline.entries.flatMap { it.categories }.groupingBy { it }.eachCount().forEach { (category, count) ->
            compose.onAllNodesWithText(string(category.label)).assertCountEquals(count)
        }
    }

    @Test
    fun showsLimitsInColumns() {
        setContent()

        // Severe hypertension, open-ended.
        compose.onNodeWithText("≥181").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("≥121").assertExists()
        // Elevated by AHA/ACC: no diastolic range of its own.
        compose.onNodeWithText("<80").assertExists()
        compose.onAllNodesWithText("<90").assertCountEquals(3)
        // The lowest category of each guideline, and AHA/ACC elevated.
        compose.onAllNodesWithText(string(R.string.help_limits_and)).assertCountEquals(4)
    }

    @Test
    fun stacksLimitsAtLargeFont() {
        setContent(fontScale = 2f)

        val severe = string(R.string.help_limits, "≥181", string(R.string.help_limits_and_or), "≥121")
        compose.onNodeWithText(severe).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("≥181").assertDoesNotExist()
    }

    @Test
    fun marksTheSelectedGuideline() {
        setContent(selected = Guideline.ESH_2023)

        val mark = top(string(R.string.help_guideline_selected))
        assertTrue(mark > top(string(R.string.guideline_esh_2023)))
        assertTrue(mark < top(string(R.string.guideline_aha_acc_2025)))
    }

    @Test
    fun endsWithTheMedicalDisclaimer() {
        setContent()

        compose.onNodeWithText(string(R.string.help_disclaimer_text)).performScrollTo().assertIsDisplayed()
    }
}
