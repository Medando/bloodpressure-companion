package de.medando.bloodpressure

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.AnnotatedString
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests the widget's intent in the real app; nothing is saved but the accepted disclaimer. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class MainActivityTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val systolic = hasSetTextAction() and hasText(string(R.string.field_systolic))
    private val list = hasContentDescription(string(R.string.action_add_reading))

    private fun string(@StringRes id: Int): String = context.getString(id)

    /** Starts the app from the widget; on the first start the disclaimer comes first. */
    private fun launchFromWidget(): ActivityScenario<MainActivity> {
        val scenario = ActivityScenario.launch<MainActivity>(MainActivity.addReadingIntent(context))
        val accept = hasText(string(R.string.action_accept))
        compose.waitUntil(TIMEOUT) {
            (compose.onAllNodes(accept).fetchSemanticsNodes() + compose.onAllNodes(systolic).fetchSemanticsNodes()).isNotEmpty()
        }
        if (compose.onAllNodes(accept).fetchSemanticsNodes().isNotEmpty()) {
            compose.onNode(accept).performClick()
        }
        compose.waitUntilExactlyOneExists(systolic, TIMEOUT)
        return scenario
    }

    private fun closeEditor() {
        compose.onNodeWithContentDescription(string(R.string.action_cancel)).performClick()
        compose.waitUntilDoesNotExist(systolic, TIMEOUT)
    }

    @Test
    fun opensTheEditorOnceAndReturnsToTheList() {
        launchFromWidget().use { scenario ->
            closeEditor()
            compose.onNode(list).assertExists()

            scenario.recreate()

            compose.waitUntilExactlyOneExists(list, TIMEOUT)
            compose.onNode(systolic).assertDoesNotExist()
        }
    }

    @Test
    fun opensTheEditorFromAnotherTabOfTheRunningApp() {
        launchFromWidget().use { scenario ->
            closeEditor()
            compose.onNodeWithText(string(R.string.nav_settings)).performClick()

            scenario.onActivity { it.startActivity(MainActivity.addReadingIntent(it)) }

            compose.waitUntilExactlyOneExists(systolic, TIMEOUT)
            closeEditor()
            compose.onNode(list).assertExists()
        }
    }

    @Test
    fun returnsFromTheDevicesToAnEditorWithInput() {
        launchFromWidget().use { scenario ->
            compose.onNode(systolic).performTextReplacement("123")
            compose.onNode(hasText(string(R.string.field_device))).performScrollTo().performClick()
            compose.onNodeWithText(string(R.string.action_manage_devices)).performClick()
            compose.waitUntilExactlyOneExists(hasText(string(R.string.devices_title)), TIMEOUT)
            compose.waitUntilDoesNotExist(systolic, TIMEOUT)

            scenario.onActivity { it.startActivity(MainActivity.addReadingIntent(it)) }

            compose.waitUntilExactlyOneExists(systolic and hasText("123"), TIMEOUT)
            closeEditor()
            compose.onNode(list).assertExists()
        }
    }

    /** The main thread is held, so the intent arrives before the app has recomposed for the input. */
    @Test
    fun keepsInputMadeRightBeforeTheIntent() {
        launchFromWidget().use { scenario ->
            val setText = compose.onNode(systolic).fetchSemanticsNode().config[SemanticsActions.SetText].action!!

            scenario.onActivity {
                setText(AnnotatedString("123"))
                InstrumentationRegistry.getInstrumentation()
                    .callActivityOnNewIntent(it, MainActivity.addReadingIntent(it))
            }
            compose.waitForIdle()

            compose.onNode(systolic and hasText("123")).assertExists()
        }
    }

    @Test
    fun replacesAnUntouchedEditorByAFreshOne() {
        launchFromWidget().use { scenario ->
            val diastolic = hasSetTextAction() and hasText(string(R.string.field_diastolic))
            compose.onNode(diastolic).performClick().assertIsFocused()

            scenario.onActivity { it.startActivity(MainActivity.addReadingIntent(it)) }

            // Only a fresh editor focuses the first field again.
            compose.waitUntilExactlyOneExists(systolic and isFocused(), TIMEOUT)
            closeEditor()
            compose.onNode(list).assertExists()
        }
    }

    private companion object {
        const val TIMEOUT = 10_000L
    }
}
