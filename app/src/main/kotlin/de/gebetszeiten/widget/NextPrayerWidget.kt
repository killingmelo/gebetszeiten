package de.gebetszeiten.widget

import de.gebetszeiten.prayer.zone
import android.content.Context
import android.os.Build
import android.util.TypedValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.currentState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import de.gebetszeiten.R
import de.gebetszeiten.core.prayertimes.Prayer
import de.gebetszeiten.data.SettingsRepository
import de.gebetszeiten.prayer.DayRow
import de.gebetszeiten.prayer.IslamicWindows
import de.gebetszeiten.prayer.PrayerProvider
import de.gebetszeiten.prayer.dayRows
import de.gebetszeiten.prayer.heroState
import de.gebetszeiten.prayer.hijriTextShort
import de.gebetszeiten.prayer.labelRes
import de.gebetszeiten.prayer.remainingStepLabel
import de.gebetszeiten.prayer.widgetNotice
import de.gebetszeiten.ui.momentLabelRes
import de.gebetszeiten.ui.photoDescriptionRes
import de.gebetszeiten.ui.photoRes
import de.gebetszeiten.ui.theme.widgetScheme
import de.gebetszeiten.ui.theme.Palette
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Das Widget für Start- und (Android 16 QPR1+) Sperrbildschirm, eine kleine
 * Fassung der Ansicht „Heute“: Name des laufenden Abschnitts, „noch …“ und
 * „dann <Gebet> um HH:mm“; groß zusätzlich das Foto des Abschnitts und die
 * fünf Pflichtgebete. Es wird ereignisgesteuert neu gezeichnet: an jedem
 * Übergang ruft der Alarm-Empfänger [refreshAll], es gibt
 * keine regelmäßige Auffrischung.
 */
