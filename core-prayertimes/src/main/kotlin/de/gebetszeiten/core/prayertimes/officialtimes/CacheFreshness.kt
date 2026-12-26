package de.gebetszeiten.core.prayertimes.officialtimes

import java.time.LocalDate

/**
 * Welcher Ort bei diesem Ausloeser abgerufen wird — oder keiner.
 *
 * Reine Funktion, absichtlich: das ist die Entscheidung, an der ein
 * Denkfehler ganze Orte aushungern laesst, und sie gehoert deshalb in einen
 * Test und nicht in eine `suspend fun` mit `Context`. Sie steht in DIESER
 * Datei, weil sie nichts anderes tut als [needsRefresh] auf die von
 * [CacheStore.dueOrder] geordneten Kandidaten anzuwenden: die Bremse und
 * ihre Anwendung nebeneinander, ohne eine dritte Datei fuer sechs Zeilen.
 *
 * [due] kommt aus [CacheStore.dueOrder] und ist schon nach Dringlichkeit
 * geordnet — hier wird nur der ERSTE genommen, der die Bremse passiert.
 * Passiert keiner sie, ist nichts zu tun (null). Genau EIN Ort je Ausloeser:
 * das Broadcast-Budget von ~25 s gilt weiter, der naechste ist beim
 * naechsten Gebet dran.
 *
 * [force] (der „Jetzt aktualisieren"-Knopf) liefert immer [activeCoords],
 * ohne [due] zu befragen: der Nutzer meint damit, was er vor sich sieht —
 * nicht einen Favoriten am anderen Ende der Liste — und er muss auch durch
 * eine laufende Sperrfrist kommen.
 *
 * Oeffentlich (nicht `internal`), weil sowohl `app` (`PrayerProvider`) als
 * auch `wear` (`refreshWearOfficial`) sie ueber die Modulgrenze hinweg
 * aufrufen — beide liegen in einem ANDEREN Gradle-Modul als dieses hier.
 *
 * [bundled] nennt die Orte, die eine eingebaute amtliche Tabelle haben (nur
 * Deutschland), und deren Zeitraum. Dort ist nichts zu holen, was die App
 * nicht schon hat: solange die Tabelle weit genug reicht, genuegt
 * [needsCorrectionCheck]. Vorgabe: kein Ort, also wie frueher.
 */
fun chooseTarget(
    due: List<DueLocation>,
    activeCoords: Pair<Double, Double>,
    force: Boolean,
    today: LocalDate,
    nowEpochMs: Long,
    bundled: BundledPlaces? = null,
): Pair<Double, Double>? {
    if (force) return activeCoords
    return due.firstOrNull { place ->
        val coverage = bundled?.coverage?.takeIf { bundled.isBundled(place.latitude, place.longitude) }
        if (coverage != null && place.isCoveredBy(coverage, today)) {
            needsCorrectionCheck(place.updatedEpochMs, place.lastAttemptEpochMs, place.lastError != null, nowEpochMs)
        } else {
            place.isDue(today, nowEpochMs)
        }
    }?.let { it.latitude to it.longitude }
}

/** Die eingebauten Tabellen fuer [chooseTarget]: ihr Zeitraum und die Frage,
 *  ob ein Ort (≤ 25 km) dazugehoert. */
class BundledPlaces(val coverage: BundledCoverage, val isBundled: (lat: Double, lng: Double) -> Boolean) {

    /** Letzter eingebauter Tag fuer diesen Ort, oder null, wenn es keine
     *  Tabelle gibt oder sie [today] noch nicht enthaelt. */
    fun until(lat: Double, lng: Double, today: LocalDate): LocalDate? =
        coverage.last.takeIf { !coverage.first.isAfter(today) && isBundled(lat, lng) }
}

/** Reicht die eingebaute Tabelle allein oder als nahtlose Fortsetzung der
 *  geladenen Zeiten bis [MIN_FUTURE_DAYS] Tage ab [today]? Der zweite Fall
 *  tritt ein, wenn die Tabelle erst mit dem neuen Jahr beginnt. */
