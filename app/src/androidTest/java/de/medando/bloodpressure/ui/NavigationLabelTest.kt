package de.medando.bloodpressure.ui

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.medando.bloodpressure.ui.navigation.TopLevelDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/** Labels in a navigation bar on a 360dp-wide phone. */
@RunWith(AndroidJUnit4::class)
class NavigationLabelTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun labels(locale: Locale): List<String> {
        val configuration = Configuration(compose.activity.resources.configuration).apply { setLocale(locale) }
        val context = compose.activity.createConfigurationContext(configuration)
        return TopLevelDestination.entries.map { context.getString(it.label) }
    }

    private fun setContent(labels: List<String>, fontScale: Float) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MaterialTheme {
                    NavigationSuiteScaffold(
                        modifier = Modifier.requiredWidth(360.dp),
                        layoutType = NavigationSuiteType.NavigationBar,
                        navigationSuiteItems = {
                            TopLevelDestination.entries.zip(labels).forEach { (destination, label) ->
                                item(
                                    selected = destination == TopLevelDestination.READINGS,
                                    onClick = {},
                                    icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                                    label = { NavigationLabel(label) },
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

    @Test
    fun labelsKeepTheirSizeAtDefaultFontScale() {
        val labels = labels(Locale.GERMAN)
        setContent(labels, fontScale = 1f)
        labels.forEach { assertEquals(it, 12.sp, layout(it).layoutInput.style.fontSize) }
    }
}