class NextPrayerWidget(
    /** Nur für die Vorschau: die Wahl kommt von hier statt aus dem Speicher. */
    private val previewState: Preferences? = null,
) : GlanceAppWidget() {

    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

    /** „Sa. 26. Dez.“: die App ist deutsch, unabhängig von der Telefonsprache. */
    private val dateFormat = DateTimeFormatter.ofPattern("EEE d. MMM", java.util.Locale.GERMANY)

    // Zwei Stufen: klein nur der Abschnitt, groß (ab [FULL], wenn der Nutzer
    // das Widget so weit aufzieht) mit Foto und Tagesreihe. `Exact` statt
    // `Responsive`, weil das kleine Widget seine echte Höhe kennen muss, um
    // bei großer Schrift eine Zeile wegzulassen (compactLines); bei
    // `Responsive` lieferte LocalSize nur die Stufe (40 dp). Glance zeichnet
    // dafür bei einer Größenänderung neu; sonst nur bei den ohnehin
    // vorhandenen Ereignissen.
    override val sizeMode: SizeMode = SizeMode.Exact

    internal companion object {
        val FULL = DpSize(220.dp, 120.dp)

        /** Ab dieser Breite steht Šurūq als sechster Eintrag in der Zeitzeile;
         *  schmaler bleiben es die fünf Pflichtgebete. */
        val SHURUQ_MIN_WIDTH = 300.dp

        private val photoPixelCache = java.util.concurrent.ConcurrentHashMap<Int, IntArray>()

        /** Zähler im Widget-Zustand; jede Erhöhung lässt die Komposition neu rechnen. */
        val REFRESH = longPreferencesKey("refresh")

        /** Eigene Einstellungen eines Widgets; fehlen sie, gelten die der App. */
        val CHOICE_THEME = stringPreferencesKey("theme")
        val CHOICE_FORMAT = stringPreferencesKey("format")
        val CHOICE_OPACITY = intPreferencesKey("opacity")
        val CHOICE_COUNTDOWN = stringPreferencesKey("countdown")
        val CHOICE_ALIGN = stringPreferencesKey("align")
        val CHOICE_SHURUQ = booleanPreferencesKey("shuruq")
        val CHOICE_DETAILS = booleanPreferencesKey("details")
        val CHOICE_NEXT = booleanPreferencesKey("next")

        /** Bis 0.5.5 ein Schalter für Ort und Hiǧra-Datum zusammen. */
        val CHOICE_HEADER = booleanPreferencesKey("header")
        val CHOICE_PLACE = booleanPreferencesKey("place")
        val CHOICE_HIJRI = booleanPreferencesKey("hijri")
        val CHOICE_GREGORIAN = booleanPreferencesKey("gregorian")
        val CHOICE_PHOTO = booleanPreferencesKey("photo")
        val CHOICE_TEXT_SIZE = stringPreferencesKey("text_size")
        val CHOICE_TAP = stringPreferencesKey("tap")

        /** Gerade umgeblättert ([WidgetTap.FLIP])? */
        val FLIPPED = booleanPreferencesKey("flipped")

        /** Ecken, Ausrichtung und Inhalte dieses Widgets; ohne eigene Werte die Vorgaben. */
        fun optionsOf(state: Preferences?): WidgetOptions {
            val d = WidgetOptions()
            return WidgetOptions(
                align = WidgetAlign.of(state?.get(CHOICE_ALIGN)),
                shuruq = state?.get(CHOICE_SHURUQ) ?: d.shuruq,
                details = state?.get(CHOICE_DETAILS) ?: d.details,
                next = state?.get(CHOICE_NEXT) ?: d.next,
                place = state?.get(CHOICE_PLACE) ?: state?.get(CHOICE_HEADER) ?: d.place,
                hijri = state?.get(CHOICE_HIJRI) ?: state?.get(CHOICE_HEADER) ?: d.hijri,
                gregorian = state?.get(CHOICE_GREGORIAN) ?: d.gregorian,
                smallHeader = state?.get(CHOICE_PLACE) != null,
                photo = state?.get(CHOICE_PHOTO) ?: d.photo,
                textSize = WidgetTextSize.of(state?.get(CHOICE_TEXT_SIZE)),
                tap = WidgetTap.of(state?.get(CHOICE_TAP)),
            )
        }

        /** Die App-Einstellungen mit den eigenen Werten dieses Widgets darüber. */
        fun withWidgetChoice(
            settings: de.gebetszeiten.data.AppSettings,
            state: Preferences?,
            // Der Eintrag der Widget-Auswahl, aus dem das Widget kommt: ohne
            // eigene Wahl gilt dessen Aufbau („Tafel“ beim großen).
            preset: WidgetSize? = null,
        ): de.gebetszeiten.data.AppSettings = settings.copy(
            widgetTheme = state?.get(CHOICE_THEME) ?: settings.widgetTheme,
            widgetFormat = (state?.get(CHOICE_FORMAT) ?: preset?.format?.key ?: settings.widgetFormat).let {
                val flipped = state?.get(FLIPPED) == true && WidgetTap.of(state[CHOICE_TAP]) == WidgetTap.FLIP
                if (flipped) flipSide(WidgetFormat.of(it)).key else it
            },
            widgetOpacity = state?.get(CHOICE_OPACITY) ?: settings.widgetOpacity,
            // Ohne eigene Wahl des Widgets: der App-Regler, falls „Restzeit im Widget“ an ist.
            countdownMode = state?.get(CHOICE_COUNTDOWN)
                ?: if (settings.countdownInWidget) settings.countdownMode else de.gebetszeiten.data.AppSettings.COUNTDOWN_OFF,
        )

        /**
         * Für den Alarm-Planer: braucht irgendein Widget mit seinen eigenen
         * Werten die Stufen-Weckkette (Restzeit in Stufen, oder „Restzeit
         * groß“ bei Restzeit aus), dann auch, wenn die App-Einstellung etwas
         * anderes sagt. Die Antwort steckt in `widgetStepAlarms`; ebenso in
         * `widgetMidnightAlarm`, ob ein Widget um Mitternacht den neuen Tag
         * braucht ([showsDay]).
         */
        suspend fun withWidgetNeeds(
            context: Context,
            settings: de.gebetszeiten.data.AppSettings,
        ): de.gebetszeiten.data.AppSettings {
            val ids = runCatching {
                GlanceAppWidgetManager(context).getGlanceIds(NextPrayerWidget::class.java)
            }.getOrDefault(emptyList())
            if (ids.isEmpty()) return settings
            val manager = GlanceAppWidgetManager(context)
            var steps = false
            var midnight = false
            ids.forEach { id ->
                val state = getAppWidgetState(context, PreferencesGlanceStateDefinition, id)
                // Die Vorderseite zählt: umgeblättert wird nur vorübergehend.
                val design = WidgetDesign.of(settings, state, WidgetSize.of(context, manager.getAppWidgetId(id)))
                steps = steps || settings.copy(
                    widgetFormat = design.format.key,
                    countdownMode = design.countdown,
                ).widgetNeedsStepAlarms()
                val large = manager.getAppWidgetSizes(id).any { it.width >= FULL.width && it.height >= FULL.height }
                midnight = midnight || showsDay(design, optionsOf(state).smallHeader, large)
            }
            return settings.copy(widgetStepAlarms = steps, widgetMidnightAlarm = midnight)
        }

        /** Alle Widgets auf Start- und Sperrbildschirm, mit ihrem Aufbau. */
        suspend fun placed(context: Context): List<Pair<Int, WidgetFormat>> {
            val settings = SettingsRepository(context).current()
            val manager = GlanceAppWidgetManager(context)
            return manager.getGlanceIds(NextPrayerWidget::class.java).map { id ->
                val appWidgetId = manager.getAppWidgetId(id)
                val state = getAppWidgetState(context, PreferencesGlanceStateDefinition, id)
                appWidgetId to WidgetDesign.of(settings, state, WidgetSize.of(context, appWidgetId)).format
            }
        }

        /**
         * Zeigt das Widget etwas, das um Mitternacht wechselt: ein Datum oder
         * die Zeiten des ganzen Tages? Ohne Auffrischung stünde dort bis zum
         * Faǧr der Vortag.
         */
        internal fun showsDay(design: WidgetDesign, smallHeader: Boolean, large: Boolean): Boolean =
            when (design.format) {
                WidgetFormat.LIST, WidgetFormat.BOARD -> true
                WidgetFormat.STANDARD, WidgetFormat.COUNTDOWN ->
                    (large && design.format == WidgetFormat.STANDARD) ||
                        (smallHeader && (design.options.hijri || design.options.gregorian))
                WidgetFormat.SLIM -> false
            }

        /**
         * Alle Widgets neu zeichnen, mit frisch gelesenen Einstellungen und
         * Zeiten, auch wenn ihre Glance-Sitzung noch läuft. Ersetzt
         * `NextPrayerWidget().updateAll(context)` an allen Aufrufstellen.
         */
        suspend fun refreshAll(context: Context) {
            val widget = NextPrayerWidget()
            GlanceAppWidgetManager(context).getGlanceIds(NextPrayerWidget::class.java).forEach { id ->
                updateAppWidgetState(context, id) { prefs ->
                    prefs[REFRESH] = (prefs[REFRESH] ?: 0L) + 1
                }
                widget.update(context, id)
            }
        }
    }

    /** Trägt nur den Auffrischungszähler [REFRESH], siehe [refreshAll]. */
    override val stateDefinition = PreferencesGlanceStateDefinition

    /**
     * Glance hält nach jedem Aufbau eine Sitzung offen (etwa 45 s) und ruft
     * `provideGlance` in der Zeit nicht erneut auf. Was hier VOR
     * `provideContent` gelesen würde, bliebe in der Zeit stehen: eine zweite
     * Änderung (anderes Thema, anderer Ort, die nächste Restzeit-Stufe) kam
     * dann nicht mehr an. Deshalb rechnet die Komposition selbst neu, sobald
     * [refreshAll] den Zähler erhöht.
     */
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val preset = WidgetSize.of(context, appWidgetId)
        suspend fun buildModel(context: Context, state: Preferences?) = buildModel(context, state, preset, appWidgetId)
        val start = previewState ?: getAppWidgetState(context, PreferencesGlanceStateDefinition, id)
        val first = buildModel(context, start)
        provideContent {
            // Der ganze Widget-Zustand als Schlüssel: Auffrischungszähler und
            // die eigenen Einstellungen dieses Widgets (WidgetConfigActivity).
            val state = currentState<Preferences>()
            val model by produceState(first, state) { value = buildModel(context, state) }
            Render(context, model)
        }
    }

    @Composable
    private fun Render(context: Context, model: Model?) {
        when (model) {
            is Model.NoTimes -> GlanceTheme(colors = model.look.colors) {
                NoTimesContent(model.headline, model.look)
            }
            is Model.Times -> GlanceTheme(colors = model.look.colors) {
                when (model.format) {
                    WidgetFormat.COUNTDOWN -> CountdownContent(context, model)
                    WidgetFormat.LIST -> ListContent(context, model)
                    WidgetFormat.SLIM -> SlimContent(context, model)
                    WidgetFormat.STANDARD -> StandardContent(context, model)
                    WidgetFormat.BOARD -> BoardContent(context, model)
                }
            }
            // Kein Tagesplan trotz nächstem Gebet: sollte nicht vorkommen;
            // dann eine leere Fläche statt eines Absturzes.
            null -> Box(GlanceModifier.fillMaxSize()) {}
        }
    }

    /** Der bisherige Aufbau: klein Abschnitt und Restzeit, groß mit Foto und Tagesreihe. */
    @Composable
    private fun StandardContent(context: Context, model: Model.Times) {
        if (LocalSize.current.width >= FULL.width && LocalSize.current.height >= FULL.height) {
            FullContent(
                context, model.title, model.countdown, model.nextLine, model.karahaLine,
                model.header, model.photo, model.dayPlan, model.look,
            )
        } else {
            CompactContent(
                context, model.title, model.countdown, model.nextLine, model.nextShort,
                model.karahaLine, model.header, model.look,
            )
        }
    }

    /** Gemeinsamer Rahmen: Grund mit Deckkraft, Ecken, und was ein Tipp tut. */
    private fun frame(look: WidgetLook) = GlanceModifier
        .fillMaxSize()
        .appWidgetBackground()
        .cornerRadius(look.corner)
        .background(look.background)
        .clickable(look.onTap)

    /** „Restzeit groß“: Abschnitt klein, die Restzeit groß, darunter das nächste Gebet. */
    @Composable
    private fun CountdownContent(context: Context, model: Model.Times) {
        val scale = model.look.scale
        val fontScale = context.resources.configuration.fontScale * scale
        val next = if (model.nextLine != null && model.nextShort != null) {
            compactNextLine(model.nextLine, model.nextShort, LocalSize.current.width.value, fontScale)
        } else {
            model.nextLine
        }
        Column(
            modifier = frame(model.look).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = model.look.horizontal,
        ) {
            val countdown = model.countdown
            // „noch“ steht klein beim Abschnitt, groß nur die Zahl: sonst
            // passte sie im 2×1-Widget nicht und wurde gekürzt.
            val lead = context.getString(R.string.hero_remaining_lead)
            val big = bigCountdownSp(
                if (countdown.exact) CHRONO_SAMPLE else countdown.short,
                LocalSize.current.width.value,
                fontScale,
            )
            if (model.look.smallHeader && countdownHeaderFits(LocalSize.current.height.value, fontScale, big)) {
                HeaderText(context, model.header, model.look, onPhoto = false)
            }
            Text(
                text = "${model.title} $lead",
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = (13 * scale).sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            if (countdown.exact) {
                RemainingLine(context, countdown, model.look, onPhoto = false, sp = big, lead = false)
            } else {
                Text(
                    text = countdown.short,
                    style = TextStyle(
                        color = if (countdown.urgent) GlanceTheme.colors.error else GlanceTheme.colors.primary,
                        fontSize = (big * scale).sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
            if (next != null) {
                Text(
                    text = next,
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = (13 * scale).sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
        }
    }

    /** „Tagesliste“: Abschnitt und Restzeit, darunter alle Gebete des Tages untereinander. */
    @Composable
    private fun ListContent(context: Context, model: Model.Times) {
        val scale = model.look.scale
        val fontScale = context.resources.configuration.fontScale * scale
        // Passt nicht alles in die Höhe, ab dem laufenden Gebet: die
        // kommenden sind wichtiger als die vergangenen. Eine Nebenzeit-Zeile
        // zählt wie eine weitere Zeile.
        val weights = model.dayPlan.map { if (it.sub != null) 2 else 1 }
        val rowsWithoutHeader = listRowsThatFit(LocalSize.current.height.value, fontScale)
        // Die Kopfzeile nur, wenn der ganze Tag trotzdem hineinpasst.
        val header = model.look.smallHeader && model.header.isNotEmpty() && rowsWithoutHeader > weights.sum()
        val fits = if (header) rowsWithoutHeader - 1 else rowsWithoutHeader
        Column(modifier = frame(model.look).padding(horizontal = 16.dp, vertical = 10.dp)) {
            if (header) HeaderText(context, model.header, model.look, onPhoto = false)
            TitleRow(context, model, sp = 16)
            Spacer(GlanceModifier.height(4.dp))
            val window = listWindowWeighted(weights, listAnchor(model.dayPlan.map { it.current }, model.dayPlan.map { it.faded }), fits)
            // Glance zeichnet höchstens zehn Kinder je Spalte und lässt den Rest
            // still weg. Jede Zeit mit ihrer Nebenzeile ist deshalb EIN Kind.
            model.dayPlan.slice(window).forEach { entry -> Column(modifier = GlanceModifier.fillMaxWidth()) {
                val color = when {
                    entry.current -> GlanceTheme.colors.primary
                    entry.faded -> GlanceTheme.colors.onSurfaceVariant
                    else -> GlanceTheme.colors.onSurface
                }
                val weight = if (entry.current) FontWeight.Bold else FontWeight.Normal
                val spoken = "${entry.label} ${entry.time}" +
                    if (entry.current) context.getString(R.string.status_current) else ""
                Row(
                    modifier = GlanceModifier.fillMaxWidth().padding(vertical = 1.dp)
                        .semantics { contentDescription = spoken },
                ) {
                    Text(
                        text = entry.label,
                        style = TextStyle(color = color, fontSize = (13 * scale).sp, fontWeight = weight),
                        modifier = GlanceModifier.defaultWeight(),
                    )
                    Text(text = entry.time, style = TextStyle(color = color, fontSize = (13 * scale).sp, fontWeight = weight))
                }
                entry.sub?.let {
                    Text(
                        text = it,
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = (11 * scale).sp),
                        maxLines = 1,
                    )
                }
            } }
        }
    }

    /** „Eine Zeile“: Abschnitt, Restzeit, rechts das nächste Gebet. */
    @Composable
    private fun SlimContent(context: Context, model: Model.Times) {
        val scale = model.look.scale
        val countdown = model.countdown
        val place = model.nextShort?.let {
            slimNext(
                widthDp = LocalSize.current.width.value,
                heightDp = LocalSize.current.height.value,
                fontScale = context.resources.configuration.fontScale * scale,
                title = model.title,
                countdown = countdownText(context, countdown).ifEmpty { null },
                next = it,
            )
        } ?: SlimNext.HIDDEN
        Column(
            modifier = frame(model.look).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val fitted = titleSp(context, model, 15)
                if (fitted != null) {
                    Text(
                        text = model.title,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = (fitted * scale).sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                    Spacer(GlanceModifier.width(8.dp))
                }
                if (countdown.show) {
                    RemainingLine(context, countdown, model.look, onPhoto = false, sp = (fitted ?: 15) - 2)
                }
                if (place == SlimNext.BESIDE) {
                    Spacer(GlanceModifier.defaultWeight())
                    SlimNextText(model.nextShort.orEmpty(), scale)
                }
            }
            if (place == SlimNext.BELOW) SlimNextText(model.nextShort.orEmpty(), scale)
        }
    }

    @Composable
    private fun SlimNextText(text: String, scale: Float) {
        Text(
            text = text,
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = (13 * scale).sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
    }

    /** Links der laufende Abschnitt, rechts die Restzeit. */
    @Composable
    private fun TitleRow(context: Context, model: Model.Times, sp: Int) {
        val fitted = titleSp(context, model, sp)
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (fitted != null) {
                Text(
                    text = model.title,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = (fitted * model.look.scale).sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                )
            }
            if (model.countdown.show) {
                RemainingLine(context, model.countdown, model.look, onPhoto = false, sp = (fitted ?: 15) - 2)
            }
        }
    }

    /** Schrift des Titels neben der Restzeit, siehe [titleRowSp]. */
    @Composable
    private fun titleSp(context: Context, model: Model.Times, maxSp: Int): Int? = titleRowSp(
        title = model.title,
        countdown = countdownText(context, model.countdown),
        maxSp = maxSp,
        widthDp = LocalSize.current.width.value - PADDING_H_DP,
        fontScale = context.resources.configuration.fontScale * model.look.scale,
    )

    /** Der Text der Restzeit in seiner breitesten Form, leer ohne Restzeit. */
    private fun countdownText(context: Context, countdown: Countdown): String = when {
        !countdown.show -> ""
        countdown.exact -> context.getString(R.string.hero_remaining_lead) + " " + CHRONO_SAMPLE
        else -> countdown.label
    }

    /** Ort und Datum, so viele Teile, wie in die Breite passen. */
    @Composable
    private fun HeaderText(context: Context, parts: List<String>, look: WidgetLook, onPhoto: Boolean) {
        val fontScale = context.resources.configuration.fontScale * look.scale
        val text = headerThatFits(parts, LocalSize.current.width.value, fontScale)
        if (text.isEmpty()) return
        Text(
            text = text,
            style = TextStyle(
                color = if (onPhoto) ColorProvider(WidgetPhotoStyle.Text) else GlanceTheme.colors.onSurfaceVariant,
                fontSize = (11 * look.scale).sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
    }

    /**
     * „Tafel“: alle Zeiten des Tages zugleich. Das laufende Gebet liegt auf
     * einem getönten Feld, Vergangenes tritt zurück. Anordnung und Schriftgröße
     * folgen der Fläche ([boardPlan]).
     */
    @Composable
    private fun BoardContent(context: Context, model: Model.Times) {
        val look = model.look
        val fontScale = context.resources.configuration.fontScale * look.scale
        val entries = model.dayPlan
        val plan = boardPlan(
            widthDp = LocalSize.current.width.value,
            heightDp = LocalSize.current.height.value,
            count = entries.size,
            fontScale = fontScale,
            title = true,
            header = model.header.isNotEmpty(),
            label = entries.maxBy { it.label.length }.label,
            time = entries.maxBy { it.time.length }.time,
        )
        Column(
            modifier = frame(look).padding(horizontal = 8.dp, vertical = if (plan.layout == BoardLayout.ROWS) 8.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (plan.header || plan.title) {
                Column(modifier = GlanceModifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 2.dp)) {
                    if (plan.header) HeaderText(context, model.header, look, onPhoto = false)
                    if (plan.title) TitleRow(context, model, sp = 15)
                }
            }
            when (plan.layout) {
                BoardLayout.ROWS -> entries.forEach { entry ->
                    Row(
                        modifier = boardField(entry, look, context).fillMaxWidth().padding(horizontal = 8.dp, vertical = plan.rowPadDp.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BoardText(entry.label, entry, plan.labelSp, look, GlanceModifier.defaultWeight())
                        BoardText(entry.time, entry, plan.timeSp, look)
                    }
                }
                BoardLayout.COLUMNS -> BoardCells(context, entries, plan, look, columns = entries.size)
                BoardLayout.GRID -> entries.chunked(3).forEach { BoardCells(context, it, plan, look, columns = 3) }
            }
        }
    }

    /** Eine Reihe der Tafel: Name über der Zeit, gleich breite Felder. */
    @Composable
    private fun BoardCells(context: Context, entries: List<DayEntry>, plan: BoardPlan, look: WidgetLook, columns: Int) {
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            entries.forEach { entry ->
                Column(
                    modifier = boardField(entry, look, context).defaultWeight().padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BoardText(entry.label, entry, plan.labelSp, look)
                    BoardText(entry.time, entry, plan.timeSp, look)
                }
            }
            // Ohne Šurūq sind es fünf: das leere Feld hält die Spalten gerade.
            repeat(columns - entries.size) { Spacer(GlanceModifier.defaultWeight()) }
        }
    }

    /** Das Feld einer Zeit; TalkBack sagt das laufende Gebet als solches an. */
    private fun boardField(entry: DayEntry, look: WidgetLook, context: Context): GlanceModifier {
        val spoken = "${entry.label} ${entry.time}" +
            if (entry.current) context.getString(R.string.status_current) else ""
        val modifier = GlanceModifier.semantics { contentDescription = spoken }
        return if (entry.current) modifier.cornerRadius(10.dp).background(look.highlight) else modifier
    }

    @Composable
    private fun BoardText(
        text: String,
        entry: DayEntry,
        sp: Int,
        look: WidgetLook,
        modifier: GlanceModifier = GlanceModifier,
    ) {
        Text(
            text = text,
            modifier = modifier,
            style = TextStyle(
                color = when {
                    entry.current -> GlanceTheme.colors.primary
                    entry.faded -> GlanceTheme.colors.onSurfaceVariant
                    else -> GlanceTheme.colors.onSurface
                },
                fontSize = (sp * look.scale).sp,
                fontWeight = if (entry.current) FontWeight.Bold else FontWeight.Medium,
            ),
            maxLines = 1,
        )
    }

    /** Alles, was das Widget zeigt, aus Einstellungen und Uhrzeit von jetzt. */
    private sealed interface Model {
        data class NoTimes(val headline: String, val look: WidgetLook) : Model
        data class Times(
            val title: String,
            val countdown: Countdown,
            val nextLine: String?,
            val nextShort: String?,
            val karahaLine: de.gebetszeiten.prayer.KarahaLine?,
            val header: List<String>,
            val photo: Photo,
            val dayPlan: List<DayEntry>,
            val look: WidgetLook,
            val format: WidgetFormat,
        ) : Model
    }

    private suspend fun buildModel(
        context: Context,
        state: Preferences?,
        preset: WidgetSize?,
        appWidgetId: Int,
    ): Model? {
        val settings = withWidgetChoice(SettingsRepository(context).current(), state, preset)
        val options = optionsOf(state)
        val onTap = tapAction(context, options.tap, appWidgetId)
        val zone = settings.zone()
        val now = ZonedDateTime.now(zone)
        // Keine Zeiten unter den aktuellen Einstellungen: statt auf dem
        // letzten (echten, aber veralteten) Stand einzufrieren, sagt das
        // Widget das jetzt selbst - derselbe Wortlaut wie Heute- und
        // Monatsansicht (Aufgabe 10/11), hier nur die Kurzform (`headline`,
        // kein `detail` - dafuer ist auf einem Widget kein Platz). WELCHER
        // Zustand gezeigt wird und mit welchem `onlineEnabled`-Wahrheitswert:
        // das entscheidet `widgetNotice` (reine Funktion, `NoTimesNotice.kt`,
        // mit Tests) - hier steht nur noch der Aufruf und die Auswahl von
        // `.headline`. Verzweigt bewusst auf `next == null` (nicht auf
        // `notice == null`), damit `next` fuer den Rest der Funktion vom
        // Compiler als nicht-nullbar erkannt wird - ohne zweite Deklaration
        // und ohne `!!`.
        val next = PrayerProvider.next(context, settings, zone, now)
        if (next == null) {
            // `widgetNotice(null, ...)` liefert laut eigenem Vertrag immer
            // ein Ergebnis - `?: return` statt `!!`, derselbe defensive
            // Rueckgabepfad wie beim Tagesplan weiter unten, falls sich das
            // je auseinanderentwickelt.
            val notice = widgetNotice(next, settings.city, settings.canFetchOfficial()) ?: return null
            return Model.NoTimes(notice.headline, WidgetLook.of(settings, null, options, onTap))
        }
        // Ein Regler fuer alle Flaechen (AppSettings.countdownMode); das
        // Widget liest denselben OFF/STEPS/EXACT-Wert wie App und
        // Benachrichtigung.
        val format = WidgetFormat.of(settings.widgetFormat)
        // „Restzeit groß“ zeigt die Restzeit auch bei Countdown aus (dann in
        // Stufen, die Weckkette dafür: AppSettings.widgetNeedsStepAlarms).
        val showCountdown = settings.countdownMode != de.gebetszeiten.data.AppSettings.COUNTDOWN_OFF ||
            format == WidgetFormat.COUNTDOWN
        val exact = settings.countdownMode == de.gebetszeiten.data.AppSettings.PRECISION_EXACT
        val karahaLine = if (options.details) de.gebetszeiten.prayer.KarahaDisplay.line(context, settings, zone, now) else null
        // Restzeit bis zum naechsten Uebergang (`next`, Sonnenaufgang
        // eingeschlossen): genau das Ziel, gegen das der Alarm-Planer die
        // Stufengrenzen weckt. Es faellt in jedem Abschnitt mit dem Ende
        // zusammen, das `heroState` fuer „noch …“ nimmt.
        val remaining = java.time.Duration.between(now, next.time)
        val remainingLabel = remainingStepLabel(remaining)
        val urgent = de.gebetszeiten.prayer.isUrgent(remaining)
        // elapsedRealtime base for the system-rendered countdown (EXACT mode).
        val chronoBase = android.os.SystemClock.elapsedRealtime() +
            (next.time.toInstant().toEpochMilli() - System.currentTimeMillis())

        // Titel, Foto und „dann …“ aus derselben Logik wie „Heute“.
        // `next` ist bereits non-null, also war `daily(heute)` intern
        // erfolgreich — dennoch kein `!!`, sondern derselbe frueh-Rueckgabe-
        // Pfad wie oben, falls sich das je auseinanderentwickelt.
        val today = PrayerProvider.daily(context, settings, now.toLocalDate(), zone) ?: return null
        val nextFajr = PrayerProvider.daily(context, settings, now.toLocalDate().plusDays(1), zone)?.fajr
        val karaha = IslamicWindows.karaha(today)
        val nafl = IslamicWindows.nafl(today, nextFajr)
        val hero = heroState(today, karaha, nafl, nextFajr, now, isToday = true)
        val title = context.getString(momentLabelRes(hero.moment))
        val nextLine = hero.next?.takeIf { options.next }?.let {
            context.getString(R.string.hero_next_lead) + " " + context.getString(
                R.string.hero_next_at,
                context.getString(it.prayer.labelRes()),
                it.at.format(timeFormat),
            )
        }
        // Kurzform für schmale Widgets: Name und Uhrzeit, ohne „dann … um“.
        val nextShort = hero.next?.takeIf { options.next }?.let {
            context.getString(it.prayer.labelRes()) + " " + it.at.format(timeFormat) + markOf(settings, it.prayer)
        }
        // Die fünf Pflichtgebete des Tages; verblasst ist nur, was vorbei
        // und nicht mehr laufend ist (wie in der Tagesliste von „Heute“).
        // Mit „Details“ kommen die Nebenzeiten dazu, klein unter ihrem Gebet wie auf „Heute“.
        val rows = dayRows(
            today = today,
            karaha = karaha,
            nafl = nafl,
            nextFajr = nextFajr,
            now = now,
            isToday = true,
            showKaraha = options.details && settings.showKaraha,
            showCemaat = options.details && settings.showCemaat,
            cemaatOffsetMinutes = settings.cemaatOffsetMinutes,
        )
        val prayers = de.gebetszeiten.ui.groupUnderPrayers(rows)
            .filter { !it.prayer.nextDay }
            .map { group ->
                val it = group.prayer
                val sub = if (options.details) subLine(context, group) else null
                DayEntry(
                    label = context.getString(it.prayer.labelRes()),
                    time = it.at.format(timeFormat) + markOf(settings, it.prayer),
                    current = it.current,
                    faded = it.past && !it.current,
                    sub = sub,
                )
            }
        // [groupUnderPrayers] kennt nur die fünf Gebete. Šurūq ist keins: es
        // steht auf Wunsch zwischen Faǧr und Ẓuhr, wird nie „aktuell“ und
        // verblasst nur wie die anderen.
        val shuruq = DayEntry(
            label = context.getString(R.string.moment_shuruq),
            time = today.sunrise.format(timeFormat) + markOf(settings, Prayer.SUNRISE),
            current = false,
            faded = !now.isBefore(today.sunrise),
            optional = true,
        ).takeIf { options.shuruq }
        val dayPlan = prayers.take(1) + listOfNotNull(shuruq) + prayers.drop(1)
        val photo = Photo(photoRes(hero.photo), context.getString(photoDescriptionRes(hero.photo)))

        val look = WidgetLook.of(settings, photoPixels(context, settings, photo.res), options, onTap)
        // Kopfzeile: macht einen still falschen Ort sichtbar und nennt den Tag.
        val header = listOfNotNull(
            settings.city.takeIf { options.place && it.isNotBlank() },
            if (options.gregorian) now.format(dateFormat) else null,
            if (options.hijri) hijriTextShort(now.toLocalDate(), settings.hijriOffsetDays) else null,
        )
        // Ohne „noch“ für die große Anzeige; in der letzten Minute leer, dann die lange Form.
        val shortLabel = de.gebetszeiten.prayer.remainingStepShort(remaining).ifEmpty { remainingLabel }
        val countdown = Countdown(showCountdown, exact, remainingLabel, urgent, chronoBase, shortLabel)

        return Model.Times(title, countdown, nextLine, nextShort, karahaLine, header, photo, dayPlan, look, format)
    }

    /** Was ein Tipp auf das Widget [appWidgetId] tut. */
    private fun tapAction(context: Context, tap: WidgetTap, appWidgetId: Int): Action = when (tap) {
        WidgetTap.APP -> actionStartActivity<de.gebetszeiten.ui.MainActivity>()
        WidgetTap.FLIP -> actionRunCallback<FlipWidgetAction>()
        WidgetTap.CONFIG -> actionStartActivity(WidgetConfigActivity.intentFor(context, appWidgetId))
    }

    /** Die Nebenzeiten eines Gebets als eine kurze Zeile („Makrūh bis 07:46 · Ḍuḥā 07:46 bis 11:44“). */
    private fun subLine(context: Context, group: de.gebetszeiten.ui.PrayerGroup): String? =
        group.subs.joinToString(" · ") { row ->
            val label = if (de.gebetszeiten.ui.isMakruh(row.kind)) {
                context.getString(R.string.sub_makruh)
            } else {
                context.getString(de.gebetszeiten.ui.sideLabelRes(row.kind))
            }
            val start = row.start.format(timeFormat)
            val end = row.end?.format(timeFormat)
            when (de.gebetszeiten.ui.subFormOf(row, group.prayer.at)) {
                de.gebetszeiten.ui.SubForm.AT -> context.getString(R.string.sub_at, label, start)
                de.gebetszeiten.ui.SubForm.UNTIL -> context.getString(R.string.sub_until, label, end ?: start)
                de.gebetszeiten.ui.SubForm.FROM -> context.getString(R.string.sub_from, label, start)
                de.gebetszeiten.ui.SubForm.SPAN ->
                    context.getString(R.string.sub_at, label, de.gebetszeiten.prayer.timeRange(start, end ?: start))
            }
        }.ifEmpty { null }

    /** Bildpunkte des Fotos, nur für das Thema „Wie das Tagesbild“; verkleinert
     *  gelesen und je Foto gemerkt (die Fotos liegen fest im APK). */
    private fun photoPixels(context: Context, settings: de.gebetszeiten.data.AppSettings, res: Int): IntArray? {
        if (WidgetTheme.of(settings.widgetTheme) != WidgetTheme.PHOTO) return null
        return photoPixelCache.getOrPut(res) {
            val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 16 }
            val bmp = android.graphics.BitmapFactory.decodeResource(context.resources, res, opts)
                ?: return@getOrPut IntArray(0)
            IntArray(bmp.width * bmp.height).also {
                bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                bmp.recycle()
            }
        }
    }

    private data class DayEntry(
        val label: String,
        val time: String,
        val current: Boolean,
        val faded: Boolean,
        /** Nur bei genug Breite sichtbar (Šurūq). */
        val optional: Boolean = false,
        /** Nebenzeiten dieses Gebets als kurze Zeile, nur mit „Details“. */
        val sub: String? = null,
    )

    private data class Photo(val res: Int, val description: String)

    private data class Countdown(
        val show: Boolean,
        val exact: Boolean,
        val label: String,
        val urgent: Boolean,
        val chronoBase: Long,
        /** „10+ Min“ ohne „noch“, für „Restzeit groß“. */
        val short: String = label,
    )

    /** Thema und Deckkraft aus den Einstellungen, einmal je Aufbau gelesen. */
    private class WidgetLook(
        theme: WidgetTheme,
        val opacity: Int,
        photo: de.gebetszeiten.ui.theme.Tokens?,
        options: WidgetOptions,
        /** Was ein Tipp auf das Widget tut. */
        val onTap: Action,
    ) {
        /** Schriftgröße dieses Widgets, zusätzlich zu der des Telefons. */
        val scale = options.textSize.scale

        /** Kopfzeile auch in den kleinen Aufbauten. */
        val smallHeader = options.smallHeader

        /** Eckenradius. Keine Wahl: ab Android 12 schneidet der Launcher jedes
         *  Widget auf seinen eigenen Radius zu, darunter kann Glance keine
         *  Ecken runden (am Emulator geprüft, „Eckig“ blieb rund). */
        val corner = 24.dp

        /** Ausrichtung des Textblocks. */
        val horizontal: Alignment.Horizontal = when (options.align) {
            WidgetAlign.START -> Alignment.Start
            WidgetAlign.CENTER -> Alignment.CenterHorizontally
            WidgetAlign.END -> Alignment.End
        }

        private val light = photo ?: theme.tokens.first
        private val dark = photo ?: theme.tokens.second
        val colors = ColorProviders(
            light = widgetScheme(light, dark = false),
            dark = widgetScheme(dark, dark = true),
        )

        /** Der Grund (Creme, Schwarz, Grün oder Sand) mit der gewählten
         *  Deckkraft; `widgetBackground` aus glance-material3 wäre dagegen
         *  reinweiß bzw. grau. */
        val background = androidx.glance.color.ColorProvider(
            day = light.canvas.copy(alpha = opacity / 100f),
            night = dark.canvas.copy(alpha = opacity / 100f),
        )

        /** Getöntes Feld hinter dem laufenden Gebet der Tafel. */
        val highlight = androidx.glance.color.ColorProvider(
            day = light.accent.copy(alpha = HIGHLIGHT_ALPHA),
            night = dark.accent.copy(alpha = HIGHLIGHT_ALPHA),
        )

        /** Akzent für hell und dunkel, für den Systemzähler außerhalb von Glance. */
        val accent: Pair<Int, Int> = light.accent.toArgb() to dark.accent.toArgb()
        val urgent: Pair<Int, Int> = light.error.toArgb() to dark.error.toArgb()

        /** Das Foto nur bei voller Deckkraft: sonst wäre nichts durchsichtig. */
        val photo: Boolean = opacity >= 100 && options.photo

        companion object {
            fun of(
                settings: de.gebetszeiten.data.AppSettings,
                photoPixels: IntArray?,
                options: WidgetOptions,
                onTap: Action,
            ) = WidgetLook(
                WidgetTheme.of(settings.widgetTheme),
                settings.widgetOpacity.coerceIn(0, 100),
                photoPixels?.takeIf { it.isNotEmpty() }?.let { photoTokens(it) },
                options,
                onTap,
            )
        }
    }

    /** Klein: Abschnitt, „noch …“, „dann …“ und gegebenenfalls die Karāha-Zeile. */
    @Composable
    private fun CompactContent(
        context: Context,
        title: String,
        countdown: Countdown,
        nextLine: String?,
        nextShort: String?,
        karahaLine: de.gebetszeiten.prayer.KarahaLine?,
        header: List<String>,
        look: WidgetLook,
    ) {
        val fontScale = context.resources.configuration.fontScale * look.scale
        val next = if (nextLine != null && nextShort != null) {
            compactNextLine(nextLine, nextShort, LocalSize.current.width.value, fontScale)
        } else {
            nextLine
        }
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .cornerRadius(look.corner)
                .background(look.background)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .clickable(look.onTap),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = look.horizontal,
        ) {
            // Bei großer Schrift passt nicht alles in 2×1: lieber eine Zeile
            // weglassen als die letzte abschneiden (siehe compactLines).
            val fit = compactLines(
                heightDp = LocalSize.current.height.value,
                fontScale = fontScale,
                countdown = countdown.show,
                karaha = karahaLine != null,
                next = next != null,
                header = look.smallHeader && header.isNotEmpty(),
            )
            if (fit.header) HeaderText(context, header, look, onPhoto = false)
            HeroText(
                context, title, countdown,
                next.takeIf { fit.next }, karahaLine.takeIf { fit.karaha },
                look,
                onPhoto = false,
            )
        }
    }

    /** Titel und Zeilen darunter, auf Fläche oder hell auf dem abgedunkelten Foto. */
    @Composable
    private fun HeroText(
        context: Context,
        title: String,
        countdown: Countdown,
        nextLine: String?,
        karahaLine: de.gebetszeiten.prayer.KarahaLine?,
        look: WidgetLook,
        onPhoto: Boolean,
    ) {
        val light = ColorProvider(WidgetPhotoStyle.Text)
        Text(
            text = title,
            style = TextStyle(
                color = if (onPhoto) light else GlanceTheme.colors.onSurface,
                fontSize = (24 * look.scale).sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        if (countdown.show) RemainingLine(context, countdown, look, onPhoto)
        if (nextLine != null) {
            Text(
                text = nextLine,
                style = TextStyle(
                    color = if (onPhoto) light else GlanceTheme.colors.onSurfaceVariant,
                    fontSize = (13 * look.scale).sp,
                    fontWeight = FontWeight.Medium,
                ),
                // Eine Zeile, wie compactLines rechnet; ein Umbruch schnitte
                // die Uhrzeit unten ab.
                maxLines = 1,
            )
        }
        karahaLine?.let { KarahaText(it, fontSize = 13 * look.scale, onPhoto = onPhoto) }
    }

    /** „noch …“: Stufen als Text, „Genau“ als Systemzähler ohne App-Weckvorgänge. */
    @Composable
    private fun RemainingLine(
        context: Context,
        countdown: Countdown,
        look: WidgetLook,
        onPhoto: Boolean,
        sp: Int = 15,
        /** „noch“ vor dem Systemzähler; in „Restzeit groß“ steht es darüber. */
        lead: Boolean = true,
    ) {
        // Auf dem Foto trägt Rot keine 4,5:1; dort steht die Restzeit in den
        // letzten Minuten hell auf einem roten Feld.
        val urgentOnPhoto = onPhoto && countdown.urgent
        val color = when {
            onPhoto -> ColorProvider(WidgetPhotoStyle.Text)
            // Final minutes: urgency colour.
            countdown.urgent -> GlanceTheme.colors.error
            else -> GlanceTheme.colors.primary
        }
        // Eine Zeile: bei großer Schrift kleiner statt umgebrochen.
        val fitted = cellSp(
            text = when {
                !countdown.exact -> countdown.label
                lead -> context.getString(R.string.hero_remaining_lead) + " " + CHRONO_SAMPLE
                else -> CHRONO_SAMPLE
            },
            maxSp = sp,
            cellDp = LocalSize.current.width.value - PADDING_H_DP,
            fontScale = context.resources.configuration.fontScale * look.scale,
        )
        val style = TextStyle(color = color, fontSize = (fitted * look.scale).sp, fontWeight = FontWeight.Bold)
        var modifier = GlanceModifier.padding(top = 1.dp, bottom = 1.dp)
        if (urgentOnPhoto) {
            modifier = GlanceModifier
                .cornerRadius(8.dp)
                .background(ColorProvider(Palette.Day.error))
                .padding(horizontal = 6.dp, vertical = 1.dp)
        }
        Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
            if (countdown.exact) {
                if (lead) Text(text = context.getString(R.string.hero_remaining_lead) + " ", style = style)
                // Live countdown, drawn by the system — no app wake-ups.
                val rv = android.widget.RemoteViews(context.packageName, R.layout.widget_chronometer).apply {
                    setChronometerCountDown(R.id.widget_chrono, true)
                    setChronometer(R.id.widget_chrono, countdown.chronoBase, null, true)
                    setTextViewTextSize(R.id.widget_chrono, TypedValue.COMPLEX_UNIT_SP, fitted * look.scale)
                    // Final minutes: same urgency cue the STEPS countdown gets.
                    val (day, night) = if (countdown.urgent) look.urgent else look.accent
                    when {
                        onPhoto -> setTextColor(R.id.widget_chrono, WidgetPhotoStyle.Text.toArgb())
                        // Feste Themen (Wald, Sand): ihr eigener Akzent, sonst
                        // stünde dunkles Grün auf dunklem Grün.
                        day == night -> setTextColor(R.id.widget_chrono, day)
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                            setColorInt(R.id.widget_chrono, "setTextColor", day, night)
                        // Darunter Akzent aus @color/widget_chrono_text.
                        countdown.urgent -> setTextColor(R.id.widget_chrono, context.getColor(R.color.widget_urgent))
                    }
                }
                AndroidRemoteViews(rv)
            } else {
                Text(text = countdown.label, style = style, maxLines = 1)
            }
        }
    }

    /** Leer-Darstellung (Aufgabe 12): keine amtlichen Zeiten unter den
     *  aktuellen Einstellungen. Ersetzt die sonstige Widget-Anzeige komplett
     *  (nicht nur eine Zeile darin) — es gibt weder ein "naechstes Gebet"
     *  noch einen Tagesplan, die daneben noch Sinn ergeben wuerden. Bleibt
     *  wie gewohnt antippbar zur App: derselbe Weg fuehrt dort zur
     *  Heute-Ansicht mit demselben Hinweis samt Handlungsmoeglichkeit
     *  (Abrufen/Notausgang einschalten).
     */
    @Composable
    private fun NoTimesContent(headline: String, look: WidgetLook) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .cornerRadius(look.corner)
                .background(look.background)
                .padding(14.dp)
                .clickable(look.onTap),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = look.horizontal,
        ) {
            Text(
                text = headline,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
    }

    /** "⚠️ Karāha bis/ab HH:MM" — error colour inside a window, dimmed before.
     *  Auf dem Foto hell, im laufenden Fenster auf rotem Feld. */
    @Composable
    private fun KarahaText(line: de.gebetszeiten.prayer.KarahaLine, fontSize: Float, onPhoto: Boolean) {
        Spacer(GlanceModifier.height(2.dp))
        val color = when {
            onPhoto -> ColorProvider(WidgetPhotoStyle.Text)
            line.active -> GlanceTheme.colors.error
            else -> GlanceTheme.colors.onSurfaceVariant
        }
        val modifier = if (onPhoto && line.active) {
            GlanceModifier
                .cornerRadius(8.dp)
                .background(ColorProvider(Palette.Day.error))
                .padding(horizontal = 6.dp, vertical = 1.dp)
        } else {
            GlanceModifier
        }
        Text(
            text = line.text,
            modifier = modifier,
            style = TextStyle(color = color, fontSize = fontSize.sp, fontWeight = FontWeight.Medium),
        )
    }

    /** Groß: oben das Foto des Abschnitts mit dem Titel, darunter auf der
     *  Fläche die fünf Pflichtgebete; das laufende ist hervorgehoben. */
    @Composable
    private fun FullContent(
        context: Context,
        title: String,
        countdown: Countdown,
        nextLine: String?,
        karahaLine: de.gebetszeiten.prayer.KarahaLine?,
        header: List<String>,
        photo: Photo,
        entries: List<DayEntry>,
        look: WidgetLook,
    ) {
        val onPhoto = look.photo
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .cornerRadius(look.corner)
                .background(look.background)
                .clickable(look.onTap),
        ) {
            Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                if (onPhoto) {
                    Image(
                        provider = ImageProvider(photo.res),
                        contentDescription = photo.description,
                        contentScale = ContentScale.Crop,
                        modifier = GlanceModifier.fillMaxSize(),
                    )
                    Box(modifier = GlanceModifier.fillMaxSize().background(ColorProvider(WidgetPhotoStyle.Scrim))) {}
                }
                Column(
                    modifier = GlanceModifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalAlignment = look.horizontal,
                ) {
                    HeaderText(context, header, look, onPhoto)
                    HeroText(context, title, countdown, nextLine, karahaLine, look, onPhoto)
                }
            }
            Row(
                modifier = GlanceModifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                val showShuruq = LocalSize.current.width >= SHURUQ_MIN_WIDTH
                val shown = entries.filter { showShuruq || !it.optional }
                // Sechs Zeiten bei großer Schrift: lieber kleiner als abgeschnitten.
                val fontScale = context.resources.configuration.fontScale * look.scale
                val cell = (LocalSize.current.width.value - 32f) / shown.size
                val labelSp = cellSp(shown.maxBy { it.label.length }.label, 11, cell, fontScale)
                val timeSp = cellSp(shown.maxBy { it.time.length }.time, 14, cell, fontScale)
                shown.forEach { entry ->
                    val color = when {
                        entry.current -> GlanceTheme.colors.primary
                        entry.faded -> GlanceTheme.colors.onSurfaceVariant
                        else -> GlanceTheme.colors.onSurface
                    }
                    // TalkBack: das laufende Gebet wird als solches angesagt.
                    val spoken = "${entry.label} ${entry.time}" +
                        if (entry.current) context.getString(R.string.status_current) else ""
                    Column(
                        modifier = GlanceModifier.defaultWeight().semantics { contentDescription = spoken },
                    ) {
                        Text(
                            text = entry.label,
                            style = TextStyle(
                                color = color,
                                fontSize = (labelSp * look.scale).sp,
                                fontWeight = if (entry.current) FontWeight.Bold else FontWeight.Medium,
                            ),
                        )
                        Text(
                            text = entry.time,
                            style = TextStyle(
                                color = color,
                                fontSize = (timeSp * look.scale).sp,
                                fontWeight = if (entry.current) FontWeight.Bold else FontWeight.Normal,
                            ),
                        )
                    }
                }
            }
        }
    }
}

/** „ +5“ hinter einer vom Nutzer verschobenen Zeit; leer, wenn nicht verschoben. */
private fun markOf(settings: de.gebetszeiten.data.AppSettings, prayer: Prayer): String =
    de.gebetszeiten.prayer.offsetMark(settings.timeOffsets.of(prayer))?.let { " $it" } ?: ""

/** Deckkraft des getönten Felds hinter dem laufenden Gebet (`WidgetBoardTest`). */
internal const val HIGHLIGHT_ALPHA = 0.14f

/** Breiteste Form des Systemzählers, für die Schriftgröße von „Restzeit groß“. */
private const val CHRONO_SAMPLE = "00:00:00"

/** Blättert ein Widget um: Aufbau auf der einen Seite, Tafel auf der anderen. */
class FlipWidgetAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, glanceId) { prefs ->
            prefs[NextPrayerWidget.FLIPPED] = prefs[NextPrayerWidget.FLIPPED] != true
            prefs[NextPrayerWidget.REFRESH] = (prefs[NextPrayerWidget.REFRESH] ?: 0L) + 1
        }
        NextPrayerWidget().update(context, glanceId)
    }
}
