package de.gebetszeiten.official

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import de.gebetszeiten.core.prayertimes.officialtimes.ScheduleText
import de.gebetszeiten.core.prayertimes.officialtimes.SixTimes
import de.gebetszeiten.core.prayertimes.officialtimes.WearSyncContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Repliziert den amtlichen Zeiten-Cache als DataItem an die Uhr
 * (Zustands-Sync mit garantierter Zustellung, last-value-wins).
 * Wirft nie — ein fehlgeschlagener Sync ist folgenlos, der nächste
 * Refresh versucht es erneut. Leere Zeitpläne werden nie gepusht,
 * damit der letzte gute Stand auf der Uhr bleibt.
 */
class WearCacheSync(
    private val put: suspend (schedule: String, lat: Double, lng: Double, city: String, updatedEpochMs: Long?, zone: String?) -> Unit,
    private val log: (String, Exception) -> Unit = { msg, e ->
        android.util.Log.w("WearCacheSync", msg, e)
    },
) {

    /** [updatedEpochMs] ist der Zeitpunkt, zu dem DAS TELEFON [schedule]
     *  zuletzt erfolgreich abgerufen hat (`OfficialTimesCache.updatedEpochMs`
     *  am Aufrufer) — bewusst NICHT `System.currentTimeMillis()` an dieser
     *  Stelle: das waere der Sende-, nicht der Abrufzeitpunkt, und die Uhr
     *  braucht genau Letzteren fuer ihren Freshness-Vergleich (siehe
     *  `WearSyncContract.KEY_UPDATED`). */
    suspend fun push(schedule: Map<LocalDate, SixTimes>, lat: Double, lng: Double, city: String, updatedEpochMs: Long?, zone: String? = null) {
        if (schedule.isEmpty()) return
        try {
            put(ScheduleText.serialize(schedule), lat, lng, city, updatedEpochMs, zone)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Wear-Sync fehlgeschlagen", e)
        }
    }

    companion object {
        /** Verschiebung als eigenes DataItem; ein Fehler ist folgenlos (wie beim Zeiten-Sync). */
        suspend fun pushOffsets(context: Context, offsets: de.gebetszeiten.core.prayertimes.TimeOffsets) {
            try {
                val request = PutDataMapRequest.create(WearSyncContract.PATH_OFFSETS).apply {
                    dataMap.putString(WearSyncContract.KEY_OFFSETS, offsets.encode())
                }.asPutDataRequest().setUrgent()
                withContext(Dispatchers.IO) {
                    Tasks.await(Wearable.getDataClient(context).putDataItem(request), 10, TimeUnit.SECONDS)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("WearCacheSync", "Verschiebung nicht zur Uhr gesendet", e)
            }
        }

        /** Den gewählten Ort als eigenes DataItem senden, unabhängig davon, ob
         *  es Zeiten zu schicken gibt. Gleicher Ort = gleiches DataItem, die Uhr
         *  wird dann nicht geweckt. Ein Fehler ist folgenlos: jeder App-Start und
         *  jeder Gebets-Alarm versucht es erneut. */
        suspend fun pushPlace(context: Context, lat: Double, lng: Double, city: String, zone: String?) {
            try {
                val request = PutDataMapRequest.create(WearSyncContract.PATH_PLACE).apply {
                    dataMap.putDouble(WearSyncContract.KEY_LAT, lat)
                    dataMap.putDouble(WearSyncContract.KEY_LNG, lng)
                    dataMap.putString(WearSyncContract.KEY_CITY, city)
                    if (zone != null) dataMap.putString(WearSyncContract.KEY_ZONE, zone)
                }.asPutDataRequest().setUrgent()
                withContext(Dispatchers.IO) {
                    Tasks.await(Wearable.getDataClient(context).putDataItem(request), 10, TimeUnit.SECONDS)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("WearCacheSync", "Ort nicht zur Uhr gesendet", e)
            }
        }

        // `setUrgent` überall: ohne das darf das System ein DataItem bis zu
        // 30 Minuten zurückhalten, und die Uhr zeigte so lange den alten Ort.
        // Gesendet wird nur bei geändertem Inhalt, also selten.
        fun create(context: Context) = WearCacheSync(
            put = { schedule, lat, lng, city, updatedEpochMs, zone ->
                val request = PutDataMapRequest.create(WearSyncContract.PATH).apply {
                    dataMap.putString(WearSyncContract.KEY_SCHEDULE, schedule)
                    dataMap.putDouble(WearSyncContract.KEY_LAT, lat)
                    dataMap.putDouble(WearSyncContract.KEY_LNG, lng)
                    dataMap.putString(WearSyncContract.KEY_CITY, city)
                    // Fehlt bewusst, wenn null (siehe KDoc an
                    // `WearSyncContract.KEY_UPDATED`) — kein Platzhalterwert,
                    // der auf der Uhr wie ein echter Zeitstempel aussaehe.
                    if (updatedEpochMs != null) dataMap.putLong(WearSyncContract.KEY_UPDATED, updatedEpochMs)
                    if (zone != null) dataMap.putString(WearSyncContract.KEY_ZONE, zone)
                }.asPutDataRequest().setUrgent()
                withContext(Dispatchers.IO) {
                    Tasks.await(Wearable.getDataClient(context).putDataItem(request), 10, TimeUnit.SECONDS)
                }
            },
        )
    }
}
