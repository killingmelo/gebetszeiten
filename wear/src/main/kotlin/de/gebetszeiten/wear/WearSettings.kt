package de.gebetszeiten.wear

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import de.gebetszeiten.core.prayertimes.GeoLocation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.locationStore: DataStore<Preferences> by preferencesDataStore(name = "wear_location")

/**
 * Der gespeicherte Notausgang-Schalter der Uhr — einschliesslich der
 * einmaligen Migration aus dem alten `useCalculated` ("immer rechnen").
 * Dasselbe Muster wie `calculationFillsGapsFromPrefs` in
 * `SettingsRepository.kt` (Telefon), reine Funktion aus demselben Grund:
 * sie fasst NUTZERDATEN an, und ohne Robolectric kaeme im DataStore-Flow
 * kein Test an sie heran.
 *
 * Der alte Schalter bedeutete "immer rechnen, amtliche Zeiten ignorieren",
 * der neue bedeutet "rechnen, NUR wo amtliche Zeiten fehlen". Wer ihn an
 * hatte, WILL den Notausgang also weiterhin — und behaelt ihn 1:1
 * (`legacyUseCalculated == true` -> `true`). Wer ihn aus hatte oder ihn nie
 * gesehen hat, bekommt `false`, der Werksstand.
 *
 * Ist [migrated] gesetzt, entscheidet ausschliesslich [stored] — ein
 * liegengebliebener alter Schluessel darf die Wahl nach dem Update nicht
 * mehr ueberschreiben.
 */
internal fun calculationFillsGapsFromPrefs(
    migrated: Boolean,
    stored: Boolean?,
    legacyUseCalculated: Boolean?,
): Boolean {
    if (migrated) return stored ?: false
    return legacyUseCalculated ?: false
}

/** Settings of the watch. The place follows the phone by default
 *  ([FOLLOW_PHONE]); picking a city on the watch switches that off. Falls back
 *  to a default until the phone reports a place or the user picks a city. */
object WearSettings {

    private val LAT = doublePreferencesKey("lat")
    private val LNG = doublePreferencesKey("lng")
    private val CITY = stringPreferencesKey("city")
    /** Zeitzone des Orts (`ZoneId`-Name); fehlt = Zeitzone der Uhr. */
    private val ZONE = stringPreferencesKey("zone")
    /** Fehlt = an (siehe [SyncDecision.followsPhone]). */
    private val FOLLOW_PHONE = booleanPreferencesKey("follow_phone_place")
    /** Zuletzt vom Telefon gemeldeter Ort. Auch dann gemerkt, wenn die Uhr
     *  gerade einen eigenen hat: so greift das Wiedereinschalten sofort. */
    private val PHONE_LAT = doublePreferencesKey("phone_lat")
    private val PHONE_LNG = doublePreferencesKey("phone_lng")
    private val PHONE_CITY = stringPreferencesKey("phone_city")
    private val PHONE_ZONE = stringPreferencesKey("phone_zone")
    /** Kam der Telefon-Ort schon einmal als eigenes DataItem? */
    private val PHONE_PLACE_DIRECT = booleanPreferencesKey("phone_place_direct")
    private val SHOW_REMAINING = booleanPreferencesKey("show_remaining")
    private val VIBRATE = booleanPreferencesKey("vibrate")
    private val CALCULATION_FILLS_GAPS = booleanPreferencesKey("calculation_fills_gaps")
    private val CALCULATION_FILLS_GAPS_MIGRATED = booleanPreferencesKey("calculation_fills_gaps_migrated")

    // Nur noch fuer die einmalige Migration da (Task 16): gelesen,
    // uebersetzt, geloescht.
    private val USE_CALCULATED_LEGACY = booleanPreferencesKey("use_calculated")
    private val SHOW_CEMAAT = booleanPreferencesKey("show_cemaat")
    private val TIME_OFFSETS = stringPreferencesKey("time_offsets")
    private val DEFAULT = GeoLocation(49.4521, 11.0767) // Nürnberg
    private const val DEFAULT_CITY = "Nürnberg"

    /** Alle Anzeige-relevanten Werte in EINEM DataStore-Read (statt 4–7
     *  einzelnen) — der Hauptscreen liest so nur einmal pro Aktualisierung. */
    data class Snapshot(
        val location: GeoLocation,
        val city: String,
        val showRemaining: Boolean,
        val vibrate: Boolean,
        val calculationFillsGaps: Boolean,
        val showCemaat: Boolean,
        val zone: java.time.ZoneId,
        val followPhone: Boolean,
        val phonePlaceKnown: Boolean,
    )

    suspend fun snapshot(context: Context): Snapshot {
        val prefs = context.locationStore.data.first()
        val lat = prefs[LAT]
        val lng = prefs[LNG]
        return Snapshot(
            location = if (lat != null && lng != null) GeoLocation(lat, lng) else DEFAULT,
            city = prefs[CITY] ?: DEFAULT_CITY,
            showRemaining = prefs[SHOW_REMAINING] ?: false,
            vibrate = prefs[VIBRATE] ?: false,
            calculationFillsGaps = resolveCalculationFillsGaps(context, prefs),
            showCemaat = prefs[SHOW_CEMAAT] ?: false,
            zone = zoneOf(prefs[ZONE]),
            followPhone = SyncDecision.followsPhone(prefs[FOLLOW_PHONE]),
            phonePlaceKnown = phonePlaceOf(prefs) != null,
        )
    }

