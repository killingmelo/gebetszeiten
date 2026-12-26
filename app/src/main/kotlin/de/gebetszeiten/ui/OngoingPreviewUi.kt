package de.gebetszeiten.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.repeatOnLifecycle
import de.gebetszeiten.R
import de.gebetszeiten.data.AppSettings
import de.gebetszeiten.notify.OngoingPreviewRow
import de.gebetszeiten.core.prayertimes.Prayer
import de.gebetszeiten.notify.countdownIconRes
import de.gebetszeiten.notify.dayTextFor
import de.gebetszeiten.notify.ongoingPhotoAt
import de.gebetszeiten.notify.ongoingPreviewRows
import de.gebetszeiten.prayer.KarahaDisplay
import de.gebetszeiten.prayer.NextPrayer
import de.gebetszeiten.prayer.PhotoKey
import de.gebetszeiten.prayer.PrayerProvider
import de.gebetszeiten.prayer.labelRes
import de.gebetszeiten.prayer.offsetMark
import de.gebetszeiten.prayer.zone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.format.DateTimeFormatter

/**
 * Das Bild zur Entscheidung: eine nachgebaute Statusleiste und eine
 * nachgebaute Benachrichtigung, beide aus den ECHTEN Mitteln.
 *
 * Das Symbol kommt ueber [countdownIconRes] aus derselben Vektordatei, die
 * spaeter wirklich in der Statusleiste steht; die Texte aus derselben
 * Funktion, die die echte Anzeige baut
 * ([de.gebetszeiten.notify.ongoingPreviewRows] -> `ongoing`). Keine
 * gemalten Bildschirmfotos, nichts Nachgebautes, das veralten koennte.
 *
 * Die Statusleiste wird ABSICHTLICH nur EINMAL gezeichnet, ueber allen drei
 * Stufen: „Stufen" und „Genau" zeigen dasselbe Symbol, und das soll man
 * sehen, nicht lesen muessen. Bewiesen in `OngoingPreviewTest`.
 */
