package de.medando.bloodpressure.ui.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetConfigurationActivityTest {

    private val intent = Intent(ApplicationProvider.getApplicationContext<Context>(), WidgetConfigurationActivity::class.java)

    private fun resultCode(intent: Intent): Int =
        ActivityScenario.launchActivityForResult<WidgetConfigurationActivity>(intent).use { it.result.resultCode }

    @Test
    fun closesWithoutAWidgetId() {
        assertEquals(Activity.RESULT_CANCELED, resultCode(intent))
    }

    @Test
    fun closesForAnUnknownWidgetId() {
        assertEquals(
            Activity.RESULT_CANCELED,
            resultCode(intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, Int.MAX_VALUE)),
        )
    }
}
