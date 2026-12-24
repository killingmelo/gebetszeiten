package de.gebetszeiten.wear

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import de.gebetszeiten.core.prayertimes.officialtimes.WearSyncContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Wendet einen vom Handy gesyncten Payload an: speichern, ggf. Ort
 * uebernehmen, Vibrations-Kette neu armieren, Tile und Complication
 * auffrischen. Duenner Orchestrator ohne eigene Entscheidungen — die
 * Logik steckt in [SyncDecision] (JVM-getestet).
 *
 * Zwei Eintrittspunkte: [apply] fuer neu eintreffende DataItems
 * ([WearSyncListenerService]) und [replayExisting] fuer den Fall, dass
 * die Uhr-App neu installiert bzw. ihre Daten geloescht wurden — dann
 * ist das DataItem unveraendert, `onDataChanged` feuert nie und die Uhr
 * bliebe ohne Nachholen dauerhaft leer.
 */
object WearSyncApplier {

    /**
     * Wendet [payload] an — AUSSER ein frischerer eigener Stand am
     * SYNC-ORT unterlaeuft ihn (siehe [SyncDecision.shouldApply]). Seit
     * Aufgabe 6 ruft `MainActivity.onStart` `refreshWearOfficial` und den
     * Sync-Nachholpfad UNABHAENGIG voneinander an — hat der eigene Abruf in
     * diesem Wettlauf schon geschrieben, bevor dieser Sync verarbeitet
     * wird, waere ein bedingungsloses Ueberschreiben ein Rueckschritt.
     *
     * Die eigentliche Entscheidung UND der Schreibvorgang liegen bewusst
     * beide in [WearOfficialCache.applySync] (EINE Transaktion, siehe dort)
     * — nicht hier: ein Lesen hier draussen, gefolgt von einem Schreiben
     * dort drinnen, liesse genau das Fenster offen, das Fix-Runde 1 dieser
     * Aufgabe uebersehen hatte (ein zwischen Lesen und Schreiben
     * abgeschlossener eigener Abruf waere blind ueberschrieben worden).
     *
     * **Wirft nie ausser CancellationException** (Fix-Runde 4, Important 2).
     * Bis dahin war nur der SCHLUSS gekapselt ([notifyWearOfficialRefreshed]
     * faengt selbst ab), alles davor stand ohne `try`:
     * [WearSettings.applyPhonePlace] und [WearOfficialCache.applySync] (beide
     * `store.edit{}`) — keine davon faengt intern, eine `IOException` aus dem
     * DataStore kam also ganz heraus. Der eine Aufrufer ([replayExisting])
     * kapselte das selbst, der andere NICHT: [WearSyncListenerService] ruft
     * diese Funktion per `runBlocking` auf einem Binder-Thread auf, wo eine
     * entkommene Ausnahme unbehandelt an den Default-Handler geht — also in
     * den Prozessabsturz.
     *
     * Der Ort wird VOR den Zeiten und unabhaengig von ihnen uebernommen: ob
     * die mitgeschickten Zeiten frischer sind als die eigenen, sagt nichts
     * darueber, wo das Telefon gerade steht. Bis Dezember 2026 hing beides
     * zusammen, und die Uhr verwarf mit aelteren Zeiten auch den neuen Ort.
     */
    suspend fun apply(context: Context, payload: SyncDecision.Payload) {
        // Schon abgelegt? Dann muss das Neuzeichnen unten AUCH dann laufen,
        // wenn erst danach etwas scheitert — dieselbe Regel wie in
        // `notifyWearOfficialRefreshed`: was bereits geschrieben ist, darf
        // nicht unsichtbar bleiben, nur weil ein spaeterer Schritt scheitert.
        var abgelegt = false
        try {
            // Unlesbare Zeiten: das ganze Paket verwerfen, auch seinen Ort.
            if (SyncDecision.parse(payload) == null) return
            abgelegt = WearSettings.applyPhonePlace(
                context,
                SyncDecision.PhonePlace(payload.lat, payload.lng, payload.city, payload.zone),
                direct = false,
            )
            if (WearOfficialCache.applySync(context, payload)) abgelegt = true
            if (!abgelegt) return
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("WearSyncApplier", "Sync liess sich nicht anwenden", e)
            if (!abgelegt) return
        }
        // Neue Zeiten/neuer Ort: Vibrations-Kette neu armieren, Tile und
        // Complication einmalig auffrischen (danach wieder Zero-Wakeup) —
        // derselbe geteilte Weg wie nach einem eigenen Abruf
        // (`WearRefresh.launchWearRefresh`) und der Notausgang-Toggle
        // (Fix-Runde 3, Important 2). Bis hierher standen die drei Anstoesse
        // von Hand, OHNE `try`: eine `IOException` beim Neubewerten der
        // Vibrationskette riss das Neuzeichnen mit, und weil [apply] von
        // [WearSyncListenerService] per `runBlocking` auf einem
        // Binder-Thread aufgerufen wird, waere die Ausnahme dort ganz
        // entkommen. [notifyWearOfficialRefreshed] faengt beide Schritte
        // in getrennten `try`-Bloecken selbst ab.
        notifyWearOfficialRefreshed(context)
    }

