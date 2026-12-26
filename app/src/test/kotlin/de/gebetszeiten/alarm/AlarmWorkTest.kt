package de.gebetszeiten.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verspätete Wecker holen den Übergang nach, melden ihn aber nur einmal. */
class AlarmWorkTest {
    private val maghrib = 1_000_000L

    @Test fun `Stufe vor dem Gebet zeichnet nur neu`() {
        assertEquals(AlarmWork.REDRAW, alarmWork(PrayerAlarmScheduler.ACTION_DISPLAY_STEP, maghrib, maghrib - 1))
    }

    @Test fun `verspaetete Stufe holt das Gebet nach`() {
        assertEquals(AlarmWork.TRANSITION, alarmWork(PrayerAlarmScheduler.ACTION_DISPLAY_STEP, maghrib, maghrib))
        assertEquals(AlarmWork.TRANSITION, alarmWork(PrayerAlarmScheduler.ACTION_DISPLAY_STEP, maghrib, maghrib + 60_000))
    }

    @Test fun `abgelaufene Anzeige holt nach, weggewischte nicht`() {
        assertEquals(AlarmWork.TRANSITION, alarmWork(PrayerAlarmScheduler.ACTION_DISPLAY_EXPIRED, maghrib, maghrib + 30_000))
        assertEquals(AlarmWork.REDRAW, alarmWork(PrayerAlarmScheduler.ACTION_DISPLAY_EXPIRED, maghrib, maghrib - 30_000))
    }

    @Test fun `Wecker aus einer aelteren Fassung ohne Angabe bleiben wie bisher`() {
        assertEquals(AlarmWork.REDRAW, alarmWork(PrayerAlarmScheduler.ACTION_DISPLAY_STEP, null, maghrib))
        assertEquals(AlarmWork.TRANSITION, alarmWork(PrayerAlarmScheduler.ACTION_PRAYER, null, maghrib))
    }

    @Test fun `Vorlauf bleibt Vorlauf`() {
        assertEquals(AlarmWork.PRE, alarmWork(PrayerAlarmScheduler.ACTION_PRE_REMINDER, null, maghrib))
    }

    @Test fun `derselbe Uebergang meldet nur einmal`() {
        val guard = TransitionGuard()
        assertTrue(guard.claim(maghrib))
        assertFalse(guard.claim(maghrib))
        assertTrue(guard.claim(maghrib + 1))
        assertTrue(guard.claim(null))
    }
}
