package de.gebetszeiten.official

import android.content.Context
import de.gebetszeiten.core.prayertimes.officialtimes.OfficialTimesFetcher
import de.gebetszeiten.core.prayertimes.officialtimes.SixTimes
import de.gebetszeiten.data.AppSettings
import de.gebetszeiten.data.placeIsChosen
import de.gebetszeiten.net.CompositeDiyanetFetcher
import de.gebetszeiten.net.create
import de.gebetszeiten.prayer.placeZoneOrNull
import java.time.LocalDate

/** Online flavor: official times come from Diyanet (direct, proxy fallback). */
object OfficialTimesProvider {
    const val isOnline = true

    /** `bundledLocationId` bleibt hier: das DE-Bundle (`BundledOfficialSource`)
     *  ist App-seitig, `:net-diyanet` kennt nur `:core-prayertimes`. */
    fun fetcher(context: Context): OfficialTimesFetcher = CompositeDiyanetFetcher.create(context) { lat, lng ->
        BundledOfficialSource.nearestLocation(context, lat, lng)?.diyanetId
    }

    /** Frisch geholte amtliche Zeiten zur Uhr replizieren (wirft nie).
     *  [updatedEpochMs] ist der Zeitpunkt, zu dem DIESER Stand hier auf dem
     *  Telefon zuletzt erfolgreich abgerufen wurde (siehe
     *  `WearSyncContract.KEY_UPDATED`) — `null`, wenn dafuer (noch) kein
     *  Cache-Kopf existiert. */
    suspend fun syncToWear(context: Context, schedule: Map<LocalDate, SixTimes>, settings: AppSettings, updatedEpochMs: Long?) =
        WearCacheSync.create(context).push(
            schedule, settings.latitude, settings.longitude, settings.city, updatedEpochMs,
            zone = settings.placeZoneOrNull()?.id,
        )

    /** Den am Telefon gewählten Ort zur Uhr (eigenes DataItem, wirft nie). */
    suspend fun syncPlaceToWear(context: Context, settings: AppSettings) {
        if (!settings.placeIsChosen()) return
        WearCacheSync.pushPlace(
            context, settings.latitude, settings.longitude, settings.city, settings.placeZoneOrNull()?.id,
        )
    }

    /** Die Minuten-Verschiebung zur Uhr (eigenes DataItem, wirft nie). */
    suspend fun syncOffsetsToWear(context: Context, offsets: de.gebetszeiten.core.prayertimes.TimeOffsets) =
        WearCacheSync.pushOffsets(context, offsets)
}
