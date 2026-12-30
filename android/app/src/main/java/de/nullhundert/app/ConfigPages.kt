package de.nullhundert.app

import androidx.compose.material3.MaterialTheme
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// Was auf „Messen“ und „Live“ zu sehen ist, gleich wie konfiguration.js in der iPhone-App

/** Fahrwerte vom Handy oder dem GPS-Gerät, die sich zeigen oder ausblenden lassen. */
enum class Force(@param:StringRes val title: Int) {
    SPEED(R.string.speed), GAS(R.string.acceleration), BRAKE(R.string.deceleration), SIDE(R.string.lateral)
}

/** Kacheln, die sich ausblenden lassen. Die oberste jeder Seite bleibt immer. */
enum class Tile(@param:StringRes val title: Int, @param:StringRes val page: Int) {
    SOURCES(R.string.sources_tile, R.string.measure_and_live), LIVE(R.string.live_values, R.string.car_tab_measure), CIRCLE(R.string.g_circle, R.string.car_tab_measure), LAST(R.string.last_run_tile, R.string.car_tab_measure), BEST(R.string.best_values, R.string.car_tab_measure),
    VALUES(R.string.values, R.string.live)
}

/** Namen der gewählten Werte in einer Zeile */
@Composable
fun valueNames(forces: Set<Force>, keys: List<ObdValue>): String {
    val none = stringResource(R.string.none)
    return (Force.entries.filter { it in forces }.map { it.title } + keys.map { it.title }).map { stringResource(it) }.joinToString().ifEmpty { none }
}

/** Zeilen für die Einstellungen: Seite, Name und was gerade gilt */
@Composable
fun configRows(state: UiState): List<Triple<String, Int, String>> {
    val hidden = Tile.entries.filter { it in state.hidden }.map { stringResource(it.title) }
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

/** Seite zum Ein- und Ausblenden der Kacheln. */
@Composable
fun TilesPage(state: UiState, padding: PaddingValues) = Page(padding) {
    for ((page, tiles) in Tile.entries.groupBy { it.page }) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Heading(stringResource(page))
            Group {
                tiles.forEachIndexed { i, tile ->
                    SwitchItem(stringResource(tile.title), null, tile !in state.hidden, i, tiles.size) {
                        Runs.hidden = if (it) state.hidden - tile else state.hidden + tile
                    }
                }
            }
        }
    }
    Soft(stringResource(R.string.tiles_hint), Modifier.padding(horizontal = 4.dp))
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
