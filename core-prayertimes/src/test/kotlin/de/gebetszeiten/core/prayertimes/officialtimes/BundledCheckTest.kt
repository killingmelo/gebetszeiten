package de.gebetszeiten.core.prayertimes.officialtimes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Orte mit eingebauter Tabelle fragen nur etwa einmal im Monat nach Korrekturen. */
class BundledCheckTest {

    private val today = LocalDate.of(2027, 1, 10)
    private val now = 1_800_000_000_000L
    private val day = 24 * 60 * 60 * 1000L
    private val koeln = 50.94 to 6.96
    private val mekka = 21.42 to 39.83
    private val jahr2027 = BundledCoverage(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31))

    private fun due(
        ort: Pair<Double, Double>,
        bis: LocalDate?,
        geladen: Long? = null,
        versuch: Long? = null,
        fehler: String? = null,
    ) = DueLocation(ort.first, ort.second, false, bis, versuch, fehler, geladen)

    private fun ziel(vararg orte: DueLocation, heute: LocalDate = today, deckung: BundledCoverage = jahr2027, force: Boolean = false) =
        chooseTarget(orte.toList(), koeln, force, heute, now, BundledPlaces(deckung) { lat, _ -> lat > 45 })

    @Test fun `knappe Zeiten loesen in Deutschland keinen Abruf aus, im Ausland schon`() {
        val knapp = today.plusDays(20)
        assertNull(ziel(due(koeln, knapp, geladen = now - day, versuch = now - day)))
        assertEquals(mekka, ziel(due(mekka, knapp, geladen = now - day, versuch = now - day)))
    }

    @Test fun `noch nie abgerufen - einmal holen`() {
        assertEquals(koeln, ziel(due(koeln, null)))
    }

    @Test fun `nach dreissig Tagen fragt die App nach Korrekturen, auch bei voller Abdeckung`() {
        val voll = LocalDate.of(2027, 12, 31)
        assertNull(ziel(due(koeln, voll, geladen = now - 30 * day + 1)))
        assertEquals(koeln, ziel(due(koeln, voll, geladen = now - 30 * day)))
    }

    @Test fun `ein Abgleich vom Telefon zaehlt wie ein eigener Abruf`() {
        // Der Abgleich verbucht keinen Versuch, nur den Stand.
        assertNull(ziel(due(koeln, today.plusDays(5), geladen = now - 3 * day, versuch = null)))
    }

    @Test fun `ein Fehlschlag wartet einen Tag, ein junger Stand wiegt schwerer`() {
        assertNull(ziel(due(koeln, null, versuch = now - day + 1, fehler = "Kein Netz")))
        assertEquals(koeln, ziel(due(koeln, null, versuch = now - day, fehler = "Kein Netz")))
        assertNull(ziel(due(koeln, today.plusDays(5), geladen = now - 5 * day, versuch = now - 2 * day, fehler = "Kein Netz")))
    }

    @Test fun `Jetzt aktualisieren ruft trotzdem ab`() {
        assertEquals(koeln, ziel(due(koeln, today.plusDays(90), geladen = now, versuch = now), force = true))
    }

    @Test fun `laeuft die Tabelle aus, gilt wieder die alte Regel`() {
        val heute = LocalDate.of(2027, 11, 2)
        assertEquals(koeln, ziel(due(koeln, LocalDate.of(2027, 12, 31), geladen = now - day, versuch = now - day), heute = heute))
        assertNull(ziel(due(koeln, LocalDate.of(2027, 12, 31), geladen = now - day, versuch = now - day), heute = heute.minusDays(1)))
    }

    @Test fun `beginnt die Tabelle erst morgen, muss das Geladene bis dahin reichen`() {
        val silvester = LocalDate.of(2026, 12, 31)
        assertNull(ziel(due(koeln, silvester, geladen = now - day, versuch = now - day), heute = silvester))
        // Ein Tag Luecke: hier fehlten Zeiten, also abrufen wie frueher.
        assertEquals(koeln, ziel(due(koeln, silvester.minusDays(1), geladen = now - day, versuch = now - day), heute = silvester.minusDays(1)))
    }

    @Test fun `eine vorgestellte Uhr sperrt den Ort nicht fuer immer`() {
        assertTrue(needsCorrectionCheck(now + 400 * day, now + 400 * day, false, now))
    }

    @Test fun `dueOrder reicht den Stand durch, aber nur mit Zeiten`() {
        fun head(last: LocalDate?) = CacheHeader(koeln.first, koeln.second, 1, last, last, 123L, null, null)
        fun eins(last: LocalDate?) =
            CacheStore.dueOrder(listOf(RawEntry(head(last), "")), emptyList(), koeln, today).single().updatedEpochMs
        assertEquals(123L, eins(today))
        assertNull(eins(null))
    }

    @Test fun `die Abdeckungszeile liest beide Tage und verzeiht Unlesbares`() {
        assertEquals(jahr2027, parseBundledCoverage(sequenceOf("", "2027-01-01\t2027-12-31")))
        assertNull(parseBundledCoverage(sequenceOf("2027-01-01")))
        assertNull(parseBundledCoverage(sequenceOf("x\t2027-12-31")))
        assertNull(parseBundledCoverage(sequenceOf("2027-12-31\t2027-01-01")))
    }

    @Test fun `until nennt nur Tabellen, die heute schon gelten`() {
        val orte = BundledPlaces(jahr2027) { lat, _ -> lat > 45 }
        assertEquals(jahr2027.last, orte.until(koeln.first, koeln.second, today))
        assertNull(orte.until(mekka.first, mekka.second, today))
        assertNull(orte.until(koeln.first, koeln.second, LocalDate.of(2026, 12, 31)))
        assertFalse(orte.isBundled(mekka.first, mekka.second))
    }
}
