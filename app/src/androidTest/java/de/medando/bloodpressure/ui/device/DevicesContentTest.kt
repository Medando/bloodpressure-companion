package de.medando.bloodpressure.ui.device

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.medando.bloodpressure.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests the stateless screen. Strings come from resources, so the device language doesn't matter. */
@RunWith(AndroidJUnit4::class)
class DevicesContentTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<String>()

    private fun string(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    private val loaded = DevicesUiState(devices = listOf("Beurer", "Omron"), isLoaded = true)

    private fun setContent(uiState: DevicesUiState = loaded) {
        compose.setContent { Content(uiState) }
    }

    @Composable
    private fun Content(uiState: DevicesUiState) {
        MaterialTheme {
            DevicesContent(
                uiState = uiState,
                onAdd = { events += "add $it" },
                onDelete = { events += "delete $it" },
                onBack = { events += "back" },
            )
        }
    }

    private fun inDialog(label: String) = compose.onNode(hasText(label) and hasAnyAncestor(isDialog()))
    private fun nameField() = compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
    private fun openAddDialog() = compose.onNodeWithContentDescription(string(R.string.action_add_device)).performClick()

    @Test
    fun listsDevicesAndGoesBack() {
        setContent()

        compose.onNodeWithText(string(R.string.devices_title)).assertExists()
        compose.onNodeWithText("Beurer").assertExists()
        compose.onNodeWithText("Omron").assertExists()
        compose.onNodeWithText(string(R.string.devices_empty)).assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.action_back)).performClick()

        assertEquals(listOf("back"), events)
    }

    @Test
    fun showsEmptyState() {
        setContent(DevicesUiState(isLoaded = true))

        compose.onNodeWithText(string(R.string.devices_empty)).assertExists()
    }

    @Test
    fun showsNothingUntilLoaded() {
        setContent(DevicesUiState())

        compose.onNodeWithText(string(R.string.devices_empty)).assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.action_add_device)).assertDoesNotExist()
    }

    @Test
    fun addForwardsTypedName() {
        setContent()

        openAddDialog()
        inDialog(string(R.string.action_add)).assertIsNotEnabled()
        nameField().performTextInput("Withings")
        inDialog(string(R.string.action_add)).assertIsEnabled().performClick()

        assertEquals(listOf("add Withings"), events)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun addByKeyboardAction() {
        setContent()

        openAddDialog()
        nameField().performTextInput("Withings")
        nameField().performImeAction()

        assertEquals(listOf("add Withings"), events)
    }

    @Test
    fun listedNameShowsErrorAndCannotBeAdded() {
        setContent()

        openAddDialog()
        nameField().performTextInput("Omron ")

        inDialog(string(R.string.error_device_exists)).assertExists()
        inDialog(string(R.string.action_add)).assertIsNotEnabled()
    }

    @Test
    fun cancelledAddChangesNothing() {
        setContent()

        openAddDialog()
        nameField().performTextInput("Withings")
        inDialog(string(R.string.action_cancel)).performClick()

        assertEquals(emptyList<String>(), events)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun deleteAsksForConfirmation() {
        setContent()

        compose.onNodeWithContentDescription(string(R.string.action_delete_device, "Omron")).performClick()
        inDialog(string(R.string.devices_delete_text, "Omron")).assertExists()
        assertEquals(emptyList<String>(), events)
        inDialog(string(R.string.action_delete)).performClick()

        assertEquals(listOf("delete Omron"), events)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun cancelledDeleteChangesNothing() {
        setContent()

        compose.onNodeWithContentDescription(string(R.string.action_delete_device, "Beurer")).performClick()
        inDialog(string(R.string.action_cancel)).performClick()

        assertEquals(emptyList<String>(), events)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun openDialogsSurviveRecreation() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Content(loaded) }

        openAddDialog()
        nameField().performTextInput("Withings")
        restoration.emulateSavedInstanceStateRestore()
        inDialog(string(R.string.action_add)).performClick()

        compose.onNodeWithContentDescription(string(R.string.action_delete_device, "Beurer")).performClick()
        restoration.emulateSavedInstanceStateRestore()
        inDialog(string(R.string.action_delete)).performClick()

        assertEquals(listOf("add Withings", "delete Beurer"), events)
    }
}
