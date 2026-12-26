package de.gebetszeiten.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.lifecycle.lifecycleScope
import de.gebetszeiten.R
import de.gebetszeiten.data.AppSettings
import de.gebetszeiten.data.SettingsRepository
import de.gebetszeiten.ui.SelectChip
import de.gebetszeiten.ui.theme.GebetszeitenTheme
import de.gebetszeiten.ui.theme.LocalTokens
import de.gebetszeiten.ui.theme.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Ein Widget gestalten, auf zwei Wegen:
 *
 * - **Aus der App** (ohne Widget-Kennung): der Nutzer sieht sein Widget,
 *   BEVOR es irgendwo liegt, und legt es dann mit einem Knopf auf den
 *   Startbildschirm ([WidgetPin]).
 * - **Für ein vorhandenes Widget**: beim Hinzufügen aus der Widget-Auswahl und
 *   später über „Widget bearbeiten“ (Android 12+, `reconfigurable`), die Liste
 *   in den App-Einstellungen oder den Tipp auf das Widget ([WidgetTap.CONFIG]).
 *
 * Die Werte liegen im Glance-Zustand des Widgets ([NextPrayerWidget.CHOICE_THEME]
 * usw.); ohne eigene Werte gelten die aus den App-Einstellungen bzw. die
 * Vorgaben aus [WidgetOptions]. So können zwei Widgets verschieden aussehen.
 */
class WidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        // Abbrechen (Zurück) heißt beim Hinzufügen: kein Widget.
        setResult(RESULT_CANCELED, result)

        lifecycleScope.launch {
            val settings = SettingsRepository(this@WidgetConfigActivity).current()
            if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
                showDesigner(settings)
            } else {
                showConfig(settings, appWidgetId, result)
            }
        }
    }

    /** Neu gestalten und ablegen. */
    private fun showDesigner(settings: AppSettings) {
        val start = WidgetDesign.of(settings, null, WidgetSize.TALL)
        setContent {
            GebetszeitenTheme {
                var refused by remember { mutableStateOf(!WidgetPin.supported(this)) }
                val screenWidth = windowDp().width.value.roundToInt()
                WidgetConfigScreen(
                    title = stringResource(R.string.widget_design_title),
                    done = if (refused) null else stringResource(R.string.widget_design_place),
                    note = if (refused) stringResource(R.string.widget_design_by_hand) else null,
                    start = start,
                    startSize = WidgetSize.TALL,
                    placed = null,
                    onCancel = { finish() },
                    onDone = { design, size ->
                        lifecycleScope.launch {
                            refused = !WidgetPin.request(this@WidgetConfigActivity, size, design, screenWidth)
                        }
                    },
                )
            }
        }
    }

    /** Ein vorhandenes oder gerade hinzugefügtes Widget einstellen. */
    private suspend fun showConfig(settings: AppSettings, appWidgetId: Int, result: Intent) {
        val manager = GlanceAppWidgetManager(this)
        // Ein Tipp auf ein Widget, das es nicht mehr gibt: nichts einzustellen.
        val glanceId = runCatching { manager.getGlanceIdBy(appWidgetId) }.getOrNull() ?: return finish()
        val state = getAppWidgetState(this, PreferencesGlanceStateDefinition, glanceId)
        val preset = WidgetSize.of(this, appWidgetId)
        // Beim Hinzufügen kennt der Startbildschirm die Fläche oft noch nicht.
        val placed = manager.getAppWidgetSizes(glanceId).minByOrNull { it.width.value }
            ?.takeIf { it.width > 40.dp && it.height > 20.dp }
        setContent {
            GebetszeitenTheme {
                WidgetConfigScreen(
                    title = stringResource(R.string.widget_config_title),
                    done = stringResource(R.string.widget_config_done),
                    note = null,
                    start = WidgetDesign.of(settings, state, preset),
                    startSize = preset ?: WidgetSize.SMALL,
                    placed = placed,
                    onCancel = { finish() },
                    onDone = { design, _ ->
                        lifecycleScope.launch {
                            applyDesign(this@WidgetConfigActivity, glanceId, design)
                            setResult(RESULT_OK, result)
                            finish()
                        }
                    },
                )
            }
        }
    }

    companion object {
        /** Öffnet die Einstellungen des Widgets [appWidgetId]. */
        fun intentFor(context: Context, appWidgetId: Int): Intent =
            Intent(context, WidgetConfigActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /** Öffnet die Gestaltung eines neuen Widgets. */
        fun designIntent(context: Context): Intent = Intent(context, WidgetConfigActivity::class.java)
    }
}

