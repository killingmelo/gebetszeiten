package de.gebetszeiten.core.prayertimes

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/**
 * Die eine Zeitzone unter [ids], wenn alle im kommenden Jahr dieselbe Uhrzeit
 * zeigen (Deutschland: Berlin und Büsingen), sonst `null`. Gemeinsam für
 * Handy-App und Windows-Programm; woher die Kennungen stammen, ist deren Sache.
 */
fun commonZone(ids: List<String>, from: Instant = Instant.now()): ZoneId? {
    val zones = ids.mapNotNull { runCatching { ZoneId.of(it) }.getOrNull() }
    val first = zones.firstOrNull() ?: return null
    for (day in 0L..366L) {
        val t = from.plus(Duration.ofDays(day))
        val offset = first.rules.getOffset(t)
        if (zones.any { it.rules.getOffset(t) != offset }) return null
    }
    return first
}

/** Um wie viele Minuten die Uhr am Ort der des Geräts voraus ist (Helsinki
 *  gegen Berlin: +60). 0, wenn beide gleich gehen. */
fun zoneDifferenceMinutes(place: ZoneId, device: ZoneId, at: Instant): Int =
    (place.rules.getOffset(at).totalSeconds - device.rules.getOffset(at).totalSeconds) / 60

/** „1 Stunde“, „2 Stunden“, „4 Stunden 30 Minuten“, „30 Minuten“. */
fun zoneDifferenceText(minutes: Int): String {
    val m = abs(minutes)
    val h = m / 60
    val rest = m % 60
    val hours = when (h) { 0 -> null; 1 -> "1 Stunde"; else -> "$h Stunden" }
    val mins = if (rest == 0) null else "$rest Minuten"
    return listOfNotNull(hours, mins).joinToString(" ")
}
