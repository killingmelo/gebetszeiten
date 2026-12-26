package de.gebetszeiten.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import de.gebetszeiten.R
import de.gebetszeiten.data.AppSettings

/**
 * Alles, was der Nutzer an EINEM Widget wählt. Einstellungsseite, Vorschau und
 * das Ablegen aus der App benutzen denselben Wert, damit die Vorschau genau
 * das zeigt, was nachher auf dem Startbildschirm liegt.
 */
internal data class WidgetDesign(
    val theme: WidgetTheme = WidgetTheme.SYSTEM,
    val format: WidgetFormat = WidgetFormat.STANDARD,
    val opacity: Int = 100,
    /** Restzeit: [AppSettings.COUNTDOWN_OFF], Stufen oder genau. */
    val countdown: String = AppSettings.COUNTDOWN_OFF,
    val options: WidgetOptions = WidgetOptions(),
) {
    /** Schreibt die Wahl in den Zustand eines Widgets. */
    fun writeTo(prefs: MutablePreferences) {
        prefs[NextPrayerWidget.CHOICE_THEME] = theme.key
        prefs[NextPrayerWidget.CHOICE_FORMAT] = format.key
        prefs[NextPrayerWidget.CHOICE_OPACITY] = opacity.coerceIn(0, 100)
        prefs[NextPrayerWidget.CHOICE_COUNTDOWN] = countdown
        prefs[NextPrayerWidget.CHOICE_ALIGN] = options.align.key
        prefs[NextPrayerWidget.CHOICE_SHURUQ] = options.shuruq
        prefs[NextPrayerWidget.CHOICE_DETAILS] = options.details
        prefs[NextPrayerWidget.CHOICE_NEXT] = options.next
        prefs[NextPrayerWidget.CHOICE_PLACE] = options.place
        prefs[NextPrayerWidget.CHOICE_HIJRI] = options.hijri
        prefs[NextPrayerWidget.CHOICE_GREGORIAN] = options.gregorian
        prefs[NextPrayerWidget.CHOICE_PHOTO] = options.photo
        prefs[NextPrayerWidget.CHOICE_TEXT_SIZE] = options.textSize.key
        prefs[NextPrayerWidget.CHOICE_TAP] = options.tap.key
        // Eine neue Wahl beginnt auf der Vorderseite.
        prefs.remove(NextPrayerWidget.FLIPPED)
    }

    fun toPreferences(): Preferences = mutablePreferencesOf().also(::writeTo)

    /** Als eine Zeile, für den Rückruf nach dem Ablegen aus der App. */
    fun encode(): String = listOf(
        theme.key, format.key, opacity.toString(), countdown, options.align.key,
        flag(options.shuruq), flag(options.details), flag(options.next), flag(options.place),
        flag(options.hijri), flag(options.gregorian), flag(options.photo),
        options.textSize.key, options.tap.key,
    ).joinToString("|")

    companion object {
        private fun flag(on: Boolean) = if (on) "1" else "0"

        /** Kehrt [encode] um; `null` bei einem Text, der nicht von dort kommt. */
        fun decode(text: String?): WidgetDesign? {
            val p = text?.split("|")?.takeIf { it.size == 14 } ?: return null
            val opacity = p[2].toIntOrNull() ?: return null
            return WidgetDesign(
                theme = WidgetTheme.of(p[0]),
                format = WidgetFormat.of(p[1]),
                opacity = opacity.coerceIn(0, 100),
                countdown = p[3],
                options = WidgetOptions(
                    align = WidgetAlign.of(p[4]),
                    shuruq = p[5] == "1",
                    details = p[6] == "1",
                    next = p[7] == "1",
                    place = p[8] == "1",
                    hijri = p[9] == "1",
                    gregorian = p[10] == "1",
                    smallHeader = true,
                    photo = p[11] == "1",
                    textSize = WidgetTextSize.of(p[12]),
                    tap = WidgetTap.of(p[13]),
                ),
            )
        }

        /** Der Stand eines Widgets: eigene Werte, sonst die der App. */
        fun of(settings: AppSettings, state: Preferences?, preset: WidgetSize?): WidgetDesign {
            val front = state?.toMutablePreferences()?.apply { remove(NextPrayerWidget.FLIPPED) }
            val chosen = NextPrayerWidget.withWidgetChoice(settings, front)
            return WidgetDesign(
                theme = WidgetTheme.of(chosen.widgetTheme),
                format = if (state?.get(NextPrayerWidget.CHOICE_FORMAT) == null && preset?.format != null) {
                    preset.format
                } else {
                    WidgetFormat.of(chosen.widgetFormat)
                },
                opacity = chosen.widgetOpacity,
                countdown = chosen.countdownMode,
                options = NextPrayerWidget.optionsOf(state).copy(smallHeader = true),
            )
        }
    }
}

/**
 * Die Größen, die der Startbildschirm anbietet. Jede ist ein eigener Eintrag
 * in der Widget-Auswahl, weil Android die Anfangsgröße je Eintrag festlegt;
 * gezeichnet werden alle von [NextPrayerWidget], und jede lässt sich danach
 * ziehen und umstellen. [format] ist der Aufbau ohne eigene Wahl; `null` heißt
 * die Vorgabe aus den App-Einstellungen.
 */
enum class WidgetSize(
    val columns: Int,
    val rows: Int,
    @StringRes val labelRes: Int,
    val receiver: Class<out NextPrayerWidgetReceiver>,
    val format: WidgetFormat?,
) {
    SMALL(2, 1, R.string.widget_size_small, NextPrayerWidgetReceiver::class.java, null),
    STRIP(4, 1, R.string.widget_size_strip, WidgetStripReceiver::class.java, WidgetFormat.BOARD),
    SQUARE(2, 2, R.string.widget_size_square, WidgetSquareReceiver::class.java, WidgetFormat.LIST),
    WIDE(4, 2, R.string.widget_size_wide, WidgetWideReceiver::class.java, WidgetFormat.STANDARD),
    TALL(4, 3, R.string.widget_size_tall, WidgetBoardReceiver::class.java, WidgetFormat.BOARD),
    ;

    /**
     * Ungefähre Fläche auf einem Bildschirm von [screenWidthDp]: vier Spalten
     * nebeneinander, je Zeile rund 118 dp, dazwischen der Rand, den der
     * Startbildschirm lässt (Richtwerte aus den Android-Widget-Vorgaben).
     */
    fun approxDp(screenWidthDp: Int): DpSize {
        val cell = ((screenWidthDp - 16) / 4f).coerceIn(73f, 120f)
        return DpSize((cell * columns - 16f).dp, (118f * rows - 16f).dp)
    }

    companion object {
        /** Zu welchem Eintrag der Auswahl das Widget [appWidgetId] gehört. */
        fun of(context: Context, appWidgetId: Int): WidgetSize? {
            if (appWidgetId <= 0) return null
            val name = AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId)?.provider?.className
            return entries.firstOrNull { it.receiver.name == name }
        }
    }
}
