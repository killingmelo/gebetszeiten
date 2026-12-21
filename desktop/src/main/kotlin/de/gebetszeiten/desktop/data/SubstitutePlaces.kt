package de.gebetszeiten.desktop.data

import de.gebetszeiten.core.prayertimes.TextNormalize
import de.gebetszeiten.core.prayertimes.officialtimes.DiyanetPlace
import de.gebetszeiten.core.prayertimes.officialtimes.DiyanetPlaces
import java.io.IOException
import java.io.InputStream
import kotlin.math.roundToInt

/** Ein gesuchter Ort ohne Diyanet-Zeiten ([city]) und der naechste mit. */
data class Substitute(val city: String, val country: String, val place: DiyanetPlace, val distanceKm: Int)

/**
 * Ersatzorte fuer [query], wenn Diyanet den Ort nicht fuehrt (Loviisa ->
 * Porvoo, 32 km): sucht in der weltweiten Ortsliste der Handy-App
 * (`cities/cities.tsv`: name, asciiname, land, lat, lng[, region], nach Groesse
 * sortiert) und nimmt je Treffer den naechsten Diyanet-Ort, hoechstens
 * [DiyanetPlaces.SUGGEST_MAX_KM] entfernt. Liest die ganze Datei, also nicht
 * auf dem EDT aufrufen. Genaue Namen kommen vor Namensanfaengen.
 */
fun substitutePlaces(
    open: (String) -> InputStream?,
    places: List<DiyanetPlace>,
    query: String,
    limit: Int = 5,
): List<Substitute> {
    val q = TextNormalize.normalize(query)
    if (q.length < 3 || places.isEmpty()) return emptyList()
    // Weitere Namen (Alias, Name in der Ortsliste, Land): "Loviisa" steht dort als "Lovisa".
    val aliases = HashMap<String, String>()
    val exact = ArrayList<List<String>>()
    val prefix = ArrayList<List<String>>()
    try {
        open("cities/city-aliases.tsv")?.bufferedReader(Charsets.UTF_8)?.useLines { lines ->
            for (line in lines) {
                val c = line.split('\t')
                if (c.size >= 3 && TextNormalize.normalize(c[0]).startsWith(q)) aliases["${c[1]}|${c[2]}"] = c[0]
            }
        }
        open("cities/cities.tsv")?.bufferedReader(Charsets.UTF_8)?.useLines { lines ->
            for (line in lines) {
                val c = line.split('\t')
                if (c.size < 5) continue
                val name = TextNormalize.normalize(c[0])
                val ascii = TextNormalize.normalize(c[1])
                val alias = aliases["${c[0]}|${c[2]}"]
                when {
                    alias != null -> exact += listOf(alias) + c.drop(1)
                    name == q || ascii == q -> exact += c
                    prefix.size < 50 && (name.startsWith(q) || ascii.startsWith(q)) -> prefix += c
                }
            }
        }
    } catch (e: IOException) {
        return emptyList()
    }
    return (exact + prefix).asSequence().mapNotNull { c ->
        val lat = c[3].toDoubleOrNull() ?: return@mapNotNull null
        val lng = c[4].toDoubleOrNull() ?: return@mapNotNull null
        val place = DiyanetPlaces.nearest(places, lat, lng, DiyanetPlaces.SUGGEST_MAX_KM) ?: return@mapNotNull null
        Substitute(c[0], c[2], place, DiyanetPlaces.distanceKm(place, lat, lng).roundToInt())
    }.distinctBy { it.city to it.place.diyanetId }.take(limit).toList()
}
