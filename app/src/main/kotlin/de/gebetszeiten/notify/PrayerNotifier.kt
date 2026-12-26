package de.gebetszeiten.notify

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import de.gebetszeiten.R
import de.gebetszeiten.alarm.PrayerAlarmReceiver
import de.gebetszeiten.alarm.PrayerAlarmScheduler
import de.gebetszeiten.core.prayertimes.Prayer
import de.gebetszeiten.prayer.NextPrayer
import de.gebetszeiten.prayer.labelRes
import de.gebetszeiten.prayer.virtueFor
import de.gebetszeiten.ui.MainActivity
import de.gebetszeiten.ui.photoRes
import de.gebetszeiten.ui.theme.Palette
import java.time.format.DateTimeFormatter

/** Posts a deliberately silent notification at a prayer time. */
object PrayerNotifier {

    private const val CHANNEL_ID = "prayer_times"
    private const val CHANNEL_VIBRATE_ID = "prayer_times_vibrate"
    private const val CHANNEL_SOUND_ID = "prayer_times_sound"
    private const val ONGOING_CHANNEL_ID = "next_prayer"
    /** Dauerbenachrichtigung mit Restzeit-Symbol; siehe [ongoingChannelId]. */
    private const val ONGOING_STATUS_CHANNEL_ID = "next_prayer_status"
    private const val NOTIFICATION_ID = 1
    private const val ONGOING_ID = 2
    private const val PRE_ID = 3
    private const val PAUSE_NOTICE_ID = 4

    /** Neben den Kennungen 100 bis 102 des Alarm-Planers (derselbe Empfänger). */
    private const val EXPIRED_REQUEST_CODE = 103
    private val timeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    /** Akzentfarbe der App fuer Symbol und Kopfzeile aller Gebets-Meldungen. */
    private val accent: Int = Palette.Day.accent.toArgb()

    // Zielbreiten der Fotos: aufgeklappt (BigPicture) und als Seitenbild.
    // Die Quellen sind 1080 px breit; ohne Verkleinerung laege jedes Foto mit
    // rund 3 MB im Speicher, nur damit das System es wieder herunterrechnet.
    private const val BIG_PICTURE_WIDTH = 1024
    private const val LARGE_ICON_WIDTH = 256

