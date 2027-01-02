package de.nullhundert.app

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

// Was auf „Messen“ und „Live“ zu sehen ist, gleich wie konfiguration.js in der iPhone-App

/** Fahrwerte vom Handy oder dem GPS-Gerät. pick = Name in der Auswahl */
enum class Force(@param:StringRes val title: Int, @param:StringRes val pick: Int = title) {
    SPEED(R.string.speed), GAS(R.string.acceleration, R.string.along), BRAKE(R.string.deceleration), SIDE(R.string.lateral),
    WAY(R.string.way), SLOPE(R.string.slope), POWER(R.string.power_live);

    companion object {
        /** Was sich für nach der Fahrt auswählen lässt. Beschleunigung und Verzögerung teilen sich eine Kachel, ebenso links und rechts. */
        val SEEN = listOf(SPEED, GAS, SIDE)

        /** Was sich beim Messen und auf „Live“ zeigen lässt */
        val LIVE = SEEN + listOf(WAY, SLOPE, POWER)

        /** Voreinstellung beim Messen */
        val USUAL = listOf(SPEED, WAY, GAS, SLOPE)

        /** Gewählte Werte einzeln, für Listen und Tabellen */
        fun single(list: List<Force>) = list.flatMap { if (it == GAS) listOf(GAS, BRAKE) else listOf(it) }
    }
}

/**
 * Was auf „Messen“ zu sehen ist: Fahrwerte und ob die Fahrzeugdaten dazugehören. Ohne Smart-Auswahl gilt die eigene Liste.
 * Sonst zählt das Ziel: beim Beschleunigen der Schub und die Leistung, beim Bremsen die Verzögerung und der Weg, bei einer Strecke zuerst die Geschwindigkeit.
 */
fun UiState.liveChoice(smart: Boolean = this.smart): Pair<List<Force>, Boolean> = when {
    !smart -> forces to true
    main.brakes -> listOf(Force.GAS, Force.WAY, Force.SPEED, Force.SLOPE) to false
    main.isWay -> listOf(Force.SPEED, Force.GAS, Force.WAY, Force.SLOPE) to true
    else -> listOf(Force.GAS, if (car?.current?.kg != null) Force.POWER else Force.SPEED, Force.WAY, Force.SLOPE) to true
}

/** Kacheln je Seite in der Reihenfolge ab Werk */
enum class Tile(@param:StringRes val title: Int, @param:StringRes val page: Int) {
    SOURCES(R.string.status, R.string.car_tab_measure), MAIN(R.string.main_tile, R.string.car_tab_measure), LIVE(R.string.live_values, R.string.car_tab_measure),
    LAST(R.string.last_run_tile, R.string.car_tab_measure), BEST(R.string.best_values, R.string.car_tab_measure),
    SOURCES_LIVE(R.string.status, R.string.live), DIAL(R.string.main_tile, R.string.live), VALUES(R.string.values, R.string.live)
}

/** Wie der Status aussieht: als Zeile ohne Kachel, in einer oder in drei Kacheln */
enum class StatusLook(@param:StringRes val title: Int) { ONE(R.string.look_one), THREE(R.string.look_three), NONE(R.string.look_none) }

/** Kacheln einer Seite in der gewählten Reihenfolge */
fun UiState.tilesOf(page: Int) = tiles.filter { it.page == page }

/** Namen der gewählten Werte in einer Zeile */
@Composable
fun valueNames(forces: List<Force>, keys: List<ObdValue>): String {
    val none = stringResource(R.string.none)
    return (forces.map { it.pick } + keys.map { it.title }).map { stringResource(it) }.joinToString().ifEmpty { none }
}

