package de.gebetszeiten.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Manually configured location and widget options. No GPS, no network. */
data class AppSettings(
    val latitude: Double,
    val longitude: Double,
    val city: String,
    /** Region/Provinz des aktuellen Orts, sofern bekannt (`null` = unbekannt).
     *  Nur zum Unterscheiden gleichnamiger Orte da: ohne dieses Feld verliert
     *  ein Suchtreffer seine Region beim Speichern, und `recentPlaceLabel`
     *  könnte zwei Favoriten „Esenköy" nie auseinanderhalten. */
    val region: String? = null,
    /** Land des aktuellen Orts (ISO-3166 alpha-2, z. B. „FI“), sofern bekannt.
     *  Daraus ergibt sich die Zeitzone des Orts ([de.gebetszeiten.prayer.zone]):
     *  amtliche Zeiten sind Ortszeit, und ein Alarm für Helsinki muss auf
     *  Helsinki-Zeit fallen, auch wenn das Telefon noch auf deutscher Zeit
     *  steht. `null` (manuelle Koordinaten, Altbestand) = Zeitzone des Telefons. */
    val country: String? = null,
    /** Online flavor: use official Diyanet times fetched online (else offline calc).
     *  Im Online-Flavor ab Werk an — amtliche Zeiten sind der Zweck des Flavors;
     *  der Settings-Schalter bleibt das Opt-out. Offline immer false. */
    val useOnline: Boolean = de.gebetszeiten.official.OfficialTimesProvider.isOnline,
    /** Notausgang: die lokale astronomische Berechnung springt nur ein, wenn
     *  fuer einen Tag keine amtlichen Zeiten vorliegen. Amtliche Zeiten haben
     *  IMMER Vorrang, wenn es sie gibt — dieses Feld entscheidet nur, was
     *  passiert, wenn es sie NICHT gibt: rechnen (true) oder gar keine Zeiten
     *  zeigen (false, Werkseinstellung).
     *
     *  Hiess bis Aufgabe 15 `useCalculated` und bedeutete "immer rechnen,
     *  amtliche Zeiten ignorieren" — das genaue Gegenteil der Vorrang-Regel
     *  oben. Wer den alten Schalter an hatte, behaelt nach der Migration
     *  seinen Notausgang (siehe [calculationFillsGapsFromPrefs]); die
     *  Bedeutungsaenderung selbst betrifft nur noch Tage, an denen amtliche
     *  Zeiten VORLIEGEN — die zeigt die App jetzt statt der Berechnung. */
    val calculationFillsGaps: Boolean = false,
    /** Show optional voluntary (nafl) prayer windows. */
    val showNafl: Boolean = false,
    /** Show the Hanafi makruh (karaha) segments. */
    val showKaraha: Boolean = true,
    /** Abgeleitete Gemeinschaftsgebetszeit (Sabah-Cemaat) unter Fajr anzeigen. */
    val showCemaat: Boolean = false,
    /** Cemaat-Vorlauf: Minuten vor Sonnenaufgang (übliche Diyanet-Praxis: 30). */
    val cemaatOffsetMinutes: Int = 30,
    /** Extra text scaling on top of the system setting (1.0 = none). */
    val fontScale: Float = 1f,
    /** Stronger-contrast colour scheme. */
    val highContrast: Boolean = false,
    /** Prayer names (Prayer.name) that fire a silent reminder notification. */
    val reminders: Set<String> = DEFAULT_REMINDERS,
    /** Minutes before a prayer for an additional heads-up notification (0 = off). */
    val reminderLeadMinutes: Int = 0,
    /** Persistent silent "next prayer" notification (lock-screen visible). */
    val persistentNotification: Boolean = false,
    /** Reminder style: SILENT (default), VIBRATE, or SOUND. */
    val reminderStyle: String = STYLE_SILENT,
    /** Ein Satz „Wert dieses Gebets“ in der aufgeklappten Meldung zur
     *  Gebetszeit (nicht im Vorlauf, nicht in der Daueranzeige). */
    val showPrayerVirtue: Boolean = true,
    /** Aḏān zur Gebetszeit, ab Werk aus (siehe [de.gebetszeiten.adhan.AdhanConfig]). */
    val adhan: de.gebetszeiten.adhan.AdhanConfig = de.gebetszeiten.adhan.AdhanConfig(),
    /** Forced theme: SYSTEM (default), LIGHT, or DARK. */
    val themeMode: String = THEME_SYSTEM,
    /** Hijri date correction in days (moon-sighting differences), −2..+2. */
    val hijriOffsetDays: Int = 0,
    /** Minuten-Verschiebung je Zeit, vom Nutzer gewählt; überall gekennzeichnet. */
    val timeOffsets: de.gebetszeiten.core.prayertimes.TimeOffsets = de.gebetszeiten.core.prayertimes.TimeOffsets.NONE,
    /** Farbthema des Widgets (`de.gebetszeiten.widget.WidgetTheme.key`). */
    val widgetTheme: String = "system",
    /** Deckkraft des Widget-Hintergrunds in Prozent, 0 bis 100. Ersetzt den
     *  frueheren Schalter „transparent“ (der entsprach 45 %). */
    val widgetOpacity: Int = 100,
    /** Aufbau des Widgets (`de.gebetszeiten.widget.WidgetFormat.key`). */
    val widgetFormat: String = "standard",
    /** Nicht gespeichert: setzt `NextPrayerWidget.withWidgetNeeds`, wenn ein
     *  einzelnes Widget mit eigener Restzeit-Art die Stufen-Kette braucht. */
    val widgetStepAlarms: Boolean = false,
    /** Nicht gespeichert, wie [widgetStepAlarms]: ein Widget zeigt Datum oder
     *  Tagesplan und braucht um Mitternacht den neuen Tag. */
    val widgetMidnightAlarm: Boolean = false,
    /** Restzeit-Darstellung fuer ALLE Flaechen: OFF, PRECISION_STEPS
     *  (abgerundete Stufen, die die App selbst weiterstellt) oder
     *  PRECISION_EXACT (Live-Countdown, vom System gezeichnet).
     *
     *  Der eine Regler, der die vier alten (`show_countdown`,
     *  `remaining_precision`, `widget_countdown`, `notification_countdown`)
     *  ersetzt: Hauptbildschirm, Widget, Dauerbenachrichtigung und
     *  Statusleisten-Symbol folgen ihm gemeinsam. Bestandsstaende werden in
     *  [countdownModeFromPrefs] einmalig zusammengefuehrt.
     *
     *  [persistentNotification] bleibt daneben eigenstaendig — es entscheidet,
     *  OB es eine Benachrichtigung gibt, nicht wie sie aussieht. */
    val countdownMode: String = COUNTDOWN_OFF,
    /** Restzeit als Live-Anzeige in der Statusleiste (Android 16, „Pille“).
     *  Aus: in der Statusleiste nur das ruhige Symbol, keine Zahl. */
    val liveStatusBar: Boolean = true,
    /** Dauerhafte Anzeige auch auf dem Sperrbildschirm. */
    val lockScreenVisible: Boolean = true,
    /** Restzeit in Widgets ohne eigene Einstellung. */
    val countdownInWidget: Boolean = true,
    /** Text der Pille: [PILL_TEXT_NUMBER] („40“) oder [PILL_TEXT_PRAYER] („ʿIšāʾ 40“). */
    val pillText: String = PILL_TEXT_NUMBER,
    /** Symbol der Pille: [PILL_ICON_MOON], [PILL_ICON_PRAYER] oder [PILL_ICON_NUMBER]. */
    val pillIcon: String = PILL_ICON_MOON,
    /** Daueranzeige: der gewählte Ort in der Zeile. */
    val ongoingPlace: Boolean = true,
    /** Daueranzeige: das laufende Gebet („aktuell: Maġrib“). */
    val ongoingActive: Boolean = true,
    /** Daueranzeige: das kleine Tagesbild. */
    val ongoingPhoto: Boolean = true,
    /** Daueranzeige: aufgeklappt alle Zeiten des Tages. */
    val ongoingDay: Boolean = false,
    /** Zuletzt gewählte Orte (neuester zuerst), für schnellen Ortswechsel ohne Suche. */
    val recentPlaces: List<City> = emptyList(),
    /** Bewusst gemerkte Orte (in der Reihenfolge des Hinzufügens). Unabhängig
     *  von [recentPlaces]: manuell und dauerhaft statt automatisch und flüchtig. */
    val favorites: List<Favorite> = emptyList(),
    /** Ob die Pause-Meldung ("Keine amtlichen Zeiten — Erinnerungen
     *  pausiert", Aufgabe 14) schon einmal gezeigt wurde. Systemzustand,
     *  KEIN Einstellungswert vom Nutzer — deshalb schreibt [save] dieses
     *  Feld bewusst nicht mit; nur [SettingsRepository.resolvePauseNotice]
     *  darf es aendern (siehe dort zur Transaktion, die das erzwingt). */
    val pauseNoticeShown: Boolean = false,
    /**
     * Ob der Nutzer die Ersteinrichtung schon durchlaufen hat.
     *
     * Systemzustand wie [pauseNoticeShown]: [save] schreibt ihn nicht,
     * nur [SettingsRepository.markOnboardingDone] setzt ihn.
     *
     * Der Feld-Vorgabewert ist `true`, und das ist die Ausnahme von der
     * Regel „Vorgabe = Werkseinstellung": er dient hier als Startwert von
     * `PrayerViewModel.settings` (`stateIn`), bevor der DataStore gelesen
     * ist. Stuende hier `false`, blitzte die Ersteinrichtung bei JEDEM
     * App-Start fuer ein paar Frames auf, auch bei laengst eingerichteten
     * Nutzern. Die echte Werkseinstellung entsteht beim Aufloesen:
     * `prefs[ONBOARDING_DONE] ?: false` — wer den Schluessel nicht hat, war
     * noch nicht da.
     */
    val onboardingDone: Boolean = true,
    /** Ob die Ersteinrichtung eine NEUINSTALLATION vor sich hat (sonst einen
     *  Bestandsnutzer). Entscheidet ueber den Wortlaut und, bis zum Abschluss
     *  der Ersteinrichtung, ob der Ort zur Uhr geht ([placeIsChosen]) —
     *  siehe `SettingsRepository.settings`. */
    val onboardingFresh: Boolean = true,
) {
    /**
     * True, wenn irgendeine Oberflaeche die Anzeige-Weckkette braucht
     * (`PrayerAlarmScheduler.scheduleDisplayStep`).
     *
     * Frueher hiess das `anyStepsCountdown()` und fragte nur nach
     * `PRECISION_STEPS`. Der Name luegt seit dem Statusleisten-Symbol: die
     * Dauerbenachrichtigung braucht die Kette auch im EXACT-Modus. Dort
     * zeichnet zwar der Systemzaehler den Text, aber das Symbol stellt nur
     * die App weiter — ohne Weckvorgaenge bliebe es zwischen zwei Gebeten
     * auf „1h" stehen.
     *
     * Das Widget bleibt bei `PRECISION_STEPS`: es hat kein Symbol, und
     * seine EXACT-Anzeige kommt ohne die App aus.
     */
    fun needsDisplayStepAlarms(): Boolean =
        widgetNeedsStepAlarms() || notificationNeedsStepAlarms()

    /** Das Widget braucht die Kette nur fuer STEPS — es hat kein Symbol, und
     *  seine EXACT-Anzeige zeichnet der Systemzaehler ohne die App. Der
     *  Aufbau „Countdown groß“ zeigt die Restzeit auch bei Countdown aus,
     *  dann in Stufen; ohne die Kette bliebe sie bis zum naechsten Gebet stehen. */
    fun widgetNeedsStepAlarms(): Boolean =
        widgetStepAlarms ||
            countdownMode == PRECISION_STEPS ||
            (countdownMode == COUNTDOWN_OFF && widgetFormat == "countdown")

    /** Die Dauerbenachrichtigung braucht sie in BEIDEN Modi: im EXACT-Modus
     *  zeichnet der Systemzaehler zwar den Text, das Statusleisten-Symbol
     *  stellt aber nur die App weiter.
     *
     *  Getrennt von [needsDisplayStepAlarms], weil der Alarm-Planer nicht nur
     *  wissen muss OB die Kette laeuft, sondern auch WELCHE Ziele Grenzen
     *  bekommen. Stuende die Bedingung dort ein zweites Mal, koennten die
     *  beiden auseinanderlaufen: die Kette liefe, das Ziel der
     *  Benachrichtigung fehlte, `boundaries` bliebe leer, der Alarm wuerde
     *  abbestellt — und das Symbol froere zwischen zwei Gebeten ein, ohne
     *  dass ein Test es merkt.
     *
     *  Seit Task 16 fragen beide Praedikate dieselbe Einstellung
     *  [countdownMode]; die Asymmetrie bleibt trotzdem, denn sie kam nie von
     *  der Einstellung, sondern vom Symbol. */
    /** Die Wahl für die Dauerbenachrichtigung, als ein Wert für [de.gebetszeiten.notify.PrayerNotifier.updateOngoing]. */
    fun liveLook(): de.gebetszeiten.notify.LiveLook = de.gebetszeiten.notify.LiveLook(
        statusBar = liveStatusBar,
        lockScreen = lockScreenVisible,
        text = pillText,
        icon = pillIcon,
        place = ongoingPlace,
        active = ongoingActive,
        photo = ongoingPhoto,
    )

    /**
     * Restzeit gewählt. Wer sie einschaltet, will sie auf dem Sperrbildschirm
     * sehen (so heißt der Regler auch), und dort steht sie in der
     * Daueranzeige: die geht dann mit an. Danach bleibt ihr Schalter frei,
     * ein Wechsel zwischen „Stufen“ und „Genau“ schaltet sie nicht wieder ein.
     */
    fun withCountdownMode(mode: String): AppSettings = copy(
        countdownMode = mode,
        persistentNotification = persistentNotification ||
            (countdownMode == COUNTDOWN_OFF && mode != COUNTDOWN_OFF),
    )

    fun notificationNeedsStepAlarms(): Boolean =
        persistentNotification && countdownMode != COUNTDOWN_OFF

    /**
     * Ob ein Online-Abrufversuch fuer amtliche Zeiten ueberhaupt etwas
     * bewirken KANN. [useOnline] ist seit [useOnlineFromPrefs] bereits auf
     * den Flavor geklemmt (Offline-Build: invariant `false`).
     *
     * Bis Aufgabe 15 kam noch `&& !useCalculated` dazu: der Schalter hiess
     * damals "immer rechnen, amtliche Zeiten ignorieren", und unter ihm war
     * ein Abruf sinnlos — sein Ergebnis wurde ja nie angezeigt. Seit er
     * [calculationFillsGaps] heisst und nur noch als Notausgang fuer LUECKEN
     * eingreift, gilt das Gegenteil: wer ihn einschaltet, will amtliche
     * Zeiten WEITERHIN — die Berechnung soll nur einspringen, wo keine da
     * sind. Ein Abruf ist unter [calculationFillsGaps] also GENAUSO sinnvoll
     * wie ohne; die zweite Bedingung entfaellt ersatzlos, die Funktion bleibt
     * aber stehen (fuenf Aufrufstellen), damit sich die Bedeutung an einer
     * einzigen Stelle aendern liess statt an jeder einzeln.
     *
     * Vorher stand die Konjunktion einzeln in
     * `SettingsSheet.SourceStatusSection` (zweimal: `canFetch` und die
     * Knopf-Sichtbarkeit) und musste in Aufgabe 11 fuer `noTimesNotice` in
     * `HeuteContent` und `MonatScreen` ein drittes/viertes Mal geschrieben
     * werden — genau das Muster, das im offline-Flavor schon einmal ein
     * vergessenes viertes Mal hatte (siehe [useOnlineFromPrefs]).
     */
    fun canFetchOfficial(): Boolean = useOnline

    companion object {
        val DEFAULT_REMINDERS = setOf("FAJR", "DHUHR", "ASR", "MAGHRIB", "ISHA")
        const val STYLE_SILENT = "SILENT"
        const val STYLE_VIBRATE = "VIBRATE"
        const val STYLE_SOUND = "SOUND"
        const val THEME_SYSTEM = "SYSTEM"
        const val THEME_LIGHT = "LIGHT"
        const val THEME_DARK = "DARK"
        const val PRECISION_STEPS = "STEPS"
        const val PRECISION_EXACT = "EXACT"
        const val COUNTDOWN_OFF = "OFF"
        const val PILL_TEXT_NUMBER = "number"
        const val PILL_TEXT_PRAYER = "prayer"
        const val PILL_ICON_MOON = "moon"
        const val PILL_ICON_PRAYER = "prayer"
        const val PILL_ICON_NUMBER = "number"

        // Sensible default until the user picks a location.
        val DEFAULT = AppSettings(
            latitude = 49.4521,
            longitude = 11.0767,
            city = "Nürnberg",
            region = null,
            country = "DE",
            useOnline = de.gebetszeiten.official.OfficialTimesProvider.isOnline,
            calculationFillsGaps = false,
            showNafl = false,
            showKaraha = true,
            showCemaat = false,
            cemaatOffsetMinutes = 30,
            fontScale = 1f,
            highContrast = false,
            reminders = DEFAULT_REMINDERS,
            reminderLeadMinutes = 0,
            persistentNotification = false,
            reminderStyle = STYLE_SILENT,
            showPrayerVirtue = true,
            themeMode = THEME_SYSTEM,
            hijriOffsetDays = 0,
            timeOffsets = de.gebetszeiten.core.prayertimes.TimeOffsets.NONE,
            widgetTheme = "system",
            widgetOpacity = 100,
            widgetFormat = "standard",
            countdownMode = COUNTDOWN_OFF,
            recentPlaces = emptyList(),
            favorites = emptyList(),
        )
    }
}

