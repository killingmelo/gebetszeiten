package de.gebetszeiten.prayer

import de.gebetszeiten.core.prayertimes.officialtimes.SixTimes
import de.gebetszeiten.core.prayertimes.zoneDifferenceMinutes
import de.gebetszeiten.core.prayertimes.zoneDifferenceText
import de.gebetszeiten.data.AppSettings
import de.gebetszeiten.data.City
import de.gebetszeiten.data.Favorite
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class PlaceZoneTest {

    private val helsinki = ZoneId.of("Europe/Helsinki")
    private val berlin = ZoneId.of("Europe/Berlin")
    private val at = Instant.parse("2026-12-18T12:00:00Z")

    @Before
    fun fakeIcu() {
        PlaceZone.clearCache()
        PlaceZone.zonesOfCountry = { cc ->
            when (cc) {
                "FI" -> listOf("Europe/Helsinki")
                "DE" -> listOf("Europe/Berlin", "Europe/Busingen")
                "US" -> listOf("America/New_York", "America/Los_Angeles")
                else -> emptyList()
            }
        }
    }

    @After
    fun reset() = PlaceZone.clearCache()

    @Test
    fun `ein Land mit einer Zeitzone`() {
        assertEquals(helsinki, PlaceZone.forCountry("FI"))
        assertEquals(helsinki, PlaceZone.forCountry(" fi "))
    }

    @Test
    fun `mehrere Zeitzonen mit gleicher Uhr gelten als eine`() {
        assertEquals(berlin, PlaceZone.pick(listOf("Europe/Berlin", "Europe/Busingen"), at))
    }

    @Test
    fun `mehrere verschiedene Zeitzonen ergeben keine`() {
        assertNull(PlaceZone.forCountry("US"))
        assertNull(PlaceZone.forCountry("XX"))
        assertNull(PlaceZone.forCountry(null))
        assertNull(PlaceZone.forCountry(""))
    }

    @Test
    fun `Helsinki-Zeiten fallen auf Helsinki-Zeit, auch wenn das Telefon in Berlin steht`() {
        val settings = AppSettings(latitude = 60.17, longitude = 24.94, city = "Helsinki", country = "FI")
        val isha = LocalTime.of(17, 42)
        val six = SixTimes(LocalTime.of(6, 50), LocalTime.of(9, 20), LocalTime.of(12, 20), LocalTime.of(13, 20), LocalTime.of(15, 10), isha)
        val day = six.toDaily(LocalDate.of(2026, 12, 18), settings.zone())
        // 17:42 in Helsinki ist 16:42 in Berlin.
        assertEquals(ZonedDateTime.of(2026, 12, 18, 16, 42, 0, 0, berlin).toInstant(), day.isha.toInstant())
        // Die angezeigte Uhrzeit bleibt die amtliche.
        assertEquals(isha, day.isha.toLocalTime())
    }

    @Test
    fun `Altbestand ohne Land nimmt es vom Favoriten an denselben Koordinaten`() {
        val helsinkiCity = City("Helsinki", "FI", 60.16952, 24.93545)
        val settings = AppSettings(
            latitude = 60.16952,
            longitude = 24.93545,
            city = "Helsinki",
            favorites = listOf(Favorite(helsinkiCity, 0L)),
        )
        assertEquals("FI", settings.placeCountry())
        assertEquals(helsinki, settings.zone())
    }

    @Test
    fun `ohne Land bleibt es bei der Zeitzone des Telefons`() {
        val settings = AppSettings(latitude = 60.0, longitude = 25.0, city = "irgendwo")
        assertNull(settings.placeCountry())
        assertEquals(ZoneId.systemDefault(), settings.zone())
    }

    @Test
    fun `Unterschied und Wortlaut`() {
        assertEquals(60, zoneDifferenceMinutes(helsinki, berlin, at))
        assertEquals(-60, zoneDifferenceMinutes(berlin, helsinki, at))
        assertEquals(0, zoneDifferenceMinutes(berlin, berlin, at))
        assertEquals("1 Stunde", zoneDifferenceText(60))
        assertEquals("2 Stunden", zoneDifferenceText(-120))
        assertEquals("4 Stunden 30 Minuten", zoneDifferenceText(270))
        assertEquals("30 Minuten", zoneDifferenceText(30))
    }
}
