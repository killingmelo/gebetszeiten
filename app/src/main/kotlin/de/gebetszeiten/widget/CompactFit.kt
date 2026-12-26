package de.gebetszeiten.widget

/** Welche Nebenzeilen das kleine Widget zeigt. */
internal data class CompactLines(val karaha: Boolean, val next: Boolean, val header: Boolean = false)

/** Zeilenhöhe je sp bei Schriftgröße 1,0 (Roboto samt Zeilenabstand), am
 *  Emulator nachgemessen: drei Zeilen 24/15/13 sp belegen rund 66 dp. */
private const val LINE_PER_SP = 1.25f

/** Innenabstand oben und unten zusammen (CompactContent: je 8 dp). */
private const val PADDING_DP = 16f

/**
 * Was ins kleine Widget passt, ohne dass die letzte Zeile abgeschnitten wird.
 * Titel und Restzeit stehen immer; danach hat die Karāha-Zeile Vorrang (sie
 * ist zeitkritisch), „dann …“ fällt zuerst weg (das große Widget zeigt es).
 * Bei Schriftgröße 1,4 fehlt auf einem 2×1-Widget der Platz für alle Zeilen.
 */
/** Mittlere Zeichenbreite je sp (Roboto Medium, gemischter Text mit Ziffern),
 *  bewusst eher großzügig: lieber einmal zu früh kürzen als umbrechen. */
private const val CHAR_PER_SP = 0.58f

/** Innenabstand links und rechts zusammen (CompactContent: je 16 dp). */
internal const val PADDING_H_DP = 32f

/**
 * „dann ʿAṣr um 15:38“ oder, wenn das in der Breite nicht in eine Zeile
 * passt, die Kurzform „ʿAṣr 15:38“. Ein Umbruch wäre schlimmer als die
 * Kurzform: [compactLines] rechnet mit EINER Zeile, die zweite fiel unten aus
 * dem Widget, und mit ihr die Uhrzeit.
 */
internal fun compactNextLine(
    full: String,
    short: String,
    widthDp: Float,
    fontScale: Float,
    sp: Int = 13,
): String {
    val available = widthDp - PADDING_H_DP
    fun width(text: String) = text.length * sp * CHAR_PER_SP * fontScale
    return if (width(full) <= available) full else short
}

/**
 * Schriftgröße der großen Restzeit („10+ Min“) im Aufbau „Restzeit groß“:
 * 28 sp, wenn sie in die Breite passt, sonst 22 oder 18. Mit Auslassungspunkten
 * gekürzt („noch 10+ …“) war sie im 2×1-Widget wertlos.
 */
internal fun bigCountdownSp(text: String, widthDp: Float, fontScale: Float): Int {
    val available = widthDp - PADDING_H_DP
    return listOf(28, 22, 18).firstOrNull { sp -> text.length * sp * CHAR_PER_SP * fontScale <= available } ?: 18
}

/**
 * Welche Zeilen die „Tagesliste“ zeigt, wenn nicht alle [size] in die Höhe
 * passen ([fits]): ab dem laufenden Gebet, damit die kommenden sichtbar
 * bleiben; reicht es bis zum Ende, wird nach oben aufgefüllt.
 */
internal fun listWindow(size: Int, currentIndex: Int, fits: Int): IntRange {
    if (fits >= size) return 0 until size
    val n = fits.coerceAtLeast(1)
    val start = currentIndex.coerceAtLeast(0).coerceAtMost(size - n)
    return start until start + n
}

/**
 * Wie [listWindow], aber eine Zeile mit Nebenzeiten darunter zählt doppelt
 * ([weights]). Ab dem laufenden Gebet so viele, wie in [fits] Zeilen passen;
 * bleibt Platz, wird nach oben aufgefüllt. Mindestens ein Eintrag.
 */
internal fun listWindowWeighted(weights: List<Int>, currentIndex: Int, fits: Int): IntRange {
    if (weights.isEmpty()) return IntRange.EMPTY
    var start = currentIndex.coerceIn(0, weights.size - 1)
    var end = start
    var used = weights[start]
    while (end + 1 < weights.size && used + weights[end + 1] <= fits) used += weights[++end]
    while (start - 1 >= 0 && used + weights[start - 1] <= fits) used += weights[--start]
    return start..end
}

/**
 * Ab welchem Eintrag die „Tagesliste“ zeigt: das laufende Gebet, sonst das
 * nächste noch kommende. Während Ḍuḥā oder Zawāl läuft kein Gebet; vorher
 * begann die Liste dann oben mit dem längst vergangenen Faǧr.
 */