/** Hat der Nutzer den Ort selbst gewaehlt? Auf einer Neuinstallation steht
 *  bis zum Abschluss der Ersteinrichtung der Werksort (Nuernberg) in den
 *  Einstellungen; der darf nicht als „Ort des Telefons" auf die Uhr. */
fun AppSettings.placeIsChosen(): Boolean = onboardingDone || !onboardingFresh

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** DataStore kann keinen `null`-Wert ablegen, deshalb wird „unbekannte Region"
 *  als leerer String geschrieben und beim Lesen wieder zu `null`. Ein FEHLENDER
 *  Schlüssel (Bestandsnutzer, keine Migration) liefert `null` als Eingabe und
 *  damit ebenfalls `null` — beides ist derselbe Zustand.
 *
 *  Ausgelagert, weil das Repository selbst einen Android-Context braucht und
 *  ohne Robolectric nicht testbar ist: so hat der Rundlauf des Feldes doch eine
 *  Naht, an der ein reiner JVM-Test greifen kann. */
internal fun regionToPref(region: String?): String = region.orEmpty()

internal fun regionFromPref(stored: String?): String? = stored?.ifBlank { null }

/**
 * Der gespeicherte Restzeit-Modus — einschliesslich der einmaligen
 * Zusammenfuehrung der vier alten Regler zu [AppSettings.countdownMode].
 *
 * Reine Funktion aus demselben Grund wie [regionToPref]: sie fasst
 * NUTZERDATEN an, und im DataStore-Flow kaeme ohne Robolectric kein Test an
 * sie heran. Wer heute die genaue Anzeige hat, muss sie danach haben; wer nie
 * eine Restzeit wollte, darf nach dem Update keine bekommen.
 *
 * Regel: der erste nicht-`OFF`-Wert gewinnt, sonst `OFF`. Reihenfolge:
 *  1. `notification_countdown` — die Dauerbenachrichtigung ist die
 *     sichtbarste Flaeche, ihr Modus wurde am ehesten bewusst gewaehlt.
 *  2. `widget_countdown`.
 *  3. `remaining_precision`, **nur wenn `show_countdown` an war**: der Wert
 *     stand ab Werk auf `STEPS` und war damit auch bei jedem gesetzt, der die
 *     Restzeit nie eingeschaltet hat. Allein ausgewertet schaltete er jedem
 *     Bestandsnutzer die Anzeige ein — samt ihrer Weckvorgaenge.
 *
 * Ist [migrated] gesetzt, entscheidet ausschliesslich [stored]: ein
 * liegengebliebener alter Schluessel darf die Wahl nach dem Update nicht mehr
 * ueberschreiben.
 */