/** Zeilen für die Einstellungen: Seite, Name und was gerade gilt */
@Composable
fun configRows(state: UiState): List<Triple<String, Int, String>> {
    val hidden = Tile.entries.filter { it in state.hidden }.map { stringResource(it.title) }.distinct()
    return listOf(
        Triple("values", R.string.values_after, valueNames(state.seenForces, state.obdValues)),
        Triple("tiles", R.string.tiles, if (hidden.isEmpty()) stringResource(R.string.tiles_all) else stringResource(R.string.tiles_some, hidden.joinToString()))
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CheckItem(text: String, detail: String?, on: Boolean, index: Int, count: Int, enabled: Boolean = true, onChange: (Boolean) -> Unit) = SegmentedListItem(
    checked = on, onCheckedChange = onChange, enabled = enabled, shapes = ListItemDefaults.segmentedShapes(index, count), colors = listColors(),
    supportingContent = detail?.let { { Text(it) } },
    trailingContent = if (on) { { Icon(painterResource(R.drawable.check), null) } } else null
) { Text(text) }

/** Gewählte Werte zum Verschieben und Abwählen, darunter die übrigen zum Dazunehmen. names = Name und Einheit, most = so viele höchstens */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun <T : Any> PickList(all: List<T>, chosen: List<T>, quick: Boolean, names: @Composable (T) -> Pair<String, String?>, most: Int = Int.MAX_VALUE, onChange: (List<T>) -> Unit) {
    val list = chosen.filter { it in all }
    val rest = all - list.toSet()
    // Was das Auto gerade nicht liefert, bleibt gemerkt
    fun change(next: List<T>) = onChange(next + chosen.filter { it !in all })
    if (list.isNotEmpty()) DragList(list, all.filter { it in list }, { names(it).first }, { true }, { item, _ -> change(list - item) }, ::change)
    if (rest.isNotEmpty() || quick) Group {
        val first = if (quick) 1 else 0
        if (quick) SegmentedListItem(
            onClick = { change(if (rest.isEmpty()) emptyList() else list + rest) }, shapes = ListItemDefaults.segmentedShapes(0, rest.size + 1), colors = listColors()
        ) { Text(stringResource(if (rest.isEmpty()) R.string.select_none else R.string.select_all), color = MaterialTheme.colorScheme.primary) }
        rest.forEachIndexed { i, item ->
            val (name, unit) = names(item)
            CheckItem(name, unit, false, i + first, rest.size + first, list.size < most) { change(list + item) }
        }
    }
}

/** Zwei Listen: Fahrdynamik aus all und Fahrzeugdaten. onForces und onKeys bekommen die neue Auswahl samt Reihenfolge. */
@Composable
private fun ValueLists(
    all: List<Force>, forces: List<Force>, keys: List<ObdValue>, chosen: List<ObdValue>, onForces: (List<Force>) -> Unit, onKeys: (List<ObdValue>) -> Unit, hint: @Composable () -> Unit = {}
) {
    Heading(stringResource(R.string.dynamics))
    PickList(all, forces, false, { stringResource(it.pick) to null }, onChange = onForces)
    Heading(stringResource(R.string.obd_data_via))
    hint()
    PickList(keys, chosen, true, { stringResource(it.title) to it.unit.ifEmpty { null } }, onChange = onKeys)
}

/** „Messung – Messwerte“: was der Adapter abfragt und was auf „Messen“ und „Live“ steht. Kennt die App das Auto schon, stehen nur die Fahrzeugdaten da, die es liefert. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MeasuredPage(state: UiState, padding: PaddingValues) = Page(padding) {
    Soft(stringResource(R.string.measured_hint), Modifier.padding(horizontal = 4.dp))
    val adapter = state.devices.find { it.first.kind == null }?.first
    val keys = ObdValue.fitting(adapter, state.car)
    val rate = remember(state) { CarData.expected() }
    Group { SwitchItem(stringResource(R.string.smart), stringResource(R.string.smart_goal, state.main.label), state.smart, 0, 1) { Runs.smart = it } }
    if (state.smart) {
        val (shown, obd) = state.liveChoice()
        val names = shown.map { stringResource(if (it == Force.GAS && state.main.brakes) Force.BRAKE.title else it.title) }.joinToString()
        Soft(listOfNotNull(stringResource(R.string.smart_shows, names), if (obd) null else stringResource(R.string.smart_no_obd), stringResource(R.string.smart_hint)).joinToString(" "), Modifier.padding(horizontal = 4.dp))
    }
    ValueLists(Force.LIVE, state.forces, keys, state.measured, { Runs.forces = it }, { Runs.measured = it }) {
        val count = if (rate == null) 1 else 2
        Group {
            SwitchItem(stringResource(R.string.record_all), null, state.recordAll, 0, count) { Runs.recordAll = it }
            if (rate != null) SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(1, count), colors = listColors(),
                trailingContent = { Text(stringResource(R.string.about, Takt.hz(rate.main)), style = MaterialTheme.typography.bodyLarge.digits()) }
            ) { Text(stringResource(R.string.obd_rate_guess)) }
        }
        val hints = listOfNotNull(
            stringResource(if (state.recordAll) R.string.record_all_on else R.string.record_all_off),
            rate?.takeIf { it.rpm > it.main * 1.2 }?.let { stringResource(R.string.obd_rate_core, Takt.hz(it.rpm)) }
        )
        Soft(hints.joinToString(" "), Modifier.padding(horizontal = 4.dp))
    }
    val hints = listOfNotNull(
        if (adapter == null) stringResource(R.string.obd_later) else null,
        stringResource(if (adapter?.offers != null) R.string.obd_offers else R.string.obd_unknown), stringResource(R.string.tiles_hint)
    )
    Soft(hints.joinToString(" "), Modifier.padding(horizontal = 4.dp))
}

/** Werte unter der großen Zahl in Android Auto, mit einer Vorschau */
@Composable
fun CarPicker(state: UiState) {
    val context = LocalContext.current
    Heading(stringResource(R.string.car_values))
    Column(
        Modifier.fillMaxWidth().background(Color(0xFFB35400), CardShape).padding(horizontal = 20.dp, vertical = 14.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(2.dp)
    ) {
        Text("74 ${Units.name}", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineMedium.digits())
        Text(CarValue.sample(context, state.carValues), color = Color.White, style = MaterialTheme.typography.bodyLarge.digits())
    }
    PickList(CarValue.choice(state.devices.find { it.first.kind == null }?.first, state.car), state.carValues, false, { stringResource(it.title) to null }, CarValue.MOST) { Runs.carValues = it }
    Soft(stringResource(R.string.car_values_hint, CarValue.MOST), Modifier.padding(horizontal = 4.dp))
    if (state.carValues != CarValue.USUAL) LinkItem(stringResource(R.string.car_values_reset)) { Runs.carValues = CarValue.USUAL }
}

/** „Anzeige – Messwerte“: was nach der Fahrt zu sehen ist. */
@Composable
fun ValuesPage(state: UiState, padding: PaddingValues) = Page(padding) {
    Soft(stringResource(R.string.seen_hint), Modifier.padding(horizontal = 4.dp))
    ValueLists(Force.SEEN, state.seenForces, ObdValue.entries, state.obdValues, { Runs.seenForces = it }, { Runs.obdValues = it })
    Soft(stringResource(R.string.tiles_hint), Modifier.padding(horizontal = 4.dp))
}

private val ROW = 60.dp // Höhe einer Zeile zum Verschieben

/** Die Kacheln einer Seite zum Ausblenden und Verschieben am Griff rechts. */
@Composable
private fun TileList(page: Int, state: UiState) = DragList(
    state.tilesOf(page), Tile.entries.filter { it.page == page }, { stringResource(it.title) }, { it !in state.hidden },
    { tile, on -> Runs.hidden = if (on) state.hidden - tile else state.hidden + tile }
) { order -> Runs.tiles = order + Runs.tiles.filter { it.page != page } }

/** Zeilen mit Schalter, die sich am Griff rechts verschieben lassen. saved = Reihenfolge, rows = dieselben in fester Folge, onOrder bekommt die neue Reihenfolge. */
@Composable
private fun <T : Any> DragList(saved: List<T>, rows: List<T>, names: @Composable (T) -> String, isOn: (T) -> Boolean, onSwitch: (T, Boolean) -> Unit, onOrder: (List<T>) -> Unit) {
    var order by remember(saved) { mutableStateOf(saved) }
    var dragged by remember { mutableStateOf<T?>(null) }
    var top by remember { mutableFloatStateOf(0f) }
    val row = with(LocalDensity.current) { ROW.toPx() }
    val colors = MaterialTheme.colorScheme
    val up = stringResource(R.string.move_up)
    val down = stringResource(R.string.move_down)
    fun move(tile: T, place: Int) {
        order = order.toMutableList().apply {
            remove(tile)
            add(place, tile)
        }
    }
    fun drop() {
        dragged = null
        if (order != saved) onOrder(order)
    }
    Box(Modifier.fillMaxWidth().height(ROW * saved.size).clip(CardShape).background(colors.surfaceBright)) {
        // Immer in derselben Folge gezeichnet, sonst bricht das Ziehen ab
        for (tile in rows) key(tile) {
            val index = order.indexOf(tile)
            val place by animateFloatAsState(index * row, label = "tile")
            val held = dragged == tile
            val name = names(tile)
            val on = isOn(tile)
            Row(
                Modifier.fillMaxWidth().height(ROW).zIndex(if (held) 1f else 0f).offset { IntOffset(0, (if (held) top else place).roundToInt()) }
                    .then(if (held) Modifier.shadow(6.dp) else Modifier).background(colors.surfaceBright).padding(start = 20.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically
            ) {
                val (title, rest) = name.split(" (").let { it[0] to it.getOrNull(1) }
                val whole = buildAnnotatedString {
                    append(title)
                    // Der Zusatz in Klammern steht kleiner dahinter
                    if (rest != null) withStyle(SpanStyle(colors.onSurfaceVariant, 13.sp)) { append(" ($rest") }
                }
                Text(whole, Modifier.weight(1f), if (on) colors.onSurface else colors.onSurfaceVariant, maxLines = 2, style = MaterialTheme.typography.bodyLarge)
                Switch(on, { onSwitch(tile, it) }, Modifier.semantics { contentDescription = name })
                Column(
                    Modifier.width(52.dp).fillMaxHeight().semantics {
                        contentDescription = name
                        customActions = listOfNotNull(
                            if (index > 0) CustomAccessibilityAction(up) { move(tile, index - 1); drop(); true } else null,
                            if (index < saved.lastIndex) CustomAccessibilityAction(down) { move(tile, index + 1); drop(); true } else null
                        )
                    }.pointerInput(tile, saved) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                top = order.indexOf(tile) * row
                                dragged = tile
                            },
                            onDragEnd = { drop() }, onDragCancel = { drop() }
                        ) { change, by ->
                            change.consume()
                            top = (top + by).coerceIn(0f, (saved.size - 1) * row)
                            val place = (top / row).roundToInt()
                            if (place != order.indexOf(tile)) move(tile, place)
                        }
                    },
                    Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally
                ) { repeat(3) { Box(Modifier.size(20.dp, 2.dp).background(colors.onSurfaceVariant, CircleShape)) } }
            }
            if (!held && index < saved.lastIndex) HorizontalDivider(Modifier.offset { IntOffset(0, (place + row).roundToInt() - 1) }.padding(start = 20.dp))
        }
    }
}

/** Seite für die Kacheln auf „Messen“ und „Live“: ausblenden und verschieben. */
@Composable
fun TilesPage(state: UiState, padding: PaddingValues) = Page(padding) {
    Heading(stringResource(R.string.car_tab_measure))
    TileList(R.string.car_tab_measure, state)
    Heading(stringResource(R.string.live))
    TileList(R.string.live, state)
    Soft(stringResource(R.string.tiles_hint), Modifier.padding(horizontal = 4.dp))
    if (listOf(R.string.car_tab_measure, R.string.live).any { page -> state.tilesOf(page) != Tile.entries.filter { it.page == page } }) LinkItem(stringResource(R.string.tiles_reset)) { Runs.tiles = Tile.entries }
}

/** Auswahl der Anzeige beim Messen. Oben auf der Seite läuft die Probe. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SignalPicker(state: UiState, onPick: (Signal) -> Unit) {
    Group {
        Signal.entries.forEachIndexed { i, signal ->
            SegmentedListItem(
                selected = signal == state.signal, onClick = { onPick(signal) },
                shapes = ListItemDefaults.segmentedShapes(i, Signal.entries.size), colors = listColors(),
                trailingContent = if (signal != state.signal) null else { { Icon(painterResource(R.drawable.check), null) } }
            ) { Text(stringResource(signal.title)) }
        }
    }
    Soft(stringResource(R.string.signal_hint), Modifier.padding(horizontal = 4.dp))
}

private val DEMOS = listOf(
    DemoKind.LAUNCH to R.string.demo_launch, DemoKind.QUARTER to R.string.demo_quarter, DemoKind.BACK to R.string.demo_back, DemoKind.ROLLING to R.string.demo_rolling,
    DemoKind.BRAKE to R.string.demo_brake, DemoKind.CURVES to R.string.demo_curves, DemoKind.POOR_GPS to R.string.demo_poor
)

/** Seite „Demo“: Fahrt und Geräte wählen. RaceBox und dragy schließen sich aus, der OBD-Adapter geht mit jedem GPS zusammen. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DemoPage(padding: PaddingValues, onStart: () -> Unit) = Page(padding) {
    var kind by remember { mutableStateOf(Runs.demoKind) }
    var gps by remember { mutableStateOf(Runs.demoGps) }
    var obd by remember { mutableStateOf(Runs.demoObd) }
    Heading(stringResource(R.string.demo_scene))
    Group {
        DEMOS.forEachIndexed { i, (each, name) ->
            SegmentedListItem(
                selected = each == kind, onClick = {
                    kind = each
                    Runs.demoKind = each
                },
                shapes = ListItemDefaults.segmentedShapes(i, DEMOS.size), colors = listColors(),
                trailingContent = if (each != kind) null else { { Icon(painterResource(R.drawable.check), null) } }
            ) { Text(stringResource(name)) }
        }
    }
    Heading("GPS")
    Choice(listOf(null, GpsKind.RACEBOX, GpsKind.DRAGY), gps, {
        gps = it
        Runs.demoGps = it
    }) { it?.label ?: stringResource(R.string.demo_inner) }
    Heading(stringResource(R.string.obd_data))
    SwitchItem(stringResource(R.string.device_obd), null, obd, 0, 1) {
        obd = it
        Runs.demoObd = it
    }
    Button(onStart, Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 56.dp)) { Text(stringResource(R.string.demo_play)) }
}