private fun DueLocation.isCoveredBy(coverage: BundledCoverage, today: LocalDate): Boolean {
    if (coverage.last.isBefore(today.plusDays(MIN_FUTURE_DAYS))) return false
    if (!coverage.first.isAfter(today)) return true
    return coveredUntil != null && !coveredUntil.isBefore(coverage.first.minusDays(1))
}

/** So oft fragt die App nach Korrekturen, wo sie die Zeiten schon eingebaut hat. */
const val CORRECTION_CHECK_DAYS: Long = 30

private const val DAY_MS = 24 * 60 * 60 * 1000L

/**
 * Bremse fuer Orte mit eingebauter Tabelle: einmal abrufen, wenn es noch nie
 * gelang, danach alle [CORRECTION_CHECK_DAYS] Tage; nach einem Fehlschlag
 * erst am naechsten Tag wieder. Vorher holte die Uhr dort zweimal am Tag rund
 * 400 KB, sobald die Diyanet-Seite nur das laufende Jahr lieferte, und ohne
 * Netz bei jedem Gebet.
 *
 * Ein Zeitstempel in der Zukunft (verstellte Uhr) bremst nicht.
 */
fun needsCorrectionCheck(
    updatedEpochMs: Long?,
    lastAttemptEpochMs: Long?,
    lastAttemptFailed: Boolean,
    nowEpochMs: Long,
): Boolean {
    fun within(stamp: Long?, ms: Long) = stamp != null && nowEpochMs - stamp in 0 until ms
    if (within(updatedEpochMs, CORRECTION_CHECK_DAYS * DAY_MS)) return false
    val pause = if (lastAttemptFailed) DAY_MS else CORRECTION_CHECK_DAYS * DAY_MS
    return !within(lastAttemptEpochMs, pause)
}

/** Passt [needsRefresh] auf einen Kandidaten an. Alles kommt aus SEINEN
 *  Kopffeldern, nicht aus denen des aktiven Orts; `stampOk` heisst „hat einen
 *  Zeitplan", also `coveredUntil != null`. */
private fun DueLocation.isDue(today: LocalDate, nowEpochMs: Long): Boolean =
    needsRefresh(
        coveredUntil = coveredUntil,
        today = today,
        stampOk = coveredUntil != null,
        lastAttemptEpochMs = lastAttemptEpochMs,
        lastAttemptFailed = lastError != null,
        nowEpochMs = nowEpochMs,
    )

/**
 * Ab wie vielen abgedeckten Zukunftstagen die App zufrieden ist — die
 * Schwelle, unterhalb derer [needsRefresh] von selbst nachlaedt (Begruendung
 * der 60 dort).
 *
 * Sie steht als benannte Konstante da, weil sie eine ZWEITE Stelle hat: die
 * Favoritenzeile im Einstellungsblatt (`favoriteStatusLine`) warnt genau
 * dann „nur noch N Tage", wenn die App selbst nachlaedt. Eine dort
 * wiederholte 60 waere ein zweiter Wahrheitsort — die Zeile warnte weiter,
 * waehrend die App laengst nachlaedt, oder umgekehrt.
 */
const val MIN_FUTURE_DAYS: Long = 60

