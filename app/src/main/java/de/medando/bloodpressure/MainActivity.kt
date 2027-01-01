package de.medando.bloodpressure

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dagger.hilt.android.AndroidEntryPoint
import de.medando.bloodpressure.ui.BloodPressureApp
import de.medando.bloodpressure.ui.disclaimer.DisclaimerGate
import de.medando.bloodpressure.ui.theme.BloodPressureTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    /** Kept until the app has opened the editor, which waits for the disclaimer. */
    private var newReadingRequested by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // A recreated activity still has its first intent, whose request may already be taken.
        newReadingRequested = savedInstanceState?.getBoolean(KEY_NEW_READING_REQUESTED) ?: intent.requestsNewReading
        setContent {
            BloodPressureTheme {
                DisclaimerGate {
                    BloodPressureApp(
                        newReadingRequested = newReadingRequested,
                        onNewReadingRequestTaken = { newReadingRequested = false },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.requestsNewReading) newReadingRequested = true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_NEW_READING_REQUESTED, newReadingRequested)
    }

    /** Opening a finished task from the recents screen repeats its first intent, which isn't a new request. */
    private val Intent.requestsNewReading: Boolean
        get() = getBooleanExtra(EXTRA_ADD_READING, false) && flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0

    companion object {
        private const val EXTRA_ADD_READING = "de.medando.bloodpressure.extra.ADD_READING"
        private const val KEY_NEW_READING_REQUESTED = "new_reading_requested"

        /**
         * Opens the editor for a new reading in the running app, or starts it. Apart from the extra it equals the
         * launcher's intent; otherwise a tap on the app icon could add a second activity to a task it started.
         */
        fun addReadingIntent(context: Context): Intent =
            Intent.makeMainActivity(ComponentName(context, MainActivity::class.java))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(EXTRA_ADD_READING, true)
    }
}
