package de.gebetszeiten.core.prayertimes.officialtimes

/** Vertrag des Phone→Wear-Syncs: DataItem-Pfad + DataMap-Schlüssel.
 *  Liegt in core, damit Phone (Sender) und Uhr (Empfänger) exakt
 *  dieselben Konstanten nutzen. */
object WearSyncContract {
    const val PATH = "/official-times"
    const val KEY_SCHEDULE = "schedule"
    const val KEY_LAT = "lat"
    const val KEY_LNG = "lng"
    const val KEY_CITY = "city"

    /** Zeitzone des Orts (`ZoneId`-Name, z. B. „Europe/Helsinki“), wie das
     *  Telefon sie bestimmt hat. Fehlt, wenn sie nicht eindeutig ist, oder bei
     *  einer älteren Telefon-App; dann rechnet die Uhr in ihrer eigenen. */
    const val KEY_ZONE = "zone"

    /**
     * Zeitpunkt, zu dem das TELEFON diese Zeiten geholt hat (der Kopf
     * seines eigenen Caches, `updatedEpochMs` — siehe `WearCacheSync.push`
     * am Telefon) — NICHT der Sende-Zeitpunkt. Die Uhr braucht diesen Wert,
     * um einen Sync gegen einen frischeren eigenen Fund abzuwaegen (siehe
     * `SyncDecision.syncWins` im wear-Modul): "jetzt beim Anwenden" waere
     * dafuer untauglich, weil es IMMER nach jedem vergangenen eigenen
     * Zeitstempel liegt und der Vergleich dann nie zugunsten des eigenen
     * Stands ausfiele.
     *
     * FEHLT der Schluessel im DataItem (aeltere Telefon-App-Version, die
     * dieses Feld noch nicht sendet), gewinnt der Sync wie vor dieser
     * Zusicherung immer — das ist der Zustand VOR ihrer Einfuehrung, also
     * kein Rueckschritt, nur kein zusaetzlicher Schutz fuer diesen einen
     * Fall.
     */
    const val KEY_UPDATED = "updatedEpochMs"

    /**
     * Die Minuten-Verschiebung des Nutzers (`TimeOffsets.encode()`), damit die
     * Uhr dieselben Zeiten zeigt wie das Telefon. Fehlt der Schlüssel (ältere
     * Telefon-App), verschiebt die Uhr nichts.
     */
    const val KEY_OFFSETS = "timeOffsets"

    /** Eigenes DataItem für die Verschiebung: ändert sie sich, muss die Uhr
     *  nicht auf den nächsten Zeiten-Abruf warten. */
    const val PATH_OFFSETS = "/time-offsets"

    /** Eigenes DataItem für den am Telefon gewählten Ort ([KEY_LAT], [KEY_LNG],
     *  [KEY_CITY], [KEY_ZONE]). Er reiste früher nur im Paket mit den Zeiten
     *  ([PATH]) und kam deshalb nicht an, solange es keine Zeiten zu schicken
     *  gab (kein Netz, Abruf aus). [PATH] nennt den Ort weiterhin, für die
     *  Zuordnung der Zeiten und für ältere Uhr-Apps. */
    const val PATH_PLACE = "/place"
}
