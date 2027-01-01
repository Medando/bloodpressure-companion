package de.medando.bloodpressure.ui.widget

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.WidgetTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests the stateless screen. Strings come from resources, so the device language doesn't matter. */
@RunWith(AndroidJUnit4::class)
class WidgetConfigurationContentTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var theme by mutableStateOf<WidgetTheme?>(null)
    private var saved = 0
    private var cancelled = 0

    private fun string(@StringRes id: Int): String = compose.activity.getString(id)

    private fun setContent(initial: WidgetTheme?) {
        theme = initial
        compose.setContent {
            MaterialTheme {
                WidgetConfigurationContent(
                    theme = theme,
                    onThemeChange = { theme = it },
                    onSave = { saved++ },
                    onCancel = { cancelled++ },
                )
            }
        }
    }

    @Test
    fun cannotSaveWhileLoading() {
        setContent(initial = null)

        compose.onNodeWithText(string(R.string.action_save)).assertIsNotEnabled()
        compose.onNodeWithText(string(R.string.widget_theme_dark)).assertDoesNotExist()
    }

    @Test
    fun showsTheCurrentThemeAndSelectsAnother() {
        setContent(initial = WidgetTheme.RED)
        compose.onNodeWithText(string(R.string.widget_theme_red)).assertIsSelected()

        compose.onNodeWithText(string(R.string.widget_theme_light)).performClick()

        assertEquals(WidgetTheme.LIGHT, theme)
        compose.onNodeWithText(string(R.string.widget_theme_light)).assertIsSelected()
        compose.onNodeWithText(string(R.string.widget_theme_red)).assertIsNotSelected()
    }

    @Test
    fun forwardsSaveAndCancel() {
        setContent(initial = WidgetTheme.DARK)

        compose.onNodeWithText(string(R.string.action_save)).assertIsEnabled().performClick()
        compose.onNodeWithContentDescription(string(R.string.action_cancel)).performClick()

        assertEquals(1, saved)
        assertEquals(1, cancelled)
    }
}
