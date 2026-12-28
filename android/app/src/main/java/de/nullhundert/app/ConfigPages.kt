package de.nullhundert.app

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// Was auf „Messen“ und „Live“ zu sehen ist, gleich wie konfiguration.js in der iPhone-App

/** Fahrwerte vom Handy oder dem GPS-Gerät, die sich zeigen oder ausblenden lassen. */
enum class Force(@param:StringRes val title: Int) {
    SPEED(R.string.speed), GAS(R.string.acceleration), BRAKE(R.string.deceleration), SIDE(R.string.lateral)
}

/** Kacheln, die sich ausblenden lassen. Die oberste jeder Seite bleibt immer. */
enum class Tile(@param:StringRes val title: Int, @param:StringRes val page: Int) {
    LIVE(R.string.live_values, R.string.car_tab_measure), LAST(R.string.last_run_tile, R.string.car_tab_measure), BEST(R.string.best_values, R.string.car_tab_measure),
    VALUES(R.string.values, R.string.live)
}

/** Kachel, die nach langem Druck das Ausblenden anbietet. onValues öffnet die Auswahl der Messwerte. */
@Composable
fun Hideable(tile: Tile, state: UiState, onValues: (() -> Unit)? = null, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    if (tile in state.hidden) return
    var open by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val hide = stringResource(R.string.tile_hide)
    val hint = stringResource(R.string.tile_hidden)
    val press = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        open = true
    }
    val touch = if (onClick != null) {
        Modifier.clip(CardShape).combinedClickable(onLongClickLabel = hide, onLongClick = press, onClick = onClick)
    } else {
        Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { press() }) }.semantics {
            onLongClick(hide) {
                press()
                true
            }
        }
    }
    Box {
        Box(touch) { content() }
        Box(Modifier.align(Alignment.Center)) {
            DropdownMenu(open, { open = false }) {
                if (onValues != null) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.values_choose)) }, onClick = {
                        open = false
                        onValues()
                    })
                }
                DropdownMenuItem(text = { Text(hide) }, onClick = {
                    open = false
                    Runs.hidden += tile
                    Toast.makeText(context, hint, Toast.LENGTH_LONG).show()
                })
            }
        }
    }
}

/** Abschnitt in den Einstellungen. onOpen bekommt "values", "tiles" oder "signal". */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ConfigSettings(state: UiState, onOpen: (String) -> Unit) {
    Heading(stringResource(R.string.configuration))
    val none = stringResource(R.string.none)
    val values = Force.entries.filter { it in state.forces }.map { it.title } + state.obdValues.map { it.title }
    val hidden = Tile.entries.filter { it in state.hidden }.map { stringResource(it.title) }
    val rows = listOf(
        Triple("values", R.string.values, values.map { stringResource(it) }.joinToString().ifEmpty { none }),
        Triple("tiles", R.string.tiles, if (hidden.isEmpty()) stringResource(R.string.tiles_all) else stringResource(R.string.tiles_some, hidden.joinToString())),
        Triple("signal", R.string.signal_heading, stringResource(state.signal.title))
    )
    Group {
        rows.forEachIndexed { i, (key, name, detail) ->
            SegmentedListItem(
                onClick = { onOpen(key) }, shapes = ListItemDefaults.segmentedShapes(i, rows.size), colors = listColors(),
                supportingContent = { Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingContent = { Icon(painterResource(R.drawable.chevron_next), null) }
            ) { Text(stringResource(name)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CheckItem(text: String, detail: String?, on: Boolean, index: Int, count: Int, enabled: Boolean = true, onChange: (Boolean) -> Unit) = SegmentedListItem(
    checked = on, onCheckedChange = onChange, enabled = enabled, shapes = ListItemDefaults.segmentedShapes(index, count), colors = listColors(),
    supportingContent = detail?.let { { Text(it) } },
    trailingContent = if (on) { { Icon(painterResource(R.drawable.check), null) } } else null
) { Text(text) }

/** Seite mit allen Messwerten. Kennt die App das Auto schon, stehen nur die Fahrzeugdaten da, die es liefert. */
@Composable
fun ValuesPage(state: UiState, padding: PaddingValues) = Page(padding) {
    Heading(stringResource(R.string.driving_values))
    Group {
        Force.entries.forEachIndexed { i, force ->
            CheckItem(stringResource(force.title), null, force in state.forces, i, Force.entries.size) {
                Runs.forces = if (it) state.forces + force else state.forces - force
            }
        }
    }
    Soft(stringResource(R.string.driving_hint), Modifier.padding(horizontal = 4.dp))

    Heading(stringResource(R.string.obd_data))
    val adapter = state.devices.find { it.first.kind == null }?.first
    val offers = adapter?.offers
    val keys = ObdValue.entries.filter { offers == null || it in offers }
    val chosen = state.obdValues.filter { it in keys }
    Group {
        keys.forEachIndexed { i, key ->
            val on = key in chosen
            CheckItem(stringResource(key.title), key.unit, on, i, keys.size, on || chosen.size < ObdValue.MOST) {
                Runs.obdValues = if (it) chosen + key else chosen - key
            }
        }
    }
    val hints = listOfNotNull(
        if (adapter == null) stringResource(R.string.obd_later) else null, stringResource(R.string.obd_most, ObdValue.MOST),
        stringResource(if (offers != null) R.string.obd_offers else R.string.obd_unknown)
    )
    Soft(hints.joinToString(" "), Modifier.padding(horizontal = 4.dp))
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

/** Seite mit den Anzeigen beim Messen. Oben läuft die Probe. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SignalPage(state: UiState, padding: PaddingValues, onPick: (Signal) -> Unit) = Page(padding) {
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
