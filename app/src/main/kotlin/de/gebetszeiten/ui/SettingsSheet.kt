package de.gebetszeiten.ui

// Das Einstellungs-Sheet: Ortswahl, Anzeige, Erinnerungen. Aus MainActivity
// herausgelöst (dort waren es 1.623 Zeilen), weil die Ortswahl mit den
// Quellen-Badges weiter wächst.

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.repeatOnLifecycle
import de.gebetszeiten.R
import de.gebetszeiten.core.prayertimes.Prayer
import de.gebetszeiten.core.prayertimes.officialtimes.displayName
import de.gebetszeiten.core.prayertimes.officialtimes.stampMatches
import de.gebetszeiten.data.AppSettings
import de.gebetszeiten.data.City
import de.gebetszeiten.data.FAVORITES_MAX
import de.gebetszeiten.data.Favorite
import de.gebetszeiten.data.isFavorite
import de.gebetszeiten.data.recentPlaceLabel
import de.gebetszeiten.data.withFavorite
import de.gebetszeiten.data.withRecentPlace
import de.gebetszeiten.data.withoutFavorite
import de.gebetszeiten.official.OfficialTimesProvider
import de.gebetszeiten.prayer.PhotoKey
import de.gebetszeiten.prayer.TimesSourceBadge
import de.gebetszeiten.prayer.labelRes
import de.gebetszeiten.prayer.timesSourceBadge
import de.gebetszeiten.ui.theme.LocalTokens
import kotlin.math.abs
import kotlin.math.roundToInt
import java.time.LocalDate
import java.util.Locale

/** Ein Abschnitt im Stil von „Heute“: Großbuchstaben-Überschrift, Inhalt,
 *  eine Haarlinie darunter (außer beim letzten, [divider] = false). Keine Karte, keine Fläche. */
@Composable
private fun SettingsSection(
    title: String,
    divider: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = LocalTokens.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (divider) Modifier.hairlineBelow(t.hairline) else Modifier)
            .padding(top = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = {
            Text(
                title.uppercase(Locale.GERMAN),
                style = MaterialTheme.typography.labelSmall,
                // Abschnittsköpfe in Akzentfarbe (Weiß und Akzent, 05.11.2026).
                color = t.accent,
                modifier = Modifier.semantics { heading() },
            )
            content()
        },
    )
}

/** Stadtname mit fett hervorgehobenem, übereinstimmendem Wortanfang. */
internal fun highlightPrefix(name: String, query: String): AnnotatedString = buildAnnotatedString {
    val q = query.trim()
    if (q.isNotEmpty() && name.startsWith(q, ignoreCase = true)) {
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(name.take(q.length)) }
        append(name.substring(q.length))
    } else {
        append(name)
    }
}

/** Lokalisierter Ländername statt kryptischem ISO-Code („DE" → „Deutschland"). */
internal fun countryDisplayName(code: String): String = runCatching {
    Locale.Builder().setRegion(code).build().displayCountry
}.getOrDefault("").ifBlank { code }

/** Chips für zuletzt gewählte Orte — nur sichtbar, solange das Suchfeld leer ist. */
@Composable
private fun RecentPlacesRow(
    places: List<City>,
    currentLat: Double,
    currentLng: Double,
    onPick: (City) -> Unit,
) {
    Text(
        stringResource(R.string.city_recent),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        places.forEach { c ->
            SelectChip(
                // Identität über die Koordinaten, wie bei withRecentPlace:
                // zwei gleichnamige Orte dürfen nicht beide als aktiv
                // erscheinen. Steht der aktive Ort gar nicht in den letzten
                // Orten, matcht keine Koordinate — dann ist schlicht kein
                // Chip ausgewählt.
                selected = c.latitude == currentLat && c.longitude == currentLng,
                onClick = { onPick(c) },
                // Gleichnamige Orte (Esenköy in Yalova und in Aydın) bekommen
                // die Region angehängt, damit die Chips unterscheidbar bleiben.
                label = recentPlaceLabel(c, places),
            )
        }
    }
}

/**
 * Favoriten: Kopfzeile mit Stern für den AKTUELLEN Ort, darunter die Chips.
 * Aufbau, Abstände und Chip-Stil wie [RecentPlacesRow] — auch ohne eigenes
 * Column, die Spalte von [SettingsSection] ist der Aufrufer.
 *
 * Der aktive Chip wird über [stampMatches] bestimmt, nicht über `==`: das ist
 * derselbe Begriff von „derselbe Ort" (~1 km), mit dem `Favorites.kt` und der
 * Zeiten-Cache arbeiten. Ob Nürnberg über die Suche oder über die manuellen
 * Koordinatenfelder gesetzt wurde, darf den Stern nicht ausgehen lassen.
 * [RecentPlacesRow] bleibt bewusst beim exakten Vergleich — das ist eine
 * Historie, kein Schlüssel in den Cache.
 *
 * Unter den Chips steht EIN Eintrag je Favorit (`favoriteStatusLine`): er
 * beantwortet „ist Istanbul versorgt?", ohne dass der Nutzer hinschalten
 * muss. Der mehrzeilige Statusblock bleibt dem aktiven Ort vorbehalten.
 *
 * Kein `maxLines`, und das ist Absicht: mit einem Fehlergrund wird der Text
 * lang (im Flugmodus ~110 Zeichen) und bricht in `bodySmall` auf zwei bis
 * drei Zeilen um. Einen Fehlergrund halb zu verstecken waere schlechter als
 * die zweite Zeile.
 *
 * [refreshTick] ist derselbe Schlüssel wie bei [SourceStatusSection] — die
 * Zeilen lesen nach einem abgeschlossenen Abruf neu, und sonst nicht.
 */
