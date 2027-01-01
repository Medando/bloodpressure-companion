package de.medando.bloodpressure.ui.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import de.medando.bloodpressure.domain.model.WidgetTheme
import de.medando.bloodpressure.ui.theme.BloodPressureTheme
import de.medando.bloodpressure.widget.QuickAddWidgetProvider
import de.medando.bloodpressure.widget.quickAddWidgetViews

/** Opened by the launcher when a quick-add widget is placed or reconfigured. */
@AndroidEntryPoint
class WidgetConfigurationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        // Until confirmed, so leaving in any way places no widget.
        setResult(RESULT_CANCELED, result)
        val widgets = AppWidgetManager.getInstance(this)
        if (widgets.getAppWidgetInfo(widgetId)?.provider != ComponentName(this, QuickAddWidgetProvider::class.java)) {
            finish()
            return
        }
        val onSaved = { theme: WidgetTheme ->
            // The system leaves the update after a configuration to the app.
            widgets.updateAppWidget(widgetId, quickAddWidgetViews(this, theme))
            setResult(RESULT_OK, result)
            finish()
        }
        setContent {
            BloodPressureTheme {
                WidgetConfigurationScreen(onSaved = onSaved, onCancel = ::finish)
            }
        }
    }
}