internal fun countdownModeFromPrefs(
    migrated: Boolean,
    stored: String?,
    notificationCountdown: String?,
    widgetCountdown: String?,
    showCountdown: Boolean?,
    remainingPrecision: String?,
): String {
    if (migrated) return stored ?: AppSettings.COUNTDOWN_OFF
    val legacyGlobal = if (showCountdown == true) remainingPrecision else null
    return listOf(notificationCountdown, widgetCountdown, legacyGlobal)
        .firstOrNull { it != null && it != AppSettings.COUNTDOWN_OFF }
        ?: AppSettings.COUNTDOWN_OFF
}

/**
 * Der gespeicherte `useOnline`-Schalter, geklemmt auf den Flavor.
 *
 * Der Offline-Flavor hat keinen Abrufmechanismus (`OfficialTimesProvider.
 * fetcher` liefert dort `null`). Die Migration weiter unten korrigiert beim
 * Umstieg vom alten auf den geflavorten Build nur ein gespeichertes `false`
 * auf den Flavor-Default — ein gespeichertes `true` (z. B. aus einem Restore
 * ueber Flavor-Grenzen hinweg, oder aus einer Version vor dem Flavor-Split)
 * blieb dort bislang unangetastet stehen. Dann zeigte der Offline-Build
 * „Jetzt aktualisieren" und Abruf-Zeilen fuer einen Abruf, den es dort gar
 * nicht gibt.
 *
 * Diese Funktion klemmt das ERGEBNIS jedes Lesevorgangs auf den Flavor,
 * unabhaengig von der Migration oben — damit bekommen `canFetch`, die
 * Knopf-Sichtbarkeit in [SettingsSheet][de.gebetszeiten.ui.LocationSettings]
 * und `noTimesNotice` (Aufgabe 11) alle dieselbe Antwort, statt dieselbe
 * Konjunktion `useOnline && OfficialTimesProvider.isOnline` an mehreren
 * Stellen zu wiederholen — und irgendwo zu vergessen.
 */
