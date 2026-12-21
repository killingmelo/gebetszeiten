package de.gebetszeiten.prayer

import de.gebetszeiten.core.prayertimes.commonZone
import de.gebetszeiten.data.AppSettings
import java.time.Instant
import java.time.ZoneId
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Zeitzone des gewählten Orts.
 *
 * Amtliche Zeiten sind Ortszeit: „ʿIšāʾ 17:42“ für Helsinki heißt 17:42
 * Helsinki-Zeit. Bis Dezember 2026 hat die App jede Tabellenzeit in der
 * Zeitzone des TELEFONS gelesen. Wer Helsinki von Deutschland aus wählte,
 * bekam Restzeit und Alarm eine Stunde zu spät. Jetzt gilt die Zeitzone des
 * Orts, abgeleitet aus seinem Land.
 *
 * Nur wenn das Land eindeutig ist: Länder mit mehreren Zeitzonen, deren
 * Uhren sich im kommenden Jahr unterscheiden (USA, Russland, Brasilien …),
 * und Orte ohne Land (manuelle Koordinaten) bleiben bei der Zeitzone des
 * Telefons, also beim alten Verhalten.
 */
object PlaceZone {

    /** Die eine Zeitzone unter [candidates], wenn alle im kommenden Jahr
     *  dieselbe Uhrzeit zeigen (Deutschland: Berlin und Büsingen), sonst `null`. */
    internal fun pick(candidates: List<String>, from: Instant = Instant.now()): ZoneId? = commonZone(candidates, from)

    private val cache = ConcurrentHashMap<String, Optional<ZoneId>>()

    /** Für Tests austauschbar; auf dem Gerät fragt es ICU nach den Zeitzonen des Lands. */
    internal var zonesOfCountry: (String) -> List<String> = { cc ->
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                android.icu.util.TimeZone.getAvailableIDs(
                    android.icu.util.TimeZone.SystemTimeZoneType.CANONICAL_LOCATION,
                    cc,
                    null,
                ).toList()
            } else {
                // Android 8: die Abfrage nach Art gibt es erst ab 9. Diese liefert
                // auch Alias-Namen (Europe/Busingen neben Berlin); [pick] fasst
                // gleich gehende Zonen ohnehin zusammen.
                android.icu.util.TimeZone.getAvailableIDs(cc).toList()
            }
        }.getOrDefault(emptyList())
    }

    fun forCountry(country: String?): ZoneId? {
        val cc = country?.trim()?.uppercase()?.takeIf { it.length == 2 } ?: return null
        return cache.getOrPut(cc) { Optional.ofNullable(pick(zonesOfCountry(cc))) }.orElse(null)
    }

    internal fun clearCache() = cache.clear()
}

/** Land des aktuellen Orts. Altbestand ohne gespeichertes Land: aus einem
 *  Favoriten oder zuletzt gewählten Ort an denselben Koordinaten. */
fun AppSettings.placeCountry(): String? =
    country?.ifBlank { null }
        ?: (favorites.map { it.city } + recentPlaces)
            .firstOrNull { abs(it.latitude - latitude) < 1e-4 && abs(it.longitude - longitude) < 1e-4 }
            ?.country?.ifBlank { null }

/** Die Zeitzone des Orts, wenn sie sich aus dem Land eindeutig ergibt; sonst `null`. */
fun AppSettings.placeZoneOrNull(): ZoneId? = PlaceZone.forCountry(placeCountry())

/** Die Zeitzone, in der die Zeiten dieses Orts gelten. */
fun AppSettings.zone(): ZoneId = placeZoneOrNull() ?: ZoneId.systemDefault()
