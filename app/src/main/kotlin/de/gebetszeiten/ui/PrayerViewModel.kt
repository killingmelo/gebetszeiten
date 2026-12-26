package de.gebetszeiten.ui

import de.gebetszeiten.prayer.zone
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.gebetszeiten.alarm.PrayerAlarmScheduler
import de.gebetszeiten.core.prayertimes.officialtimes.displayName
import de.gebetszeiten.data.AppSettings
import de.gebetszeiten.data.SettingsRepository
import de.gebetszeiten.notify.PrayerNotifier
import de.gebetszeiten.notify.refreshOngoing
import de.gebetszeiten.prayer.PrayerProvider
import de.gebetszeiten.widget.NextPrayerWidget
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PrayerViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = SettingsRepository(application)

    val settings: StateFlow<AppSettings> = repository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppSettings.DEFAULT,
    )

    private val _officialRefreshes = MutableStateFlow(0)

    /** Zaehlt ABGESCHLOSSENE Abrufe (Erfolg wie Fehlschlag). Die Statuszeile
     *  nutzt ihn als produceState-Key und liest damit genau dann neu, wenn es
     *  etwas Neues geben KANN — kein Pollen, keine Wartezeit bei fruehem
     *  Ruecksprung (Cache schon frisch). */
    val officialRefreshes: StateFlow<Int> = _officialRefreshes.asStateFlow()

    fun save(value: AppSettings) {
        workScope.launch {
            val before = repository.settings.first().timeOffsets
            repository.save(value)
            reschedule(value)
            // Die Uhr zeigt dieselben verschobenen Zeiten wie das Telefon.
            if (value.timeOffsets != before) {
                de.gebetszeiten.official.OfficialTimesProvider.syncOffsetsToWear(getApplication(), value.timeOffsets)
            }
        }
    }

    /**
     * Der Abschluss der Ersteinrichtung — speichern, merken, planen.
     *
     * Alle drei gehoeren zusammen. Fehlte [SettingsRepository.markOnboardingDone],
     * kaeme die Ersteinrichtung beim naechsten Start wieder; fehlte das
     * Neuplanen in [save], erschiene die gerade gewaehlte Anzeige erst zum
     * naechsten Gebet — derselbe stille Ausfall wie beim frueher leeren
     * Berechtigungs-Rueckruf. `OnboardingWiringTest` haelt das fest.
     */
    fun completeOnboarding(value: AppSettings) {
        workScope.launch {
            repository.save(value)
            repository.markOnboardingDone()
            reschedule(value)
        }
    }

    /** Make sure the channel, alarm chain and widget are live (called on launch). */
    fun ensureScheduled() {
        workScope.launch {
            reschedule(repository.current())
        }
    }

    /** Manueller Abruf aus den Einstellungen — schreibt Zeitstempel und
     *  Fehlergrund in den Cache, den die Statuszeile liest. `force = true`
     *  gilt NUR fuer diesen einen Aufruf (Default-Parameter von [reschedule]):
     *  App-Start ([ensureScheduled]) und Einstellungsaenderung ([save]) rufen
     *  [reschedule] ohne das Argument und erzwingen damit weiterhin nichts. */
    fun refreshOfficialNow() {
        // Ein zweiter Tipp waehrend des Abrufs startet keinen zweiten.
        if (_refreshing.value) return
        _refreshing.value = true
        workScope.launch {
            try {
                val value = repository.current()
                reschedule(value, force = true)
                _fetchOutcomes.emit(outcomeFor(value))
            } finally {
                _refreshing.value = false
            }
        }
    }

    private val _refreshing = MutableStateFlow(false)

    /** Laeuft gerade ein Abruf von Hand? Der Knopf zeigt dann, dass er arbeitet. */
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _fetchOutcomes = MutableSharedFlow<FetchOutcome>(extraBufferCapacity = 1)

    /** Ergebnis jedes Abrufs von Hand, einmal je Abruf (fuer die Meldung). */
    val fetchOutcomes: SharedFlow<FetchOutcome> = _fetchOutcomes.asSharedFlow()

    private suspend fun outcomeFor(value: AppSettings): FetchOutcome {
        val app = getApplication<Application>()
        val zone = value.zone()
        val today = java.time.LocalDate.now(zone)
        val hasTimes = PrayerProvider.daily(app, value, today, zone) != null
        val place = de.gebetszeiten.official.DiyanetPlaceIndex
            .nearest(app, value.latitude, value.longitude)
            ?.displayName()
            ?: value.city
        val error = de.gebetszeiten.official.OfficialTimesCache(app)
            .status(value.latitude, value.longitude).lastError
        return fetchOutcome(hasTimes, place, error)
    }

    /**
     * Erst zeigen, dann abrufen. Der Abruf und der Abgleich mit der Uhr dauern
     * im Funkloch viele Sekunden; stünde er vorn, sähe der Nutzer seine Wahl
     * auf Sperrbildschirm und Widget so lange nicht. Nur wenn der Abruf andere
     * Zeiten gebracht hat, wird danach noch einmal gezeichnet.
     */
    private suspend fun reschedule(value: AppSettings, force: Boolean = false) {
        val app = getApplication<Application>()
        show(app, value)
        val before = shownDays(app, value)
        // Online flavor: refresh the official-times cache (no-op offline).
        PrayerProvider.refreshOfficial(app, value, force = force)
        if (shownDays(app, value) != before) show(app, value)
        // Zaehler hier, nicht in refreshOfficialNow: JEDER abgeschlossene
        // Durchlauf soll die Statuszeile neu lesen lassen — auch der nach
        // einem Ortswechsel (save() -> reschedule()), sonst bleibt dort
        // "noch kein Versuch" stehen, nachdem der Abruf laengst durch ist.
        _officialRefreshes.value += 1
    }

    /** Die Zeiten, aus denen Anzeige, Widget und Wecker gerade entstehen. */
    private suspend fun shownDays(app: Application, value: AppSettings) = value.zone().let { zone ->
        val today = java.time.LocalDate.now(zone)
        listOf(today, today.plusDays(1)).map { PrayerProvider.daily(app, value, it, zone) }
    }

    /** Daueranzeige, Pausenhinweis, Wecker und Widgets aus den Zeiten von jetzt. */
    private suspend fun show(app: Application, value: AppSettings) {
        PrayerNotifier.ensureChannel(app)
        val zone = value.zone()
        // Die Daueranzeige dekodiert ein Foto; das gehoert nicht auf den
        // Hauptthread.
        val next = withContext(Dispatchers.Default) {
            refreshOngoing(
                app, value, zone, java.time.ZonedDateTime.now(zone),
                replacesEntry = value.reminderStyle == AppSettings.STYLE_SILENT,
            )
        }
        PrayerNotifier.updatePauseNotice(app, hasTimes = next != null)
        PrayerAlarmScheduler.scheduleNext(app, value)
        NextPrayerWidget.refreshAll(app)
    }

    private companion object {
        /**
         * Speichern und Neuplanen ueberleben die Oberflaeche. `viewModelScope`
         * endet, sobald der Nutzer die App mit „Zurück“ schliesst; wer etwas
         * umstellte und gleich hinausging, sah auf dem Sperrbildschirm weiter
         * den alten Stand.
         */
        val workScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
}