internal fun useOnlineFromPrefs(migratedUseOnline: Boolean, isOnlineFlavor: Boolean): Boolean =
    migratedUseOnline && isOnlineFlavor

/**
 * Der gespeicherte Notausgang-Schalter — einschliesslich der einmaligen
 * Migration aus dem alten `useCalculated` ("immer rechnen").
 *
 * Reine Funktion aus demselben Grund wie [countdownModeFromPrefs] und
 * [useOnlineFromPrefs]: sie fasst NUTZERDATEN an, und im DataStore-Flow kaeme
 * ohne Robolectric kein Test an sie heran.
 *
 * Das ist eine Verhaltensaenderung fuer Bestandsnutzer, keine stille
 * Umdeutung desselben Schluessels: der alte Schalter bedeutete "immer
 * rechnen, amtliche Zeiten ignorieren", der neue bedeutet "rechnen, NUR wo
 * amtliche Zeiten fehlen". Wer ihn an hatte, WILL den Notausgang also
 * weiterhin — und behaelt ihn 1:1 (`legacyUseCalculated == true` ->
 * `true`). Wer ihn aus hatte oder ihn nie gesehen hat (frische Installation,
 * `legacyUseCalculated == null`), bekommt `false`, der Werksstand.
 *
 * Ist [migrated] gesetzt, entscheidet ausschliesslich [stored] — derselbe
 * Schutz wie bei [countdownModeFromPrefs]: ein liegengebliebener alter
 * Schluessel darf die Wahl nach dem Update nicht mehr ueberschreiben.
 */
