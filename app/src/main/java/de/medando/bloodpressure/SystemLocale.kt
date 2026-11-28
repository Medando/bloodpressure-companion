package de.medando.bloodpressure

import android.app.LocaleManager
import android.content.Context
import java.util.Locale

/**
 * The device's locale with its regional preferences. With a per-app language the configuration locale is
 * the app's, which says nothing about the user's calendar.
 */
internal fun systemLocale(context: Context): Locale =
    context.getSystemService(LocaleManager::class.java).systemLocales[0]
