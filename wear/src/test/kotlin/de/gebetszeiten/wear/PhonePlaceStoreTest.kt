package de.gebetszeiten.wear

import androidx.datastore.preferences.core.mutablePreferencesOf
import de.gebetszeiten.wear.SyncDecision.PhonePlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Der Weg des Orts durch die gespeicherten Einstellungen der Uhr, auf echten
 *  [androidx.datastore.preferences.core.Preferences], ohne Context. */
class PhonePlaceStoreTest {

    private val koeln = PhonePlace(50.9375, 6.9603, "Köln", "Europe/Berlin")
    private val helsinki = PhonePlace(60.1699, 24.9384, "Helsinki", "Europe/Helsinki")
    private val ankara = WearCities.all.first { it.name == "Ankara" }

    @Test
    fun `ab Werk uebernimmt die Uhr jeden Ortswechsel des Telefons`() {
        val prefs = mutablePreferencesOf()
        assertTrue(WearSettings.applyPhonePlace(prefs, koeln, direct = true))
        assertEquals(koeln, WearSettings.activePlaceOf(prefs))
        assertTrue(WearSettings.applyPhonePlace(prefs, helsinki, direct = true))
        assertEquals(helsinki, WearSettings.activePlaceOf(prefs))
    }

    @Test
    fun `derselbe Ort noch einmal ist keine Aenderung`() {
        val prefs = mutablePreferencesOf()
        WearSettings.applyPhonePlace(prefs, koeln, direct = true)
        assertFalse(WearSettings.applyPhonePlace(prefs, koeln, direct = true))
    }

    @Test
    fun `ein an der Uhr gewaehlter Ort bleibt, bis die Uhr wieder folgt`() {
        val prefs = mutablePreferencesOf()
        WearSettings.applyPhonePlace(prefs, koeln, direct = true)
        WearSettings.setOwnPlace(prefs, ankara)
        assertFalse(WearSettings.applyPhonePlace(prefs, helsinki, direct = true))
        assertEquals("Ankara", WearSettings.activePlaceOf(prefs)?.city)

        // Wieder einschalten: sofort der inzwischen gemeldete Telefon-Ort.
        WearSettings.setFollowPhone(prefs, true)
        assertEquals(helsinki, WearSettings.activePlaceOf(prefs))
    }

    @Test
    fun `Ausschalten behaelt den Ort, den die Uhr gerade zeigt`() {
        val prefs = mutablePreferencesOf()
        WearSettings.applyPhonePlace(prefs, koeln, direct = true)
        WearSettings.setFollowPhone(prefs, false)
        WearSettings.applyPhonePlace(prefs, helsinki, direct = true)
        assertEquals(koeln, WearSettings.activePlaceOf(prefs))
    }

    @Test
    fun `das alte Zeiten-Paket wirft die Uhr nicht auf den vorigen Ort zurueck`() {
        val prefs = mutablePreferencesOf()
        assertTrue(WearSettings.applyPhonePlace(prefs, koeln, direct = false))
        WearSettings.applyPhonePlace(prefs, helsinki, direct = true)
        assertFalse(WearSettings.applyPhonePlace(prefs, koeln, direct = false))
        assertEquals(helsinki, WearSettings.activePlaceOf(prefs))
    }

    @Test
    fun `ein Ort ohne Zeitzone loescht die des vorigen`() {
        val prefs = mutablePreferencesOf()
        WearSettings.applyPhonePlace(prefs, helsinki, direct = true)
        WearSettings.applyPhonePlace(prefs, koeln.copy(zone = null), direct = true)
        assertEquals(null, WearSettings.activePlaceOf(prefs)?.zone)
    }

    @Test
    fun `das Manifest laesst alle drei DataItems durch`() {
        // Ohne Filter feuert onDataChanged nie, und nichts meldet den Ausfall.
        val manifest = File("src/main/AndroidManifest.xml").readText()
        with(de.gebetszeiten.core.prayertimes.officialtimes.WearSyncContract) {
            listOf(PATH, PATH_OFFSETS, PATH_PLACE).forEach {
                assertTrue("$it fehlt im Manifest", manifest.contains("android:path=\"$it\""))
            }
        }
    }
}