/** Die drei Restzeit-Arten in der Reihenfolge der App-Einstellungen. */
private val countdownModes = listOf(
    AppSettings.COUNTDOWN_OFF to R.string.countdown_off,
    AppSettings.PRECISION_STEPS to R.string.countdown_steps,
    AppSettings.PRECISION_EXACT to R.string.countdown_exact,
)

/**
 * Oben steht das Widget, darunter die Wahl. Die Vorschau bleibt beim Rollen
 * stehen: wer unten einen Schalter umlegt, sieht oben sofort die Wirkung.
 *
 * @param placed Fläche des Widgets auf dem Startbildschirm, soweit bekannt;
 *   dann zeigt die Vorschau zuerst genau diese.
 * @param done Aufschrift des Knopfs; `null`, wenn er hier nichts bewirken kann.
 * @param note Hinweis über den Knöpfen, z. B. wenn der Startbildschirm das
 *   Ablegen aus der App nicht kennt.
 */
@Composable
internal fun WidgetConfigScreen(
    title: String,
    done: String?,
    note: String?,
    start: WidgetDesign,
    startSize: WidgetSize,
    placed: DpSize?,
    onCancel: () -> Unit,
    onDone: (WidgetDesign, WidgetSize) -> Unit,
) {
    val t = LocalTokens.current
    val screen = windowDp()
    var design by remember { mutableStateOf(start) }
    var size by remember { mutableStateOf(startSize) }
    // Erst die echte Fläche; ein Tipp auf eine Größe zeigt jene.
    var own by remember { mutableStateOf(placed != null) }
    var opacity by remember { mutableFloatStateOf(start.opacity.toFloat()) }
    val options = design.options
    fun options(change: WidgetOptions.() -> WidgetOptions) {
        design = design.copy(options = design.options.change())
    }

    Column(modifier = Modifier.fillMaxSize().background(t.canvas).safeDrawingPadding()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineMedium, color = t.ink)
            LiveWidgetPreview(
                design = design,
                size = if (own && placed != null) placed else size.approxDp(screen.width.value.roundToInt()),
                maxHeight = screen.height * 0.32f,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Heading(stringResource(R.string.widget_config_size), t)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (placed != null) {
                    SelectChip(selected = own, onClick = { own = true }, label = stringResource(R.string.widget_size_own))
                }
                WidgetSize.entries.forEach {
                    SelectChip(
                        selected = !own && it == size,
                        onClick = { own = false; size = it },
                        label = stringResource(it.labelRes),
                    )
                }
            }
            Hint(stringResource(if (placed != null) R.string.widget_size_hint_placed else R.string.widget_size_hint), t)

            Heading(stringResource(R.string.settings_widget_format), t)
            Chips(WidgetFormat.entries, design.format, { stringResource(it.labelRes) }) { design = design.copy(format = it) }

            Heading(stringResource(R.string.widget_config_countdown), t)
            Chips(
                countdownModes,
                countdownModes.firstOrNull { it.first == design.countdown } ?: countdownModes.first(),
                { stringResource(it.second) },
            ) { design = design.copy(countdown = it.first) }

            Heading(stringResource(R.string.widget_config_content), t)
            Toggle(stringResource(R.string.widget_content_place), options.place, t) { options { copy(place = it) } }
            Toggle(stringResource(R.string.widget_content_gregorian), options.gregorian, t) { options { copy(gregorian = it) } }
            Toggle(stringResource(R.string.widget_content_hijri), options.hijri, t) { options { copy(hijri = it) } }
            Toggle(stringResource(R.string.widget_content_next), options.next, t) { options { copy(next = it) } }
            Toggle(stringResource(R.string.widget_content_shuruq), options.shuruq, t) { options { copy(shuruq = it) } }
            Toggle(stringResource(R.string.widget_content_details), options.details, t) { options { copy(details = it) } }
            Toggle(stringResource(R.string.widget_content_photo), options.photo, t) { options { copy(photo = it) } }
            Hint(stringResource(R.string.widget_content_hint), t)

            Heading(stringResource(R.string.widget_config_tap), t)
            Chips(WidgetTap.entries, options.tap, { stringResource(it.labelRes) }) { options { copy(tap = it) } }
            if (options.tap == WidgetTap.FLIP) Hint(stringResource(R.string.widget_tap_flip_hint), t)

            Heading(stringResource(R.string.settings_widget_theme), t)
            Chips(WidgetTheme.entries, design.theme, { stringResource(it.labelRes) }) { design = design.copy(theme = it) }

            Heading(stringResource(R.string.font_size), t)
            Chips(WidgetTextSize.entries, options.textSize, { stringResource(it.labelRes) }) { options { copy(textSize = it) } }

            Heading(stringResource(R.string.widget_config_align), t)
            Chips(WidgetAlign.entries, options.align, { stringResource(it.labelRes) }) { options { copy(align = it) } }

            Heading(stringResource(R.string.settings_widget_opacity, opacity.roundToInt()), t)
            Slider(
                value = opacity,
                onValueChange = {
                    opacity = it
                    design = design.copy(opacity = it.roundToInt())
                },
                valueRange = 0f..100f,
                steps = 9,
            )
            Hint(stringResource(R.string.settings_widget_opacity_hint), t)
        }
        if (note != null) {
            Text(
                note,
                style = MaterialTheme.typography.bodyMedium,
                color = t.ink,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
        // Bricht bei großer Schrift in zwei Reihen um, statt den Knopf zu quetschen.
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.widget_config_cancel)) }
            if (done != null) Button(onClick = { onDone(design, size) }) { Text(done) }
        }
    }
}

