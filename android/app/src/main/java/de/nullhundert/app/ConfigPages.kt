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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

// Was auf „Messen“ und „Live“ zu sehen ist, gleich wie konfiguration.js in der iPhone-App

/** Fahrwerte vom Handy oder dem GPS-Gerät, die sich zeigen oder ausblenden lassen. */
enum class Force(@param:StringRes val title: Int) {
    SPEED(R.string.speed), GAS(R.string.acceleration), BRAKE(R.string.deceleration), SIDE(R.string.lateral)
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
fun valueNames(forces: Set<Force>, keys: List<ObdValue>): String {
    val none = stringResource(R.string.none)
    return (Force.entries.filter { it in forces }.map { it.title } + keys.map { it.title }).map { stringResource(it) }.joinToString().ifEmpty { none }
}

/** Zeilen für die Einstellungen: Seite, Name und was gerade gilt */
@Composable
fun configRows(state: UiState): List<Triple<String, Int, String>> {
    val hidden = Tile.entries.filter { it in state.hidden }.map { stringResource(it.title) }.distinct()
    return listOf(
        Triple("values", R.string.values, valueNames(state.seenForces, state.obdValues)),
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

/** Zwei Listen zum Anhaken: Fahrdynamik und Fahrzeugdaten. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ValueLists(
    forces: Set<Force>, keys: List<ObdValue>, chosen: List<ObdValue>, onForces: (Set<Force>) -> Unit, onKeys: (List<ObdValue>) -> Unit, hint: @Composable () -> Unit = {}
) {
    Heading(stringResource(R.string.dynamics))
    Group {
        Force.entries.forEachIndexed { i, force ->
            CheckItem(stringResource(force.title), null, force in forces, i, Force.entries.size) { onForces(if (it) forces + force else forces - force) }
        }
    }
    Heading(stringResource(R.string.obd_data))
    hint()
    Group {
        val all = chosen.containsAll(keys)
        SegmentedListItem(
            onClick = { onKeys(if (all) emptyList() else keys) }, shapes = ListItemDefaults.segmentedShapes(0, keys.size + 1), colors = listColors()
        ) { Text(stringResource(if (all) R.string.select_none else R.string.select_all), color = MaterialTheme.colorScheme.primary) }
        keys.forEachIndexed { i, key ->
            CheckItem(stringResource(key.title), key.unit, key in chosen, i + 1, keys.size + 1) { onKeys(if (it) chosen + key else chosen - key) }
        }
    }
}

/** „Messung – Messwerte“: was der Adapter abfragt und was auf „Messen“ und „Live“ steht. Kennt die App das Auto schon, stehen nur die Fahrzeugdaten da, die es liefert. */
@Composable
fun MeasuredPage(state: UiState, padding: PaddingValues) = Page(padding) {
    Soft(stringResource(R.string.measured_hint), Modifier.padding(horizontal = 4.dp))
    val adapter = state.devices.find { it.first.kind == null }?.first
    val keys = ObdValue.fitting(adapter, state.car)
    ValueLists(state.forces, keys, state.measured.filter { it in keys }, { Runs.forces = it }, { Runs.measured = it }) {
        SwitchItem(stringResource(R.string.record_all), stringResource(if (state.recordAll) R.string.record_all_on else R.string.record_all_off), state.recordAll, 0, 1) { Runs.recordAll = it }
    }
    val hints = listOfNotNull(
        if (adapter == null) stringResource(R.string.obd_later) else null,
        stringResource(R.string.obd_most, keys.filter { it.pace == Pace.FAST && it != ObdValue.POWER && it != ObdValue.GEAR }.map { stringResource(it.title) }.joinToString()),
        stringResource(if (adapter?.offers != null) R.string.obd_offers else R.string.obd_unknown)
    )
    Soft(hints.joinToString(" "), Modifier.padding(horizontal = 4.dp))
}

/** „Anzeige – Messwerte“: was nach der Fahrt zu sehen ist. */
@Composable
fun ValuesPage(state: UiState, padding: PaddingValues) = Page(padding) {
    Soft(stringResource(R.string.seen_hint), Modifier.padding(horizontal = 4.dp))
    ValueLists(state.seenForces, ObdValue.entries, state.obdValues, { Runs.seenForces = it }, { Runs.obdValues = it })
}

private val ROW = 60.dp // Höhe einer Zeile zum Verschieben

/** Die Kacheln einer Seite zum Ausblenden und Verschieben am Griff rechts. */
@Composable
private fun TileList(page: Int, state: UiState) {
    val saved = state.tilesOf(page)
    var order by remember(saved) { mutableStateOf(saved) }
    var dragged by remember { mutableStateOf<Tile?>(null) }
    var top by remember { mutableFloatStateOf(0f) }
    val row = with(LocalDensity.current) { ROW.toPx() }
    val colors = MaterialTheme.colorScheme
    val up = stringResource(R.string.move_up)
    val down = stringResource(R.string.move_down)
    fun move(tile: Tile, place: Int) {
        order = order.toMutableList().apply {
            remove(tile)
            add(place, tile)
        }
    }
    fun drop() {
        dragged = null
        Runs.tiles = order + Runs.tiles.filter { it.page != page }
    }
    Box(Modifier.fillMaxWidth().height(ROW * saved.size).clip(CardShape).background(colors.surfaceBright)) {
        // Immer in derselben Folge gezeichnet, sonst bricht das Ziehen ab
        for (tile in Tile.entries.filter { it.page == page }) key(tile) {
            val index = order.indexOf(tile)
            val place by animateFloatAsState(index * row, label = "tile")
            val held = dragged == tile
            val name = stringResource(tile.title)
            val on = tile !in state.hidden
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
                Switch(on, { Runs.hidden = if (it) state.hidden - tile else state.hidden + tile }, Modifier.semantics { contentDescription = name })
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
    }) { it?.label ?: stringResource(R.string.inner_sensor) }
    Heading(stringResource(R.string.obd_data))
    SwitchItem(stringResource(R.string.device_obd), null, obd, 0, 1) {
        obd = it
        Runs.demoObd = it
    }
    Button(onStart, Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 56.dp)) { Text(stringResource(R.string.demo_play)) }
}
