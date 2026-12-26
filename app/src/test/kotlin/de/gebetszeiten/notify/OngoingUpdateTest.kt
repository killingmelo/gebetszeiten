package de.gebetszeiten.notify

import de.gebetszeiten.data.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Die Daueranzeige bleibt nie auf einem vergangenen Gebet stehen (Meldung vom
 * 26.12.2026: „da steht immer noch die vorherige Zeit“).
 */
class OngoingUpdateTest {
    private val src = "src/main/kotlin/de/gebetszeiten"

    @Test fun `die Anzeige laeuft kurz nach ihrem Gebet ab`() {
        assertEquals(60_000 + ONGOING_GRACE_MILLIS, ongoingTimeoutMillis(160_000, 100_000))
        // Schon vorbei: nur noch die Frist, nie eine negative Dauer.
        assertEquals(ONGOING_GRACE_MILLIS, ongoingTimeoutMillis(100_000, 160_000))
    }

    @Test fun `die Meldung hat Ablauf und Rueckruf`() {
        val text = File("$src/notify/PrayerNotifier.kt").readText()
        assertTrue(text.contains(".setTimeoutAfter(ongoingTimeoutMillis("))
        assertTrue(text.contains(".setDeleteIntent(expiredIntent("))
    }

    @Test fun `nur refreshOngoing schreibt die Daueranzeige`() {
        val callers = File(src).walkTopDown().filter { it.extension == "kt" }
            .filter { it.readText().contains("PrayerNotifier.updateOngoing(") }.map { it.name }.toList()
        assertEquals(listOf("OngoingUpdate.kt"), callers)
    }

    @Test fun `die App zeigt erst und ruft dann ab`() {
        val text = File("$src/ui/PrayerViewModel.kt").readText().substringAfter("private suspend fun reschedule(")
        assertTrue(text.indexOf("show(app, value)") in 0 until text.indexOf("refreshOfficial("))
    }

    @Test fun `Tageszeiten in zwei Zeilen zu dreien`() {
        val day = listOf("a" to "1", "b" to "2", "c" to "3", "d" to "4", "e" to "5", "f" to "6")
        assertEquals("a 1 · b 2 · c 3\nd 4 · e 5 · f 6", dayText(day))
        assertNull(dayText(emptyList()))
    }

    @Test fun `Restzeit einschalten bringt sie auf den Sperrbildschirm`() {
        val off = AppSettings.DEFAULT.copy(countdownMode = AppSettings.COUNTDOWN_OFF, persistentNotification = false)
        assertTrue(off.withCountdownMode(AppSettings.PRECISION_EXACT).persistentNotification)
        // Wer die Anzeige danach abstellt, bekommt sie beim Wechsel der Art nicht zurück.
        val steps = off.copy(countdownMode = AppSettings.PRECISION_STEPS)
        assertFalse(steps.withCountdownMode(AppSettings.PRECISION_EXACT).persistentNotification)
        assertFalse(off.withCountdownMode(AppSettings.COUNTDOWN_OFF).persistentNotification)
    }

    @Test fun `Vorgaben lassen die Anzeige, wie sie war`() {
        val look = AppSettings.DEFAULT.liveLook()
        assertTrue(look.place && look.active && look.photo)
        assertFalse(AppSettings.DEFAULT.ongoingDay)
    }
}