internal fun listAnchor(current: List<Boolean>, faded: List<Boolean>): Int {
    val running = current.indexOf(true)
    if (running >= 0) return running
    val upcoming = faded.indexOf(false)
    return if (upcoming >= 0) upcoming else (faded.size - 1).coerceAtLeast(0)
}

/** Wie viele Listenzeilen (13 sp) unter die Kopfzeile (16 sp) passen. */
internal fun listRowsThatFit(heightDp: Float, fontScale: Float): Int {
    fun line(sp: Int) = sp * LINE_PER_SP * fontScale
    // Am Emulator nachgemessen: eine Zeile braucht rund 19 dp (Schrift plus
    // Innenabstand), mit 18 dp ragte die dritte im 2×1-Widget unten heraus.
    val free = heightDp - 20f - line(16) - 4f
    return (free / (line(13) + 4f)).toInt().coerceAtLeast(1)
}

internal fun compactLines(
    heightDp: Float,
    fontScale: Float,
    countdown: Boolean,
    karaha: Boolean,
    next: Boolean,
    header: Boolean = false,
): CompactLines {
    fun line(sp: Int) = sp * LINE_PER_SP * fontScale
    var used = PADDING_DP + line(24)
    if (countdown) used += line(15) + 2f
    val withKaraha = karaha && used + line(13) + 2f <= heightDp
    if (withKaraha) used += line(13) + 2f
    val withNext = next && used + line(13) <= heightDp
    if (withNext) used += line(13)
    // Ort und Datum zuletzt: sie sind schön zu haben, die Zeit muss sein.
    val withHeader = header && used + line(11) <= heightDp
    return CompactLines(karaha = withKaraha, next = withNext, header = withHeader)
}

/** Passt [text] in der Größe [sp] in eine Zeile der Breite [widthDp]? */
private fun fitsWidth(text: String, sp: Int, widthDp: Float, fontScale: Float): Boolean =
    text.length * sp * CHAR_PER_SP * fontScale <= widthDp

/**
 * Die Kopfzeile aus Ort und Daten: so viele Teile von vorn, wie nebeneinander
 * passen, mindestens der erste. Ein halbes Datum am Rand sähe nach Fehler aus.
 */
internal fun headerThatFits(parts: List<String>, widthDp: Float, fontScale: Float, sp: Int = 11): String {
    if (parts.isEmpty()) return ""
    var text = parts.first()
    for (part in parts.drop(1)) {
        val longer = "$text · $part"
        if (!fitsWidth(longer, sp, widthDp - PADDING_H_DP, fontScale)) break
        text = longer
    }
    return text
}

/** Passt die Kopfzeile noch über die drei Zeilen von „Restzeit groß“? */
internal fun countdownHeaderFits(heightDp: Float, fontScale: Float, bigSp: Int): Boolean =
    PADDING_DP + (11 + 13 + bigSp + 13) * LINE_PER_SP * fontScale + 4f <= heightDp

/** Wie die „Tafel“ ihre Zeiten anordnet. */
internal enum class BoardLayout {
    /** Untereinander, Name links und Zeit rechts. */
    ROWS,

    /** Nebeneinander, Name über der Zeit. */
    COLUMNS,

    /** Drei nebeneinander in zwei Zeilen, für kleine Flächen. */
    GRID,
}

/** Anordnung, Schriftgrößen und was über den Zeiten noch Platz hat. */
internal data class BoardPlan(
    val layout: BoardLayout,
    val labelSp: Int,
    val timeSp: Int,
    /** Laufender Abschnitt und Restzeit. */
    val title: Boolean,
    /** Ort und Datum. */
    val header: Boolean,
    /** Abstand über und unter jeder Zeile: übrige Höhe verteilt sich darauf. */
    val rowPadDp: Float = 2f,
)

/**
 * Zeilenhöhe je sp in der Tafel, an gezeichneten Widgets nachgemessen (1,35)
 * und etwas aufgerundet. Mit 1,25 wie sonst fehlte dem ʿIšāʾ die halbe Zeile:
 * bei sechs Zeilen summiert sich, was bei dreien nicht auffällt.
 */
private const val BOARD_LINE_PER_SP = 1.4f

/** Größter Abstand über und unter einer Zeile; darüber zerfiele die Tafel. */
private const val BOARD_MAX_ROW_PAD_DP = 8f

