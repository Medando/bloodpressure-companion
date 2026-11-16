package de.medando.bloodpressure.ui

import android.app.LocaleManager
import android.content.Context
import android.icu.text.DateFormat as IcuDateFormat
import android.icu.util.TimeZone
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import de.medando.bloodpressure.R
import java.time.LocalTime
import java.util.Date
import java.util.Locale

/**
 * The device's locale with its regional preferences. With a per-app language the configuration locale is
 * the app's, which says nothing about the user's calendar.
 */
internal fun systemLocale(context: Context): Locale =
    context.getSystemService(LocaleManager::class.java).systemLocales[0]

/**
 * The device's 12/24-hour choice. Its "use locale default" follows the system locale, not a per-app language,
 * like [systemLocale] for the first day of week.
 */
internal fun is24HourFormat(context: Context): Boolean =
    Settings.System.getString(context.contentResolver, Settings.System.TIME_12_24)?.let { it == "24" }
        ?: DateFormat.getBestDateTimePattern(systemLocale(context), "jm").contains('H')

/** [is24HourFormat], read again whenever the screen resumes: the choice is no configuration change. */
@Composable
internal fun rememberIs24HourFormat(): Boolean {
    val context = LocalContext.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    return remember(lifecycleState) { is24HourFormat(context) }
}

/** Short time in the locale's style. ICU, as its patterns may use letters java.time doesn't know. */
internal fun timeFormatter(locale: Locale, is24Hour: Boolean): (LocalTime) -> String {
    val format = IcuDateFormat.getInstanceForSkeleton(if (is24Hour) "Hm" else "hm", locale)
        .apply { timeZone = TimeZone.GMT_ZONE }
    return { time -> format.format(Date(time.toSecondOfDay() * 1000L)) }
}

/**
 * Mode toggle for a time picker dialog. Not TimePickerDialogDefaults.DisplayModeToggle: its content
 * description names the current mode, not the target.
 */
@Composable
internal fun TimePickerModeToggle(textInput: Boolean, onToggle: () -> Unit) {
    IconButton(onClick = onToggle) {
        if (textInput) {
            Icon(painterResource(R.drawable.ic_schedule), stringResource(R.string.action_time_picker_dial))
        } else {
            Icon(painterResource(R.drawable.ic_keyboard), stringResource(R.string.action_time_picker_text_input))
        }
    }
}
