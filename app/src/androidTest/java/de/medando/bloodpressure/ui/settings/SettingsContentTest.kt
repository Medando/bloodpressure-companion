package de.medando.bloodpressure.ui.settings

import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.LegacyImportResult
import de.medando.bloodpressure.domain.model.Settings
import de.medando.bloodpressure.domain.model.TargetRange
import de.medando.bloodpressure.domain.model.TimeOfDay
import de.medando.bloodpressure.domain.model.TimesOfDay
import de.medando.bloodpressure.domain.model.systemFirstDayOfWeek
import de.medando.bloodpressure.systemLocale
import de.medando.bloodpressure.ui.is24HourFormat
import de.medando.bloodpressure.ui.timeFormatter
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Tests the stateless screen. Strings come from resources and the platform, so the device language doesn't matter. */
@RunWith(AndroidJUnit4::class)
class SettingsContentTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<DayOfWeek?>()
    private val timeEvents = mutableListOf<Pair<TimeOfDay, LocalTime>>()
    private val guidelineEvents = mutableListOf<Guideline>()
    private val targetEvents = mutableListOf<TargetRange?>()
    private val nameEvents = mutableListOf<String>()
    private val dateOfBirthEvents = mutableListOf<LocalDate?>()
    private var manageDevicesClicks = 0
    private var helpClicks = 0
    private val backupEvents = mutableListOf<String>()
    private var backup by mutableStateOf(BackupUiState())
    private val legacyEvents = mutableListOf<String>()
    private var legacyImport by mutableStateOf(LegacyImportUiState())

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
                    onGuidelineChange = { guidelineEvents += it },
                    onTargetRangeChange = { targetEvents += it },
                    onNameChange = { nameEvents += it },
                    onDateOfBirthChange = { dateOfBirthEvents += it },
                    onManageDevices = { manageDevicesClicks++ },
                    onOpenHelp = { helpClicks++ },
                    backup = backup,
                    onSaveBackup = { backupEvents += "save" },
                    onShareBackup = { backupEvents += "share" },
                    onBackupMessageShown = {
                        backupEvents += "message shown"
                        backup = BackupUiState()
                    },
                    legacyImport = legacyImport,
                    onImportLegacy = { legacyEvents += "pick" },
                    onConfirmLegacyImport = {
                        legacyEvents += "confirm"
                        legacyImport = LegacyImportUiState()
                    },
                    onCancelLegacyImport = {
                        legacyEvents += "cancel"
                        legacyImport = LegacyImportUiState()
                    },
                    onLegacyImportShown = {
                        legacyEvents += "shown"
                        legacyImport = LegacyImportUiState()
                    },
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
    fun helpIsOpenedFromTheTopBar() {
        setContent(firstDayOfWeek = null)

        compose.onNodeWithContentDescription(string(R.string.action_help)).performClick()

        assertEquals(1, helpClicks)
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

    @Test
    fun showsGuidelineAndItsDefaultTargetRange() {
        setContent(SettingsUiState(Settings(guideline = Guideline.ESH_2023), isLoaded = true))

        compose.onNodeWithText(string(R.string.settings_classification)).performScrollTo()
        compose.onNodeWithText(string(R.string.settings_guideline)).assertExists()
        compose.onNodeWithText(string(R.string.guideline_esh_2023)).assertExists()
        compose.onNodeWithText(string(R.string.settings_target_range_value_default, 129, 84)).assertExists()
    }

    @Test
    fun showsTargetRangeTheUserSet() {
        setContent(SettingsUiState(Settings(targetRange = TargetRange(135, 85)), isLoaded = true))

        compose.onNodeWithText(string(R.string.settings_target_range_value, 135, 85)).performScrollTo().assertExists()
    }

    @Test
    fun guidelineDialogMarksCurrentChoiceAndForwardsSelection() {
        setContent(firstDayOfWeek = null)

        compose.onNodeWithText(string(R.string.settings_guideline)).performScrollTo().performClick()
        option(string(R.string.guideline_esc_2024)).assertIsSelected()
        option(string(R.string.guideline_esh_2023)).assertIsNotSelected()
        option(string(R.string.guideline_aha_acc_2025)).performClick()

        assertEquals(listOf(Guideline.AHA_ACC_2025), guidelineEvents)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun targetDialogForwardsEnteredRange() {
        setContent(firstDayOfWeek = null)

        openTargetRange()
        textFields()[0].performTextReplacement("135")
        textFields()[1].performTextReplacement("85")
        inDialog(string(R.string.action_ok)).assertIsEnabled().performClick()

        assertEquals(listOf<TargetRange?>(TargetRange(135, 85)), targetEvents)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun targetDialogAcceptsLimitsAtTheLowThresholds() {
        setContent(firstDayOfWeek = null)

        openTargetRange()
        textFields()[0].performTextReplacement("90")
        textFields()[1].performTextReplacement("60")
        inDialog(string(R.string.action_ok)).assertIsEnabled().performClick()

        assertEquals(listOf<TargetRange?>(TargetRange(90, 60)), targetEvents)
    }

    @Test
    fun targetDialogRejectsLimitsOutOfRange() {
        setContent(firstDayOfWeek = null)

        openTargetRange()
        textFields()[0].performTextReplacement("89")
        inDialog(string(R.string.error_value_range, 90, 300)).assertExists()
        inDialog(string(R.string.action_ok)).assertIsNotEnabled()

        textFields()[0].performTextReplacement("120")
        textFields()[1].performTextReplacement("59")
        inDialog(string(R.string.error_value_range, 60, 300)).assertExists()
        inDialog(string(R.string.action_ok)).assertIsNotEnabled()

        textFields()[1].performTextReplacement("")
        inDialog(string(R.string.action_ok)).assertIsNotEnabled()
    }

    @Test
    fun targetDialogRejectsDiastolicNotBelowSystolic() {
        setContent(firstDayOfWeek = null)

        openTargetRange()
        textFields()[0].performTextReplacement("100")
        textFields()[1].performTextReplacement("100")
        inDialog(string(R.string.error_diastolic_below_systolic)).assertExists()
        inDialog(string(R.string.action_ok)).assertIsNotEnabled()

        textFields()[1].performTextReplacement("99")
        inDialog(string(R.string.error_diastolic_below_systolic)).assertDoesNotExist()
        inDialog(string(R.string.action_ok)).assertIsEnabled()
    }

    @Test
    fun unchangedTargetRangeForwardsNothing() {
        setContent(firstDayOfWeek = null)

        openTargetRange()
        inDialog(string(R.string.action_ok)).performClick()

        assertEquals(emptyList<TargetRange?>(), targetEvents)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun guidelineDefaultIsNotOfferedWhileFollowingIt() {
        setContent(firstDayOfWeek = null)

        openTargetRange()

        inDialog(string(R.string.action_use_guideline_default, 119, 69)).assertDoesNotExist()
    }

    @Test
    fun guidelineDefaultReplacesTargetRangeTheUserSet() {
        setContent(SettingsUiState(Settings(targetRange = TargetRange(135, 85)), isLoaded = true))
        openTargetRange()
        inDialog(string(R.string.action_use_guideline_default, 119, 69)).performClick()

        assertEquals(listOf<TargetRange?>(null), targetEvents)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun showsPersonalDataNotSet() {
        setContent(firstDayOfWeek = null)

        compose.onNodeWithText(string(R.string.settings_personal_data)).performScrollTo()
        compose.onNodeWithText(string(R.string.settings_personal_data_text)).assertExists()
        compose.onNodeWithText(string(R.string.settings_name)).assertExists()
        compose.onNodeWithText(string(R.string.settings_date_of_birth)).assertExists()
        assertEquals(2, compose.onAllNodesWithText(string(R.string.settings_not_set)).fetchSemanticsNodes().size)
    }

    @Test
    fun showsStoredPersonalData() {
        setContent(SettingsUiState(Settings(name = "Ada Lovelace", dateOfBirth = BIRTHDAY), isLoaded = true))

        compose.onNodeWithText("Ada Lovelace").performScrollTo().assertExists()
        compose.onNodeWithText(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(BIRTHDAY))
            .performScrollTo().assertExists()
        compose.onNodeWithText(string(R.string.settings_not_set)).assertDoesNotExist()
    }

    @Test
    fun nameDialogForwardsEnteredName() {
        setContent(firstDayOfWeek = null)

        openName()
        inDialog(string(R.string.action_remove)).assertDoesNotExist()
        textFields()[0].performTextReplacement(" Ada ")
        inDialog(string(R.string.action_ok)).performClick()

        assertEquals(listOf(" Ada "), nameEvents)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun nameDialogLimitsLength() {
        setContent(firstDayOfWeek = null)

        openName()
        textFields()[0].performTextReplacement("a".repeat(SettingsViewModel.MAX_NAME_LENGTH + 1))
        inDialog(string(R.string.action_ok)).performClick()

        assertEquals(listOf("a".repeat(SettingsViewModel.MAX_NAME_LENGTH)), nameEvents)
    }

    @Test
    fun unchangedNameForwardsNothing() {
        setContent(SettingsUiState(Settings(name = "Ada"), isLoaded = true))

        compose.onNodeWithText("Ada").performScrollTo().performClick()
        textFields()[0].performTextReplacement("Ada ")
        inDialog(string(R.string.action_ok)).performClick()

        assertEquals(emptyList<String>(), nameEvents)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun removeClearsName() {
        setContent(SettingsUiState(Settings(name = "Ada"), isLoaded = true))

        openName()
        inDialog(string(R.string.action_remove)).performClick()

        assertEquals(listOf(""), nameEvents)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun dateOfBirthDialogForwardsTypedDate() {
        setContent(firstDayOfWeek = null)

        openDateOfBirth()
        inDialog(string(R.string.action_remove)).assertDoesNotExist()
        inDialog(string(R.string.action_ok)).assertIsNotEnabled()
        textFields()[0].performTextReplacement(dateInput(BIRTHDAY))
        inDialog(string(R.string.action_ok)).assertIsEnabled().performClick()

        assertEquals(listOf<LocalDate?>(BIRTHDAY), dateOfBirthEvents)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun dateOfBirthDialogRejectsFutureDate() {
        setContent(firstDayOfWeek = null)

        openDateOfBirth()
        textFields()[0].performTextReplacement(dateInput(LocalDate.now().plusDays(1)))

        inDialog(string(R.string.action_ok)).assertIsNotEnabled()
    }

    @Test
    fun unchangedDateOfBirthForwardsNothingAndRemoveClearsIt() {
        setContent(SettingsUiState(Settings(dateOfBirth = BIRTHDAY), isLoaded = true))

        openDateOfBirth()
        inDialog(string(R.string.action_ok)).performClick()
        assertEquals(emptyList<LocalDate?>(), dateOfBirthEvents)

        openDateOfBirth()
        inDialog(string(R.string.action_remove)).performClick()
        assertEquals(listOf<LocalDate?>(null), dateOfBirthEvents)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun backupSectionForwardsSaveAndShare() {
        setContent(firstDayOfWeek = null)

        compose.onNodeWithText(string(R.string.settings_backup)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(string(R.string.settings_backup_text)).performScrollTo().assertIsDisplayed()
        backupRow(R.string.backup_save_to_file).performScrollTo().assertIsEnabled().performClick()
        backupRow(R.string.backup_share).performScrollTo().assertIsEnabled().performClick()

        assertEquals(listOf("save", "share"), backupEvents)
    }

    @Test
    fun backupIsDisabledWhileWriting() {
        backup = BackupUiState(isWorking = true)
        setContent(firstDayOfWeek = null)

        backupRow(R.string.backup_save_to_file).performScrollTo().assertIsNotEnabled()
        backupRow(R.string.backup_share).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun showsNumberOfReadingsSavedOnce() {
        val message = compose.activity.resources.getQuantityString(R.plurals.backup_saved, 42, 42)
        assertBackupMessageShownOnce(BackupUiState(savedReadings = 42), message)
    }

    @Test
    fun showsNumberOfReadingsSharedOnce() {
        val message = compose.activity.resources.getQuantityString(R.plurals.backup_shared, 1, 1)
        assertBackupMessageShownOnce(BackupUiState(sharedReadings = 1), message)
    }

    @Test
    fun showsFailureOnce() {
        assertBackupMessageShownOnce(BackupUiState(isFailed = true), string(R.string.backup_failed))
    }

    private fun assertBackupMessageShownOnce(state: BackupUiState, message: String) {
        compose.mainClock.autoAdvance = false
        backup = state
        setContent(firstDayOfWeek = null)
        compose.mainClock.advanceTimeByFrame()

        compose.onNodeWithText(message).assertIsDisplayed()

        compose.mainClock.advanceTimeBy(10_000)
        compose.onNodeWithText(message).assertDoesNotExist()
        assertEquals(listOf("message shown"), backupEvents)
    }

    @Test
    fun legacyImportRowPicksFile() {
        setContent(firstDayOfWeek = null)

        compose.onNodeWithText(string(R.string.legacy_import_text)).performScrollTo().assertIsDisplayed()
        backupRow(R.string.legacy_import).performScrollTo().assertIsEnabled().performClick()

        assertEquals(listOf("pick"), legacyEvents)
    }

    @Test
    fun legacyImportIsDisabledWhileWorking() {
        legacyImport = LegacyImportUiState(isWorking = true)
        setContent(firstDayOfWeek = null)

        backupRow(R.string.legacy_import).performScrollTo().assertIsNotEnabled()
        backupRow(R.string.backup_save_to_file).performScrollTo().assertIsEnabled()
    }

    @Test
    fun legacyImportPreviewShowsCountAndDatesAndForwardsConfirm() {
        legacyImport = LegacyImportUiState(preview = LegacyImportPreview(42, 0, FIRST_DAY, LAST_DAY))
        setContent(firstDayOfWeek = null)

        inDialog(string(R.string.legacy_import_preview_title)).assertExists()
        compose.onNode(hasText(previewText(42), substring = true) and hasAnyAncestor(isDialog())).assertExists()
        compose.onNode(hasText(string(R.string.legacy_import_preview_skip), substring = true)).assertExists()
        compose.onNode(hasText(quantity(R.plurals.legacy_import_preview_invalid, 0), substring = true))
            .assertDoesNotExist()
        inDialog(string(R.string.action_import)).performClick()

        assertEquals(listOf("confirm"), legacyEvents)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun legacyImportPreviewNamesInvalidRowsAndForwardsCancel() {
        legacyImport = LegacyImportUiState(preview = LegacyImportPreview(1, 3, FIRST_DAY, FIRST_DAY))
        setContent(firstDayOfWeek = null)

        compose.onNode(hasText(quantity(R.plurals.legacy_import_preview_invalid, 3), substring = true)).assertExists()
        inDialog(string(R.string.action_cancel)).performClick()

        assertEquals(listOf("cancel"), legacyEvents)
    }

    @Test
    fun legacyFileWithoutReadingsOffersNoImport() {
        legacyImport = LegacyImportUiState(preview = LegacyImportPreview(0, 2, null, null))
        setContent(firstDayOfWeek = null)

        inDialog(string(R.string.legacy_import_empty_title)).assertExists()
        compose.onNode(hasText(string(R.string.legacy_import_empty), substring = true)).assertExists()
        inDialog(string(R.string.action_import)).assertDoesNotExist()
        inDialog(string(R.string.action_ok)).performClick()

        assertEquals(listOf("cancel"), legacyEvents)
    }

    @Test
    fun legacyImportResultShowsCountsUntilDismissed() {
        legacyImport = LegacyImportUiState(result = LegacyImportResult(added = 40, skipped = 1, invalid = 0))
        setContent(firstDayOfWeek = null)

        inDialog(string(R.string.legacy_import_result_title)).assertExists()
        listOf(
            quantity(R.plurals.legacy_import_added, 40),
            quantity(R.plurals.legacy_import_skipped, 1),
            quantity(R.plurals.legacy_import_invalid, 0),
        ).forEach { compose.onNode(hasText(it, substring = true) and hasAnyAncestor(isDialog())).assertExists() }
        inDialog(string(R.string.action_ok)).performClick()

        assertEquals(listOf("shown"), legacyEvents)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun legacyImportErrorsAreShown() {
        legacyImport = LegacyImportUiState(error = LegacyImportError.UNREADABLE)
        setContent(firstDayOfWeek = null)

        inDialog(string(R.string.legacy_import_unreadable)).assertExists()
        legacyImport = LegacyImportUiState(error = LegacyImportError.FAILED)
        inDialog(string(R.string.legacy_import_failed)).assertExists()
        inDialog(string(R.string.action_ok)).performClick()

        assertEquals(listOf("shown"), legacyEvents)
    }

    private fun quantity(@PluralsRes id: Int, count: Int) = compose.activity.resources.getQuantityString(id, count, count)

    private fun previewText(count: Int): String {
        val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        return compose.activity.resources.getQuantityString(
            R.plurals.legacy_import_preview,
            count,
            count,
            format.format(FIRST_DAY),
            format.format(LAST_DAY),
        )
    }

    /** The row, not its supporting text. */
    private fun backupRow(@StringRes title: Int) = compose.onNode(hasText(string(title)) and hasClickAction())

    private fun openName() =
        compose.onNodeWithText(string(R.string.settings_name)).performScrollTo().performClick()

    private fun openDateOfBirth() =
        compose.onNodeWithText(string(R.string.settings_date_of_birth)).performScrollTo().performClick()

    /** The digits the picker's text input expects, in the locale's order. */
    private fun dateInput(date: LocalDate) =
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "yyyyMMdd"), locale).format(date)
            .filter(Char::isDigit)

    private fun openTargetRange() =
        compose.onNodeWithText(string(R.string.settings_target_range)).performScrollTo().performClick()

    private fun switchToTextInput() = compose.onNode(
        hasContentDescription(string(R.string.action_time_picker_text_input)),
    ).performClick()

    private fun textFields() = compose.onAllNodes(hasSetTextAction() and hasAnyAncestor(isDialog()))
    private fun hourField() = textFields()[0]
    private fun minuteField() = textFields()[1]

    private companion object {
        val BIRTHDAY: LocalDate = LocalDate.of(1960, 2, 29)
        val FIRST_DAY: LocalDate = LocalDate.of(2014, 3, 3)
        val LAST_DAY: LocalDate = LocalDate.of(2019, 1, 6)
    }
}
