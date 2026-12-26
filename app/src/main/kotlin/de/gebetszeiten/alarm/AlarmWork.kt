package de.gebetszeiten.alarm

import java.util.concurrent.atomic.AtomicLong

/** Was der Empfänger bei einem Wecker zu tun hat. */
internal enum class AlarmWork {
    /** Vorlauf-Erinnerung, sonst nichts. */
    PRE,

    /** Nur neu zeichnen: Daueranzeige und Widgets. */
    REDRAW,

    /** Ein Gebet hat begonnen: Aḏān, Meldung, dann neu zeichnen. */
    TRANSITION,
}

/**
 * Welche Arbeit zu [action] gehört.
 *
 * Hersteller mit scharfer Akku-Verwaltung stellen Wecker verspätet zu. Kommt
 * der Stufen-Wecker oder das Ablaufen der Daueranzeige erst NACH dem Übergang
 * an ([transitionAtMillis]), holt er ihn nach. Sonst stünde dort weiter
 * „Maġrib um 16:31“, obwohl Maġrib längst begonnen hat (Meldung des Nutzers
 * vom 26.12.2026), und der Stufen-Wecker plante den überfälligen
 * Gebets-Wecker sogar weg.
 */
internal fun alarmWork(action: String?, transitionAtMillis: Long?, nowMillis: Long): AlarmWork = when (action) {
    PrayerAlarmScheduler.ACTION_PRE_REMINDER -> AlarmWork.PRE
    PrayerAlarmScheduler.ACTION_DISPLAY_STEP, PrayerAlarmScheduler.ACTION_DISPLAY_EXPIRED ->
        if (transitionAtMillis != null && transitionAtMillis <= nowMillis) AlarmWork.TRANSITION else AlarmWork.REDRAW
    else -> AlarmWork.TRANSITION
}

/**
 * Merkt sich den zuletzt gemeldeten Übergang. Kommen verspäteter Stufen- und
 * Gebets-Wecker kurz hintereinander, klingelt nur der erste; der zweite
 * zeichnet nur neu. Nur im Speicher: stirbt der Prozess genau dazwischen,
 * meldet er ein zweites Mal, statt einmal zu wenig.
 */
internal class TransitionGuard {
    private val last = AtomicLong(Long.MIN_VALUE)

    /** `true` für den ersten Aufruf zu [transitionAtMillis]; ohne Angabe immer. */
    fun claim(transitionAtMillis: Long?): Boolean =
        transitionAtMillis == null || last.getAndSet(transitionAtMillis) != transitionAtMillis
}
