package de.gebetszeiten.widget

import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import de.gebetszeiten.ui.contrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** „Tafel“, „Eine Zeile“ und Kopfzeile: was in welche Fläche passt. */
class WidgetBoardTest {
    private fun plan(w: Float, h: Float, scale: Float = 1f, count: Int = 6) =
        boardPlan(w, h, count, scale, title = true, header = true)

    @Test fun `Anordnung folgt der Flaeche`() {
        assertEquals(BoardLayout.ROWS, plan(379f, 338f).layout)
        assertEquals(BoardLayout.ROWS, plan(181f, 220f).layout)
        assertEquals(BoardLayout.COLUMNS, plan(379f, 102f).layout)
        assertEquals(BoardLayout.GRID, plan(181f, 102f).layout)
    }

    @Test fun `Zeilen laufen in keiner Groesse unten hinaus`() {
        for (w in listOf(110f, 181f, 250f, 379f)) for (h in 60..420 step 5) for (scale in listOf(1f, 1.3f, 1.4f, 2f)) {
            val p = plan(w, h.toFloat(), scale)
            if (p.layout != BoardLayout.ROWS) continue
            // 1,35 je sp: an gezeichneten Widgets gemessen.
            fun line(sp: Int) = sp * 1.35f * scale
            val used = 16f + (if (p.title) line(15) + 2f else 0f) + (if (p.header) line(11) else 0f) +
                6 * (line(p.timeSp) + 2 * p.rowPadDp)
            assertTrue("$w x $h bei $scale: $used", used <= h)
        }
    }

    @Test fun `die Zeiten gehen vor Kopf und Titel`() {
        val p = plan(181f, 90f)
        assertTrue(p.timeSp >= 12)
        assertTrue("$p", !p.header && !p.title)
    }

    @Test fun `ein Zeichen fuer die Verschiebung macht die Schrift kleiner`() {
        val long = boardPlan(379f, 102f, 6, 1f, title = true, header = true, time = "16:31 +5")
        assertTrue(long.timeSp < plan(379f, 102f).timeSp || long.layout != BoardLayout.COLUMNS)
    }

    @Test fun `Kopfzeile nimmt nur ganze Teile`() {
        val parts = listOf("Nürnberg", "Sa. 26. Dez.", "17. Raǧab")
        assertEquals("Nürnberg · Sa. 26. Dez. · 17. Raǧab", headerThatFits(parts, 379f, 1f))
        assertEquals("Nürnberg · Sa. 26. Dez.", headerThatFits(parts, 181f, 1f))
        assertEquals("Nürnberg", headerThatFits(parts, 90f, 1f))
        assertEquals("", headerThatFits(emptyList(), 379f, 1f))
    }

    @Test fun `Eine Zeile zeigt das naechste Gebet nie angeschnitten`() {
        fun at(w: Float, h: Float) = slimNext(w, h, 1f, "Maġrib", "noch 20+ Min", "ʿIšāʾ 18:06")
        assertEquals(SlimNext.BESIDE, at(379f, 102f))
        assertEquals(SlimNext.BELOW, at(181f, 102f))
        assertEquals(SlimNext.HIDDEN, at(181f, 40f))
    }

    @Test fun `Titel und Restzeit teilen sich eine Zeile oder die Restzeit bleibt allein`() {
        assertEquals(16, titleRowSp("Maġrib", "noch 20+ Min", 16, 347f, 1f))
        assertTrue(titleRowSp("Maġrib", "noch 20+ Min", 16, 125f, 1f)!! in 10..15)
        assertEquals(null, titleRowSp("Maġrib", "noch 20+ Min", 16, 125f, 2f))
    }

    @Test fun `laufendes Gebet bleibt auf dem getoenten Feld lesbar`() {
        WidgetTheme.entries.forEach { theme ->
            listOf(theme.tokens.first, theme.tokens.second).forEach { t ->
                val field = t.accent.copy(alpha = HIGHLIGHT_ALPHA).compositeOver(t.canvas).toArgb()
                val k = contrast(t.accent.toArgb(), field)
                assertTrue("$theme: %.2f".format(k), k >= 4.5)
            }
        }
    }
}