@Composable
internal fun CountdownPreview(
    rows: List<OngoingPreviewRow>,
    selected: String,
    exampleLabel: String?,
    onSelect: (String) -> Unit,
) {
    val row = rows.firstOrNull { it.mode == selected } ?: rows.first()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StatusBarStrip(countdownIconRes(row.glyph))
        Text(
            stringResource(R.string.onboarding_preview_same_icon),
            style = PreviewSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ShadeCardPreview(row)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                stringResource(R.string.countdown_off) to AppSettings.COUNTDOWN_OFF,
                stringResource(R.string.countdown_steps) to AppSettings.PRECISION_STEPS,
                stringResource(R.string.countdown_exact) to AppSettings.PRECISION_EXACT,
            ).forEach { (label, value) ->
                SelectChip(
                    selected = selected == value,
                    onClick = { onSelect(value) },
                    label = label,
                )
            }
        }
        if (exampleLabel != null) {
            Text(
                exampleLabel,
                style = PreviewSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Der nachgebaute Leistenbalken. Absichtlich schlicht: er soll zeigen, WAS
 * dort steht, nicht so tun, als waere er die echte Systemleiste.
 *
 * Fester dunkler Grund und WEISSES Symbol, unabhaengig vom App-Thema — und
 * das ist kein Geschmack, sondern Notwendigkeit: die Vektoren tragen
 * `android:tint="#FFFFFFFF"` in der Datei (im Betrieb faerbt das System sie
 * um). Dieses eingebackene Weiss laesst sich von Compose aus nicht
 * ueberschreiben. Auf hellem Grund war das Symbol am Emulator schlicht
 * unsichtbar. Ein dunkler Balken mit weissem Glyph ist ausserdem das, was
 * die meisten Leute als „Statusleiste" wiedererkennen.
 */
@Composable
private fun StatusBarStrip(iconRes: Int) {
    Surface(
        color = androidx.compose.ui.graphics.Color(0xFF1F1F1F),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painterResource(iconRes),
                contentDescription = stringResource(R.string.onboarding_preview_statusbar_desc),
                // Kein `tint`: die Datei bringt ihr Weiss mit, und jeder
                // Versuch, es hier zu setzen, liefe ins Leere.
                tint = androidx.compose.ui.graphics.Color.Unspecified,
                modifier = Modifier.size(18.dp),
            )
            Text(
                stringResource(R.string.onboarding_preview_statusbar_hint),
                style = PreviewSmall,
                color = androidx.compose.ui.graphics.Color(0xFFBDBDBD),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * Die nachgebaute Benachrichtigung — antippbar, damit „runterziehen"
 * erlebbar wird und nicht nur behauptet.
 *
 * Bei „Genau" laeuft hier ein echter Sekundenzaehler, weil genau das der
 * Unterschied zu „Stufen" ist. Er ist an den Lebenszyklus gebunden wie der
 * Minutentakt in `HeuteContent`: ohne das liefe er im zwischengespeicherten
 * Hintergrundprozess weiter.
 */
@Composable
private fun ShadeCardPreview(row: OngoingPreviewRow, targetMillis: Long? = null, photo: Int? = null) {
    var expanded by remember { mutableStateOf(false) }
    Surface(
        tonalElevation = 2.dp,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable { expanded = !expanded },
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(R.string.app_name),
                    style = PreviewSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (row.showsChronometer) {
                    Text(
                        rememberTickingCountdown(targetMillis),
                        style = PreviewSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(row.texts.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(
                        if (expanded) row.texts.bigText else (row.texts.contentText ?: ""),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (photo != null) {
                    Image(
                        painterResource(photo),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)),
                    )
                }
            }
            Text(
                stringResource(
                    if (expanded) R.string.onboarding_preview_collapse else R.string.onboarding_preview_expand,
                ),
                style = PreviewSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/**
 * Der Sekundenzaehler der Vorschau — dasselbe, was spaeter der Systemzaehler
 * zeichnet, nur hier von Hand, weil `setUsesChronometer` es ausserhalb einer
 * echten Benachrichtigung nicht gibt.
 *
 * Er laeuft vom Beispielwert abwaerts und beginnt von vorn, statt bei null zu
 * stehen: die Vorschau soll zeigen, DASS es sekundenweise zaehlt.
 */
@Composable
private fun rememberTickingCountdown(targetMillis: Long?): String {
    // Mit echtem Ziel die echte Restzeit, sonst das Beispiel.
    val gesamt = targetMillis?.let { ((it - System.currentTimeMillis()) / 1000).coerceAtLeast(1) }
        ?: Duration.ofMinutes(de.gebetszeiten.notify.PREVIEW_EXAMPLE_MINUTES).seconds
    var sekunden by remember(targetMillis) { mutableLongStateOf(gesamt) }
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current
    LaunchedEffect(targetMillis) {
        lifecycle.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                delay(1_000)
                sekunden = if (sekunden <= 1) gesamt else sekunden - 1
            }
        }
    }
    return "%d:%02d:%02d".format(sekunden / 3600, (sekunden % 3600) / 60, sekunden % 60)
}

/**
 * So steht die Daueranzeige gerade auf dem Sperrbildschirm: mit dem echten
 * nächsten Gebet, dem gewählten Ort und allen Schaltern dieser Seite. Gebaut
 * aus derselben Rechnung wie die Meldung selbst ([ongoingPreviewRows]).
 */
@Composable
internal fun LockScreenPreview(settings: AppSettings) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val now by produceState<LockScreenNow?>(null, settings) {
        value = withContext(Dispatchers.Default) { lockScreenNow(context, settings) }
    }
    val real = now ?: return
    val name = stringResource(real.next.prayer.labelRes())
    val mark = offsetMark(settings.timeOffsets.of(real.next.prayer))?.let { " ($it)" } ?: ""
    val time = real.next.time.format(DateTimeFormatter.ofPattern("HH:mm")) + mark
    val remaining = Duration.between(java.time.Instant.now(), real.next.time.toInstant())
    val row = ongoingPreviewRows(
        remaining = remaining,
        titleWithStep = { step -> resources.getString(R.string.ongoing_title_remaining, step, name) },
        titleWithTime = stringResource(R.string.ongoing_title, name, time),
        timeLine = stringResource(R.string.ongoing_at, time),
        activeLine = real.active?.takeIf { settings.ongoingActive }
            ?.let { stringResource(R.string.ongoing_since, stringResource(it.labelRes())) },
        karahaText = real.karaha,
        placeLine = settings.city.takeIf { settings.ongoingPlace },
        untilLine = real.until?.let { stringResource(R.string.ongoing_until, it) },
        dayText = real.day,
    ).first { it.mode == settings.countdownMode }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(R.string.settings_lock_preview),
            style = PreviewSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ShadeCardPreview(
            row,
            targetMillis = real.next.time.toInstant().toEpochMilli(),
            photo = real.photo?.takeIf { settings.ongoingPhoto }?.let(::photoRes),
        )
    }
}

private class LockScreenNow(
    val next: NextPrayer,
    val active: Prayer?,
    val until: String?,
    val karaha: String?,
    val photo: PhotoKey?,
    val day: String?,
)

private suspend fun lockScreenNow(context: android.content.Context, settings: AppSettings): LockScreenNow? {
    val zone = settings.zone()
    val now = java.time.ZonedDateTime.now(zone)
    val next = PrayerProvider.nextPrayer(context, settings, zone, now) ?: return null
    val active = PrayerProvider.currentlyActive(context, settings, zone, now)?.takeIf { it.prayer != Prayer.SUNRISE }
    return LockScreenNow(
        next = next,
        active = active?.prayer,
        until = PrayerProvider.activeUntil(context, settings, zone, now, active)
            ?.format(DateTimeFormatter.ofPattern("HH:mm")),
        karaha = KarahaDisplay.line(context, settings, zone, now)?.text,
        photo = ongoingPhotoAt(context, settings, zone, now),
        day = if (settings.ongoingDay) dayTextFor(context, settings, zone, now) else null,
    )
}

/** Kleine Zeilen der Vorschau: Inter 12 sp ohne die Sperrung der
 *  Großbuchstaben-Köpfe (labelSmall ist seit dem Oura-Stil gesperrt). */
private val PreviewSmall: androidx.compose.ui.text.TextStyle
    @androidx.compose.runtime.Composable
    get() = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 16.sp)
