package de.gebetszeiten.official

import android.content.Context
import de.gebetszeiten.core.prayertimes.officialtimes.OfficialTimesFetcher
import de.gebetszeiten.core.prayertimes.officialtimes.SixTimes
import de.gebetszeiten.data.AppSettings
import java.time.LocalDate

/** Offline flavor: no online source — the app is provably network-free. */
object OfficialTimesProvider {
    const val isOnline = false
    fun fetcher(context: Context): OfficialTimesFetcher? = null

    /** Offline gibt es nichts zu syncen (kein Online-Cache, kein gms). */
    @Suppress("UNUSED_PARAMETER")
    suspend fun syncToWear(context: Context, schedule: Map<LocalDate, SixTimes>, settings: AppSettings, updatedEpochMs: Long?) = Unit

    /** Offline: keine Uhr-Verbindung. */
    @Suppress("UNUSED_PARAMETER")
    suspend fun syncPlaceToWear(context: Context, settings: AppSettings) = Unit

    /** Offline: keine Uhr-Verbindung. */
    @Suppress("UNUSED_PARAMETER")
    suspend fun syncOffsetsToWear(context: Context, offsets: de.gebetszeiten.core.prayertimes.TimeOffsets) = Unit
}