    suspend fun location(context: Context): GeoLocation {
        val prefs = context.locationStore.data.first()
        val lat = prefs[LAT]
        val lng = prefs[LNG]
        return if (lat != null && lng != null) GeoLocation(lat, lng) else DEFAULT
    }

    /** Die Zeitzone, in der die Zeiten des Orts gelten: die vom Telefon
     *  übernommene bzw. die der Uhr-Ortsliste, sonst die der Uhr. Amtliche
     *  Zeiten sind Ortszeit; ohne das kämen Restzeit und Vibration eine Stunde
     *  zu spät, wenn der Ort in einer anderen Zeitzone liegt als die Uhr. */
    suspend fun zone(context: Context): java.time.ZoneId =
        zoneOf(context.locationStore.data.first()[ZONE])

    internal fun zoneOf(stored: String?): java.time.ZoneId =
        stored?.let { runCatching { java.time.ZoneId.of(it) }.getOrNull() } ?: java.time.ZoneId.systemDefault()

    private fun phonePlaceOf(prefs: Preferences): SyncDecision.PhonePlace? {
        return SyncDecision.PhonePlace(
            lat = prefs[PHONE_LAT] ?: return null,
            lng = prefs[PHONE_LNG] ?: return null,
            city = prefs[PHONE_CITY] ?: return null,
            zone = prefs[PHONE_ZONE],
        )
    }

    private fun setActive(prefs: MutablePreferences, place: SyncDecision.PhonePlace) {
        prefs[CITY] = place.city
        prefs[LAT] = place.lat
        prefs[LNG] = place.lng
        if (place.zone != null) prefs[ZONE] = place.zone else prefs.remove(ZONE)
    }

    internal fun activePlaceOf(prefs: Preferences): SyncDecision.PhonePlace? {
        return SyncDecision.PhonePlace(
            lat = prefs[LAT] ?: return null,
            lng = prefs[LNG] ?: return null,
            city = prefs[CITY] ?: return null,
            zone = prefs[ZONE],
        )
    }

    suspend fun phonePlace(context: Context): SyncDecision.PhonePlace? =
        phonePlaceOf(context.locationStore.data.first())

    suspend fun followsPhone(context: Context): Boolean =
        SyncDecision.followsPhone(context.locationStore.data.first()[FOLLOW_PHONE])

    /** Den Ort des Telefons merken und, wenn die Uhr ihm folgt, uebernehmen.
     *  Lesen, Entscheiden und Schreiben in EINER Transaktion: eine Ortswahl an
     *  der Uhr im selben Augenblick darf nicht untergehen.
     *  @return `true`, wenn sich der geltende Ort der Uhr geaendert hat. */
    suspend fun applyPhonePlace(context: Context, place: SyncDecision.PhonePlace, direct: Boolean): Boolean {
        var changed = false
        context.locationStore.edit { changed = applyPhonePlace(it, place, direct) }
        return changed
    }

    internal fun applyPhonePlace(prefs: MutablePreferences, place: SyncDecision.PhonePlace, direct: Boolean): Boolean {
        if (!SyncDecision.acceptsPlace(direct, directSeen = prefs[PHONE_PLACE_DIRECT] ?: false)) return false
        prefs[PHONE_LAT] = place.lat
        prefs[PHONE_LNG] = place.lng
        prefs[PHONE_CITY] = place.city
        if (place.zone != null) prefs[PHONE_ZONE] = place.zone else prefs.remove(PHONE_ZONE)
        if (direct) prefs[PHONE_PLACE_DIRECT] = true
        if (!SyncDecision.followsPhone(prefs[FOLLOW_PHONE]) || activePlaceOf(prefs) == place) return false
        setActive(prefs, place)
        return true
    }

    /** Schalter „Ort vom Telefon“. An: der gemerkte Telefon-Ort gilt sofort.
     *  Aus: die Uhr behaelt den Ort, den sie gerade zeigt. */
    suspend fun saveFollowPhone(context: Context, value: Boolean) {
        context.locationStore.edit { setFollowPhone(it, value) }
    }

    internal fun setFollowPhone(prefs: MutablePreferences, value: Boolean) {
        prefs[FOLLOW_PHONE] = value
        if (value) phonePlaceOf(prefs)?.let { setActive(prefs, it) }
    }

    /** Meldet jede Aenderung der Einstellungen, fuer den gerade sichtbaren Bildschirm. */
    fun changes(context: Context): Flow<Unit> = context.locationStore.data.drop(1).map { }

    suspend fun city(context: Context): String =
        context.locationStore.data.first()[CITY] ?: DEFAULT_CITY