/**
 * Die Tafel zeigt immer ALLE Zeiten; dafür passt sich die Schrift an und nicht
 * die Auswahl. Untereinander, wenn die Höhe reicht, sonst nebeneinander, sonst
 * drei mal zwei. Titel und Kopfzeile kommen nur dazu, wenn die Zeiten danach
 * noch lesbar sind (mindestens 12 sp in Zeilen).
 *
 * @param label längster Name, @param time längste Zeit samt Zeichen einer
 *   eigenen Verschiebung („16:31 +5“).
 */
internal fun boardPlan(
    widthDp: Float,
    heightDp: Float,
    count: Int,
    fontScale: Float,
    title: Boolean,
    header: Boolean,
    label: String = "Maġrib",
    time: String = "16:31",
): BoardPlan {
    fun line(sp: Int) = sp * BOARD_LINE_PER_SP * fontScale
    val titleHeight = line(15) + 4f
    val headerHeight = line(11) + 2f
    val head = listOf(title to header, title to false, false to false).distinct()
    fun free(h: Pair<Boolean, Boolean>, padding: Float) =
        heightDp - padding - (if (h.first) titleHeight else 0f) - (if (h.second) headerHeight else 0f)

    // Untereinander: Zeile = Schrift plus 2 dp oben und unten.
    for (h in head) {
        val perRow = free(h, padding = 16f) / count
        val sp = (24 downTo 12).firstOrNull { sp ->
            line(sp) + 4f <= perRow && fitsWidth("$label  $time", sp, widthDp - 40f, fontScale)
        }
        if (sp != null) {
            val pad = ((perRow - line(sp)) / 2f).coerceIn(2f, BOARD_MAX_ROW_PAD_DP)
            return BoardPlan(BoardLayout.ROWS, sp, sp, h.first, h.second, pad)
        }
    }

    fun cells(columns: Int, rows: Int, layout: BoardLayout, minTime: Int): BoardPlan? {
        val cell = (widthDp - 16f) / columns - 6f
        for (h in head) {
            val perRow = free(h, padding = 12f) / rows
            for (timeSp in 18 downTo minTime) {
                val labelSp = (timeSp - 3).coerceIn(9, 13)
                if (fitsWidth(time, timeSp, cell, fontScale) && fitsWidth(label, labelSp, cell, fontScale) &&
                    line(timeSp) + line(labelSp) + 6f <= perRow
                ) {
                    return BoardPlan(layout, labelSp, timeSp, h.first, h.second)
                }
            }
        }
        return null
    }
    return cells(count, 1, BoardLayout.COLUMNS, minTime = 12)
        ?: cells(3, (count + 2) / 3, BoardLayout.GRID, minTime = 12)
        // Kleiner geht es nicht mehr; lieber eng als ohne eine Zeit.
        ?: BoardPlan(BoardLayout.GRID, 9, 11, title = false, header = false)
}

/** Größte Schrift bis [maxSp], in der [text] in ein Feld von [cellDp] passt. */
internal fun cellSp(text: String, maxSp: Int, cellDp: Float, fontScale: Float): Int =
    (maxSp downTo 8).firstOrNull { fitsWidth(text, it, cellDp, fontScale) } ?: 8

/**
 * Schriftgröße für Abschnitt und Restzeit nebeneinander (die Restzeit steht
 * 2 sp kleiner). `null`, wenn beides auch mit 10 sp nicht in eine Zeile passt;
 * dann bleibt die Restzeit allein, statt umzubrechen.
 */
internal fun titleRowSp(title: String, countdown: String, maxSp: Int, widthDp: Float, fontScale: Float): Int? =
    (maxSp downTo 10).firstOrNull { sp ->
        (title.length * sp + countdown.length * (sp - 2)) * CHAR_PER_SP * fontScale + 8f <= widthDp
    }

/** Wo „Eine Zeile“ das nächste Gebet zeigt. */
internal enum class SlimNext { BESIDE, BELOW, HIDDEN }

/**
 * Neben der Restzeit, wenn alles in die Breite passt; sonst darunter, wenn die
 * Höhe für eine zweite Zeile reicht. Vorher stand im schmalen Widget nur der
 * Anfang des Namens.
 */
internal fun slimNext(
    widthDp: Float,
    heightDp: Float,
    fontScale: Float,
    title: String,
    countdown: String?,
    next: String,
): SlimNext {
    fun width(text: String, sp: Int) = text.length * sp * CHAR_PER_SP * fontScale
    val used = PADDING_H_DP + width(title, 15) + (countdown?.let { width(it, 13) + 8f } ?: 0f) + 8f + width(next, 13)
    return when {
        used <= widthDp -> SlimNext.BESIDE
        (15 + 13) * LINE_PER_SP * fontScale + 8f <= heightDp -> SlimNext.BELOW
        else -> SlimNext.HIDDEN
    }
}
