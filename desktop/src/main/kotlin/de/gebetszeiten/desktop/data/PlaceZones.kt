package de.gebetszeiten.desktop.data

import de.gebetszeiten.core.prayertimes.commonZone
import de.gebetszeiten.core.prayertimes.officialtimes.DiyanetPlace
import de.gebetszeiten.core.prayertimes.officialtimes.DiyanetPlaces
import de.gebetszeiten.core.prayertimes.zoneDifferenceMinutes
import de.gebetszeiten.core.prayertimes.zoneDifferenceText
import java.io.IOException
import java.io.InputStream
import java.time.Instant
import java.time.ZoneId

/**
 * Zeitzone des gewaehlten Orts, wie in der Handy-App: amtliche Zeiten sind
 * Ortszeit, also gilt die Uhr des Orts und nicht die des PCs. Das Land kommt
 * aus dem Diyanet-Ortsindex, die Zeitzonen je Land aus `zones.tsv`
 * (tools/zones/build_zones.mjs). Bei Laendern mit verschieden gehenden Uhren
 * (USA, Russland …) und unbekannten Orten bleibt es bei der Zone des PCs.
 */
class PlaceZones(private val places: List<DiyanetPlace>, open: (String) -> InputStream?) {

    private val idsByCountry: Map<String, List<String>> = try {
        open("zones.tsv")?.bufferedReader(Charsets.UTF_8)?.useLines { lines ->
            lines.map { it.trim().split('\t') }.filter { it.size == 2 }.associate { it[0] to it[1].split(',') }
        }.orEmpty()
    } catch (e: IOException) {
        emptyMap()
    }

    // Nur der zuletzt gefragte Ort: der Takt fragt mindestens jede Minute.
    private var last: Pair<Triple<Int?, Double?, Double?>, ZoneId?>? = null

    /** `null`: nicht eindeutig oder kein Ort. */
    @Synchronized
    fun of(s: DesktopSettings): ZoneId? {
        val key = Triple(s.diyanetId, s.latitude, s.longitude)
        last?.let { (k, z) -> if (k == key) return z }
        return country(s)?.let { idsByCountry[it] }?.let { commonZone(it) }.also { last = key to it }
    }

    private fun country(s: DesktopSettings): String? {
        val (lat, lng) = s.coords ?: return null
        val place = s.diyanetId?.let { id -> places.firstOrNull { it.diyanetId == id } }
            ?: DiyanetPlaces.nearest(places, lat, lng)
        return place?.countryCode
    }
}

/** Hinweis im Tages-Popup, wenn am Ort eine andere Uhrzeit gilt als am PC; sonst `null`. */
fun zoneNote(place: ZoneId, device: ZoneId, at: Instant): String? {
    val diff = zoneDifferenceMinutes(place, device, at)
    if (diff == 0) return null
    return "Uhrzeiten in Ortszeit, dort ${zoneDifferenceText(diff)} ${if (diff > 0) "später" else "früher"} als auf diesem PC"
}