/** Fläche des Fensters; auf Tablets und im geteilten Bildschirm die eigene. */
@Composable
private fun windowDp(): DpSize {
    val window = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) { DpSize(window.width.toDp(), window.height.toDp()) }
}

@Composable
private fun Heading(text: String, t: Tokens) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = t.ink)
}

@Composable
private fun Hint(text: String, t: Tokens) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = t.stone)
}

@Composable
private fun <T> Chips(items: List<T>, selected: T, label: @Composable (T) -> String, onPick: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { SelectChip(selected = it == selected, onClick = { onPick(it) }, label = label(it)) }
    }
}

/** Eine Zeile mit Schalter; die ganze Zeile ist die Tippfläche. */
@Composable
private fun Toggle(label: String, checked: Boolean, t: Tokens, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = t.ink, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

/**
 * Das Widget selbst, nicht ein Bild davon: [NextPrayerWidget] zeichnet mit den
 * echten Zeiten des gewählten Orts in der Fläche [size], und dieselben
 * `RemoteViews` bekäme der Startbildschirm. Ein dunkler Verlauf steht für das
 * Hintergrundbild. Tipps gehen ins Leere, sonst öffnete die Vorschau die App.
 */
@Composable
internal fun LiveWidgetPreview(design: WidgetDesign, size: DpSize, maxHeight: Dp) {
    val context = LocalContext.current
    val views by produceState<RemoteViews?>(null, design, size) {
        // Beim Ziehen am Regler nicht für jeden Zwischenwert zeichnen.
        delay(PREVIEW_SETTLE_MILLIS)
        val state = design.toPreferences()
        value = withContext(Dispatchers.Default) {
            NextPrayerWidget(state).compose(context, size = size, state = state)
        }
    }
    val description = stringResource(R.string.widget_config_preview)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF7FA3D9), Color(0xFF141722))))
            .border(1.dp, LocalTokens.current.hairline, RoundedCornerShape(24.dp))
            .clearAndSetSemantics { contentDescription = description }
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        val scale = minOf(1f, maxWidth / size.width, (maxHeight - 32.dp) / size.height)
        // Feste Höhe, damit die Seite beim Wechsel der Größe nicht springt.
        Box(Modifier.fillMaxWidth().height(maxHeight - 32.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(size.width * scale, size.height * scale), contentAlignment = Alignment.Center) {
                views?.let { drawn ->
                    // Je Zeichnung eine neue Ansicht: das Widget ist dann beim
                    // ersten Messen schon darin. Später hineingehängt, blieb es
                    // ohne Fläche und die Vorschau leer.
                    key(drawn) {
                        AndroidView(
                            // Ohne Fokus: sonst wandert er beim Neuzeichnen aus
                            // der Vorschau ans Ende der Seite und rollt sie mit.
                            factory = { context ->
                                FrameLayout(context).apply {
                                    descendantFocusability = FrameLayout.FOCUS_BLOCK_DESCENDANTS
                                    addView(drawn.apply(context, this))
                                }
                            },
                            modifier = Modifier.requiredSize(size).graphicsLayer(scaleX = scale, scaleY = scale),
                        )
                    }
                }
            }
            Box(
                Modifier.matchParentSize().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent().changes.forEach { it.consume() }
                    }
                },
            )
        }
    }
}

private const val PREVIEW_SETTLE_MILLIS = 60L
