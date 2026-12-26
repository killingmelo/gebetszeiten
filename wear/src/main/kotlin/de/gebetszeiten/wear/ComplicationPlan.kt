package de.gebetszeiten.wear

import de.gebetszeiten.core.prayertimes.Prayer
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime

/** So viele Tage gibt die Komplikation dem Zifferblatt auf einmal mit. */
internal const val PLAN_DAYS_CLOCK = 7

/** Restzeit braucht je Tag rund 24 Eintraege statt fuenf, daher kuerzer. */
internal const val PLAN_DAYS_REMAINING = 3

/** Was im Feld steht. */
internal sealed interface PlanText {
    /** Die Uhrzeit des Gebets. */
    data object Clock : PlanText

    /** Volle Stunden, abgerundet („3+ Std“). */
    data class Hours(val hours: Long) : PlanText

    /** Die letzte Stunde: Minuten, gezaehlt vom System. */
    data object Minutes : PlanText
}

internal data class PlanEntry(
    val from: Instant,
    val until: Instant,
    val prayer: Prayer,
    val at: ZonedDateTime,
    val text: PlanText,
)

/**
 * Was die Komplikation wann zeigt, lueckenlos vom Zeitpunkt [now] bis zum
 * letzten Gebet in [upcoming]: jedes Gebet gilt ab dem Beginn des vorigen.
 * Das Zifferblatt waehlt den passenden Eintrag selbst, die App laeuft dafuer
 * nicht. Reine Funktion, damit die Grenzen ohne Uhr pruefbar sind.
 */
internal fun complicationPlan(
    upcoming: List<Pair<Prayer, ZonedDateTime>>,
    now: ZonedDateTime,
    showRemaining: Boolean,
): List<PlanEntry> {
    val plan = mutableListOf<PlanEntry>()
    // Etwas Vorlauf: das Zifferblatt darf keinen Augenblick ohne Eintrag sein.
    var from = now.toInstant().minus(Duration.ofMinutes(5))
    for ((prayer, at) in upcoming) {
        val end = at.toInstant()
        if (!from.isBefore(end)) continue
        if (showRemaining) {
            var start = from
            while (start.isBefore(end)) {
                // Abgerundet: „3+ Std“ heisst mehr als drei volle Stunden,
                // genau auf 3:00 beginnt der Eintrag „2+ Std“.
                val rest = Duration.between(start, end)
                val hours = (rest.toMillis() - 1) / Duration.ofHours(1).toMillis()
                val until = end.minus(Duration.ofHours(hours))
                plan += PlanEntry(start, until, prayer, at, if (hours == 0L) PlanText.Minutes else PlanText.Hours(hours))
                start = until
            }
        } else {
            plan += PlanEntry(from, end, prayer, at, PlanText.Clock)
        }
        from = end
    }
    return plan
}
