package de.gebetszeiten.notify

import android.content.Context
import de.gebetszeiten.R
import de.gebetszeiten.core.prayertimes.Prayer
import de.gebetszeiten.data.AppSettings
import de.gebetszeiten.prayer.KarahaDisplay
import de.gebetszeiten.prayer.NextPrayer
import de.gebetszeiten.prayer.PrayerProvider
import de.gebetszeiten.prayer.labelRes
import de.gebetszeiten.prayer.offsetMark
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Die Daueranzeige zeigt nach dem Gebet [nextMillis] noch so lange den alten
 * Stand, dann nimmt das System sie selbst weg (`setTimeoutAfter`) und ruft den
 * Empfänger, der sie mit dem nächsten Gebet neu aufbaut. Der eigene Wecker ist
 * im Normalfall nach ein bis zwei Sekunden da; die Frist greift nur, wenn das
 * Telefon ihn aufhält. Sie kostet deshalb keinen zusätzlichen Weckvorgang.
 */
internal const val ONGOING_GRACE_MILLIS = 30_000L

/** Millisekunden ab [nowMillis], nach denen das System die Anzeige wegnimmt. */
internal fun ongoingTimeoutMillis(nextMillis: Long, nowMillis: Long): Long =
    (nextMillis - nowMillis).coerceAtLeast(0L) + ONGOING_GRACE_MILLIS

/** Die Zeiten des Tages in zwei Zeilen zu je drei, für den aufgeklappten Text. */
internal fun dayText(entries: List<Pair<String, String>>): String? =
    entries.chunked(3)
        .joinToString("\n") { row -> row.joinToString(" · ") { (name, time) -> "$name $time" } }
        .ifEmpty { null }

/** [dayText] für heute, mit den Zeichen der eigenen Verschiebung; `null` ohne Zeiten. */
internal suspend fun dayTextFor(
    context: Context,
    settings: AppSettings,
    zone: ZoneId,
    now: ZonedDateTime,
): String? {
    val day = PrayerProvider.daily(context, settings, now.toLocalDate(), zone) ?: return null
    val format = DateTimeFormatter.ofPattern("HH:mm")
    return dayText(
        listOf(
            Prayer.FAJR to day.fajr,
            Prayer.SUNRISE to day.sunrise,
            Prayer.DHUHR to day.dhuhr,
            Prayer.ASR to day.asr,
            Prayer.MAGHRIB to day.maghrib,
            Prayer.ISHA to day.isha,
        ).map { (prayer, at) ->
            val label = if (prayer == Prayer.SUNRISE) R.string.moment_shuruq else prayer.labelRes()
            val mark = offsetMark(settings.timeOffsets.of(prayer))?.let { " ($it)" } ?: ""
            context.getString(label) to at.format(format) + mark
        },
    )
}

/**
 * Schreibt die Daueranzeige aus den Einstellungen und der Uhrzeit [now] neu.
 * Die EINE Stelle dafür: Wecker, Neustart und App rufen sie, jeder mit
 * demselben Ergebnis. Gibt das nächste Gebet zurück, `null` ohne Zeiten.
 *
 * Ort und Zeiten kommen aus denselben [settings], nie aus dem Abrufziel von
 * `refreshOfficial`, das ein anderer Favorit sein kann.
 */
suspend fun refreshOngoing(
    context: Context,
    settings: AppSettings,
    zone: ZoneId,
    now: ZonedDateTime,
    replacesEntry: Boolean,
): NextPrayer? {
    val active = PrayerProvider.currentlyActive(context, settings, zone, now)
        ?.takeIf { it.prayer != Prayer.SUNRISE }
    val next = PrayerProvider.nextPrayer(context, settings, zone, now)
    PrayerNotifier.updateOngoing(
        context,
        next,
        settings.persistentNotification,
        settings.countdownMode != AppSettings.COUNTDOWN_OFF,
        active,
        replacesEntry = replacesEntry,
        activeUntil = PrayerProvider.activeUntil(context, settings, zone, now, active),
        exact = settings.countdownMode == AppSettings.PRECISION_EXACT,
        karahaLine = KarahaDisplay.line(context, settings, zone, now),
        photo = ongoingPhotoAt(context, settings, zone, now),
        place = settings.city,
        dayText = if (settings.ongoingDay) dayTextFor(context, settings, zone, now) else null,
        offsets = settings.timeOffsets,
        look = settings.liveLook(),
    )
    return next
}
