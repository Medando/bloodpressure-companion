package de.medando.bloodpressure.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import dagger.hilt.android.AndroidEntryPoint
import de.medando.bloodpressure.di.DefaultDispatcher
import de.medando.bloodpressure.domain.repository.WidgetThemeRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Home-screen button that opens the editor for a new reading (WG-1). */
@AndroidEntryPoint
class QuickAddWidgetProvider : AppWidgetProvider() {

    @Inject lateinit var themes: WidgetThemeRepository

    @Inject @DefaultDispatcher lateinit var dispatcher: CoroutineDispatcher

    /**
     * Work of the current broadcast, run in order off the main thread: a restore calls [onRestored] and then
     * [onUpdate], but a broadcast can only go async once.
     */
    private val work = mutableListOf<suspend () -> Unit>()

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (work.isEmpty()) return
        val pendingResult = goAsync()
        CoroutineScope(dispatcher).launch {
            try {
                work.forEach { it() }
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        work += {
            appWidgetIds.forEach { appWidgetManager.updateAppWidget(it, quickAddWidgetViews(context, themes.get(it))) }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        work += { themes.delete(appWidgetIds.toList()) }
    }

    /** The themes come back with the device backup, still under the old ids. */
    override fun onRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
        work += {
            themes.remap(oldWidgetIds.zip(newWidgetIds).toMap())
            // Otherwise the launcher asks to set up the restored widget again.
            val completed = Bundle().apply { putBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED, true) }
            val manager = AppWidgetManager.getInstance(context)
            newWidgetIds.forEach { manager.updateAppWidgetOptions(it, completed) }
        }
    }
}
