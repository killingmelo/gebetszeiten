package de.gebetszeiten.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.os.bundleOf
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.state.updateAppWidgetState
import de.gebetszeiten.alarm.PrayerAlarmScheduler
import de.gebetszeiten.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Legt das in der App gestaltete Widget auf den Startbildschirm. Android fragt
 * den Nutzer dabei selbst und zeigt ihm die Vorschau noch einmal. Das neue
 * Widget kennt seine Gestaltung erst nach dem Rückruf ([WidgetPinReceiver]).
 */
internal object WidgetPin {
    const val EXTRA_DESIGN = "design"

    /** Nimmt dieser Startbildschirm Widgets aus Apps an? */
    fun supported(context: Context): Boolean =
        AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

    /** Fragt an; `false`, wenn der Startbildschirm das nicht kann. */
    suspend fun request(context: Context, size: WidgetSize, design: WidgetDesign, screenWidthDp: Int): Boolean {
        if (!supported(context)) return false
        val preview = NextPrayerWidget(design.toPreferences())
            .compose(context, size = size.approxDp(screenWidthDp), state = design.toPreferences())
        val callback = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, WidgetPinReceiver::class.java).putExtra(EXTRA_DESIGN, design.encode()),
            // Veränderlich, weil der Startbildschirm die Kennung des neuen
            // Widgets einträgt. Der Empfänger ist fest benannt und nicht
            // exportiert, der Auftrag kann also nirgendwo anders landen.
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0,
        )
        return AppWidgetManager.getInstance(context).requestPinAppWidget(
            ComponentName(context, size.receiver),
            bundleOf(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW to preview),
            callback,
        )
    }
}

/** Das Widget liegt: seine Gestaltung eintragen und es damit zeichnen. */
class WidgetPinReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val design = WidgetDesign.decode(intent.getStringExtra(WidgetPin.EXTRA_DESIGN)) ?: return
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                applyDesign(context, GlanceAppWidgetManager(context).getGlanceIdBy(id), design)
            } catch (e: Exception) {
                // Das Widget liegt dann mit den Vorgaben da und lässt sich bearbeiten.
                Log.w("WidgetPinReceiver", "Gestaltung nicht übernommen", e)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Speichert [design] für ein Widget, zeichnet es und plant die Wecker neu. */
internal suspend fun applyDesign(context: Context, id: androidx.glance.GlanceId, design: WidgetDesign) {
    updateAppWidgetState(context, id) { prefs ->
        design.writeTo(prefs)
        prefs[NextPrayerWidget.REFRESH] = (prefs[NextPrayerWidget.REFRESH] ?: 0L) + 1
    }
    NextPrayerWidget().update(context, id)
    PrayerAlarmScheduler.scheduleNext(context, SettingsRepository(context).current())
}