    /**
     * Das Foto, beim Dekodieren auf etwa [targetWidth] verkleinert
     * (`inSampleSize`, Zweierpotenz, nie kleiner als das Ziel). Alle Aufrufer
     * laufen ausserhalb des Hauptthreads: die Empfaenger auf
     * `Dispatchers.Default`, das ViewModel wechselt eigens dorthin.
     */
    private fun decodePhoto(context: Context, @DrawableRes res: Int, targetWidth: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(context.resources, res, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
        return BitmapFactory.decodeResource(
            context.resources,
            res,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
    }

    /**
     * Eintritt und Vorlauf sehen gleich aus: Gebetssymbol in Akzentfarbe,
     * kleines Foto rechts, aufgeklappt das grosse Foto. [summary] traegt
     * aufgeklappt die Inhaltszeile weiter, die das Bild sonst verdraengt.
     */
    private fun NotificationCompat.Builder.prayerLook(
        context: Context,
        prayer: Prayer,
        summary: CharSequence?,
    ): NotificationCompat.Builder {
        val photo = photoRes(photoKeyFor(prayer))
        val big = decodePhoto(context, photo, BIG_PICTURE_WIDTH)
        val small = decodePhoto(context, photo, LARGE_ICON_WIDTH)
        setSmallIcon(prayerIconRes(prayer))
        setColor(accent)
        if (small != null) setLargeIcon(small)
        if (big != null) {
            setStyle(
                NotificationCompat.BigPictureStyle()
                    .bigPicture(big)
                    // Aufgeklappt steht das Foto gross da; das kleine daneben
                    // waere doppelt.
                    .bigLargeIcon(null as Bitmap?)
                    .setSummaryText(summary),
            )
        }
        return this
    }

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        // One channel per reminder style — channel settings are immutable after
        // creation, so the style picks the channel instead of mutating one.
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            // LOW = no sound, shown silently in the shade and on the lock screen.
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notification_channel_desc)
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
        val vibrate = NotificationChannel(
            CHANNEL_VIBRATE_ID,
            context.getString(R.string.notification_channel_vibrate),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notification_channel_desc)
            setSound(null, null)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 250, 180, 250, 180, 450)
        }
        manager.createNotificationChannel(vibrate)
        val sound = NotificationChannel(
            CHANNEL_SOUND_ID,
            context.getString(R.string.notification_channel_sound),
            // DEFAULT importance with the system's default notification sound.
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notification_channel_desc)
            enableVibration(true)
        }
        manager.createNotificationChannel(sound)
        val ongoing = NotificationChannel(
            ONGOING_CHANNEL_ID,
            context.getString(R.string.ongoing_channel_name),
            // MIN = silent and collapsed; lock-screen visible via channel visibility.
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.ongoing_channel_desc)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(ongoing)
        // Seit Android 12 blendet das System Symbole stiller Meldungen in der
        // Statusleiste aus („hideSilentStatusBar“, ab Werk an). LOW zählt als
        // still, deshalb erschien die Restzeit dort nie. Dieser Kanal steht auf
        // DEFAULT, bleibt aber ohne Ton und Vibration; Kanäle lassen sich nach
        // dem Anlegen nicht umstellen, darum ein zweiter statt des alten.
        val ongoingStatus = NotificationChannel(
            ONGOING_STATUS_CHANNEL_ID,
            context.getString(R.string.ongoing_status_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.ongoing_status_channel_desc)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(ongoingStatus)
    }

    /**
     * Der Kanal der Dauerbenachrichtigung: mit Restzeit der sichtbare
     * [ONGOING_STATUS_CHANNEL_ID] (sonst zeigte die Statusleiste das Symbol
     * nicht), ohne Restzeit der stille alte, damit dort kein Mond dauerhaft steht.
     */
    internal fun ongoingChannelId(countdown: Boolean): String =
        if (countdown) ONGOING_STATUS_CHANNEL_ID else ONGOING_CHANNEL_ID

    private fun styleChannel(style: String): String = when (style) {
        de.gebetszeiten.data.AppSettings.STYLE_VIBRATE -> CHANNEL_VIBRATE_ID
        de.gebetszeiten.data.AppSettings.STYLE_SOUND -> CHANNEL_SOUND_ID
        else -> CHANNEL_ID
    }

    private fun silentStyle(style: String): Boolean =
        style != de.gebetszeiten.data.AppSettings.STYLE_VIBRATE &&
            style != de.gebetszeiten.data.AppSettings.STYLE_SOUND

    /**
     * Der Hinderungsgrund, warum gerade nichts ankaeme — oder [NotificationBlock.NONE].
     *
     * Oeffentlich, weil die Oberflaeche ihn braucht: sie sagt dem Nutzer, was
     * im Weg ist, statt ihn raten zu lassen.
     */
    fun blockOf(context: Context): NotificationBlock {
        val manager = NotificationManagerCompat.from(context)
        return notificationBlock(
            hasPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED,
            appEnabled = manager.areNotificationsEnabled(),
            // Abgeschaltet ist die Anzeige, wenn einer der beiden Kanäle auf „Keine“ steht.
            ongoingChannelImportance = minOf(
                importanceOf(manager, ONGOING_CHANNEL_ID),
                importanceOf(manager, ONGOING_STATUS_CHANNEL_ID),
            ),
            entryChannelImportance = importanceOf(manager, CHANNEL_ID),
        )
    }

    /**
     * Die Wichtigkeit eines Kanals, oder `IMPORTANCE_DEFAULT`, wenn es ihn
     * noch nicht gibt.
     *
     * Ein fehlender Kanal ist KEIN Ausfall — er entsteht beim ersten
     * `ensureChannels`. Gaebe man hier die -1000 aus
     * (`IMPORTANCE_UNSPECIFIED`) durch, meldete die App vor ihrem ersten
     * Kanal-Aufbau faelschlich einen abgeschalteten Kanal.
     */
    private fun importanceOf(manager: NotificationManagerCompat, id: String): Int =
        manager.getNotificationChannelCompat(id)?.importance
            ?: NotificationManager.IMPORTANCE_DEFAULT

    private fun canPost(context: Context): Boolean = blockOf(context) == NotificationBlock.NONE

    /**
     * Darf die App Live-Updates zeigen (Android 16)? Auf OnePlus/OPPO steht der
     * Schalter je App ab Werk auf aus; dann bleibt es beim Zahlen-Symbol.
     */
    fun canPromote(context: Context): Boolean =
        android.os.Build.VERSION.SDK_INT >= 36 &&
            context.getSystemService(android.app.NotificationManager::class.java)
                ?.canPostPromotedNotifications() == true

    private fun contentIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Ruft den Empfänger, wenn die Daueranzeige zu [targetMillis] abgelaufen ist. */
    private fun expiredIntent(context: Context, targetMillis: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        EXPIRED_REQUEST_CODE,
        Intent(context, PrayerAlarmReceiver::class.java)
            .setAction(PrayerAlarmScheduler.ACTION_DISPLAY_EXPIRED)
            .putExtra(PrayerAlarmScheduler.EXTRA_TRANSITION_AT, targetMillis),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /**
     * Persistent silent "next prayer" line for shade + lock screen. With
     * [countdown] a floor-rounded remaining step ("noch 2+ Std") is shown —
     * deliberately NOT a chronometer, which would redraw every second while
     * the lock screen is visible; the step text is static and refreshed by the
     * display-step alarm chain. While enabled it REPLACES the per-prayer entry
     * notification (one combined line instead of two redundant ones);
     * [activeSince] carries the entry info ("aktuell: Asr" — `ongoing_since`,
     * ohne Uhrzeit seit `3b3191f`; die frueher hier zitierte Form
     * "Asr seit 17:37" gibt es nicht mehr).
     *
     * Mit [countdown] traegt ausserdem das Statusleisten-Symbol die Restzeit
     * („2h", „20") statt des Monds — in BEIDEN Modi, denn der Systemzaehler
     * von EXACT zeichnet nur den Text. Gezaehlt wird gegen [next], und das
     * ist bei allen VIER Aufrufern `PrayerProvider.nextPrayer` (Sonnenaufgang
     * uebersprungen), also dasselbe Ziel wie im Titel daneben.
     *
     * Beim Herunterziehen zeigt die Anzeige mehr als eingeklappt: der
     * `BigTextStyle`-Text traegt die
     * genaue Uhrzeit in BEIDEN Countdown-Modi, dazu laufendes Gebet, dessen
     * Ende und die Karaha-Zeile, soweit vorhanden. Der Titel und die
     * eingeklappte Zeile bleiben unveraendert.
     *
     * WELCHER Text wo steht, entscheidet diese Funktion nicht mehr selbst:
     * [ongoingMode] und [ongoingTexts] tun es, ohne `Context` und damit im
     * Test ausfuehrbar. Hier wird nur noch verdrahtet — Titel, Inhaltszeile,
     * aufgeklappter Text und Untertitel kommen unveraendert aus
     * [OngoingTexts]. Vorher war die Zusage „Uhrzeit im Aufgeklappten" eine
     * Verzweigung mitten in dieser Funktion und liess sich lautlos
     * entfernen, ohne dass ein Test fiel.
     */
    // notify() requires POST_NOTIFICATIONS; every path here is guarded by
    // canPost() above, which lint's data-flow doesn't track through the helper.
    @SuppressLint("MissingPermission")
    fun updateOngoing(
        context: Context,
        next: NextPrayer?,
        enabled: Boolean,
        countdown: Boolean,
        activeSince: NextPrayer? = null,
        replacesEntry: Boolean = true,
        // End of the running prayer's window when it is NOT the next prayer's
        // start — only Fajr, which becomes invalid at sunrise.
        activeUntil: java.time.ZonedDateTime? = null,
        // EXACT precision: live system-rendered chronometer instead of steps.
        exact: Boolean = false,
        // "⚠️ Karaha bis/ab HH:MM" — static, refreshed at window boundaries.
        karahaLine: de.gebetszeiten.prayer.KarahaLine? = null,
        // Foto des laufenden Abschnitts aus [ongoingPhotoAt] (wie „Heute“,
        // kennt den Zawāl). Ohne Vorgabewert, damit kein Aufrufer es vergisst;
        // null nur ohne Tageszeiten.
        photo: de.gebetszeiten.prayer.PhotoKey?,
        // Der gewählte Ort. Ohne Vorgabewert, damit kein Aufrufer ihn vergisst.
        place: String,
        // Alle Zeiten des Tages für den aufgeklappten Text, nur auf Wunsch.
        dayText: String? = null,
        // Verschiebung des Nutzers: die Uhrzeit trägt dann ihr Vorzeichen („12:09 (+5)“).
        offsets: de.gebetszeiten.core.prayertimes.TimeOffsets = de.gebetszeiten.core.prayertimes.TimeOffsets.NONE,
        // Wahl des Nutzers für Statusleiste, Sperrbildschirm und Pille.
        look: LiveLook = LiveLook(),
    ) {
        val manager = NotificationManagerCompat.from(context)
        if (!enabled || next == null) {
            manager.cancel(ONGOING_ID)
            return
        }
        if (!canPost(context)) return
        ensureChannel(context)
        // Silent style: one combined line — a lingering per-prayer entry
        // notification would be redundant, so clear it. Audible styles keep
        // their (auto-clearing) entry notification as the alert carrier.
        if (replacesEntry) manager.cancel(NOTIFICATION_ID)
        val whenMillis = next.time.toInstant().toEpochMilli()
        val name = context.getString(next.prayer.labelRes())
        val timeStr = next.time.format(timeFormat) +
            (de.gebetszeiten.prayer.offsetMark(offsets.of(next.prayer))?.let { " ($it)" } ?: "")
        // STEPS countdown: the remaining time IS the headline ("Noch 20+ Min
        // bis Isha"); clock time moves to the detail line. Otherwise the
        // classic "Isha um 22:48" title (EXACT mode ticks via chronometer).
        // EINMAL gerechnet, fuer Text UND Symbol: zwei getrennte Aufrufe von
        // Instant.now() koennten ueber eine Sekundengrenze fallen und Titel
        // und Statusleiste auf verschiedene Stufen setzen.
        val remaining = java.time.Duration.between(
            java.time.Instant.now(),
            java.time.Instant.ofEpochMilli(whenMillis),
        )
        // Dieselben Bausteine tragen die eingeklappte Zeile UND den
        // aufgeklappten Text — einmal aufgeloest, mehrfach benutzt.
        val atLine = context.getString(R.string.ongoing_at, timeStr)
        // Only ONE clock time on the lock screen (the next prayer in the
        // title); the running prayer is named without its time.
        val sinceLine = activeSince?.takeIf { look.active }?.let {
            context.getString(R.string.ongoing_since, context.getString(it.prayer.labelRes()))
        }
        // Exception: Fajr's window end is actionable (prayer becomes
        // invalid at sunrise), so that one keeps its time.
        val untilLine = activeUntil?.let {
            context.getString(R.string.ongoing_until, it.format(timeFormat))
        }
        // Die EINE Entscheidung liegt in [ongoing] — ohne Context, also
        // ausfuehrbar im Test, und dieselbe Funktion, aus der die Vorschau im
        // Onboarding ihr Bild baut. Hier wird nur noch zusammengesetzt, was
        // sie liefert.
        val anzeige = ongoing(
            remaining = remaining,
            countdown = countdown,
            exact = exact,
            titleWithStep = { step -> context.getString(R.string.ongoing_title_remaining, step, name) },
            titleWithTime = context.getString(R.string.ongoing_title, name, timeStr),
            timeLine = atLine,
            activeLine = sinceLine,
            untilLine = untilLine,
            karahaText = karahaLine?.text,
            placeLine = place.takeIf { look.place },
            dayText = dayText,
        )
        val mode = anzeige.mode
        val texts = anzeige.texts
        // Statusleiste und Pille: Wahl des Nutzers plus das, was das Gerät
        // erlaubt (OnePlus: Schalter „Live-Updates“ je App, ab Werk aus).
        val pill = pillOf(look, anzeige.chip, name, canPromote(context))
        val notification = NotificationCompat.Builder(context, ongoingChannelId(countdown))
            // Die Restzeit in der Statusleiste statt des statischen Monds.
            // Ist [countdown] aus, liefert countdownGlyph None und
            // countdownIconRes wieder ic_notification — dann sieht die
            // Anzeige genauso aus wie bisher. Gilt auch fuer EXACT: der
            // Systemzaehler zeichnet den Text, das Symbol kommt von hier und
            // wird von der Anzeige-Weckkette weitergestellt
            // (AppSettings.needsDisplayStepAlarms).
            // Als Live-Update steht die Zahl im Text der Pille; das Symbol
            // wählt der Nutzer (Mond, Gebet oder Zahl, siehe [pillOf]).
            .setSmallIcon(
                when (pill.icon) {
                    PillIcon.NUMBER -> countdownIconRes(anzeige.glyph)
                    PillIcon.PRAYER -> prayerIconRes(next.prayer)
                    PillIcon.MOON -> R.drawable.ic_notification
                },
            )
            .setColor(accent)
            .apply {
                // Kleines Foto des laufenden Abschnitts; aufgeklappt bleibt
                // es beim Text, der Inhalt ist hier wichtiger als ein Bild.
                val photo = photoRes(photo ?: ongoingPhotoKey(activeSince?.prayer, next.prayer))
                if (look.photo) decodePhoto(context, photo, LARGE_ICON_WIDTH)?.let { setLargeIcon(it) }
            }
            .setContentTitle(texts.title)
            // `null` heisst „gar keine Zeile" — genau wie frueher das
            // uebersprungene `setContentText`; die Vorgabe des Builders IST
            // null.
            .setContentText(texts.contentText)
            // Aufgeklappt („runterziehen"): die genaue Uhrzeit steht IMMER
            // dabei — im Stufen-Modus ist sie aus dem Titel verdraengt, und
            // genau die verlangt der Nutzer. Entschieden in [ongoingTexts].
            .setStyle(NotificationCompat.BigTextStyle().bigText(texts.bigText))
            // Kein Untertitel (`setSubText`): manche Hersteller setzen ihn in
            // die Titelzeile, und dort kuerzte der Ort die Restzeit
            // („Noch 50+ Min bis…  Istanbul"). Der Ort steht in der Inhaltszeile.
            .setContentIntent(contentIntent(context))
            // Hält das Telefon den Gebets-Wecker auf, bliebe hier das
            // vergangene Gebet stehen. Das System nimmt die Anzeige dann
            // selbst weg und weckt über [expiredIntent] den Neuaufbau.
            .setTimeoutAfter(ongoingTimeoutMillis(whenMillis, System.currentTimeMillis()))
            .setDeleteIntent(expiredIntent(context, whenMillis))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(if (countdown) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_LOW)
            .setVisibility(
                if (look.lockScreen) NotificationCompat.VISIBILITY_PUBLIC
                else NotificationCompat.VISIBILITY_SECRET,
            )
            .setSilent(true)
            .apply {
                // Live-Update (Android 16): die Statusleiste zeigt ein Feld mit
                // der Restzeit. Auf OnePlus/OPPO der einzige Weg zur Zahl, weil
                // das System dort das kleine Symbol durch das App-Symbol
                // ersetzt. Nur mit Restzeit; auf älteren Systemen wirkungslos.
                if (pill.promote) {
                    setRequestPromotedOngoing(true)
                    // Ohne Text nimmt OnePlus den Titel in die Pille
                    // („ʿIšāʾ um 18:25“), deshalb immer einen Text mitgeben.
                    pill.text?.let { setShortCriticalText(it) }
                }
                if (mode == OngoingMode.EXACT) {
                    // Live countdown rendered by the system — no app wake-ups.
                    setWhen(whenMillis)
                    setUsesChronometer(true)
                    setChronometerCountDown(true)
                    setShowWhen(true)
                } else {
                    setShowWhen(false)
                }
            }
            .build()
        manager.notify(ONGOING_ID, notification)
    }

    /** Heads-up "prayer X in N minutes" — styled like the entry reminder,
     *  auto-clears at prayer entry. */
    @SuppressLint("MissingPermission") // guarded by canPost()
    fun notifyPre(
        context: Context,
        next: NextPrayer,
        leadMinutes: Int,
        place: String,
        style: String = de.gebetszeiten.data.AppSettings.STYLE_SILENT,
    ) {
        if (!canPost(context)) return
        ensureChannel(context)
        val untilPrayer = next.time.toInstant().toEpochMilli() - System.currentTimeMillis()
        val text = lineWithPlace(context.getString(R.string.pre_reminder_text, next.time.format(timeFormat)), place)
        val notification = NotificationCompat.Builder(context, styleChannel(style))
            .prayerLook(context, next.prayer, text)
            .setContentTitle(
                context.getString(
                    R.string.pre_reminder_title,
                    context.getString(next.prayer.labelRes()),
                    leadMinutes,
                ),
            )
            .setContentText(text)
            .setContentIntent(contentIntent(context))
            .setPriority(
                if (silentStyle(style)) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_DEFAULT,
            )
            .setSilent(silentStyle(style))
            .setAutoCancel(true)
            .apply { if (untilPrayer > 0) setTimeoutAfter(untilPrayer) }
            .build()
        NotificationManagerCompat.from(context).notify(PRE_ID, notification)
    }

    /**
     * @param next the next actual prayer (sunrise excluded) — shown as text.
     * @param clearAtMillis epoch millis of the next transition (sunrise included)
     *   at which the notification auto-dismisses.
     * @param showVirtue `settings.showPrayerVirtue`: aufgeklappt steht statt
     *   der Zeile zum naechsten Gebet ein Satz „Wert dieses Gebets“ ([virtueFor]).
     * @param countdown Restzeit gewaehlt: die Kopfzeile zaehlt bis [next]. Ohne
     *   Daueranzeige ist diese Meldung die einzige auf dem Sperrbildschirm, und
     *   dort will der Nutzer sehen, wie lange es noch dauert. Es zaehlt das
     *   System, die App wacht dafuer nicht auf.
     */
    @SuppressLint("MissingPermission") // guarded by canPost()
    fun notifyPrayer(
        context: Context,
        prayer: NextPrayer,
        place: String,
        next: NextPrayer? = null,
        clearAtMillis: Long? = null,
        style: String = de.gebetszeiten.data.AppSettings.STYLE_SILENT,
        showVirtue: Boolean = false,
        countdown: Boolean = false,
    ) {
        if (!canPost(context)) return
        ensureChannel(context)
        val title = context.getString(
            R.string.notification_entered,
            context.getString(prayer.prayer.labelRes()),
            prayer.time.format(timeFormat),
        )
        val nextLine = next?.let {
            context.getString(
                R.string.notification_next_line,
                context.getString(it.prayer.labelRes()),
                it.time.format(timeFormat),
            )
        }
        val text = lineWithPlace(nextLine, place)
        val virtue = if (showVirtue) virtueFor(prayer.prayer, prayer.time.toLocalDate()) else null
        // Aufgeklappt zeigt BigPicture nur die Zusammenfassung, hoechstens zwei
        // Zeilen. Mit dem Wert-Satz steht er allein dort (die Zeile zum
        // naechsten Gebet davor schnitte ihn nach wenigen Woertern ab); Gebet
        // und Uhrzeit bleiben im Titel, zugeklappt bleibt die Inhaltszeile.
        val expanded = virtue ?: text
        val notification = NotificationCompat.Builder(context, styleChannel(style))
            .prayerLook(context, prayer.prayer, expanded)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentIntent(context))
            // Ohne Restzeit der Eintritt als Zeitstempel: eine spaet gelesene
            // Meldung bezieht sich damit klar auf jenen Moment.
            .setWhen((if (countdown && next != null) next.time else prayer.time).toInstant().toEpochMilli())
            .setUsesChronometer(countdown && next != null)
            .setChronometerCountDown(countdown && next != null)
            .setShowWhen(true)
            .setPriority(
                if (silentStyle(style)) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_DEFAULT,
            )
            .setSilent(silentStyle(style))
            .setAutoCancel(true)
            .apply {
                // Auto-dismiss at the next transition: the system clears it with
                // no extra wake-up, so no stale notification lingers.
                clearAtMillis?.let {
                    val untilNext = it - System.currentTimeMillis()
                    if (untilNext > 0) setTimeoutAfter(untilNext)
                }
            }
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }

    /**
     * Meldet EINMAL, dass Wecker und Dauerbenachrichtigung mangels amtlicher
     * Zeiten schweigen (Aufgabe 14) — und zieht die Meldung zurueck, sobald
     * wieder Zeiten da sind. [hasTimes] ist `PrayerProvider.nextPrayer(...)
     * != null`, dasselbe Signal, an dem [updateOngoing] oben schon erkennt,
     * ob es ueberhaupt eine Dauerbenachrichtigung geben kann — hier bewusst
     * UNABHAENGIG von `enabled`/`persistentNotification`: die WECKER
     * schweigen auch, wenn die Dauerbenachrichtigung nie eingeschaltet war.
     *
     * Eine ZWEITE, EIGENE Benachrichtigung ([PAUSE_NOTICE_ID]), nicht die
     * Dauerbenachrichtigung ([ONGOING_ID]) wiederbelebt: die entfernt
     * [updateOngoing] bei fehlenden Zeiten bereits korrekt (seit 8d5dd7c) —
     * genau darum verschwindet mit ihr jeder Hinweis lautlos, und diese
     * Funktion soll den Ausfall gerade SICHTBAR machen, nicht die stumme
     * Entfernung nachahmen.
     *
     * Auf dem BESTEHENDEN stillen Kanal [CHANNEL_ID] ("Gebetszeiten
     * (still)"), nicht auf einem eigenen: inhaltlich ist es eine
     * Gebetszeiten-Meldung, sie soll IMMER lautlos bleiben — unabhaengig von
     * `reminderStyle`, das nur fuer die Gebets-ERINNERUNGEN gilt, nicht fuer
     * einen Systemhinweis über deren Ausfall — und ein zusaetzlicher Kanal
     * waere ein weiterer Dauereintrag in den System-Benachrichtigungs-
     * einstellungen fuer etwas, das im Idealfall nie und sonst hoechstens
     * selten erscheint.
     *
     * Die Entscheidung selbst UND ihre Persistierung laufen atomar in
     * [de.gebetszeiten.data.SettingsRepository.resolvePauseNotice] — siehe
     * dort zum Rennen zwischen den VIER Aufrufstellen ([PrayerAlarmReceiver]
     * zweimal, [BootReceiver], [PrayerViewModel][de.gebetszeiten.ui.
     * PrayerViewModel]): nur eine davon bekommt tatsaechlich SHOW oder
     * CLEAR, die anderen sehen danach den schon aktualisierten Merker und
     * bekommen NOTHING.
     *
     * `canPost(context)` wird HIER, VOR der Transaktion ermittelt und an
     * [de.gebetszeiten.data.SettingsRepository.resolvePauseNotice]
     * durchgereicht (Fix-Runde 1) — nicht erst danach wie zuvor. Vorher
     * setzte `resolvePauseNotice` den Merker bereits auf `true`, bevor hier
     * ueberhaupt geprueft wurde, ob ueberhaupt etwas gepostet werden DARF:
     * ohne `POST_NOTIFICATIONS` (ab Android 13 der Normalfall, bis der
     * Nutzer zustimmt) blieb der Merker "gemeldet" stehen, obwohl nie etwas
     * erschien — derselbe stille Ausfall, den diese Aufgabe verhindern
     * soll, nur ueber die Berechtigung statt ueber fehlende Zeiten
     * hereingekommen. `canPost` liest nur die aktuell erteilte Berechtigung,
     * keinen von den vier Aufrufstellen geteilten Zustand — das Rennen um
     * den Merker bleibt daher weiterhin ausschliesslich in der Transaktion
     * geloest.
     */
    @SuppressLint("MissingPermission") // guarded by canPost(), passed into resolvePauseNotice
    suspend fun updatePauseNotice(context: Context, hasTimes: Boolean) {
        val decision = de.gebetszeiten.data.SettingsRepository(context)
            .resolvePauseNotice(hasTimes, canShow = canPost(context))
        when (decision) {
            PauseNotice.SHOW -> {
                ensureChannel(context)
                val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(context.getString(R.string.pause_notice_title))
                    .setContentText(context.getString(R.string.pause_notice_text))
                    .setContentIntent(contentIntent(context))
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setSilent(true)
                    .setAutoCancel(true)
                    .build()
                NotificationManagerCompat.from(context).notify(PAUSE_NOTICE_ID, notification)
            }
            PauseNotice.CLEAR -> NotificationManagerCompat.from(context).cancel(PAUSE_NOTICE_ID)
            PauseNotice.NOTHING -> Unit
        }
    }
}
