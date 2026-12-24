package de.gebetszeiten.alarm

import de.gebetszeiten.prayer.zone
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import de.gebetszeiten.data.SettingsRepository
import de.gebetszeiten.notify.PrayerNotifier
import de.gebetszeiten.prayer.PrayerProvider
import de.gebetszeiten.widget.NextPrayerWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.ZonedDateTime

/** Re-establishes alarms and refreshes the widget after the device reboots or
 *  the clock / time zone changes (which would otherwise leave stale alarms). */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val settings = SettingsRepository(context).current()
                val zone = settings.zone()
                val now = ZonedDateTime.now(zone)
                PrayerNotifier.ensureChannel(context)
                val active = PrayerProvider.currentlyActive(context, settings, zone, now)
                    ?.takeIf { it.prayer != de.gebetszeiten.core.prayertimes.Prayer.SUNRISE }
                val next = PrayerProvider.nextPrayer(context, settings, zone, now)
                PrayerNotifier.updateOngoing(
                    context,
                    next,
                    settings.persistentNotification,
                    settings.countdownMode != de.gebetszeiten.data.AppSettings.COUNTDOWN_OFF,
                    active,
                    replacesEntry = settings.reminderStyle == de.gebetszeiten.data.AppSettings.STYLE_SILENT,
                    activeUntil = PrayerProvider.activeUntil(context, settings, zone, now, active),
                    exact = settings.countdownMode == de.gebetszeiten.data.AppSettings.PRECISION_EXACT,
                    karahaLine = de.gebetszeiten.prayer.KarahaDisplay.line(context, settings, zone, now),
                    // Der aktive Ort — dieselben `settings`, aus denen auch
                    // die Zeiten oben kommen.
                    photo = de.gebetszeiten.notify.ongoingPhotoAt(context, settings, zone, now),
                    place = settings.city,
                    offsets = settings.timeOffsets,
                    look = settings.liveLook(),
                )
                PrayerNotifier.updatePauseNotice(context, hasTimes = next != null)
                NextPrayerWidget.refreshAll(context)
                PrayerAlarmScheduler.scheduleNext(context, settings, zone)
                // Nach einem Update der App erfaehrt die Uhr den Ort sofort,
                // nicht erst beim naechsten Gebet.
                de.gebetszeiten.official.OfficialTimesProvider.syncPlaceToWear(context, settings)
            } finally {
                pending.finish()
            }
        }
    }
}
