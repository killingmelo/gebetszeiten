package de.gebetszeiten.widget

import androidx.datastore.preferences.core.mutablePreferencesOf
import de.gebetszeiten.data.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Gestaltung eines Widgets: Vorschau, Speicher und Ablegen meinen dasselbe. */
class WidgetDesignTest {
    private val app = AppSettings.DEFAULT
    private val custom = WidgetDesign(
        theme = WidgetTheme.entries.last(),
        format = WidgetFormat.BOARD,
        opacity = 60,
        countdown = AppSettings.PRECISION_EXACT,
        options = WidgetOptions(
            align = WidgetAlign.entries.last(), shuruq = false, details = false, next = false, place = false,
            hijri = false, gregorian = true, smallHeader = true, photo = false,
            textSize = WidgetTextSize.XLARGE, tap = WidgetTap.FLIP,
        ),
    )

    @Test fun `Zustand und Text geben dieselbe Gestaltung zurueck`() {
        assertEquals(custom, WidgetDesign.of(app, custom.toPreferences(), null))
        assertEquals(custom, WidgetDesign.decode(custom.encode()))
        assertNull(WidgetDesign.decode("fremder Text"))
        assertNull(WidgetDesign.decode(null))
    }

    @Test fun `ohne eigene Wahl gilt der Aufbau des Eintrags, sonst die App`() {
        assertEquals(WidgetFormat.BOARD, WidgetDesign.of(app, null, WidgetSize.TALL).format)
        assertEquals(WidgetFormat.of(app.widgetFormat), WidgetDesign.of(app, null, WidgetSize.SMALL).format)
        assertEquals("board", NextPrayerWidget.withWidgetChoice(app, null, WidgetSize.TALL).widgetFormat)
        // Die eigene Wahl geht vor.
        val own = custom.copy(format = WidgetFormat.LIST).toPreferences()
        assertEquals("list", NextPrayerWidget.withWidgetChoice(app, own, WidgetSize.TALL).widgetFormat)
    }

    @Test fun `alte Widgets behalten ihre Kopfzeile und bleiben klein, wie sie waren`() {
        val old = NextPrayerWidget.optionsOf(mutablePreferencesOf(NextPrayerWidget.CHOICE_HEADER to false))
        assertFalse(old.header)
        assertFalse(old.smallHeader)
        assertFalse(NextPrayerWidget.optionsOf(null).smallHeader)
        assertTrue(NextPrayerWidget.optionsOf(custom.toPreferences()).smallHeader)
    }

    @Test fun `umgeblaettert zeigt die Rueckseite nur, solange das gewaehlt ist`() {
        fun shown(tap: WidgetTap): String {
            val prefs = mutablePreferencesOf()
            custom.copy(format = WidgetFormat.STANDARD, options = custom.options.copy(tap = tap)).writeTo(prefs)
            prefs[NextPrayerWidget.FLIPPED] = true
            return NextPrayerWidget.withWidgetChoice(app, prefs).widgetFormat
        }
        assertEquals("board", shown(WidgetTap.FLIP))
        assertEquals("standard", shown(WidgetTap.APP))
        assertEquals(WidgetFormat.STANDARD, flipSide(WidgetFormat.BOARD))
    }

    @Test fun `Mitternacht weckt nur fuer Widgets, die den Tag zeigen`() {
        fun day(format: WidgetFormat, small: Boolean, large: Boolean, options: WidgetOptions = WidgetOptions()) =
            NextPrayerWidget.showsDay(WidgetDesign(format = format, options = options), small, large)
        assertTrue(day(WidgetFormat.BOARD, small = false, large = false))
        assertTrue(day(WidgetFormat.LIST, small = false, large = false))
        assertTrue(day(WidgetFormat.STANDARD, small = false, large = true))
        assertTrue(day(WidgetFormat.STANDARD, small = true, large = false))
        assertFalse(day(WidgetFormat.STANDARD, small = false, large = false))
        assertFalse(day(WidgetFormat.STANDARD, small = true, large = false, WidgetOptions(hijri = false)))
        assertFalse(day(WidgetFormat.SLIM, small = true, large = true))
    }

    @Test fun `jede Groesse steht nicht exportiert im Manifest, mit eigener Angabe`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val receivers = Regex("""<receiver[^>]*(?:/>|>.*?</receiver>)""", RegexOption.DOT_MATCHES_ALL)
            .findAll(manifest).map { it.value }.toList()
        (WidgetSize.entries.map { it.receiver.simpleName } + "WidgetPinReceiver").forEach { name ->
            val block = receivers.single { it.contains("\".widget.$name\"") }
            assertTrue(name, block.contains("android:exported=\"false\""))
        }
        WidgetSize.entries.forEach { size ->
            val block = receivers.single { it.contains("\".widget.${size.receiver.simpleName}\"") }
            val xml = File("src/main/res/xml/" + Regex("""@xml/(\w+)""").find(block)!!.groupValues[1] + ".xml").readText()
            assertTrue(xml.contains("targetCellWidth=\"${size.columns}\"") && xml.contains("targetCellHeight=\"${size.rows}\""))
            assertTrue(xml.contains("reconfigurable") && xml.contains("WidgetConfigActivity"))
        }
    }

    @Test fun `die Vorschau zeichnet das echte Widget`() {
        val text = File("src/main/kotlin/de/gebetszeiten/widget/WidgetConfigActivity.kt").readText()
        assertTrue(text.contains("NextPrayerWidget(state).compose("))
    }

    @Test fun `die Tagesliste buendelt je Zeit, weil Glance nach zehn Kindern abschneidet`() {
        val list = File("src/main/kotlin/de/gebetszeiten/widget/NextPrayerWidget.kt").readText()
            .substringAfter("private fun ListContent(").substringBefore("private fun SlimContent(")
        assertTrue(Regex("""forEach \{ entry -> Column\(""").containsMatchIn(list))
    }
}