@Composable
private fun FavoritesRow(
    favorites: List<Favorite>,
    isFav: Boolean,
    full: Boolean,
    currentLat: Double,
    currentLng: Double,
    refreshTick: Int,
    onToggle: () -> Unit,
    onPick: (City) -> Unit,
    onRemove: (City) -> Unit,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.favorites_title),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Der Stern bleibt immer sichtbar und bedienbar — auch bei voller
        // Liste. Wäre er weg oder abgeschaltet, könnte man den ersten
        // Favoriten nie anlegen bzw. bekäme auf einen Tipp keine Antwort.
        IconButton(onClick = onToggle) {
            Icon(
                painterResource(if (isFav) R.drawable.ic_star else R.drawable.ic_star_outline),
                contentDescription = stringResource(
                    if (isFav) R.string.favorites_remove else R.string.favorites_add,
                ),
            )
        }
    }
    // Die Anzeige der Obergrenze. Sie steht hier inline und nicht in einer
    // Snackbar: das Blatt ist ein eigenes Fenster über dem Scaffold, dessen
    // Snackbar wäre verdeckt. Und ihre Bedingung `full && !isFav` heißt: sie
    // steht VOR dem Tipp da und erklärt den wirkungslosen Stern vorbeugend,
    // statt erst auf ein Scheitern zu reagieren.
    if (full && !isFav) {
        Text(
            // Die Zahl kommt aus FAVORITES_MAX, damit der Text nicht lügt,
            // sobald jemand die Konstante anfasst.
            stringResource(R.string.favorites_full, FAVORITES_MAX),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
    }
    if (favorites.isNotEmpty()) {
        val cities = favorites.map { it.city }
        // Zehn Chips passen nicht in eine Bildschirmbreite (bei „zuletzt
        // gewählt" sind es höchstens fünf) — daher waagerecht scrollbar,
        // sonst wären die letzten Favoriten abgeschnitten.
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            cities.forEach { c ->
                // Gleichnamige Orte (Esenköy in Yalova und in Aydın) bekommen
                // die Region angehängt — dieselbe Funktion wie bei den zuletzt
                // gewählten Orten, keine zweite. Einmal berechnet, weil auch
                // die Sprachausgabe des Schließen-Symbols sie braucht.
                val label = recentPlaceLabel(c, cities)
                SelectChip(
                    selected = stampMatches(c.latitude, c.longitude, currentLat, currentLng),
                    onClick = { onPick(c) },
                    label = label,
                    // Schließen-Symbol je Chip: ohne es kostet das Entfernen
                    // eines fremden Favoriten ZWEI komplette Ortswechsel (hin,
                    // Stern aus, zurück) — und bei voller Liste ist es der
                    // einzige Weg, überhaupt Platz zu machen.
                    trailingIcon = {
                        val removeLabel = stringResource(R.string.favorites_remove_named, label)
                        Icon(
                            painterResource(R.drawable.ic_close),
                            // Der Ortsname steht mit drin, damit die
                            // Sprachausgabe sagt, WAS entfernt wird.
                            contentDescription = removeLabel,
                            modifier = Modifier
                                // Die Klickfläche liegt außen und ist damit
                                // größer als das Symbol; mehr gibt die
                                // 32-dp-Höhe eines Chips nicht her.
                                // 48-dp-Trefferflaeche fuer das Kreuz; der Chip
                                // waechst dafuer etwas in der Hoehe.
                                .minimumInteractiveComponentSize()
                                .clickable(role = Role.Button, onClickLabel = removeLabel) { onRemove(c) }
                                .padding(3.dp)
                                .size(18.dp),
                        )
                    },
                )
            }
        }
        // EIN Cache-Lesevorgang fuer ALLE Favoriten (`statusesFor`), nicht
        // einer je Zeile: zehnmal `status()` hiesse, den ~270-KB-String
        // zehnmal zu zerlegen — bei jeder Neuzeichnung des Blatts.
        val lines by produceState(emptyList<String>(), cities, refreshTick) {
            // Wie in SourceStatusSection: beim Schluesselwechsel zuruecksetzen,
            // sonst stuenden kurz die Zeilen der vorherigen Favoritenliste da.
            value = emptyList()
            val today = LocalDate.now()
            val statuses = de.gebetszeiten.official.OfficialTimesCache(context)
                .statusesFor(cities.map { it.latitude to it.longitude })
            val bundled = de.gebetszeiten.official.BundledOfficialSource.places(context)
            // `statusesFor` haelt die Reihenfolge der Eingabe ein und liefert
            // fuer jeden Ort einen Eintrag — `zip` ist hier also kein
            // Abschneiden, sondern die Paarung.
            value = cities.zip(statuses) { c, status ->
                de.gebetszeiten.prayer.favoriteStatusLine(
                    name = recentPlaceLabel(c, cities),
                    status = status,
                    today = today,
                    bundledUntil = bundled?.until(c.latitude, c.longitude, today),
                )
            }
        }
        lines.forEach { line ->
            Text(
                line,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Breiten-/Längenfelder mit Validierung und optionalem Anwenden-Knopf.
 * Fehlerprüfung passiert lokal (aus [lat]/[lng] ableitbar) — nur die
 * geänderten Werte und die fertige Anwenden-Aktion müssen von außen kommen.
 */
@Composable
private fun ManualCoordinatesFields(
    lat: String,
    onLatChange: (String) -> Unit,
    lng: String,
    onLngChange: (String) -> Unit,
    showApply: Boolean,
    onApply: () -> Unit,
) {
    val latErr = de.gebetszeiten.data.Coordinates.latError(lat)
    val lngErr = de.gebetszeiten.data.Coordinates.lngError(lng)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(value = lat, onValueChange = onLatChange, label = { Text(stringResource(R.string.settings_latitude)) }, isError = latErr, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
        OutlinedTextField(value = lng, onValueChange = onLngChange, label = { Text(stringResource(R.string.settings_longitude)) }, isError = lngErr, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
    }
    if (latErr || lngErr) {
        Text(
            stringResource(R.string.settings_coordinate_error),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
    }
    if (showApply) {
        Button(
            onClick = onApply,
            enabled = !latErr && !lngErr,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.settings_apply_location))
        }
    }
}

/**
 * Statuszeile für die aktive Zeitenquelle: Ort/ID, Abdeckung, letzter Abruf,
 * Fehlergrund im Klartext — plus „Jetzt aktualisieren“, aber nur dort, wo ein
 * Abruf ueberhaupt etwas bewirken kann (online-Flavor, Online-Schalter an,
 * keine eigene Berechnung gewaehlt — sonst gibt es entweder keinen Fetcher
 * oder der Nutzer hat sich bewusst gegen den Online-Abruf entschieden).
 *
 * [refreshTick] ist [PrayerViewModel.officialRefreshes] — er zaehlt
 * ABGESCHLOSSENE Abrufe (Erfolg wie Fehlschlag) und ist neben [settings] ein
 * zweiter produceState-Schluessel. Kein Pollen: die Zeile liest genau dann
 * neu, wenn es wirklich etwas Neues geben kann, und bei fruehem Ruecksprung
 * (Cache schon frisch) steht das Ergebnis praktisch sofort wieder da.
 */
@Composable
private fun SourceStatusSection(settings: AppSettings, onRefresh: () -> Unit, refreshTick: Int) {
    val context = LocalContext.current
    SettingsSection(stringResource(R.string.settings_section_source)) {
        val statusText by produceState<String?>(null, settings, refreshTick) {
            // value bleibt null (→ "Status wird geladen…"), bis die neue
            // Zeile fertig ist. produceStates initialValue greift NUR bei der
            // allerersten Komposition, nicht bei jedem Schluesselwechsel (die
            // remembered MutableState ueberlebt den Key-Wechsel unveraendert)
            // — ohne dieses explizite Zuruecksetzen wuerde ein Refresh-Klick
            // hier den ALTEN Text stehen lassen und ihn faelschlich als
            // Ergebnis des Klicks ausgeben.
            value = null
            val lat = settings.latitude
            val lng = settings.longitude
            val today = LocalDate.now()
            val cache = de.gebetszeiten.official.OfficialTimesCache(context)
            val status = cache.status(lat, lng)
            // Spiegelt PrayerProvider.daily — die Funktion, die entscheidet, welche
            // ZEITEN gezeigt werden. Nicht timesSourceBadge: das beantwortet die
            // andere Frage ("was wuerde dieser Ort liefern").
            val bundledName = de.gebetszeiten.official.BundledOfficialSource.locationNameFor(context, lat, lng, today)
            val cached = if (settings.useOnline) cache.get(today, lat, lng) else null
            val indexPlace = de.gebetszeiten.official.DiyanetPlaceIndex.nearest(context, lat, lng)
            // Reihenfolge spiegelt PrayerProvider.daily/daySourceOrder: amtliche
            // Quellen gewinnen IMMER, wenn es sie gibt (Aufgabe 15) — der
            // Notausgang (calculationFillsGaps) steht deshalb erst als letzte
            // Bedingung, nicht mehr als erste. Bis Aufgabe 15 stand
            // `settings.useCalculated -> Calculated` hier vorn und hat eine
            // vorhandene amtliche Quelle verdraengt.
            val source: TimesSourceBadge = when {
                // 1) Online-Cache — Name bevorzugt aus dem Bundle (bessere Schreibweise),
                //    sonst aus dem Index, sonst der Ortsname der Einstellungen.
                cached != null -> TimesSourceBadge.Official(
                    bundledName ?: indexPlace?.displayName() ?: settings.city,
                    indexPlace?.let { de.gebetszeiten.official.DiyanetPlaceIndex.distanceKm(it, lat, lng).roundToInt() } ?: 0,
                )
                // 2) Gebuendelte Tabelle.
                bundledName != null -> TimesSourceBadge.Bundled(bundledName)
                settings.calculationFillsGaps -> TimesSourceBadge.Calculated
                else -> TimesSourceBadge.None
            }
            // Dieselbe Bedingung wie die Sichtbarkeit von "Jetzt aktualisieren"
            // unten — Knopf sichtbar ⟺ Abruf-Zeilen sichtbar, kann nicht mehr
            // auseinanderlaufen (Fix-Runde 3). Seit Aufgabe 11 eine Funktion
            // (AppSettings.canFetchOfficial), nicht mehr die Konjunktion an
            // jeder Stelle einzeln.
            val canFetch = settings.canFetchOfficial()
            // Anwendbarkeit der Reservewarnung — der Wortlaut kommt aus
            // coverageWarning. Massgeblich ist, ob es fuer diesen Ort
            // ueberhaupt eine gebuendelte Tabelle GIBT, nicht ob sie heute
            // noch greift: `bundledName` (locationNameFor) ist datumsabhaengig
            // und faellt am Tag nach dem Abdeckungsende auf null — genau dann,
            // wenn die Zeile "bereits abgelaufen" sagen muss. `nearestLocation`
            // fragt nur nach dem Standort (≤ 25 km) und nutzt dieselbe bereits
            // geladene Liste. Im Ausland: null, dort war nie eine Reserve.
            val bundledCoverageEnd = if (
                de.gebetszeiten.official.BundledOfficialSource.nearestLocation(context, lat, lng) != null
            ) {
                de.gebetszeiten.official.BundledOfficialSource.coverageEnd(context)
            } else {
                null
            }
            value = de.gebetszeiten.prayer.officialStatusText(
                status,
                source,
                canFetch,
                bundledCoverageEnd = bundledCoverageEnd,
                today = today,
                bundledUntil = de.gebetszeiten.official.BundledOfficialSource.places(context)?.until(lat, lng, today),
            )
        }
        Text(
            statusText ?: stringResource(R.string.status_loading),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (settings.canFetchOfficial()) {
            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.status_refresh))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocationSettings(
    settings: AppSettings,
    onApply: (AppSettings) -> Unit,
    onRefresh: () -> Unit,
    refreshTick: Int,
) {
    // Location is the only draft state (typing half a coordinate must not
    // trigger a reschedule) — everything else applies instantly via commit().
    var lat by rememberSaveable(settings.latitude) { mutableStateOf(settings.latitude.toString()) }
    var lng by rememberSaveable(settings.longitude) { mutableStateOf(settings.longitude.toString()) }
    var manual by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    // Named "commit" (not "apply") to avoid clashing with Kotlin's stdlib apply.
    val commit: (AppSettings.() -> AppSettings) -> Unit = { change -> onApply(settings.change()) }
    // Nur noch die Koordinaten: der Suchtext gehoert dem PlacePicker, und
    // ein getippter, aber NICHT gewaehlter Name hat ohnehin keine geprueften
    // Koordinaten - ihn mit handgetippten zu verheiraten waere genau die Art
    // zweiter Wahrheit, die dieses Projekt vermeidet.
    val locationDirty =
        lat.toDoubleOrNull() != settings.latitude || lng.toDoubleOrNull() != settings.longitude

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            // Ohne imePadding reicht der Scroll-Viewport hinter die Tastatur —
            // Inhalt unterhalb der Tastaturkante wäre unerreichbar.
            .imePadding()
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
    ) {
        Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineSmall)
        Text(
            stringResource(R.string.settings_instant_apply),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )

        // Sektions-Titel nennt den aktiven Ort — das Stadt-Feld selbst ist ein
        // leeres Suchfeld und zeigt unfokussiert keinen Wert an.
        SettingsSection("${stringResource(R.string.location_title)} · ${settings.city}") {
            // Die Suche selbst steht in `PlacePicker` — dieselbe, die die
            // Ersteinrichtung benutzt. Was hier bleibt, ist der Rahmen:
            // Favoriten und zuletzt gewaehlte Orte, solange nicht gesucht
            // wird, und die manuellen Koordinaten darunter.
            PlacePicker(
                useOnline = settings.useOnline,
                calculationFillsGaps = settings.calculationFillsGaps,
                currentCity = settings.city,
                // Kein Autofokus: sonst oeffnet jeder Besuch der Einstellungen
                // die Tastatur, die auf kleinen Handys fast das ganze Blatt
                // verdeckt — auch wenn man gar keinen Ort sucht.
                autoFocus = false,
                whenEmpty = {
                    // Der aktuelle Ort als City. Das Land kennen die Einstellungen
                    // nicht — es bleibt leer, `recentPlaceLabel` liest es nicht.
                    // Die Region dagegen wird mitgeführt: nur so kann die
                    // Beschriftung zwei gleichnamige Favoriten (Esenköy in Yalova
                    // und in Aydın) auseinanderhalten. Für die Identität
                    // (stampMatches) zählen ohnehin nur die Koordinaten.
                    val currentPlace = City(settings.city, "", settings.latitude, settings.longitude, settings.region)
                    val currentIsFavorite = isFavorite(settings.favorites, currentPlace)
                    FavoritesRow(
                        favorites = settings.favorites,
                        isFav = currentIsFavorite,
                        full = settings.favorites.size >= FAVORITES_MAX,
                        currentLat = settings.latitude,
                        currentLng = settings.longitude,
                        refreshTick = refreshTick,
                        onToggle = {
                            if (currentIsFavorite) {
                                commit { copy(favorites = withoutFavorite(favorites, currentPlace)) }
                            } else {
                                // Keine eigene Grenzprüfung: withFavorite lehnt
                                // bei voller Liste selbst ab, und die rote Zeile
                                // in FavoritesRow hat den Nutzer schon VOR dem
                                // Tipp darauf hingewiesen. Eine zweite Prüfung
                                // hier wäre dieselbe Grenze an zwei Stellen.
                                //
                                // Kein eigener Abruf: der Stern heftet nur den
                                // AKTIVEN Ort an, und den versorgt commit →
                                // save() → reschedule() → refreshOfficial ohnehin.
                                // Ein Abruf-Aufruf hier wäre ein zweiter
                                // Mechanismus für dieselbe Sache. (Beim WECHSEL zu
                                // einem Favoriten ohne Zeiten greift zusätzlich
                                // CacheStore.dueOrder, das einen Ort ohne Eintrag
                                // an die Spitze stellt — das ist aber die Sache
                                // von onPick, nicht des Sterns.)
                                commit {
                                    copy(
                                        favorites = withFavorite(
                                            favorites,
                                            currentPlace,
                                            System.currentTimeMillis(),
                                        ),
                                    )
                                }
                            }
                        },
                        onPick = { c ->
                            // Kompletter Umzug wie bei „zuletzt gewählt", aber
                            // OHNE recentPlaces mitzuschreiben: ein
                            // Favoritenwechsel ist keine Suche, die beiden Listen
                            // bleiben unabhängig. Die Region zieht mit, sonst
                            // verlöre der Ort sie beim Speichern.
                            commit {
                                copy(
                                    city = c.name,
                                    latitude = c.latitude,
                                    longitude = c.longitude,
                                    region = c.region,
                                    country = c.country,
                                )
                            }
                        },
                        // Entfernen ohne hinzureisen: kein Ortswechsel, nur die
                        // Liste ändert sich.
                        onRemove = { c -> commit { copy(favorites = withoutFavorite(favorites, c)) } },
                    )
            
                    if (settings.recentPlaces.isNotEmpty()) {
                    RecentPlacesRow(settings.recentPlaces, settings.latitude, settings.longitude) { c ->
                        commit {
                            copy(
                                city = c.name,
                                latitude = c.latitude,
                                longitude = c.longitude,
                                region = c.region,
                                country = c.country,
                                recentPlaces = withRecentPlace(recentPlaces, c),
                            )
                        }
                    }
            
                    }
                },
                onPick = { c ->
                    // Die manuellen Felder ziehen mit, damit sie nicht die
                    // Koordinaten des vorigen Orts behaupten.
                    lat = c.latitude.toString()
                    lng = c.longitude.toString()
                    // Aus der Liste gewaehlt = vollstaendige Daten, gilt sofort.
                    // Die Region wird mitgespeichert, damit der Ort sie als
                    // Favorit nicht verliert.
                    commit {
                        copy(
                            city = c.name,
                            latitude = c.latitude,
                            longitude = c.longitude,
                            region = c.region,
                            country = c.country,
                            recentPlaces = withRecentPlace(recentPlaces, c),
                        )
                    }
                },
            )

            // Koordinatenfelder sind der Ausnahmefall (Suche/Chips reichen
            // sonst) — hinter einem Aufklapper, statt immer sichtbar zu sein.
            TextButton(onClick = { manual = !manual }) {
                Text(stringResource(if (manual) R.string.coords_hide else R.string.coords_show))
            }
            if (manual) {
                ManualCoordinatesFields(
                    lat = lat,
                    onLatChange = { lat = it },
                    lng = lng,
                    onLngChange = { lng = it },
                    showApply = locationDirty,
                    onApply = {
                        val parsedLat = lat.toDoubleOrNull() ?: settings.latitude
                        val parsedLng = lng.toDoubleOrNull() ?: settings.longitude
                        // Der Name bleibt: manuelle Koordinaten ruecken den
                        // AKTUELLEN Ort zurecht, Umbenennen geht ueber die Suche.
                        // Die Region wird auf null gesetzt: manuelle Koordinaten
                        // haben keine, und die des VORHERIGEN Orts würde sonst
                        // an den neuen Koordinaten hängenbleiben — bei einem
                        // Favoriten „Esenköy · Yalova" auf Koordinaten in Aydın
                        // wäre das eine falsche Aussage. Keine Region ist nur
                        // eine fehlende; eine falsche wäre irreführend.
                        commit {
                            copy(
                                city = settings.city,
                                latitude = parsedLat,
                                longitude = parsedLng,
                                region = null,
                                // Manuelle Koordinaten kennen kein Land; die
                                // Zeiten gelten dann in der Zeitzone des Telefons.
                                country = null,
                            )
                        }
                    },
                )
            }
        }

        SourceStatusSection(settings, onRefresh, refreshTick)

        OffsetsSection(settings.timeOffsets) { neu -> commit { copy(timeOffsets = neu) } }

        SettingsSection(stringResource(R.string.settings_section_display)) {
            ToggleRow(stringResource(R.string.settings_show_makruh), settings.showKaraha) { commit { copy(showKaraha = it) } }
            if (settings.showKaraha) {
                Text(
                    stringResource(R.string.settings_makruh_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            ToggleRow(stringResource(R.string.settings_show_cemaat), settings.showCemaat) { commit { copy(showCemaat = it) } }
            if (settings.showCemaat) {
                Text(
                    stringResource(R.string.settings_cemaat_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(stringResource(R.string.settings_cemaat_offset), style = MaterialTheme.typography.bodyLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 20, 30, 45, 60).forEach { v ->
                        SelectChip(
                            selected = settings.cemaatOffsetMinutes == v,
                            onClick = { commit { copy(cemaatOffsetMinutes = v) } },
                            label = stringResource(R.string.cemaat_offset_chip, v),
                        )
                    }
                }
            }

            ToggleRow(stringResource(R.string.settings_calculation_fallback), settings.calculationFillsGaps) {
                commit { copy(calculationFillsGaps = it) }
            }
            Text(
                stringResource(R.string.settings_calculation_fallback_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(stringResource(R.string.settings_remaining), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
            Text(
                stringResource(R.string.settings_remaining_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Ein Regler statt vier: Widget, Sperrbildschirm und Symbol folgen
            // ihm gemeinsam. Die App zeigt die Restzeit immer.
            CountdownModeSelector(stringResource(R.string.settings_remaining_all), settings.countdownMode) {
                commit { withCountdownMode(it) }
            }
            // Die Daueranzeige steht hier und nicht mehr unter
            // „Erinnerungen": sie ist keine Erinnerung an ein einzelnes
            // Gebet, sondern die Flaeche, auf der die Restzeit ueberhaupt
            // erst erscheint. Frueher lagen die beiden in verschiedenen
            // Sektionen, und der Hinweis unten verwies auf ein „unten", an
            // dem der Schalter nicht stand. `SettingsLayoutTest` haelt sie
            // zusammen.
            ToggleRow(stringResource(R.string.settings_persistent), settings.persistentNotification) {
                commit { copy(persistentNotification = it) }
            }
            Text(
                stringResource(R.string.settings_persistent_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (settings.persistentNotification) {
                if (settings.lockScreenVisible) LockScreenPreview(settings)
                // Hält das Telefon die Wecker auf, kommt die Anzeige zu spät:
                // die Freigabe gehört deshalb hierher und nicht ans Ende.
                BatteryOptimizationCard()
            } else {
                Text(
                    stringResource(R.string.settings_lockscreen_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = { commit { copy(persistentNotification = true, lockScreenVisible = true) } }) {
                    Text(stringResource(R.string.settings_lockscreen_enable))
                }
            }
            // Wo und wie die Restzeit erscheint (seit 0.5.1): jede Fläche
            // einzeln, dazu Text und Symbol der Live-Pille.
            LiveDisplayOptions(settings) { change -> commit(change) }
            Text(
                stringResource(R.string.settings_remaining_cost),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.settings_wear_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (OfficialTimesProvider.isOnline) {
                ToggleRow(stringResource(R.string.settings_official_online), settings.useOnline) { commit { copy(useOnline = it) } }
            }

            FontSizeSelector(settings.fontScale) { commit { copy(fontScale = it) } }
            ToggleRow(stringResource(R.string.settings_high_contrast), settings.highContrast) { commit { copy(highContrast = it) } }
        }

        SettingsSection(stringResource(R.string.settings_section_reminders)) {
            Text(
                stringResource(R.string.settings_reminders_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            listOf(Prayer.FAJR, Prayer.DHUHR, Prayer.ASR, Prayer.MAGHRIB, Prayer.ISHA).forEach { p ->
                ToggleRow(stringResource(p.labelRes()), p.name in settings.reminders) { on ->
                    commit { copy(reminders = if (on) reminders + p.name else reminders - p.name) }
                }
            }

            Text(stringResource(R.string.settings_style), style = MaterialTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    stringResource(R.string.reminder_style_silent) to AppSettings.STYLE_SILENT,
                    stringResource(R.string.reminder_style_vibrate) to AppSettings.STYLE_VIBRATE,
                    stringResource(R.string.reminder_style_sound) to AppSettings.STYLE_SOUND,
                ).forEach { (label, v) ->
                    SelectChip(
                        selected = settings.reminderStyle == v,
                        onClick = { commit { copy(reminderStyle = v) } },
                        label = label,
                    )
                }
            }

            Text(stringResource(R.string.settings_lead), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.settings_lead_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(stringResource(R.string.lead_off) to 0, stringResource(R.string.lead_5) to 5, stringResource(R.string.lead_10) to 10, stringResource(R.string.lead_15) to 15, stringResource(R.string.lead_30) to 30).forEach { (label, v) ->
                    SelectChip(
                        selected = settings.reminderLeadMinutes == v,
                        onClick = { commit { copy(reminderLeadMinutes = v) } },
                        label = label,
                    )
                }
            }

            ToggleRow(stringResource(R.string.settings_prayer_virtue), settings.showPrayerVirtue) {
                commit { copy(showPrayerVirtue = it) }
            }
            Text(
                stringResource(R.string.settings_prayer_virtue_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

        }

        SettingsSection(stringResource(R.string.adhan_section)) {
            AdhanSettings(
                config = settings.adhan,
                onChange = { neu -> commit { copy(adhan = neu) } },
                full = true,
                toggle = { label, checked, onChange -> ToggleRow(label, checked, onChange) },
            )
        }

        SettingsSection(stringResource(R.string.settings_section_appearance)) {
            Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    stringResource(R.string.theme_system) to AppSettings.THEME_SYSTEM,
                    stringResource(R.string.theme_light) to AppSettings.THEME_LIGHT,
                    stringResource(R.string.theme_dark) to AppSettings.THEME_DARK,
                ).forEach { (label, v) ->
                    SelectChip(
                        selected = settings.themeMode == v,
                        onClick = { commit { copy(themeMode = v) } },
                        label = label,
                    )
                }
            }
            Text(
                stringResource(R.string.settings_amoled_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(stringResource(R.string.settings_hijri), style = MaterialTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(-2, -1, 0, 1, 2).forEach { v ->
                    SelectChip(
                        selected = settings.hijriOffsetDays == v,
                        onClick = { commit { copy(hijriOffsetDays = v) } },
                        label = if (v > 0) "+$v" else "$v",
                    )
                }
            }
            Text(
                stringResource(R.string.settings_hijri_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

        }

        SettingsSection(stringResource(R.string.settings_section_widget)) {
            WidgetEntry()
            Text(
                stringResource(R.string.settings_widget_defaults),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                stringResource(R.string.settings_widget_theme),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val widgetTheme = de.gebetszeiten.widget.WidgetTheme.of(settings.widgetTheme)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                de.gebetszeiten.widget.WidgetTheme.entries.forEach { theme ->
                    SelectChip(
                        selected = widgetTheme == theme,
                        onClick = { commit { copy(widgetTheme = theme.key) } },
                        label = stringResource(theme.labelRes),
                    )
                }
            }
            Text(
                stringResource(R.string.settings_widget_format),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val widgetFormat = de.gebetszeiten.widget.WidgetFormat.of(settings.widgetFormat)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                de.gebetszeiten.widget.WidgetFormat.entries.forEach { format ->
                    SelectChip(
                        selected = widgetFormat == format,
                        onClick = { commit { copy(widgetFormat = format.key) } },
                        label = stringResource(format.labelRes),
                    )
                }
            }
            // Beim Ziehen nur die Anzeige, gespeichert (und das Widget neu
            // gezeichnet) wird erst beim Loslassen.
            var opacity by remember(settings.widgetOpacity) { mutableFloatStateOf(settings.widgetOpacity.toFloat()) }
            Text(
                stringResource(R.string.settings_widget_opacity, opacity.roundToInt()),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Slider(
                value = opacity,
                onValueChange = { opacity = it },
                onValueChangeFinished = { commit { copy(widgetOpacity = opacity.roundToInt()) } },
                valueRange = 0f..100f,
                steps = 9,
            )
            Text(
                stringResource(R.string.settings_widget_opacity_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.settings_widget_defaults_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!settings.persistentNotification) BatteryOptimizationCard()

        AboutSection()
    }
}

/** Der Name des Abschnitts, zu dem ein Foto gehört. */
private fun photoLabelRes(key: PhotoKey): Int = when (key) {
    PhotoKey.FAJR -> R.string.prayer_fajr
    PhotoKey.SHURUQ -> R.string.moment_shuruq
    PhotoKey.ZUHR -> R.string.prayer_dhuhr
    PhotoKey.ASR -> R.string.prayer_asr
    PhotoKey.MAGHRIB -> R.string.prayer_maghrib
    PhotoKey.ISHA -> R.string.prayer_isha
}

/** Die gebündelten Schriften; ihre Lizenztexte liegen unter `assets/licenses/`. */
private val FONT_NAMES = listOf("Noto Serif Display", "Inter", "Noto Naskh Arabic")

/**
 * „Über“: wer die Fotos gemacht hat und unter welcher Lizenz die Schriften
 * stehen. Die Unsplash-Lizenz verlangt die Nennung nicht, sie ist aber fair.
 */
/**
 * „Zeiten verschieben“: je Zeit −60 bis +60 Minuten, z. B. wenn die eigene
 * Moschee später betet. Ab Werk alles 0; jede Verschiebung wird auf „Heute“,
 * im Monat, im Widget, in der Meldung und auf der Uhr gekennzeichnet.
 */
@Composable
private fun OffsetsSection(
    offsets: de.gebetszeiten.core.prayertimes.TimeOffsets,
    onChange: (de.gebetszeiten.core.prayertimes.TimeOffsets) -> Unit,
) {
    val t = LocalTokens.current
    SettingsSection(stringResource(R.string.settings_section_offsets)) {
        Text(
            stringResource(R.string.settings_offsets_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        listOf(
            de.gebetszeiten.core.prayertimes.Prayer.FAJR,
            de.gebetszeiten.core.prayertimes.Prayer.SUNRISE,
            de.gebetszeiten.core.prayertimes.Prayer.DHUHR,
            de.gebetszeiten.core.prayertimes.Prayer.ASR,
            de.gebetszeiten.core.prayertimes.Prayer.MAGHRIB,
            de.gebetszeiten.core.prayertimes.Prayer.ISHA,
        ).forEach { prayer ->
            val name = if (prayer == de.gebetszeiten.core.prayertimes.Prayer.SUNRISE) {
                stringResource(R.string.moment_shuruq)
            } else {
                stringResource(prayer.labelRes())
            }
            val minutes = offsets.of(prayer)
            val value = de.gebetszeiten.prayer.offsetMark(minutes)?.let { "$it Min" } ?: stringResource(R.string.settings_offset_none)
            val earlier = stringResource(R.string.settings_offset_earlier, name)
            val later = stringResource(R.string.settings_offset_later, name)
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name, style = MaterialTheme.typography.bodyLarge, color = t.ink, modifier = Modifier.weight(1f))
                OffsetStep("\u2212", earlier, enabled = minutes > de.gebetszeiten.core.prayertimes.TimeOffsets.RANGE.first) {
                    onChange(offsets.with(prayer, minutes - 1))
                }
                Text(
                    value,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                    color = if (minutes == 0) t.stone else t.gold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.width(88.dp),
                )
                OffsetStep("+", later, enabled = minutes < de.gebetszeiten.core.prayertimes.TimeOffsets.RANGE.last) {
                    onChange(offsets.with(prayer, minutes + 1))
                }
            }
        }
        if (!offsets.isZero) {
            OutlinedButton(onClick = { onChange(de.gebetszeiten.core.prayertimes.TimeOffsets.NONE) }) {
                Text(stringResource(R.string.settings_offsets_reset))
            }
        }
    }
}

/** Runder Knopf „−“ oder „+“, 48 dp groß; TalkBack liest „Ẓuhr eine Minute später“. */
@Composable
private fun OffsetStep(symbol: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = androidx.compose.foundation.shape.CircleShape,
        contentPadding = PaddingValues(0.dp),
        modifier = Modifier
            .size(48.dp)
            .semantics { contentDescription = description },
    ) {
        Text(symbol, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun AboutSection() {
    SettingsSection(stringResource(R.string.settings_section_about), divider = false) {
        Text(stringResource(R.string.about_photos), style = MaterialTheme.typography.titleMedium)
        PHOTO_CREDITS.forEach { credit ->
            CreditLine(
                stringResource(photoLabelRes(credit.key)),
                stringResource(R.string.photo_credit, credit.photographer),
            )
        }
        Text(
            stringResource(R.string.about_fonts),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 4.dp),
        )
        val license = stringResource(R.string.about_font_license)
        FONT_NAMES.forEach { CreditLine(it, license) }
        // Quelle der mitgelieferten Aufnahme (res/raw/adhan_almakki.ogg); die
        // Nutzung mit Quellenangabe hat der Herausgeber der App bestätigt.
        Text(
            stringResource(R.string.about_adhan),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 4.dp),
        )
        CreditLine(stringResource(R.string.adhan_voice_bundled), stringResource(R.string.about_adhan_source))
    }
}

@Composable
private fun CreditLine(name: String, detail: String) {
    // Eine Einheit für TalkBack: Name und Nennung gehören zusammen.
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(name, style = MaterialTheme.typography.bodyLarge)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Aus / Stufen / Genau: der eine Restzeit-Regler fuer Widget, Sperrbildschirm und Statusleiste. */
@Composable
private fun CountdownModeSelector(label: String, value: String, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                stringResource(R.string.countdown_off) to AppSettings.COUNTDOWN_OFF,
                stringResource(R.string.countdown_steps) to AppSettings.PRECISION_STEPS,
                stringResource(R.string.countdown_exact) to AppSettings.PRECISION_EXACT,
            ).forEach { (chip, v) ->
                SelectChip(
                    selected = value == v,
                    onClick = { onChange(v) },
                    label = chip,
                )
            }
        }
    }
}

@Composable
private fun FontSizeSelector(value: Float, onChange: (Float) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.font_size), style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(stringResource(R.string.font_normal) to 1f, stringResource(R.string.font_large) to 1.2f, stringResource(R.string.font_xlarge) to 1.4f).forEach { (label, v) ->
                SelectChip(
                    selected = abs(value - v) < 0.01f,
                    onClick = { onChange(v) },
                    label = label,
                )
            }
        }
    }
}

/**
 * Shown only while the app is still subject to battery optimization. OEM power
 * managers (especially OnePlus/ColorOS) may otherwise swallow the exact alarms
 * that drive reminders and the widget.
 */
@Composable
private fun BatteryOptimizationCard() {
    val context = LocalContext.current
    var exempt by remember {
        mutableStateOf(
            context.getSystemService(android.os.PowerManager::class.java)
                .isIgnoringBatteryOptimizations(context.packageName),
        )
    }
    val cardLifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        // Re-check once per resume (returning from the system dialog) instead
        // of polling on a timer.
        cardLifecycle.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            exempt = context.getSystemService(android.os.PowerManager::class.java)
                .isIgnoringBatteryOptimizations(context.packageName)
        }
    }
    if (exempt) return

    // Fläche (surface) mit Haarlinie: der einzige Block im Blatt, der zum
    // Handeln auffordert, hebt sich so vom Grund ab, ohne Karte zu sein.
    val t = LocalTokens.current
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .padding(top = 24.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(t.surface)
            .border(1.dp, t.hairline, shape),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.battery_title), style = MaterialTheme.typography.titleMedium, color = t.ink)
            Text(
                stringResource(R.string.battery_body),
                style = MaterialTheme.typography.bodyMedium,
                color = t.stone,
            )
            Button(onClick = {
                context.startActivity(
                    android.content.Intent(
                        android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        android.net.Uri.parse("package:${context.packageName}"),
                    ),
                )
            }) {
                Text(stringResource(R.string.battery_disable))
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    // Die ganze Zeile schaltet (nicht nur der Schalter): groessere
    // Trefferflaeche, und TalkBack liest Beschriftung und Zustand als EIN
    // Element statt Text und namenlosen Schalter getrennt.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}


/**
 * Restzeit-Anzeige im Einzelnen: Statusleiste (Live-Pille), Sperrbildschirm,
 * Widget, dazu Text und Symbol der Pille mit Vorschau. Statusleiste und
 * Sperrbildschirm hängen an der dauerhaften Anzeige; Android zeigt beides nur
 * zusammen mit einer Meldung.
 */
@Composable
private fun LiveDisplayOptions(settings: AppSettings, commit: (AppSettings.() -> AppSettings) -> Unit) {
    val context = LocalContext.current
    val hint = MaterialTheme.typography.bodyMedium
    val hintColor = MaterialTheme.colorScheme.onSurfaceVariant
    var canPromote by remember { mutableStateOf(de.gebetszeiten.notify.PrayerNotifier.canPromote(context)) }
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        // Nach der Rückkehr aus den Systemeinstellungen neu prüfen.
        lifecycle.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            canPromote = de.gebetszeiten.notify.PrayerNotifier.canPromote(context)
        }
    }
    val countdownOn = settings.countdownMode != AppSettings.COUNTDOWN_OFF

    ToggleRow(stringResource(R.string.settings_countdown_widget), settings.countdownInWidget) {
        commit { copy(countdownInWidget = it) }
    }
    if (!settings.persistentNotification) {
        Text(stringResource(R.string.settings_live_needs_persistent), style = hint, color = hintColor)
        return
    }
    ToggleRow(stringResource(R.string.settings_lock_screen), settings.lockScreenVisible) {
        commit { copy(lockScreenVisible = it) }
    }
    ToggleRow(stringResource(R.string.settings_ongoing_active), settings.ongoingActive) {
        commit { copy(ongoingActive = it) }
    }
    ToggleRow(stringResource(R.string.settings_ongoing_place), settings.ongoingPlace) {
        commit { copy(ongoingPlace = it) }
    }
    ToggleRow(stringResource(R.string.settings_ongoing_photo), settings.ongoingPhoto) {
        commit { copy(ongoingPhoto = it) }
    }
    ToggleRow(stringResource(R.string.settings_ongoing_day), settings.ongoingDay) {
        commit { copy(ongoingDay = it) }
    }
    ToggleRow(stringResource(R.string.settings_live_status_bar), settings.liveStatusBar) {
        commit { copy(liveStatusBar = it) }
    }
    if (!settings.liveStatusBar || !countdownOn) {
        if (settings.liveStatusBar) {
            Text(stringResource(R.string.settings_live_needs_countdown), style = hint, color = hintColor)
        }
        return
    }
    if (android.os.Build.VERSION.SDK_INT >= 36 && !canPromote) {
        Text(stringResource(R.string.settings_live_blocked), style = hint, color = hintColor)
        OutlinedButton(onClick = {
            context.startActivity(
                android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }) { Text(stringResource(R.string.settings_live_allow)) }
    }
    if (android.os.Build.VERSION.SDK_INT < 36) {
        Text(stringResource(R.string.settings_live_old_android), style = hint, color = hintColor)
        return
    }

    Text(stringResource(R.string.settings_pill_text), style = MaterialTheme.typography.bodyLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            AppSettings.PILL_TEXT_NUMBER to R.string.pill_text_number,
            AppSettings.PILL_TEXT_PRAYER to R.string.pill_text_prayer,
        ).forEach { (key, label) ->
            SelectChip(settings.pillText == key, { commit { copy(pillText = key) } }, stringResource(label))
        }
    }
    Text(stringResource(R.string.settings_pill_icon), style = MaterialTheme.typography.bodyLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            AppSettings.PILL_ICON_MOON to R.string.pill_icon_moon,
            AppSettings.PILL_ICON_PRAYER to R.string.pill_icon_prayer,
            AppSettings.PILL_ICON_NUMBER to R.string.pill_icon_number,
        ).forEach { (key, label) ->
            SelectChip(settings.pillIcon == key, { commit { copy(pillIcon = key) } }, stringResource(label))
        }
    }
    PillPreview(settings)
    if (settings.pillIcon == AppSettings.PILL_ICON_NUMBER) {
        Text(stringResource(R.string.settings_pill_double_hint), style = hint, color = hintColor)
    }
    Text(stringResource(R.string.settings_pill_system_hint), style = hint, color = hintColor)
}

/** Ein Widget gestalten und ablegen; darunter die vorhandenen zum Bearbeiten. */
@Composable
private fun WidgetEntry() {
    val context = LocalContext.current
    Text(
        stringResource(R.string.widget_design_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(onClick = { context.startActivity(de.gebetszeiten.widget.WidgetConfigActivity.designIntent(context)) }) {
        Text(stringResource(R.string.widget_design_open))
    }
    var placed by remember { mutableStateOf(emptyList<Pair<Int, de.gebetszeiten.widget.WidgetFormat>>()) }
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        // Nach dem Gestalten oder Ablegen neu lesen.
        lifecycle.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            placed = de.gebetszeiten.widget.NextPrayerWidget.placed(context)
        }
    }
    if (placed.isEmpty()) return
    Text(stringResource(R.string.widget_list_title), style = MaterialTheme.typography.bodyLarge)
    placed.forEachIndexed { index, (id, format) ->
        OutlinedButton(onClick = {
            context.startActivity(de.gebetszeiten.widget.WidgetConfigActivity.intentFor(context, id))
        }) {
            val name = stringResource(format.labelRes)
            Text(stringResource(R.string.widget_list_entry, if (placed.size > 1) "${index + 1}. $name" else name))
        }
    }
}

/** Beispiel der Pille mit der aktuellen Wahl (40 Minuten bis ʿAṣr). */
@Composable
private fun PillPreview(settings: AppSettings) {
    val sample = de.gebetszeiten.core.prayertimes.Prayer.ASR
    val pill = de.gebetszeiten.notify.pillOf(
        settings.liveLook(), chip = "40", prayerName = stringResource(sample.labelRes()), canPromote = true,
    )
    val icon = when (pill.icon) {
        de.gebetszeiten.notify.PillIcon.NUMBER -> R.drawable.ic_countdown_40
        de.gebetszeiten.notify.PillIcon.PRAYER -> de.gebetszeiten.notify.prayerIconRes(sample)
        de.gebetszeiten.notify.PillIcon.MOON -> R.drawable.ic_notification
    }
    val desc = stringResource(R.string.settings_pill_preview, pill.text ?: "")
    Row(
        modifier = Modifier
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(50))
            .background(androidx.compose.ui.graphics.Color.Black)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics { contentDescription = desc },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(20.dp))
        Text(pill.text ?: "", color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.titleMedium)
    }
}
