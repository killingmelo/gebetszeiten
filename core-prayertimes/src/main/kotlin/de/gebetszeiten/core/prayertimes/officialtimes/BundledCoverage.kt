package de.gebetszeiten.core.prayertimes.officialtimes

import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * Zeitraum, den JEDER gebuendelte Ort mindestens abdeckt, aus
 * `official/coverage.tsv` (geschrieben von `tools/diyanet-fetch`).
 */
data class BundledCoverage(val first: LocalDate, val last: LocalDate)

/** Eine Zeile, zwei Spalten: erster TAB letzter Tag. Unlesbar ergibt `null`,
 *  dann gilt fuer den Abruf die Regel ohne eingebaute Tabelle. */
fun parseBundledCoverage(lines: Sequence<String>): BundledCoverage? {
    val spalten = lines.firstOrNull { it.isNotBlank() }?.split('\t')?.map { it.trim() } ?: return null
    if (spalten.size < 2) return null
    return try {
        BundledCoverage(LocalDate.parse(spalten[0]), LocalDate.parse(spalten[1])).takeIf { !it.last.isBefore(it.first) }
    } catch (e: DateTimeParseException) {
        null
    }
}
