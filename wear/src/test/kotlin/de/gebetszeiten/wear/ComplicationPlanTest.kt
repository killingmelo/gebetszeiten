package de.gebetszeiten.wear

import de.gebetszeiten.core.prayertimes.DailyPrayerTimes
import de.gebetszeiten.core.prayertimes.Prayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Der Zeitplan, den die Komplikation dem Zifferblatt mitgibt. Eine Luecke
 * oder ein falscher Rand hiesse: ueber Stunden das falsche Gebet am Handgelenk.
 */
class ComplicationPlanTest {

    private val zone: ZoneId = ZoneId.of("Europe/Berlin")

    private fun tag(d: LocalDate): DailyPrayerTimes {
        fun t(hhmm: String) = ZonedDateTime.of(d, LocalTime.parse(hhmm), zone)
        return DailyPrayerTimes(d, zone, t("06:13"), t("08:04"), t("12:21"), t("14:09"), t("16:28"), t("18:06"))
    }

    private fun tage(start: LocalDate, n: Int) = (0L until n).map { tag(start.plusDays(it)) }

    private fun plan(now: ZonedDateTime, days: Int, remaining: Boolean) =
        complicationPlan(mergeUpcoming(tage(now.toLocalDate(), days), now, days * 5), now, remaining)

    /** Wie das Zifferblatt waehlt: Beginn eingeschlossen, Ende nicht. */
    private fun List<PlanEntry>.at(t: ZonedDateTime) =
        single { !t.toInstant().isBefore(it.from) && t.toInstant().isBefore(it.until) }

    @Test fun `zu jeder Minute gilt genau ein Eintrag, und zwar das naechste Gebet`() {
        // Ueber die Zeitumstellung am 28.03.2027 hinweg.
        val now = ZonedDateTime.of(LocalDate.of(2027, 3, 26), LocalTime.of(13, 0), zone)
        for (remaining in listOf(false, true)) {
            val days = if (remaining) PLAN_DAYS_REMAINING else PLAN_DAYS_CLOCK
            val plan = plan(now, days, remaining)
            val alle = mergeUpcoming(tage(now.toLocalDate(), days), now, days * 5)
            var t = now
            while (t.isBefore(alle.last().second)) {
                val entry = plan.at(t)
                val soll = alle.first { it.second.isAfter(t) }
                assertEquals("$remaining $t", soll, entry.prayer to entry.at)
                val rest = Duration.between(t, entry.at)
                when (val text = entry.text) {
                    PlanText.Clock -> assertFalse(remaining)
                    PlanText.Minutes -> assertTrue("$t", rest <= Duration.ofHours(1))
                    // Wie bisher: ueber h und bis einschliesslich h+1 Stunden.
                    is PlanText.Hours -> {
                        assertTrue("$t ${text.hours}", rest > Duration.ofHours(text.hours))
                        assertTrue("$t ${text.hours}", rest <= Duration.ofHours(text.hours + 1))
                    }
                }
                t = t.plusMinutes(1)
            }
        }
    }

    @Test fun `ein Plan reicht mehrere Tage und bleibt klein`() {
        val now = ZonedDateTime.of(LocalDate.of(2026, 12, 26), LocalTime.of(0, 1), zone)
        assertEquals(35, plan(now, PLAN_DAYS_CLOCK, false).size)
        val rest = plan(now, PLAN_DAYS_REMAINING, true)
        assertTrue("${rest.size}", rest.size in 50..85)
    }

    @Test fun `genau zum Gebet steht schon das naechste`() {
        val now = ZonedDateTime.of(LocalDate.of(2026, 12, 26), LocalTime.of(12, 21), zone)
        assertEquals(Prayer.ASR, plan(now, 7, false).at(now).prayer)
    }

    @Test fun `ohne Zeiten kein Plan`() {
        assertTrue(complicationPlan(emptyList(), ZonedDateTime.now(zone), true).isEmpty())
    }

    @Test fun `eine Luecke beendet den Plan, statt uebermorgen als naechstes zu zeigen`() {
        val d = LocalDate.of(2026, 12, 26)
        val now = ZonedDateTime.of(d, LocalTime.NOON, zone)
        fun letzter(vararg tage: DailyPrayerTimes?) = mergeUpcoming(tage.toList(), now, 99).lastOrNull()?.second?.toLocalDate()
        assertEquals(d.plusDays(1), letzter(tag(d), tag(d.plusDays(1)), null, tag(d.plusDays(3))))
        assertEquals(d, letzter(tag(d), null, tag(d.plusDays(2))))
        assertEquals(null, letzter(null, null, tag(d.plusDays(2))))
    }

    @Test fun `Komplikation und Kachel zeichnen nur und rufen nie ab`() {
        for (name in listOf("PrayerComplicationService", "PrayerTileService")) {
            val quelle = File("src/main/kotlin/de/gebetszeiten/wear/$name.kt").readText()
            assertFalse(name, Regex("""(launchWearRefresh|refreshWearOfficial)\(""").containsMatchIn(quelle))
        }
    }

    @Test fun `der Vibrations-Wecker zeichnet nichts neu`() {
        val block = File("src/main/kotlin/de/gebetszeiten/wear/WearVibration.kt").readText()
            .substringAfter("if (prayerTime) {").substringBefore("} else {")
        assertTrue(block, block.contains("rescheduleSafely(context)"))
        assertFalse(block, block.contains("notifyWear"))
    }

    @Test fun `das System fragt die Komplikation einmal am Tag`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val takt = Regex("""UPDATE_PERIOD_SECONDS"\s+android:value="(\d+)"""").find(manifest)!!.groupValues[1].toLong()
        assertEquals(86_400L, takt)
        assertTrue(takt < Duration.ofDays((PLAN_DAYS_REMAINING - 1).toLong()).seconds)
    }
}
