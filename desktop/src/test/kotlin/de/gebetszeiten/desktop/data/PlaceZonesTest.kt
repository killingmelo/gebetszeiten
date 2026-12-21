package de.gebetszeiten.desktop.data

import de.gebetszeiten.core.prayertimes.officialtimes.DiyanetPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStream
import java.time.Instant
import java.time.ZoneId

/** Mit den echten Ressourcen: Ortsindex, Zeitzonentabelle, Ortsliste. */
class PlaceZonesTest {

    private val open: (String) -> InputStream? = { PlaceZonesTest::class.java.classLoader.getResourceAsStream(it) }
    private val places = loadPlaces(open)
    private val zones = PlaceZones(places, open)
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun settings(p: DiyanetPlace) = DesktopSettings(
        placeName = p.name, latitude = p.latitude, longitude = p.longitude, diyanetId = p.diyanetId,
    )

    @Test
    fun zoneComesFromTheCountryOfThePlace() {
        val helsinki = searchPlaces(places, "helsinki").first()
        assertEquals(ZoneId.of("Europe/Helsinki"), zones.of(settings(helsinki)))
        // Aeltere Einstellungen ohne Diyanet-ID: ueber die Koordinaten.
        assertEquals(ZoneId.of("Europe/Helsinki"), zones.of(settings(helsinki).copy(diyanetId = null)))
        // Ortswechsel: kein alter Wert aus dem Zwischenspeicher.
        assertEquals(berlin, zones.of(settings(searchPlaces(places, "nürnberg").first())))
    }

    @Test
    fun ambiguousOrMissingPlaceKeepsThePcZone() {
        assertNull(zones.of(DesktopSettings()))
        assertNull(zones.of(settings(places.first { it.countryCode == "US" })))
    }

    @Test
    fun everyCountryOfTheIndexHasZonesTheJvmKnows() {
        val table = open("zones.tsv")!!.bufferedReader().readLines().associate { l -> l.split('\t').let { it[0] to it[1].split(',') } }
        assertEquals(emptySet<String>(), places.map { it.countryCode }.toSet() - table.keys)
        assertTrue(table.values.flatten().all { runCatching { ZoneId.of(it) }.isSuccess })
    }

    @Test
    fun zoneNoteOnlyWhenClocksDiffer() {
        val at = Instant.parse("2026-12-21T12:00:00Z")
        val helsinki = ZoneId.of("Europe/Helsinki")
        assertNull(zoneNote(berlin, ZoneId.of("Europe/Vienna"), at))
        assertEquals("Uhrzeiten in Ortszeit, dort 1 Stunde später als auf diesem PC", zoneNote(helsinki, berlin, at))
        assertEquals("Uhrzeiten in Ortszeit, dort 1 Stunde früher als auf diesem PC", zoneNote(berlin, helsinki, at))
    }

    @Test
    fun loviisaOffersPorvoo() {
        assertTrue(searchPlaces(places, "Loviisa").isEmpty())
        val s = substitutePlaces(open, places, "loviisa").first()
        assertEquals("Loviisa", s.city)
        assertEquals("PORVOO", s.place.name)
        assertEquals(32, s.distanceKm)
        assertTrue(substitutePlaces(open, places, "xqzxqz").isEmpty())
    }
}
