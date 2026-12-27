package de.medando.bloodpressure.ui

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.medando.bloodpressure.ui.navigation.TopLevelDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/** Labels in a navigation bar on a 360dp-wide phone and in a rail on a 360dp-high one. */
@RunWith(AndroidJUnit4::class)
class NavigationLabelTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun labels(locale: Locale): List<String> {
        val configuration = Configuration(compose.activity.resources.configuration).apply { setLocale(locale) }
        val context = compose.activity.createConfigurationContext(configuration)
        return TopLevelDestination.entries.map { context.getString(it.label) }
    }

    private fun setContent(labels: List<String>, fontScale: Float, rail: Boolean = false) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MaterialTheme {
                    NavigationSuiteScaffold(
                        modifier = if (rail) {
                            Modifier
                                .requiredSize(800.dp, RAIL_HEIGHT)
                                .consumeWindowInsets(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                                .testTag(RAIL_TAG)
                        } else {
                            Modifier.requiredWidth(360.dp)
                        },
                        layoutType = if (rail) NavigationSuiteType.NavigationRail else NavigationSuiteType.NavigationBar,
                        navigationSuiteItems = {
                            TopLevelDestination.entries.zip(labels).forEach { (destination, label) ->
                                item(
                                    selected = destination == TopLevelDestination.READINGS,
                                    onClick = {},
                                    icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                                    label = { NavigationLabel(label, inRail = rail) },
                                )
                            }
                        },
                    ) {}
                }
            }
        }
    }

    private fun layout(label: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val node = compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
        node.config[SemanticsActions.GetTextLayoutResult].action!!(results)
        return results.single()
    }

    private fun assertOneLineAtDoubleFontScale(locale: Locale) {
        val labels = labels(locale)
        setContent(labels, fontScale = 2f)
        labels.forEach { label ->
            val layout = layout(label)
            assertEquals(label, 1, layout.lineCount)
            assertFalse("$label overflows", layout.hasVisualOverflow)
        }
    }

    @Test
    fun englishLabelsFitOnOneLineAtDoubleFontScale() = assertOneLineAtDoubleFontScale(Locale.ENGLISH)

    @Test
    fun germanLabelsFitOnOneLineAtDoubleFontScale() = assertOneLineAtDoubleFontScale(Locale.GERMAN)

    private fun assertRailFitsAtDoubleFontScale(locale: Locale) {
        val labels = labels(locale)
        setContent(labels, fontScale = 2f, rail = true)
        labels.forEach { label ->
            val layout = layout(label)
            assertEquals(label, 1, layout.lineCount)
            assertFalse("$label is ellipsized", layout.isLineEllipsized(0))
            val item = compose.onNodeWithText(label).getBoundsInRoot()
            val text = compose.onNodeWithText(label, useUnmergedTree = true).getBoundsInRoot()
            assertTrue("$label sticks out of its item", text.bottom <= item.bottom)
        }
        // The rail's column squeezes the last item rather than letting it overflow: the label check
        // above catches that, and so does the item's minimum height.
        val rail = compose.onNodeWithTag(RAIL_TAG).getBoundsInRoot()
        val last = compose.onNodeWithText(labels.last()).getBoundsInRoot()
        assertTrue("items don't fit the rail", last.bottom <= rail.bottom)
        assertTrue("last item is squeezed", last.bottom - last.top >= RAIL_ITEM_MIN_HEIGHT)
    }

    @Test
    fun englishLabelsFitTheRailAtDoubleFontScale() = assertRailFitsAtDoubleFontScale(Locale.ENGLISH)

    @Test
    fun germanLabelsFitTheRailAtDoubleFontScale() = assertRailFitsAtDoubleFontScale(Locale.GERMAN)

    @Test
    fun labelsKeepTheirSizeAtDefaultFontScale() {
        val labels = labels(Locale.GERMAN)
        setContent(labels, fontScale = 1f)
        labels.forEach { assertEquals(it, 12.sp, layout(it).layoutInput.style.fontSize) }
    }

    private companion object {
        /**
         * Height of the rail item column on bpc_api36 in landscape (360dp high): it spans 56dp
         * to 332dp. The top 56dp are the status bar plus the rail's top padding, the bottom 28dp
         * the gesture bar plus the rail's bottom padding: 360 - 56 - 28 = 276dp. Here the whole
         * rail, padding included, gets 276dp with insets consumed, so the test is a bit stricter.
         */
        val RAIL_HEIGHT = 276.dp

        /** Height of a rail item at font scale 1.0 (Material 3 rail item). */
        val RAIL_ITEM_MIN_HEIGHT = 56.dp

        const val RAIL_TAG = "rail"
    }
}
