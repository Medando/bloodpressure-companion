package de.medando.bloodpressure.ui.settings

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.medando.bloodpressure.R
import de.medando.bloodpressure.di.DataModule
import de.medando.bloodpressure.domain.model.LegacyFile
import de.medando.bloodpressure.domain.model.LegacyImportResult
import de.medando.bloodpressure.domain.model.Settings
import de.medando.bloodpressure.domain.model.systemFirstDayOfWeek
import de.medando.bloodpressure.domain.repository.BackupExporter
import de.medando.bloodpressure.domain.repository.LegacyImporter
import de.medando.bloodpressure.domain.repository.SettingsRepository
import de.medando.bloodpressure.domain.repository.SharedBackup
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import java.time.Clock
import java.time.DayOfWeek
import java.time.ZoneOffset
import java.util.Locale
import androidx.compose.ui.text.intl.LocaleList as ComposeLocaleList

/** Tests the first day of week with a real ViewModel on a fake repository, under a per-app language. */
@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {

    private class FakeSettingsRepository : SettingsRepository {
        override val settings = MutableStateFlow(Settings())
        override suspend fun update(transform: (Settings) -> Settings) = settings.update(transform)
    }

    private object NoBackup : BackupExporter {
        override suspend fun saveTo(uri: String): Int = error("unused")
        override suspend fun share(): SharedBackup = error("unused")
        override suspend fun clear() = Unit
    }

    private object NoImport : LegacyImporter {
        override suspend fun read(uri: String): LegacyFile = error("unused")
        override suspend fun import(file: LegacyFile): LegacyImportResult = error("unused")
    }

    /** Sets a per-app language whose week starts on another day than the device's, and restores the previous one. */
    class AppLanguageRule : ExternalResource() {
        private val context = ApplicationProvider.getApplicationContext<Context>()
        private val localeManager = context.getSystemService(LocaleManager::class.java)
        private val previous = localeManager.applicationLocales
        private val previousLocale = context.resources.configuration.locales[0]
        val deviceLocale: Locale = localeManager.systemLocales[0]
        val appLocale: Locale = listOf(Locale.GERMANY, Locale.US)
            .first { systemFirstDayOfWeek(it) != systemFirstDayOfWeek(deviceLocale) }

        override fun before() = try {
            set(LocaleList(appLocale), appLocale)
        } catch (e: Throwable) {
            // after() isn't called then.
            localeManager.applicationLocales = previous
            throw e
        }

        override fun after() = set(previous, previousLocale)

        /** The process gets its new configuration asynchronously. */
        private fun set(locales: LocaleList, expected: Locale) {
            localeManager.applicationLocales = locales
            val deadline = System.nanoTime() + 5_000_000_000
            while (context.resources.configuration.locales[0] != expected) {
                check(System.nanoTime() < deadline) { "locale is still ${context.resources.configuration.locales}" }
                Thread.sleep(20)
            }
        }
    }

    // Around the activity, which would be recreated by a change of the language.
    @get:Rule(order = 0)
    val appLanguage = AppLanguageRule()

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context get() = compose.activity.applicationContext

    private fun systemDefault(day: DayOfWeek) = compose.activity.getString(
        R.string.settings_first_day_of_week_system,
        day.displayName(compose.activity.resources.resolvedLocale),
    )

    private fun setContent(
        override: DeviceConfigurationOverride = DeviceConfigurationOverride { it() },
        locale: () -> Locale,
    ) {
        val clock = Clock.systemUTC()
        val viewModel = SettingsViewModel(FakeSettingsRepository(), clock, { ZoneOffset.UTC }, locale)
        val backup = BackupViewModel(NoBackup, clock) { ZoneOffset.UTC }
        val legacyImport = LegacyImportViewModel(NoImport, SavedStateHandle()) { ZoneOffset.UTC }
        compose.setContent {
            DeviceConfigurationOverride(override) {
                MaterialTheme { SettingsScreen({}, {}, viewModel, backup, legacyImport) }
            }
        }
    }

    @Test
    fun systemDefaultFollowsTheDeviceNotTheAppLanguage() {
        assertEquals(appLanguage.appLocale, compose.activity.resources.configuration.locales[0])

        setContent { DataModule.locale(context) }

        compose.onNodeWithText(systemDefault(systemFirstDayOfWeek(appLanguage.deviceLocale))).assertExists()
    }

    @Test
    fun systemDefaultIsReadAgainOnResume() {
        var locale = Locale.GERMANY
        setContent { locale }
        compose.onNodeWithText(systemDefault(DayOfWeek.MONDAY)).assertExists()

        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        locale = Locale.US
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        compose.onNodeWithText(systemDefault(DayOfWeek.SUNDAY)).assertExists()
    }

    @Test
    fun dayNamesAreInTheLanguageOfTheStrings() {
        setContent(DeviceConfigurationOverride.Locales(ComposeLocaleList("fr-FR"))) { Locale.FRANCE }

        compose.onNodeWithText("System default (Monday)").assertExists()
    }

    @Test
    fun resolvedLocaleKeepsTheRegionOfAShippedLanguage() {
        fun resolved(tags: String): String {
            val configuration = Configuration(context.resources.configuration)
                .apply { setLocales(LocaleList.forLanguageTags(tags)) }
            return context.createConfigurationContext(configuration).resources.resolvedLocale.toLanguageTag()
        }

        assertEquals("en-GB", resolved("en-GB"))
        assertEquals("de-AT", resolved("de-AT,en-US"))
        assertEquals("en-GB", resolved("fr-FR,en-GB"))
        assertEquals("de-CH", resolved("fr-CH,de-CH"))
        assertEquals("en", resolved("fr-FR"))
    }
}