/** Neu laden, wenn es fuer den Ort keine Zeiten gibt (`!stampOk`) oder weniger
 *  als [minFutureDays] Tage Zukunft ab [today] abgedeckt sind.
 *
 *  **Schwelle 60 Tage.** Die Diyanet-Jahresseite liefert 31 Tage ab heute
 *  (tab-1) plus EIN ganzes Kalenderjahr (tab-2); welches, wechselt ohne
 *  Ankuendigung (19.09./26.10.2026: 2027, 18.12.2026: wieder 2026). Ein
 *  Abruf deckt also mal mehr als ein Jahr, mal nur den Rest des laufenden ab.
 *  Die hohe Schwelle kostet wenig, kauft aber zwei Monate Puffer: die App darf zwei
 *  Monate erfolglos bleiben, bevor der Nutzer es merkt. Genau das ist das
 *  Vertrauen, um das es bei den Favoriten geht.
 *
 *  Wiederholungs-Bremse: `refreshOfficial` haengt an jedem Gebets-Alarm
 *  (~5-6/Tag) plus App-Start, Einstellungsaenderung und dem Knopf.
 *  [retryAfterFailureMs] faengt nach einem Fehlschlag die SCHNELLEN
 *  Wiederholungen — App-Start, Einstellungsaenderung, mehrere Knopfdruecke in
 *  Folge. Den Abstand zwischen zwei Gebets-Alarmen faengt sie NICHT: der
 *  kuerzeste echte Abstand (Maghrib zu Isha, Fajr zu Guenes) liegt bei ~1 h,
 *  typisch 2-5 h, die halbe Stunde ist da laengst abgelaufen. Was einen
 *  dauerhaft scheiternden Ort davon abhaelt, alle anderen auszuhungern, ist
 *  deshalb nicht diese Sperre, sondern die Sortierung in
 *  `CacheStore.dueOrder` (Schluessel `hopeless` und die Rotation nach
 *  `lastAttemptEpochMs`).
 *
 *  [retryAfterShortResultMs] deckelt zusaetzlich den Fall, dass
 *  ein Abruf zwar ERFOLGREICH war, die Abdeckung aber unter der Schwelle
 *  bleibt (z. B. nur die 31-Tage-Fallback-Quelle antwortet) — sonst wuerde
 *  bei jedem Ausloeser neu abgerufen, ein Sturm aus einem erfolgreichen
 *  Abruf heraus, den eine reine Fehlschlag-Sperre nicht faengt. Mit der
 *  60-Tage-Schwelle wird diese zweite Sperre erst richtig tragend: antwortet
 *  nur eine 31-Tage-Quelle, bleibt die Abdeckung dauerhaft unter der
 *  Schwelle.
 *
 *  **Regel-Reihenfolge, und warum die Fehlschlag-Sperre `!stampOk` schlaegt:**
 *  Vor der Umstellung auf einen Cache-Eintrag je Ort war das Versuchsprotokoll
 *  GLOBAL — `lastAttemptEpochMs` konnte von einem ganz anderen Ort stammen,
 *  und eine Sperre haette den gerade gewaehlten Ort wegen eines FREMDEN
 *  Fehlschlags blockiert. Genau deshalb musste `!stampOk` damals gewinnen.
 *  Heute gehoert das Protokoll zum Eintrag DIESES Ortes, die Sperre ist also
 *  vertrauenswuerdig — und sie darf deshalb gewinnen: ein Ort ohne Zeiten, an
 *  dem der Abruf gerade gescheitert ist, soll nicht bei jedem App-Start und
 *  jeder Einstellungsaenderung neu versucht werden. Bitte nicht
 *  zurueckdrehen.
 *
 *  Diese Reihenfolge ist aber NICHT der Schutz gegen Aushungerung — dafuer
 *  ist der Abstand zwischen zwei Gebets-Alarmen zu gross (siehe oben). Den
 *  leistet allein die Sortierung in `CacheStore.dueOrder`.
 *
 *  Preis dieser Reihenfolge: wechselt der Nutzer den Ort und der erste Abruf
 *  scheitert, dauert es bis zu [retryAfterFailureMs] bis zum naechsten
 *  Versuch — laeuft in der Zwischenzeit ein Gebets-Alarm, ist der Ort dort
 *  uebersprungen. [force] (der "Jetzt aktualisieren"-Knopf) durchbricht
 *  weiterhin jede Sperre. */
fun needsRefresh(
    coveredUntil: LocalDate?,
    today: LocalDate,
    stampOk: Boolean,
    lastAttemptEpochMs: Long?,
    lastAttemptFailed: Boolean,
    nowEpochMs: Long,
    minFutureDays: Long = MIN_FUTURE_DAYS,
    retryAfterFailureMs: Long = 30 * 60 * 1000,
    retryAfterShortResultMs: Long = 12 * 60 * 60 * 1000,
    force: Boolean = false,
): Boolean {
    if (force) return true
    val elapsed = lastAttemptEpochMs?.let { nowEpochMs - it }
    if (elapsed != null && lastAttemptFailed && elapsed < retryAfterFailureMs) return false
    if (!stampOk) return true
    val coverageThin = coveredUntil == null || coveredUntil.isBefore(today.plusDays(minFutureDays))
    if (elapsed != null && !lastAttemptFailed && coverageThin && elapsed < retryAfterShortResultMs) return false
    return coverageThin
}
