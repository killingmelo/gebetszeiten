package de.gebetszeiten.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class WearZoneTest {

    @Test
    fun `gespeicherte Zeitzone gilt, fehlende oder kaputte heisst Zeitzone der Uhr`() {
        assertEquals(ZoneId.of("Europe/Helsinki"), WearSettings.zoneOf("Europe/Helsinki"))
        assertEquals(ZoneId.systemDefault(), WearSettings.zoneOf(null))
        assertEquals(ZoneId.systemDefault(), WearSettings.zoneOf("Mond/Krater"))
    }

    @Test
    fun `jeder Ort der Uhr-Liste hat eine gueltige Zeitzone seines Lands`() {
        val zones = WearCities.all.associate { it.name to it.zone }
        zones.values.forEach { ZoneId.of(it) }
        assertEquals("Europe/Istanbul", zones["Istanbul"])
        assertEquals("Europe/Vienna", zones["Wien"])
        assertEquals("Europe/Zurich", zones["Zürich"])
        assertEquals("Europe/Berlin", zones["Nürnberg"])
        assertTrue(zones.values.toSet().size == 4)
    }

    @Test
    fun `Payload ohne Zeitzone bleibt null`() {
        val p = SyncDecision.Payload(scheduleText = "x", lat = 60.17, lng = 24.94, city = "Helsinki")
        assertEquals(null, p.zone)
    }
}
