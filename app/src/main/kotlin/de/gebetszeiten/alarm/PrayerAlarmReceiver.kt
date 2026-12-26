package de.gebetszeiten.alarm

import de.gebetszeiten.prayer.zone
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import de.gebetszeiten.adhan.AdhanService
import de.gebetszeiten.adhan.adhanDue
import de.gebetszeiten.adhan.adhanPlan
import de.gebetszeiten.adhan.entryStyleWithAdhan
import de.gebetszeiten.core.prayertimes.Prayer
import de.gebetszeiten.data.SettingsRepository
import de.gebetszeiten.notify.PrayerNotifier
import de.gebetszeiten.notify.entryClearAtMillis
import de.gebetszeiten.notify.refreshOngoing
import de.gebetszeiten.prayer.PrayerProvider
import de.gebetszeiten.widget.NextPrayerWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Fires at each prayer transition: posts the silent notification (except at
 * sunrise, which only ends Fajr), advances the widget to the next prayer, and
 * schedules the following alarm.
 */
class PrayerAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val settings = SettingsRepository(context).current()
                val zone = settings.zone()
                val now = ZonedDateTime.now(zone)

                val transitionAt = intent.getLongExtra(PrayerAlarmScheduler.EXTRA_TRANSITION_AT, 0L).takeIf { it > 0L }
                val work = alarmWork(intent.action, transitionAt, now.toInstant().toEpochMilli())

                if (work == AlarmWork.PRE) {
                    // Heads-up before the prayer; the transition chain stays untouched.
                    // Keine Zeiten unter den aktuellen Einstellungen: keine Erinnerung.
                    val upcoming = PrayerProvider.nextPrayer(context, settings, zone, now) ?: return@launch
                    if (upcoming.prayer.name in settings.reminders) {
                        PrayerNotifier.notifyPre(
                            context,
                            upcoming,
                            settings.reminderLeadMinutes,
                            settings.city,
                            settings.reminderStyle,
                        )
                    }
                    return@launch
                }

                if (work == AlarmWork.REDRAW) {
                    // Wischt der Nutzer die Anzeige weg, meldet das System das
                    // auch. Vor dem Gebet bleibt sie dann weg, bis der nächste
                    // Wecker sie ohnehin neu schreibt.
                    if (intent.action == PrayerAlarmScheduler.ACTION_DISPLAY_EXPIRED) return@launch
                    // Display boundary (remaining-time step or karaha window):
                    // redraw widget + persistent line, chain the next one.
                    // Step ticks never clear the entry alert.
                    val stepNext = refreshOngoing(context, settings, zone, now, replacesEntry = false)
                    PrayerNotifier.updatePauseNotice(context, hasTimes = stepNext != null)
                    NextPrayerWidget.refreshAll(context)
                    PrayerAlarmScheduler.scheduleNext(context, settings, zone)
                    return@launch
                }

                // Zwei Wecker zum selben Übergang: nur der erste meldet.
                val first = transitionGuard.claim(transitionAt)

                val active = PrayerProvider.currentlyActive(context, settings, zone, now)
                    ?.takeIf { it.prayer != Prayer.SUNRISE }
                // Sunrise is no prayer; otherwise notify only if the user enabled
                // a reminder for this prayer. With the persistent notification on
                // AND a fully silent style, that single line carries the entry
                // info instead — a separate entry notification would be
                // redundant. An audible/vibrating style still needs the entry
                // notification as the alert carrier (it auto-clears).
                // Aḏān: dieselbe Weckkette, kein eigener Planer. Er haengt am
                // Eintritt des Gebets und ist unabhaengig davon, ob fuer das
                // Gebet eine Meldung gewaehlt ist.
                val adhanPlays = first && active != null && adhanDue(
                    prayerStartMillis = active.time.toInstant().toEpochMilli(),
                    nowMillis = now.toInstant().toEpochMilli(),
                ) && adhanPlan(settings.adhan, active.prayer.name)?.let { plan ->
                    AdhanService.allowedNow(context, plan) && AdhanService.play(context, plan, active.prayer.name)
                } == true
                // Laeuft der Aḏān, bleibt die Meldung still, statt ueber ihn zu klingeln.
                val entryStyle = entryStyleWithAdhan(settings.reminderStyle, adhanPlays)
                val styleSilent = entryStyle == de.gebetszeiten.data.AppSettings.STYLE_SILENT
                if (first && active != null && active.prayer.name in settings.reminders &&
                    (!settings.persistentNotification || !styleSilent)
                ) {
                    // Next transition (may be sunrise) ends this notification;
                    // the text line always names a real prayer.
                    // Keine Zeiten unter den aktuellen Einstellungen: keine
                    // Entry-Notification, da ohne Transition kein Ablaufzeitpunkt.
                    val transition = PrayerProvider.next(context, settings, zone, now)
                    if (transition != null) {
                        val nextPrayer = if (transition.prayer == Prayer.SUNRISE) {
                            PrayerProvider.next(context, settings, zone, transition.time)
                        } else {
                            transition
                        }
                        // With the persistent line on AND an audible style, the entry
                        // banner is only the alert carrier — let it auto-clear after a
                        // few minutes instead of lingering until the next transition,
                        // so it doesn't duplicate the persistent line all interval long.
                        PrayerNotifier.notifyPrayer(
                            context,
                            active,
                            settings.city,
                            nextPrayer,
                            entryClearAtMillis(
                                nowMillis = now.toInstant().toEpochMilli(),
                                transitionMillis = transition.time.toInstant().toEpochMilli(),
                                persistent = settings.persistentNotification,
                                audible = !styleSilent,
                            ),
                            entryStyle,
                            showVirtue = settings.showPrayerVirtue,
                            countdown = settings.countdownMode != de.gebetszeiten.data.AppSettings.COUNTDOWN_OFF,
                        )
                    }
                }
                val transitionNext = refreshOngoing(
                    context, settings, zone, now,
                    // Der zweite Wecker nimmt die Meldung des ersten nicht weg.
                    replacesEntry = first && styleSilent,
                )
                PrayerNotifier.updatePauseNotice(context, hasTimes = transitionNext != null)
                NextPrayerWidget.refreshAll(context)
                PrayerAlarmScheduler.scheduleNext(context, settings, zone)
                // Online-Flavor: amtlichen Cache auch ohne App-Öffnen frisch
                // halten — und zwar fuer ALLE Favoriten plus den aktiven Ort,
                // nicht nur fuer den aktiven. Genau EIN Abruf je Alarm, der
                // faelligste Ort (<60 Tage Abdeckung ohne eingebaute Tabelle,
                // oder gar keine Zeiten). Bewusst NACH Notification/Widget/Alarm, damit der
                // Gebets-Alarm nie auf das Netzwerk wartet.
                // Kommen Stufen- und Gebets-Wecker zusammen an, genuegt der
                // Abruf des ersten.
                if (first) PrayerProvider.refreshOfficial(context, settings)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val transitionGuard = TransitionGuard()
    }
}
