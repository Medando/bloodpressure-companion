package de.medando.bloodpressure.ui.reading.editor

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.MeasurementSite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDateTime

/** Tests the stateless screen. Strings come from resources, so the device language doesn't matter. */
@RunWith(AndroidJUnit4::class)
class ReadingEditorContentTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<String>()

    private fun string(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    private val defaultState = ReadingEditorUiState(measuredAt = LocalDateTime.of(2026, 11, 14, 8, 30))
    private val filledState =
        defaultState.copy(values = mapOf(ValueField.SYSTOLIC to "120", ValueField.DIASTOLIC to "80", ValueField.PULSE to "70"))

    private fun valueField(@StringRes label: Int) = compose.onNode(hasSetTextAction() and hasText(string(label)))

    private fun setContent(uiState: ReadingEditorUiState = defaultState, bottom: Dp = 0.dp) {
        compose.setContent { Box(Modifier.padding(bottom = bottom)) { Content(uiState) } }
    }

    @Composable
    private fun Content(initialState: ReadingEditorUiState) {
        // Text inputs are fed back like the ViewModel does; a fixed value would reset the fields.
        var uiState by remember { mutableStateOf(initialState) }
        MaterialTheme {
            ReadingEditorContent(
                uiState = uiState,
                onValueChange = { field, text -> events += "change $field $text" },
                onStep = { field, delta -> events += "step $field $delta" },
                onDateChange = { events += "date $it" },
                onTimeChange = { events += "time $it" },
                onSiteChange = { events += "site $it" },
                onPositionChange = { events += "position $it" },
                onDeviceChange = { events += "device $it" },
                onManageDevices = { events += "manage devices" },
                onSleepChange = { field, text ->
                    events += "sleep $field $text"
                    uiState = uiState.copy(sleep = uiState.sleep + (field to text))
                },
                onCommentChange = {
                    events += "comment $it"
                    uiState = uiState.copy(comment = it)
                },
                onSave = { events += "save" },
                onCancel = { events += "cancel" },
            )
        }
    }

    @Test
    fun newReadingStartsEmptyWithoutErrorsAndSaveDisabled() {
        setContent()

        listOf(R.string.field_systolic, R.string.field_diastolic, R.string.field_pulse).forEach {
            valueField(it).assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        }
        compose.onNodeWithText(string(R.string.error_value_range, 0, 300)).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.action_save)).assertIsNotEnabled()
    }

    @Test
    fun filledValuesEnableSave() {
        setContent(filledState)

        compose.onNodeWithText(string(R.string.action_save)).assertIsEnabled()
    }

    @Test
    fun newReadingFocusesSystolic() {
        setContent()

        valueField(R.string.field_systolic).assertIsFocused()
    }

    @Test
    fun editingFocusesNoField() {
        setContent(filledState.copy(isEditing = true))

        valueField(R.string.field_systolic).assertIsNotFocused()
    }

    @Test
    fun focusMovedByTheUserIsNotTakenBackAfterRecreation() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Content(defaultState) }
        valueField(R.string.field_pulse).performClick()

        restoration.emulateSavedInstanceStateRestore()

        valueField(R.string.field_systolic).assertIsNotFocused()
    }

    @Test
    fun titleShowsNewOrEdit() {
        setContent()
        compose.onNodeWithText(string(R.string.reading_editor_title_new)).assertExists()
        compose.onNodeWithText(string(R.string.reading_editor_title_edit)).assertDoesNotExist()
    }

    @Test
    fun editShowsTheReadingWithEditTitle() {
        setContent(
            defaultState.copy(
                values = mapOf(ValueField.SYSTOLIC to "142", ValueField.DIASTOLIC to "91", ValueField.PULSE to "58"),
                site = MeasurementSite.LEFT_WRIST,
                device = "Cuff",
                sleep = mapOf(SleepField.HOURS to "7", SleepField.MINUTES to ""),
                comment = "after coffee",
                isEditing = true,
            ),
        )

        compose.onNodeWithText(string(R.string.reading_editor_title_edit)).assertExists()
        compose.onNodeWithText(string(R.string.reading_editor_title_new)).assertDoesNotExist()
        listOf("142", "91", "58", string(R.string.site_left_wrist), "Cuff", "7", "after coffee").forEach {
            compose.onNodeWithText(it).performScrollTo().assertExists()
        }
        compose.onNodeWithText(string(R.string.action_save)).assertIsEnabled()
    }

    @Test
    fun hidesFieldsAndDisablesSaveWhileLoading() {
        setContent(filledState.copy(isLoading = true))

        compose.onNodeWithText(string(R.string.field_systolic)).assertDoesNotExist()
        compose.onNodeWithText("120").assertDoesNotExist()
        compose.onNodeWithText(string(R.string.action_save)).assertIsNotEnabled()
    }

    @Test
    fun invalidValueShowsErrorAndDisablesSave() {
        setContent(filledState.copy(values = filledState.values + (ValueField.PULSE to "301")))

        compose.onNodeWithText(string(R.string.error_value_range, 0, 300)).assertExists()
        compose.onNodeWithText(string(R.string.action_save)).assertIsNotEnabled()
    }

    @Test
    fun invalidValueTintsBothSteppers() {
        setContent(filledState.copy(values = filledState.values + (ValueField.PULSE to "301")))
        val pulse = string(R.string.field_pulse)
        val error = lightColorScheme().error

        assertTrue(compose.onNodeWithContentDescription(string(R.string.action_decrease, pulse)).hasPixel(error))
        assertTrue(compose.onNodeWithContentDescription(string(R.string.action_increase, pulse)).hasPixel(error))
    }

    @Test
    fun steppersExposeValueAsState() {
        setContent(filledState)
        val systolic = string(R.string.field_systolic)
        val hasValue = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "120")

        compose.onNodeWithContentDescription(string(R.string.action_decrease, systolic)).assert(hasValue)
        compose.onNodeWithContentDescription(string(R.string.action_increase, systolic)).assert(hasValue)
        compose.onNodeWithText("120").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
    }

    @Test
    fun forwardsUserActions() {
        setContent(filledState)

        compose.onNodeWithText("120").performTextReplacement("135")
        compose.onNodeWithContentDescription(string(R.string.action_increase, string(R.string.field_diastolic))).performClick()
        compose.onNodeWithContentDescription(string(R.string.action_decrease, string(R.string.field_pulse))).performClick()
        compose.onNodeWithText(string(R.string.action_save)).performClick()
        compose.onNodeWithContentDescription(string(R.string.action_cancel)).performClick()
        compose.onNodeWithText("70").performImeAction()

        assertEquals(
            listOf("change SYSTOLIC 135", "step DIASTOLIC 1", "step PULSE -1", "save", "cancel", "save"),
            events,
        )
    }

    @Test
    fun datePickerReturnsSelectedDate() {
        setContent()

        compose.onNodeWithContentDescription(string(R.string.field_date)).assert(hasRole(Role.Button)).performClick()
        compose.onNodeWithText(string(R.string.action_ok)).performClick()

        assertEquals(listOf("date 2026-11-14"), events)
        compose.onNodeWithText(string(R.string.action_ok)).assertDoesNotExist()
    }

    @Test
    fun timePickerReturnsSelectedTime() {
        setContent()

        compose.onNodeWithContentDescription(string(R.string.field_time)).performClick()
        compose.onNodeWithText(string(R.string.action_ok)).performClick()

        assertEquals(listOf("time 08:30"), events)
    }

    @Test
    fun cancelledPickerChangesNothing() {
        setContent()

        compose.onNodeWithContentDescription(string(R.string.field_date)).performClick()
        compose.onNodeWithText(string(R.string.action_cancel)).performClick()

        assertTrue(events.isEmpty())
        compose.onNodeWithText(string(R.string.action_ok)).assertDoesNotExist()
    }

    @Test
    fun openPickerSurvivesRecreation() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Content(defaultState) }
        compose.onNodeWithContentDescription(string(R.string.field_time)).performClick()

        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithText(string(R.string.action_ok)).assertExists()
    }

    @Test
    fun unconfirmedDateInOpenPickerSurvivesRecreation() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Content(defaultState) }
        compose.onNodeWithContentDescription(string(R.string.field_date)).performClick()
        // Day cells are announced by their full localized date, which contains the day number.
        compose.onNode(hasText("15", substring = true) and hasClickAction()).performClick()

        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText(string(R.string.action_ok)).performClick()

        assertEquals(listOf("date 2026-11-15"), events)
    }

    @Test
    fun menuMarksCurrentChoice() {
        setContent(defaultState.copy(position = BodyPosition.SITTING))

        compose.onNodeWithText(string(R.string.field_position)).performClick()

        compose.onNode(hasText(string(R.string.position_sitting)) and isSelected()).assertExists()
        compose.onNodeWithText(string(R.string.position_standing)).assertIsNotSelected()
    }

    @Test
    fun sleepAboveOneDayShowsErrorAndDisablesSave() {
        setContent(filledState.copy(sleep = mapOf(SleepField.HOURS to "24", SleepField.MINUTES to "1")))

        compose.onNodeWithText(compose.activity.resources.getQuantityString(R.plurals.error_sleep_total, 24, 24)).assertExists()
        compose.onNodeWithText(string(R.string.action_save)).assertIsNotEnabled()
    }

    @Test
    fun outOfRangeHoursShowOnlyTheRangeError() {
        setContent(defaultState.copy(sleep = mapOf(SleepField.HOURS to "25", SleepField.MINUTES to "0")))

        compose.onNodeWithText(string(R.string.error_value_range, 0, 24)).assertExists()
        compose.onNodeWithText(compose.activity.resources.getQuantityString(R.plurals.error_sleep_total, 24, 24))
            .assertDoesNotExist()
    }

    @Test
    fun siteAndPositionOfferOptionsAndNone() {
        setContent(defaultState.copy(site = MeasurementSite.LEFT_ARM))
        compose.onNodeWithText(string(R.string.site_left_arm)).assertExists()

        compose.onNodeWithText(string(R.string.field_site)).performClick()
        compose.onNodeWithText(string(R.string.site_intra_arterial)).performScrollTo().performClick()
        compose.onNodeWithText(string(R.string.field_position)).performClick()
        compose.onNodeWithContentDescription(string(R.string.option_none_description)).performClick()
        compose.onNodeWithText(string(R.string.field_position)).performClick()
        compose.onNodeWithText(string(R.string.position_lying_tilted_left)).performClick()

        assertEquals(listOf("site INTRA_ARTERIAL", "position null", "position LYING_TILTED_LEFT"), events)
    }

    @Test
    fun deviceOffersListNoneAndManage() {
        setContent(defaultState.copy(device = "Omron", devices = listOf("Beurer", "Omron")))
        compose.onNodeWithText("Omron").assertExists()

        compose.onNodeWithText(string(R.string.field_device)).performScrollTo().performClick()
        compose.onNode(hasText("Omron") and isSelected()).assertExists()
        compose.onNodeWithText("Beurer").performClick()
        compose.onNodeWithText(string(R.string.field_device)).performClick()
        compose.onNodeWithContentDescription(string(R.string.option_none_description)).performClick()
        compose.onNodeWithText(string(R.string.field_device)).performClick()
        compose.onNodeWithText(string(R.string.action_manage_devices)).performClick()

        assertEquals(listOf("device Beurer", "device null", "manage devices"), events)
        compose.onNodeWithText(string(R.string.action_manage_devices)).assertDoesNotExist()
    }

    @Test
    fun deviceMissingFromTheListIsOfferedAsSelected() {
        setContent(defaultState.copy(device = "Cuff", devices = listOf("Omron")))

        compose.onNodeWithText(string(R.string.field_device)).performScrollTo().performClick()

        compose.onNode(hasText("Cuff") and isSelected()).assertExists()
        compose.onNodeWithText("Omron").assertIsNotSelected()
    }

    @Test
    fun deviceMenuShowsAllItemsWithTooLittleRoomAboveAndBelowTheField() {
        val devices = (1..9).map { "Device $it" }
        // Scrolling the field into view puts it in the middle of the window, as in landscape.
        setContent(
            defaultState.copy(devices = devices, isEditing = true),
            bottom = (compose.activity.resources.configuration.screenHeightDp / 2).dp,
        )
        val field = compose.onNodeWithText(string(R.string.field_device)).performScrollTo()

        field.performClick()

        compose.onNodeWithContentDescription(string(R.string.option_none_description)).assertIsDisplayed()
        (devices + string(R.string.action_manage_devices)).forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        assertEquals(
            field.fetchSemanticsNode().size.width.toFloat(),
            compose.onNodeWithText(devices.first()).fetchSemanticsNode().size.width.toFloat(),
            1f,
        )
    }

    @Test
    fun forwardsSleepAndComment() {
        setContent()

        compose.onNodeWithText(string(R.string.field_sleep_hours)).performScrollTo().performTextInput("7")
        compose.onNodeWithText(string(R.string.field_sleep_minutes)).performScrollTo().performTextInput("30")
        compose.onNodeWithText(string(R.string.field_comment)).performScrollTo().performTextInput("after walk")

        assertEquals(listOf("sleep HOURS 7", "sleep MINUTES 30", "comment after walk"), events)
    }

    @Test
    fun invalidSleepShowsErrorAndDisablesSave() {
        setContent(filledState.copy(sleep = mapOf(SleepField.HOURS to "", SleepField.MINUTES to "60")))

        compose.onNodeWithText(string(R.string.error_value_range, 0, 59)).assertExists()
        compose.onNodeWithText(string(R.string.action_save)).assertIsNotEnabled()
    }

    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    private fun SemanticsNodeInteraction.hasPixel(color: Color): Boolean {
        val pixels = captureToImage().toPixelMap()
        return (0 until pixels.width).any { x -> (0 until pixels.height).any { y -> pixels[x, y] == color } }
    }
}
