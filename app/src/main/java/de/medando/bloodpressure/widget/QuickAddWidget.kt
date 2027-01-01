package de.medando.bloodpressure.widget

import android.app.PendingIntent
import android.content.Context
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import de.medando.bloodpressure.MainActivity
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.WidgetTheme

@get:ColorRes
internal val WidgetTheme.containerColor: Int
    get() = when (this) {
        WidgetTheme.DARK -> R.color.widget_dark_container
        WidgetTheme.LIGHT -> R.color.widget_light_container
        WidgetTheme.RED -> R.color.widget_red_container
    }

@get:ColorRes
internal val WidgetTheme.iconColor: Int
    get() = when (this) {
        WidgetTheme.DARK -> R.color.widget_dark_icon
        WidgetTheme.LIGHT -> R.color.widget_light_icon
        WidgetTheme.RED -> R.color.widget_red_icon
    }

/** Without a [theme] the layout's colours stay, which follow the system. */
internal fun quickAddWidgetViews(context: Context, theme: WidgetTheme?): RemoteViews =
    RemoteViews(context.packageName, R.layout.widget_quick_add).apply {
        if (theme != null) {
            setColorStateList(android.R.id.background, "setBackgroundTintList", theme.containerColor)
            setColorStateList(R.id.widget_icon, "setImageTintList", theme.iconColor)
        }
        setOnClickPendingIntent(
            android.R.id.background,
            PendingIntent.getActivity(
                context,
                0,
                MainActivity.addReadingIntent(context),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
    }