internal fun calculationFillsGapsFromPrefs(
    migrated: Boolean,
    stored: Boolean?,
    legacyUseCalculated: Boolean?,
): Boolean {
    if (migrated) return stored ?: AppSettings.DEFAULT.calculationFillsGaps
    return legacyUseCalculated ?: AppSettings.DEFAULT.calculationFillsGaps
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val LAT = doublePreferencesKey("latitude")
        val LNG = doublePreferencesKey("longitude")
        val CITY = stringPreferencesKey("city")
        val REGION = stringPreferencesKey("region")
        val COUNTRY = stringPreferencesKey("country")
        val COUNTDOWN = booleanPreferencesKey("show_countdown")
        val USE_ONLINE = booleanPreferencesKey("use_online")
        val USE_ONLINE_MIGRATED = booleanPreferencesKey("use_online_migrated")
        val CALCULATION_FILLS_GAPS = booleanPreferencesKey("calculation_fills_gaps")
        val CALCULATION_FILLS_GAPS_MIGRATED = booleanPreferencesKey("calculation_fallback_migrated")

        // Nur noch fuer die einmalige Migration da (Aufgabe 15): gelesen,
        // uebersetzt, geloescht.
        val USE_CALCULATED_LEGACY = booleanPreferencesKey("use_calculated")
        val SHOW_NAFL = booleanPreferencesKey("show_nafl")
        val SHOW_KARAHA = booleanPreferencesKey("show_karaha")
        val SHOW_CEMAAT = booleanPreferencesKey("show_cemaat")
        val CEMAAT_OFFSET = intPreferencesKey("cemaat_offset_minutes")
        val FONT_SCALE = doublePreferencesKey("font_scale")
        val HIGH_CONTRAST = booleanPreferencesKey("high_contrast")
        val REMINDERS = stringSetPreferencesKey("reminders")
        val REMINDER_LEAD = intPreferencesKey("reminder_lead_minutes")
        val PERSISTENT_NOTIFICATION = booleanPreferencesKey("persistent_notification")
        val LIVE_STATUS_BAR = booleanPreferencesKey("live_status_bar")
        val LOCK_SCREEN_VISIBLE = booleanPreferencesKey("lock_screen_visible")
        val COUNTDOWN_IN_WIDGET = booleanPreferencesKey("countdown_in_widget")
        val PILL_TEXT = stringPreferencesKey("pill_text")
        val ONGOING_PLACE = booleanPreferencesKey("ongoing_place")
        val ONGOING_ACTIVE = booleanPreferencesKey("ongoing_active")
        val ONGOING_PHOTO = booleanPreferencesKey("ongoing_photo")
        val ONGOING_DAY = booleanPreferencesKey("ongoing_day")
        val PILL_ICON = stringPreferencesKey("pill_icon")
        val SHOW_PRAYER_VIRTUE = booleanPreferencesKey("show_prayer_virtue")
        val REMINDER_STYLE = stringPreferencesKey("reminder_style")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val HIJRI_OFFSET = intPreferencesKey("hijri_offset_days")
        val TIME_OFFSETS = stringPreferencesKey("time_offsets")
        // Nur noch fuer die Uebernahme in WIDGET_OPACITY gelesen.
        val WIDGET_TRANSPARENT = booleanPreferencesKey("widget_transparent")
        val WIDGET_OPACITY = intPreferencesKey("widget_opacity")
        val WIDGET_THEME = stringPreferencesKey("widget_theme")
        val WIDGET_FORMAT = stringPreferencesKey("widget_format")
        val COUNTDOWN_MODE = stringPreferencesKey("countdown_mode")
        val COUNTDOWN_MIGRATED = booleanPreferencesKey("countdown_migrated")

        // Nur noch fuer die einmalige Zusammenfuehrung da (Task 16): gelesen,
        // uebersetzt, geloescht. COUNTDOWN gehoert auch dazu.
        val REMAINING_PRECISION = stringPreferencesKey("remaining_precision")
        val WIDGET_COUNTDOWN = stringPreferencesKey("widget_countdown")
        val NOTIFICATION_COUNTDOWN = stringPreferencesKey("notification_countdown")
        val RECENT_PLACES = stringPreferencesKey("recent_places")
        val FAVORITES = stringPreferencesKey("favorites")
        val PAUSE_NOTICE_SHOWN = booleanPreferencesKey("pause_notice_shown")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val ONBOARDING_FRESH = booleanPreferencesKey("onboarding_fresh")
        val ADHAN_ENABLED = booleanPreferencesKey("adhan_enabled")
        val ADHAN_PRAYERS = stringSetPreferencesKey("adhan_prayers")
        val ADHAN_VOICE = stringPreferencesKey("adhan_voice")
        val ADHAN_CUSTOM_URI = stringPreferencesKey("adhan_custom_uri")
        val ADHAN_FAJR_URI = stringPreferencesKey("adhan_fajr_uri")
        val ADHAN_DUA_ENABLED = booleanPreferencesKey("adhan_dua_enabled")
        val ADHAN_DUA_URI = stringPreferencesKey("adhan_dua_uri")
        val ADHAN_STREAM = stringPreferencesKey("adhan_stream")
        val ADHAN_VOLUME = intPreferencesKey("adhan_volume")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        // GANZ OBEN, vor jedem `edit`: ein leerer Store heisst
        // Neuinstallation. Danach ist er es nicht mehr — die Migrationen
        // unten schreiben ihre Merker.
        //
        // Der Wert entscheidet ueber den Wortlaut der Ersteinrichtung („So
        // richtest du sie ein" gegen „Nichts hat sich geaendert — aber das
        // hier gibt es") und ueber [placeIsChosen]. Liegt er daneben, liest
        // jemand einen leicht unpassenden Satz, oder die Uhr erfaehrt den Ort
        // erst nach der Ersteinrichtung. Das ist der Grund, warum hier keine
        // Paketmanager-Heuristik steht: sie waere den Aufwand nicht wert.
        val storeWasEmpty = prefs.asMap().isEmpty()
        if (prefs[Keys.ONBOARDING_DONE] == null && prefs[Keys.ONBOARDING_FRESH] == null) {
            context.dataStore.edit { it[Keys.ONBOARDING_FRESH] = storeWasEmpty }
        }
        // Migration: aus den vier alten Reglern wird einer. Die Rechnung
        // steht als reine Funktion oben — hier gaebe es keinen Test dafuer.
        val countdownMigrated = prefs[Keys.COUNTDOWN_MIGRATED] ?: false
        val countdownMode = countdownModeFromPrefs(
            migrated = countdownMigrated,
            stored = prefs[Keys.COUNTDOWN_MODE],
            notificationCountdown = prefs[Keys.NOTIFICATION_COUNTDOWN],
            widgetCountdown = prefs[Keys.WIDGET_COUNTDOWN],
            showCountdown = prefs[Keys.COUNTDOWN],
            remainingPrecision = prefs[Keys.REMAINING_PRECISION],
        )
        if (!countdownMigrated) {
            context.dataStore.edit { migrated ->
                migrated[Keys.COUNTDOWN_MODE] = countdownMode
                migrated[Keys.COUNTDOWN_MIGRATED] = true
                // Weg damit, sonst aufersteht der alte Stand beim naechsten
                // Update, das aus Versehen wieder danach fragt.
                migrated.remove(Keys.COUNTDOWN)
                migrated.remove(Keys.REMAINING_PRECISION)
                migrated.remove(Keys.WIDGET_COUNTDOWN)
                migrated.remove(Keys.NOTIFICATION_COUNTDOWN)
            }
        }
        // Migration: vor dem Flavor-Wechsel wurde use_online im Offline-Build
        // blind mitgespeichert (Schalter war nie sichtbar, siehe
        // OfficialTimesProvider.isOnline-Gate). Bestandsnutzer mit
        // use_online=false bekommen dadurch einmalig den Flavor-Default statt
        // des versehentlich gespeicherten false — danach bleibt ein bewusst
        // ausgeschalteter Schalter ausgeschaltet.
        val useOnlineMigrated = prefs[Keys.USE_ONLINE_MIGRATED] ?: false
        val storedUseOnline = prefs[Keys.USE_ONLINE]
        val migratedUseOnline = if (!useOnlineMigrated && storedUseOnline == false) {
            AppSettings.DEFAULT.useOnline
        } else {
            storedUseOnline ?: AppSettings.DEFAULT.useOnline
        }
        if (!useOnlineMigrated) {
            context.dataStore.edit { migrated ->
                migrated[Keys.USE_ONLINE] = migratedUseOnline
                migrated[Keys.USE_ONLINE_MIGRATED] = true
            }
        }
        // Klemmung am LESEN (siehe useOnlineFromPrefs) — unabhaengig von der
        // Migration oben, damit auch ein bereits migriertes, gespeichertes
        // `true` im Offline-Flavor nicht mehr durchsickert.
        val useOnline = useOnlineFromPrefs(
            migratedUseOnline = migratedUseOnline,
            isOnlineFlavor = de.gebetszeiten.official.OfficialTimesProvider.isOnline,
        )
        // Migration: aus useCalculated ("immer rechnen") wird
        // calculationFillsGaps ("Luecken fuellen") - eine Verhaltensaenderung
        // fuer Bestandsnutzer, siehe calculationFillsGapsFromPrefs. Wie bei
        // COUNTDOWN_MIGRATED oben: der alte Schluessel wird nach der
        // einmaligen Uebernahme entfernt, sonst aufersteht er beim naechsten
        // Update, das aus Versehen wieder danach fragt.
        val calculationFillsGapsMigrated = prefs[Keys.CALCULATION_FILLS_GAPS_MIGRATED] ?: false
        val calculationFillsGaps = calculationFillsGapsFromPrefs(
            migrated = calculationFillsGapsMigrated,
            stored = prefs[Keys.CALCULATION_FILLS_GAPS],
            legacyUseCalculated = prefs[Keys.USE_CALCULATED_LEGACY],
        )
        if (!calculationFillsGapsMigrated) {
            context.dataStore.edit { migrated ->
                migrated[Keys.CALCULATION_FILLS_GAPS] = calculationFillsGaps
                migrated[Keys.CALCULATION_FILLS_GAPS_MIGRATED] = true
                migrated.remove(Keys.USE_CALCULATED_LEGACY)
            }
        }
        AppSettings(
            latitude = prefs[Keys.LAT] ?: AppSettings.DEFAULT.latitude,
            longitude = prefs[Keys.LNG] ?: AppSettings.DEFAULT.longitude,
            city = prefs[Keys.CITY] ?: AppSettings.DEFAULT.city,
            region = regionFromPref(prefs[Keys.REGION]),
            // Ohne gespeicherten Ort gilt der Werksort samt Land; ein
            // gespeicherter Ort ohne Land (Altbestand) bleibt ohne.
            country = if (prefs[Keys.LAT] == null) AppSettings.DEFAULT.country else regionFromPref(prefs[Keys.COUNTRY]),
            useOnline = useOnline,
            calculationFillsGaps = calculationFillsGaps,
            showNafl = prefs[Keys.SHOW_NAFL] ?: AppSettings.DEFAULT.showNafl,
            showKaraha = prefs[Keys.SHOW_KARAHA] ?: AppSettings.DEFAULT.showKaraha,
            showCemaat = prefs[Keys.SHOW_CEMAAT] ?: AppSettings.DEFAULT.showCemaat,
            cemaatOffsetMinutes = prefs[Keys.CEMAAT_OFFSET] ?: AppSettings.DEFAULT.cemaatOffsetMinutes,
            fontScale = (prefs[Keys.FONT_SCALE] ?: AppSettings.DEFAULT.fontScale.toDouble()).toFloat(),
            highContrast = prefs[Keys.HIGH_CONTRAST] ?: AppSettings.DEFAULT.highContrast,
            reminders = prefs[Keys.REMINDERS] ?: AppSettings.DEFAULT.reminders,
            reminderLeadMinutes = prefs[Keys.REMINDER_LEAD] ?: AppSettings.DEFAULT.reminderLeadMinutes,
            persistentNotification = prefs[Keys.PERSISTENT_NOTIFICATION]
                ?: AppSettings.DEFAULT.persistentNotification,
            reminderStyle = prefs[Keys.REMINDER_STYLE] ?: AppSettings.DEFAULT.reminderStyle,
            showPrayerVirtue = prefs[Keys.SHOW_PRAYER_VIRTUE] ?: AppSettings.DEFAULT.showPrayerVirtue,
            adhan = de.gebetszeiten.adhan.AdhanConfig(
                enabled = prefs[Keys.ADHAN_ENABLED] ?: false,
                prayers = prefs[Keys.ADHAN_PRAYERS] ?: de.gebetszeiten.adhan.AdhanConfig.ALL_PRAYERS,
                voice = prefs[Keys.ADHAN_VOICE] ?: de.gebetszeiten.adhan.AdhanConfig.VOICE_BUNDLED,
                customUri = regionFromPref(prefs[Keys.ADHAN_CUSTOM_URI]),
                fajrUri = regionFromPref(prefs[Keys.ADHAN_FAJR_URI]),
                duaEnabled = prefs[Keys.ADHAN_DUA_ENABLED] ?: false,
                duaUri = regionFromPref(prefs[Keys.ADHAN_DUA_URI]),
                stream = de.gebetszeiten.adhan.normalizedStream(prefs[Keys.ADHAN_STREAM]),
                volumePercent = de.gebetszeiten.adhan.normalizedVolume(prefs[Keys.ADHAN_VOLUME]),
            ),
            themeMode = prefs[Keys.THEME_MODE] ?: AppSettings.DEFAULT.themeMode,
            hijriOffsetDays = prefs[Keys.HIJRI_OFFSET] ?: AppSettings.DEFAULT.hijriOffsetDays,
            timeOffsets = de.gebetszeiten.core.prayertimes.TimeOffsets.decode(prefs[Keys.TIME_OFFSETS]),
            widgetTheme = prefs[Keys.WIDGET_THEME] ?: AppSettings.DEFAULT.widgetTheme,
            widgetOpacity = widgetOpacityFromPrefs(prefs[Keys.WIDGET_OPACITY], prefs[Keys.WIDGET_TRANSPARENT]),
            widgetFormat = prefs[Keys.WIDGET_FORMAT] ?: AppSettings.DEFAULT.widgetFormat,
            countdownMode = countdownMode,
            liveStatusBar = prefs[Keys.LIVE_STATUS_BAR] ?: AppSettings.DEFAULT.liveStatusBar,
            lockScreenVisible = prefs[Keys.LOCK_SCREEN_VISIBLE] ?: AppSettings.DEFAULT.lockScreenVisible,
            countdownInWidget = prefs[Keys.COUNTDOWN_IN_WIDGET] ?: AppSettings.DEFAULT.countdownInWidget,
            pillText = prefs[Keys.PILL_TEXT] ?: AppSettings.DEFAULT.pillText,
            pillIcon = prefs[Keys.PILL_ICON] ?: AppSettings.DEFAULT.pillIcon,
            ongoingPlace = prefs[Keys.ONGOING_PLACE] ?: AppSettings.DEFAULT.ongoingPlace,
            ongoingActive = prefs[Keys.ONGOING_ACTIVE] ?: AppSettings.DEFAULT.ongoingActive,
            ongoingPhoto = prefs[Keys.ONGOING_PHOTO] ?: AppSettings.DEFAULT.ongoingPhoto,
            ongoingDay = prefs[Keys.ONGOING_DAY] ?: AppSettings.DEFAULT.ongoingDay,
            recentPlaces = parseRecentPlaces(prefs[Keys.RECENT_PLACES]),
            // Kein Vorgängerschlüssel, keine Migration: fehlt der Schlüssel,
            // ist die Liste leer — der richtige Startzustand.
            favorites = parseFavorites(prefs[Keys.FAVORITES]),
            pauseNoticeShown = prefs[Keys.PAUSE_NOTICE_SHOWN] ?: AppSettings.DEFAULT.pauseNoticeShown,
            // NICHT `?: AppSettings.DEFAULT.onboardingDone` — der Feld-
            // Vorgabewert ist dort `true` und dient nur als Startwert, bevor
            // der Store gelesen ist. Wer den Schluessel nicht hat, war noch
            // nicht in der Ersteinrichtung.
            onboardingDone = prefs[Keys.ONBOARDING_DONE] ?: false,
            // `true` als Rueckfall: wer keinen Merker hat, ist im Zweifel neu.
            onboardingFresh = prefs[Keys.ONBOARDING_FRESH] ?: storeWasEmpty,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun save(value: AppSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAT] = value.latitude
            prefs[Keys.LNG] = value.longitude
            prefs[Keys.CITY] = value.city
            prefs[Keys.REGION] = regionToPref(value.region)
            prefs[Keys.COUNTRY] = regionToPref(value.country)
            prefs[Keys.USE_ONLINE] = value.useOnline
            prefs[Keys.CALCULATION_FILLS_GAPS] = value.calculationFillsGaps
            // Auch hier gesetzt, nicht nur beim Lesen (dasselbe Muster wie
            // COUNTDOWN_MIGRATED): wer speichert, hat gewaehlt. Ohne das Flag
            // koennte eine Migration, die noch nicht durch war, die frische
            // Wahl gleich wieder ueberschreiben.
            prefs[Keys.CALCULATION_FILLS_GAPS_MIGRATED] = true
            prefs[Keys.SHOW_NAFL] = value.showNafl
            prefs[Keys.SHOW_KARAHA] = value.showKaraha
            prefs[Keys.SHOW_CEMAAT] = value.showCemaat
            prefs[Keys.CEMAAT_OFFSET] = value.cemaatOffsetMinutes
            prefs[Keys.FONT_SCALE] = value.fontScale.toDouble()
            prefs[Keys.HIGH_CONTRAST] = value.highContrast
            prefs[Keys.REMINDERS] = value.reminders
            prefs[Keys.REMINDER_LEAD] = value.reminderLeadMinutes
            prefs[Keys.PERSISTENT_NOTIFICATION] = value.persistentNotification
            prefs[Keys.REMINDER_STYLE] = value.reminderStyle
            prefs[Keys.SHOW_PRAYER_VIRTUE] = value.showPrayerVirtue
            // URIs wie die Region: DataStore kennt kein null, leer heisst „keine Datei".
            prefs[Keys.ADHAN_ENABLED] = value.adhan.enabled
            prefs[Keys.ADHAN_PRAYERS] = value.adhan.prayers
            prefs[Keys.ADHAN_VOICE] = value.adhan.voice
            prefs[Keys.ADHAN_CUSTOM_URI] = regionToPref(value.adhan.customUri)
            prefs[Keys.ADHAN_FAJR_URI] = regionToPref(value.adhan.fajrUri)
            prefs[Keys.ADHAN_DUA_ENABLED] = value.adhan.duaEnabled
            prefs[Keys.ADHAN_DUA_URI] = regionToPref(value.adhan.duaUri)
            prefs[Keys.ADHAN_STREAM] = de.gebetszeiten.adhan.normalizedStream(value.adhan.stream)
            prefs[Keys.ADHAN_VOLUME] = de.gebetszeiten.adhan.normalizedVolume(value.adhan.volumePercent)
            prefs[Keys.THEME_MODE] = value.themeMode
            prefs[Keys.HIJRI_OFFSET] = value.hijriOffsetDays
            prefs[Keys.TIME_OFFSETS] = value.timeOffsets.encode()
            prefs[Keys.WIDGET_THEME] = value.widgetTheme
            prefs[Keys.WIDGET_OPACITY] = value.widgetOpacity.coerceIn(0, 100)
            prefs[Keys.WIDGET_FORMAT] = value.widgetFormat
            prefs.remove(Keys.WIDGET_TRANSPARENT)
            prefs[Keys.COUNTDOWN_MODE] = value.countdownMode
            prefs[Keys.LIVE_STATUS_BAR] = value.liveStatusBar
            prefs[Keys.LOCK_SCREEN_VISIBLE] = value.lockScreenVisible
            prefs[Keys.COUNTDOWN_IN_WIDGET] = value.countdownInWidget
            prefs[Keys.PILL_TEXT] = value.pillText
            prefs[Keys.PILL_ICON] = value.pillIcon
            prefs[Keys.ONGOING_PLACE] = value.ongoingPlace
            prefs[Keys.ONGOING_ACTIVE] = value.ongoingActive
            prefs[Keys.ONGOING_PHOTO] = value.ongoingPhoto
            prefs[Keys.ONGOING_DAY] = value.ongoingDay
            // Auch hier gesetzt, nicht nur beim Lesen: wer speichert, hat
            // gewaehlt. Ohne das Flag koennte eine Migration, die noch nicht
            // durch war, die frische Wahl gleich wieder ueberschreiben.
            prefs[Keys.COUNTDOWN_MIGRATED] = true
            prefs[Keys.RECENT_PLACES] = serializeRecentPlaces(value.recentPlaces)
            prefs[Keys.FAVORITES] = serializeFavorites(value.favorites)
            // PAUSE_NOTICE_SHOWN bewusst NICHT hier: es ist Systemzustand,
            // kein Feld, das die Einstellungen-Oberflaeche setzt. Wuerde es
            // hier aus `value.pauseNoticeShown` geschrieben, koennte ein
            // Schnappschuss von VOR einem zwischenzeitlichen
            // `resolvePauseNotice`-Aufruf dessen Ergebnis stillschweigend
            // zuruecksetzen — dieselbe Fehlerklasse wie beim Wear-Cache
            // (Aufgabe 5, migrateWithin): Lesen ausserhalb, Schreiben
            // innerhalb einer eigenen Transaktion, blind.
            //
            // ONBOARDING_DONE aus demselben Grund nicht: es ist ebenfalls
            // Systemzustand. Stuende es hier, setzte JEDES Speichern aus dem
            // Einstellungsblatt die Ersteinrichtung auf „erledigt" — ein
            // Nutzer, der sie abbricht und stattdessen die Einstellungen
            // oeffnet, saehe sie nie wieder. Nur [markOnboardingDone] setzt
            // sie.
        }
    }

    /**
     * Trifft UND persistiert die Pause-Melde-Entscheidung ([pauseNotice]) in
     * EINER DataStore-Transaktion. `PrayerNotifier.updatePauseNotice` wird
     * von VIER Stellen gerufen (`PrayerAlarmReceiver` zweimal, `BootReceiver`,
     * `PrayerViewModel`) — Boot gefolgt vom sofortigen App-Start etwa kann
     * zwei davon nahezu gleichzeitig ausloesen.
     *
     * Laesen (`alreadyShown`), Entscheiden UND Schreiben liegen deshalb ALLE
     * innerhalb von `dataStore.edit { }`, statt den Merker vorher zu lesen
     * und das Ergebnis erst danach in einer zweiten Transaktion abzulegen —
     * genau das Muster, das in Aufgabe 5 bei `WearOfficialCache.migrateWithin`
     * schiefging: ein zwischenzeitlicher zweiter Aufruf saehe sonst denselben
     * veralteten Stand und traefe dieselbe Entscheidung ein zweites Mal
     * (zweimal posten/zuruecknehmen). `edit { }`-Aufrufe auf demselben
     * DataStore werden von DataStore selbst serialisiert: der zweite
     * gleichzeitige Aufruf laeuft immer NACH dem ersten und sieht dessen
     * bereits geschriebenen Merker — er bekommt dann zuverlaessig [PauseNotice.NOTHING],
     * unabhaengig davon, in welcher Reihenfolge die vier Aufrufer eintreffen.
     *
     * [canShow] ist die Berechtigungspruefung (`POST_NOTIFICATIONS`, ab
     * Android 13 standardmaessig verweigert, bis der Nutzer zustimmt) — vom
     * Aufrufer VOR dieser Transaktion ermittelt und nur hereingereicht.
     * Fix-Runde 1: Ohne [canShow] setzte diese Funktion den Merker auf
     * `true`, auch wenn `updatePauseNotice` danach mangels Berechtigung gar
     * nichts posten konnte — der Merker log dann "gemeldet", obwohl der
     * Nutzer nie etwas sah. Erteilt er die Berechtigung erst waehrend
     * DESSELBEN Ausfalls, haette er die Meldung fuer diesen Ausfall nie zu
     * sehen bekommen: genau die Fehlerklasse, die Aufgabe 14 verhindern
     * soll, nur ueber einen anderen Weg. Ist [canShow] falsch, faellt SHOW
     * deshalb auf NOTHING zurueck UND der Merker bleibt unveraendert
     * (`false`) — der naechste Aufruf (evtl. nach erteilter Berechtigung)
     * darf es erneut versuchen. CLEAR ist davon nicht betroffen: Zeiten
     * zurueckziehen/`cancel(...)` funktioniert immer, unabhaengig von der
     * Berechtigung, und ein Merker, der nach Rueckkehr der Zeiten nicht
     * geloescht wird, wuerde die naechste echte Meldung blockieren.
     *
     * [canShow] liest keinen geteilten/veraenderlichen Zustand (nur die
     * aktuell erteilte Berechtigung) — es VOR der Transaktion statt DRIN zu
     * pruefen bringt das oben geloeste Rennen nicht zurueck, denn es gibt
     * nichts, was zwischen zwei nahezu gleichzeitigen Aufrufen ausgelesen
     * und dann veraltet waere: die Berechtigung aendert sich nicht dadurch,
     * dass eine ANDERE der vier Aufrufstellen gerade eine Transaktion
     * durchlaeuft.
     */
    /**
     * Die Ersteinrichtung ist durchlaufen — einmalig, unwiderruflich.
     *
     * Eigene Transaktion am [save] vorbei, aus demselben Grund wie bei
     * [resolvePauseNotice]: es ist Systemzustand, kein Einstellungswert.
     * Wuerde [save] ihn mitschreiben, setzte ihn jedes Speichern aus dem
     * Einstellungsblatt — und ein Nutzer, der die Ersteinrichtung abbricht
     * und stattdessen die Einstellungen oeffnet, saehe sie nie wieder.
     */
    suspend fun markOnboardingDone() {
        context.dataStore.edit { it[Keys.ONBOARDING_DONE] = true }
    }

    suspend fun resolvePauseNotice(hasTimes: Boolean, canShow: Boolean): de.gebetszeiten.notify.PauseNotice {
        var decision = de.gebetszeiten.notify.PauseNotice.NOTHING
        context.dataStore.edit { prefs ->
            val alreadyShown = prefs[Keys.PAUSE_NOTICE_SHOWN] ?: AppSettings.DEFAULT.pauseNoticeShown
            decision = de.gebetszeiten.notify.pauseNotice(hasTimes = hasTimes, alreadyShown = alreadyShown)
            when (decision) {
                de.gebetszeiten.notify.PauseNotice.SHOW -> if (canShow) {
                    prefs[Keys.PAUSE_NOTICE_SHOWN] = true
                } else {
                    // Ohne Berechtigung wird nichts sichtbar - dann darf der
                    // Merker auch nicht "gemeldet" behaupten.
                    decision = de.gebetszeiten.notify.PauseNotice.NOTHING
                }
                de.gebetszeiten.notify.PauseNotice.CLEAR -> prefs[Keys.PAUSE_NOTICE_SHOWN] = false
                de.gebetszeiten.notify.PauseNotice.NOTHING -> Unit
            }
        }
        return decision
    }
}

/**
 * Deckkraft des Widget-Hintergrunds. Ohne gespeicherten Wert gilt der alte
 * Schalter weiter: „transparent“ war 45 %, sonst voll deckend.
 */
internal fun widgetOpacityFromPrefs(stored: Int?, legacyTransparent: Boolean?): Int =
    stored?.coerceIn(0, 100) ?: if (legacyTransparent == true) 45 else 100