    /** Den am Telefon gewählten Ort übernehmen ([WearSyncContract.PATH_PLACE]).
     *  Nur ein tatsächlich neuer Ort zeichnet neu und holt Zeiten; wirft nie
     *  außer CancellationException. */
    suspend fun applyPlace(context: Context, item: DataItem) {
        val changed = try {
            val place = placeOf(item) ?: return
            WearSettings.applyPhonePlace(context, place, direct = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("WearSyncApplier", "Ort liess sich nicht übernehmen", e)
            return
        }
        if (!changed) return
        notifyWearOfficialRefreshed(context)
        // Das Telefon schickt die Zeiten meist gleich hinterher; scheitert
        // dort der Abruf, holt die Uhr sie selbst. Beides bremst und bündelt
        // sich in `refreshWearOfficial`.
        launchWearRefresh(context)
    }

    /** Schalter „Ort vom Telefon“. Beim Einschalten ohne bekannten Telefon-Ort
     *  werden die vorhandenen DataItems nachgeholt. Wirft nie außer
     *  CancellationException. */
    suspend fun setFollowPhone(context: Context, value: Boolean) {
        try {
            WearSettings.saveFollowPhone(context, value)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("WearSyncApplier", "Ort vom Telefon liess sich nicht umschalten", e)
            return
        }
        if (!value) return
        replayExisting(context)
        notifyWearOfficialRefreshed(context)
        launchWearRefresh(context)
    }

    private fun placeOf(item: DataItem): SyncDecision.PhonePlace? {
        val map = DataMapItem.fromDataItem(item).dataMap
        if (!map.containsKey(WearSyncContract.KEY_LAT) || !map.containsKey(WearSyncContract.KEY_LNG)) return null
        return SyncDecision.PhonePlace(
            lat = map.getDouble(WearSyncContract.KEY_LAT),
            lng = map.getDouble(WearSyncContract.KEY_LNG),
            city = map.getString(WearSyncContract.KEY_CITY) ?: return null,
            zone = map.getString(WearSyncContract.KEY_ZONE),
        )
    }

    /** Verschiebung vom Telefon übernehmen und neu zeichnen; wirft nie außer CancellationException. */
    suspend fun applyOffsets(context: Context, item: DataItem) {
        try {
            val text = DataMapItem.fromDataItem(item).dataMap.getString(WearSyncContract.KEY_OFFSETS)
            WearSettings.saveTimeOffsets(context, de.gebetszeiten.core.prayertimes.TimeOffsets.decode(text))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("WearSyncApplier", "Verschiebung liess sich nicht übernehmen", e)
            return
        }
        notifyWearOfficialRefreshed(context)
    }

    /** Payload aus einem DataItem — null, wenn Pflichtfelder fehlen.
     *  [WearSyncContract.KEY_UPDATED] fehlt bei einem aelteren Telefon;
     *  `containsKey` statt `getLong` mit Default, weil `getLong` sonst nicht
     *  von einem echten `0L`-Zeitstempel zu unterscheiden waere (siehe
     *  [SyncDecision.shouldApply]). */
    fun payloadOf(item: DataItem): SyncDecision.Payload? {
        val map = DataMapItem.fromDataItem(item).dataMap
        return SyncDecision.Payload(
            scheduleText = map.getString(WearSyncContract.KEY_SCHEDULE) ?: return null,
            lat = map.getDouble(WearSyncContract.KEY_LAT),
            lng = map.getDouble(WearSyncContract.KEY_LNG),
            city = map.getString(WearSyncContract.KEY_CITY) ?: return null,
            updatedEpochMs = if (map.containsKey(WearSyncContract.KEY_UPDATED)) {
                map.getLong(WearSyncContract.KEY_UPDATED)
            } else {
                null
            },
            zone = map.getString(WearSyncContract.KEY_ZONE),
        )
    }

    /**
     * Holt bereits vorhandene DataItems nach (nur solange der Telefon-Ort
     * unbekannt ist, siehe [SyncDecision.shouldReplay] — danach
     * kostet der App-Start keinen gms-Roundtrip mehr). Wirft nie ausser
     * CancellationException; true, wenn etwas angewendet wurde.
     *
     * Bis Fix-Runde 5 galt diese Zusage NICHT: die Vorpruefung
     * (heute [WearSettings.phonePlace], ein nackter `store.data.first()`,
     * der nichts faengt, plus [SyncDecision.shouldReplay]) stand VOR dem
     * `try`. Eine DataStore-`IOException` verliess die Funktion damit
     * ungehindert — und der einzige Aufrufer ist `MainActivity.onStart` im
     * blanken `MainScope` (kein `SupervisorJob`, kein
     * `CoroutineExceptionHandler`): derselbe Absturzpfad wie in [apply] vor
     * Fix-Runde 4, nur zwei Funktionen weiter unten. Die Vorpruefung steht
     * jetzt IM `try`; ihr `false` ("nichts nachzuholen") und das `false` des
     * `catch`-Zweigs ("Nachholen gescheitert") haben fuer den Aufrufer
     * ohnehin dieselbe Bedeutung: nicht neu zeichnen.
     */
    suspend fun replayExisting(context: Context): Boolean {
        return try {
            if (!SyncDecision.shouldReplay(WearSettings.phonePlace(context))) return false
            var gefunden = false
            val payloads = withContext(Dispatchers.IO) {
                val buffer = Tasks.await(
                    Wearable.getDataClient(context).getDataItems(),
                    10,
                    TimeUnit.SECONDS,
                )
                try {
                    // Zuerst der Ort: er hat Vorrang vor dem im Zeiten-Paket
                    // (siehe [SyncDecision.acceptsPlace]).
                    buffer.filter { it.uri.path == WearSyncContract.PATH_PLACE }.forEach {
                        applyPlace(context, it)
                        gefunden = true
                    }
                    // Beim Nachholen auch die Verschiebung übernehmen (eigenes DataItem).
                    buffer.filter { it.uri.path == WearSyncContract.PATH_OFFSETS }.forEach { applyOffsets(context, it) }
                    buffer.filter { it.uri.path == WearSyncContract.PATH }.mapNotNull(::payloadOf)
                } finally {
                    buffer.release()
                }
            }
            payloads.forEach { apply(context, it) }
            gefunden || payloads.isNotEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("WearSyncApplier", "Nachholen des bestehenden DataItems fehlgeschlagen", e)
            false
        }
    }
}
