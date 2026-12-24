package de.gebetszeiten.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PlaceIsChosenTest {

    @Test
    fun `der Werksort einer Neuinstallation geht nicht zur Uhr`() {
        assertFalse(AppSettings.DEFAULT.copy(onboardingDone = false, onboardingFresh = true).placeIsChosen())
    }

    @Test
    fun `nach der Ersteinrichtung und bei Bestandsnutzern schon`() {
        assertTrue(AppSettings.DEFAULT.copy(onboardingDone = true, onboardingFresh = true).placeIsChosen())
        assertTrue(AppSettings.DEFAULT.copy(onboardingDone = false, onboardingFresh = false).placeIsChosen())
    }

    @Test
    fun `der Ort geht auch ohne Online-Abruf zur Uhr`() {
        // Stuende der Aufruf hinter `canFetchOfficial`, erfuehre die Uhr bei
        // abgeschaltetem Abruf nie von einem Ortswechsel.
        val text = File("src/main/kotlin/de/gebetszeiten/prayer/PrayerProvider.kt").readText()
        val rumpf = text.substringAfter("suspend fun refreshOfficial(")
        val ort = rumpf.indexOf("syncPlaceToWear(")
        val bremse = rumpf.indexOf("if (!settings.canFetchOfficial()) return")
        assertTrue("syncPlaceToWear fehlt in refreshOfficial", ort >= 0)
        assertTrue("syncPlaceToWear steht hinter der Abruf-Bremse", ort < bremse)
    }
}