    /** Minuten-Verschiebung vom Telefon (`WearSyncContract.PATH_OFFSETS`); ohne Sync keine. */
    suspend fun timeOffsets(context: Context): de.gebetszeiten.core.prayertimes.TimeOffsets =
        de.gebetszeiten.core.prayertimes.TimeOffsets.decode(context.locationStore.data.first()[TIME_OFFSETS])

    suspend fun saveTimeOffsets(context: Context, value: de.gebetszeiten.core.prayertimes.TimeOffsets) {
        context.locationStore.edit { it[TIME_OFFSETS] = value.encode() }
    }

    /** Show remaining time instead of the clock time (app + complication). */
    suspend fun showRemaining(context: Context): Boolean =
        context.locationStore.data.first()[SHOW_REMAINING] ?: false

    suspend fun saveShowRemaining(context: Context, value: Boolean) {
        context.locationStore.edit { it[SHOW_REMAINING] = value }
    }

    /** Gentle wrist vibration at each prayer time (default off). */
    suspend fun vibrate(context: Context): Boolean =
        context.locationStore.data.first()[VIBRATE] ?: false

    suspend fun saveVibrate(context: Context, value: Boolean) {
        context.locationStore.edit { it[VIBRATE] = value }
    }

    /** Notausgang: die lokale Berechnung springt nur ein, wenn fuer einen Tag
     *  keine amtlichen Zeiten vorliegen (siehe [calculationFillsGapsFromPrefs]
     *  fuer die Migration aus dem alten `useCalculated`). */
    suspend fun calculationFillsGaps(context: Context): Boolean {
        val outer = context.locationStore.data.first()
        return resolveCalculationFillsGaps(context, outer)
    }

    suspend fun saveCalculationFillsGaps(context: Context, value: Boolean) {
        context.locationStore.edit {
            it[CALCULATION_FILLS_GAPS] = value
            // Auch hier gesetzt, nicht nur beim Lesen: wer speichert, hat
            // gewaehlt. Ohne das Flag koennte eine Migration, die noch nicht
            // durch war, die frische Wahl gleich wieder ueberschreiben.
            it[CALCULATION_FILLS_GAPS_MIGRATED] = true
        }
    }

    /**
     * Migrations-bewusster Lesevorgang, dasselbe Muster wie
     * `WearOfficialCache.cacheText`/`migrateWithin`: [outer] ist ein bereits
     * vorhandener Schnappschuss (aus [snapshot] oder [calculationFillsGaps])
     * — ist er schon migriert, reicht ein reiner Lesevorgang ohne
     * Schreibtransaktion (der heisse Pfad, jeder Tile-/Complication-Tick).
     * Nur wenn noch NICHT migriert wurde, oeffnet sich EINE
     * `edit { }`-Transaktion, die Lesen (samt erneuter Migrationspruefung)
     * und Schreiben zusammenhaelt — ein zwischenzeitlich abgeschlossener
     * zweiter Aufruf sieht dort bereits `migrated = true` und schreibt
     * nichts doppelt.
     */
    private suspend fun resolveCalculationFillsGaps(context: Context, outer: Preferences): Boolean {
        val outerMigrated = outer[CALCULATION_FILLS_GAPS_MIGRATED] ?: false
        if (outerMigrated) {
            return calculationFillsGapsFromPrefs(
                migrated = true,
                stored = outer[CALCULATION_FILLS_GAPS],
                legacyUseCalculated = null,
            )
        }
        var result = false
        context.locationStore.edit { prefs ->
            val migrated = prefs[CALCULATION_FILLS_GAPS_MIGRATED] ?: false
            result = calculationFillsGapsFromPrefs(
                migrated = migrated,
                stored = prefs[CALCULATION_FILLS_GAPS],
                legacyUseCalculated = prefs[USE_CALCULATED_LEGACY],
            )
            if (!migrated) {
                prefs[CALCULATION_FILLS_GAPS] = result
                prefs[CALCULATION_FILLS_GAPS_MIGRATED] = true
                prefs.remove(USE_CALCULATED_LEGACY)
            }
        }
        return result
    }

    /** Abgeleitete Sabah-Cemaat-Zeile (Sonnenaufgang − 30 Min) anzeigen. */
    suspend fun showCemaat(context: Context): Boolean =
        context.locationStore.data.first()[SHOW_CEMAAT] ?: false

    suspend fun saveShowCemaat(context: Context, value: Boolean) {
        context.locationStore.edit { it[SHOW_CEMAAT] = value }
    }

    /** Ein an der Uhr gewaehlter Ort. Er gilt, bis der Nutzer die Uhr wieder
     *  dem Telefon folgen laesst; ein Ortswechsel am Telefon aendert ihn nicht. */
    suspend fun saveOwnPlace(context: Context, city: WearCity) {
        context.locationStore.edit { setOwnPlace(it, city) }
    }

    internal fun setOwnPlace(prefs: MutablePreferences, city: WearCity) {
        prefs[FOLLOW_PHONE] = false
        setActive(prefs, SyncDecision.PhonePlace(city.latitude, city.longitude, city.name, city.zone))
    }
}
