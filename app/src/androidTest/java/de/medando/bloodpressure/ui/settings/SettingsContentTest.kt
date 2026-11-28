package de.medando.bloodpressure.ui.settings

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.Settings
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.domain.model.TimesOfDay
import de.medando.bloodpressure.domain.model.systemFirstDayOfWeek
import de.medando.bloodpressure.ui.is24HourFormat
import de.medando.bloodpressure.ui.systemLocale
import de.medando.bloodpressure.ui.timeFormatter
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.Locale

/** Tests the stateless screen. Strings come from resources and the platform, so the device language doesn't matter. */
@RunWith(AndroidJUnit4::class)
class SettingsContentTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<DayOfWeek?>()
    private val timeEvents = mutableListOf<Pair<TimeOfDay, LocalTime>>()
    private var manageDevicesClicks = 0

    private fun string(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    private val locale get() = compose.activity.resources.configuration.locales[0]
    private fun dayName(day: DayOfWeek) = day.displayName(locale)
    private val systemDefault get() =
        string(R.string.settings_first_day_of_week_system, dayName(systemFirstDayOfWeek(systemLocale(compose.activity))))

    private fun option(label: String) = compose.onNode(
        hasText(label) and hasAnyAncestor(isDialog()) and
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton),
    )

    private fun time(hour: Int, minute: Int = 0) =
        timeFormatter(locale, is24HourFormat(compose.activity))(LocalTime.of(hour, minute))

    private fun inDialog(label: String) = compose.onNode(hasText(label) and hasAnyAncestor(isDialog()))

    private fun setContent(firstDayOfWeek: DayOfWeek?) =
        setContent(SettingsUiState(Settings(firstDayOfWeek = firstDayOfWeek), isLoaded = true))

    private fun setContent(uiState: SettingsUiState) {
        compose.setContent {
            MaterialTheme {
                SettingsContent(
                    uiState = uiState,
                    onFirstDayOfWeekChange = { events += it },
                    onTimeOfDayStartChange = { timeOfDay, start -> timeEvents += timeOfDay to start },
                    onManageDevices = { manageDevicesClicks++ },
                )
            }
        }
    }

    @Test
    fun showsSystemDefaultWithResolvedDay() {
        setContent(firstDayOfWeek = null)

        compose.onNodeWithText(string(R.string.nav_settings)).assertExists()
        compose.onNodeWithText(string(R.string.settings_first_day_of_week)).assertExists()
        compose.onNodeWithText(systemDefault).assertExists()
    }

    @Test
    fun devicesRowOpensDeviceList() {
        setContent(firstDayOfWeek = null)

        compose.onNodeWithText(string(R.string.devices_title)).performClick()

        assertEquals(1, manageDevicesClicks)
    }

    @Test
    fun dialogMarksCurrentChoiceAndForwardsSelection() {
        setContent(firstDayOfWeek = DayOfWeek.SUNDAY)

        compose.onNodeWithText(dayName(DayOfWeek.SUNDAY)).performClick()
        option(dayName(DayOfWeek.SUNDAY)).assertIsSelected()
        option(dayName(DayOfWeek.MONDAY)).assertIsNotSelected()
        option(dayName(DayOfWeek.SATURDAY)).assertIsNotSelected()
        option(systemDefault).performClick()

        assertEquals(listOf<DayOfWeek?>(null), events)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun showsNoPreferenceUntilLoaded() {
        setContent(SettingsUiState())

        compose.onNodeWithText(string(R.string.nav_settings)).assertExists()
        compose.onNodeWithText(string(R.string.settings_first_day_of_week)).assertDoesNotExist()
    }

    @Test
    fun storedDayOutsideTheOptionsIsListedAndSelected() {
        setContent(firstDayOfWeek = DayOfWeek.TUESDAY)

        compose.onNodeWithText(dayName(DayOfWeek.TUESDAY)).performClick()
        option(dayName(DayOfWeek.TUESDAY)).assertIsSelected()
        option(systemDefault).assertIsNotSelected()
    }

    @Test
    fun cancelClosesDialogWithoutChange() {
        setContent(firstDayOfWeek = null)

        compose.onNodeWithText(systemDefault).performClick()
        compose.onNodeWithText(string(R.string.action_cancel)).performClick()

        assertEquals(emptyList<DayOfWeek?>(), events)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun showsTimesOfDayStarts() {
        setContent(SettingsUiState(Settings(timesOfDay = TimesOfDay(night = LocalTime.of(0, 30))), isLoaded = true))

        compose.onNodeWithText(string(R.string.settings_times_of_day)).assertExists()
        listOf(
            R.string.settings_morning_start to time(5),
            R.string.settings_afternoon_start to time(11),
            R.string.settings_evening_start to time(17),
            R.string.settings_night_start to time(0, 30),
        ).forEach { (title, value) ->
            compose.onNodeWithText(string(title)).assertExists()
            compose.onNodeWithText(value).assertExists()
        }
    }

    @Test
    fun pickerForwardsChosenStart() {
        setContent(firstDayOfWeek = null)

        compose.onNodeWithText(string(R.string.settings_evening_start)).performClick()
        inDialog(string(R.string.settings_evening_start)).assertExists()
        switchToTextInput()
        minuteField().performTextReplacement("30")
        inDialog(string(R.string.action_ok)).assertIsEnabled().performClick()

        assertEquals(listOf(TimeOfDay.EVENING to LocalTime.of(17, 30)), timeEvents)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun pickerRejectsStartOutOfOrder() {
        setContent(firstDayOfWeek = null)

        compose.onNodeWithText(string(R.string.settings_morning_start)).performClick()
        inDialog(string(R.string.settings_time_of_day_start_range, time(23), time(11))).assertDoesNotExist()
        switchToTextInput()
        hourField().performTextReplacement("11")

        inDialog(string(R.string.settings_time_of_day_start_range, time(23), time(11))).assertExists()
        inDialog(string(R.string.action_ok)).assertIsNotEnabled()
    }

    @Test
    fun pickerCancelKeepsStart() {
        setContent(firstDayOfWeek = null)

        compose.onNodeWithText(string(R.string.settings_night_start)).performClick()
        inDialog(string(R.string.action_cancel)).performClick()

        assertEquals(emptyList<Pair<TimeOfDay, LocalTime>>(), timeEvents)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun timeFollowsTwelveOrTwentyFourHourChoice() {
        val evening = LocalTime.of(17, 5)
        assertEquals("17:05", timeFormatter(Locale.US, is24Hour = true)(evening))
        assertEquals("17:05", timeFormatter(Locale.GERMANY, is24Hour = true)(evening))
        // The space before AM/PM is a narrow no-break space in current ICU.
        val twelveHour = timeFormatter(Locale.US, is24Hour = false)(evening)
        assertEquals("5:05PM", twelveHour.filterNot { it.isWhitespace() })
        // Day periods and native digits come from ICU.
        assertEquals("下午5:05", timeFormatter(Locale.TAIWAN, is24Hour = false)(evening))
        val myanmar = timeFormatter(Locale.forLanguageTag("my"), is24Hour = false)(evening)
        assertEquals("ညနေ၅:၀၅", myanmar.filterNot { it.isWhitespace() })
    }

    private fun switchToTextInput() = compose.onNode(
        hasContentDescription(string(R.string.action_time_picker_text_input)),
    ).performClick()

    private fun textFields() = compose.onAllNodes(hasSetTextAction() and hasAnyAncestor(isDialog()))
    private fun hourField() = textFields()[0]
    private fun minuteField() = textFields()[1]
}
