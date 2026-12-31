package de.nullhundert.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Ob sich Geräte suchen lassen. */
enum class Bluetooth { ON, OFF, DENIED, MISSING }

/** Was ein Gerät gerade macht. */
@Composable
internal fun statusText(device: Device, status: LinkStatus) = when (status.state) {
    LinkState.OFF -> stringResource(R.string.device_off)
    LinkState.DENIED -> stringResource(R.string.device_denied)
    LinkState.SEARCH -> stringResource(R.string.device_search)
    LinkState.CAR -> stringResource(R.string.device_car)
    LinkState.STRANGE -> stringResource(R.string.device_strange)
    LinkState.ON -> if (device.kind == null) stringResource(R.string.device_on) else {
        if (status.fix) stringResource(if (status.force) R.string.device_satellites_force else R.string.device_satellites, status.satellites) else stringResource(R.string.device_no_fix)
    }
}

/** Abschnitt in den Einstellungen: je eine Zeile für externes GPS und OBD-Adapter, verbunden oder zum Verbinden. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DeviceSettings(state: UiState, actions: SettingsActions) {
    Heading(stringResource(R.string.devices))
    val adapter = state.devices.any { it.first.kind == null }
    val count = if (adapter) 4 else 3
    Group {
        listOf(true, false).forEachIndexed { i, gps ->
            val title = stringResource(if (gps) R.string.device_external else R.string.device_obd)
            val shapes = ListItemDefaults.segmentedShapes(i, count)
            val (device, status) = state.devices.find { (it.first.kind != null) == gps } ?: (null to null)
            if (device == null || status == null) {
                SegmentedListItem(
                    onClick = { actions.addDevice(gps) }, shapes = shapes, colors = listColors(),
                    supportingContent = {
                        Text(stringResource(if (gps) R.string.device_add_gps else R.string.device_add_obd), color = MaterialTheme.colorScheme.primary)
                    },
                    trailingContent = { Icon(painterResource(R.drawable.chevron_next), null) }
                ) { Text(title) }
            } else {
                val on = status.state == LinkState.ON
                val untaught = !gps && CarData.needsPedal
                SegmentedListItem(
                    onClick = { actions.openDevice(gps) }, shapes = shapes, colors = listColors(),
                    supportingContent = { Text(if (on && untaught) stringResource(R.string.device_untaught) else statusText(device, status)) },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (on) Box(Modifier.size(9.dp).background(if (untaught) AMBER else LIVE_GREEN, CircleShape))
                            Icon(painterResource(R.drawable.chevron_next), null)
                        }
                    }
                ) { Text("$title: ${device.name}") }
            }
        }
        if (adapter) SwitchItem(stringResource(R.string.obd_speed), stringResource(R.string.obd_speed_detail), state.obdSpeed, 2, count, actions.obdSpeed)
        OpenItem(stringResource(R.string.in_car), stringResource(R.string.in_car_detail), count - 1, count) { actions.configure("inCar") }
    }
}

/** Zeilen mit Name und Wert, dahinter auf Wunsch eine zum Antippen */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Infos(rows: List<Pair<String, String>>, action: Pair<String, () -> Unit>? = null) = Group {
    val count = rows.size + if (action != null) 1 else 0
    rows.forEachIndexed { i, (label, value) ->
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(i, count), colors = listColors(),
            trailingContent = { Text(value, Modifier.widthIn(max = 220.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.bodyLarge.digits()) }
        ) { Text(label) }
    }
    if (action != null) SegmentedListItem(
        onClick = action.second, shapes = ListItemDefaults.segmentedShapes(rows.size, count), colors = listColors(),
        trailingContent = { Icon(painterResource(R.drawable.chevron_next), null) }
    ) { Text(action.first, color = MaterialTheme.colorScheme.primary) }
}

private fun range(taught: Pair<Double, Double>) = "${Garage.decimal(taught.first, 1)} – ${Garage.decimal(taught.second, 1)} %"

/** Seite eines verbundenen Geräts. read() liefert den Sensor, onTeach öffnet das Anlernen des Gaspedals. */
@Composable
fun DevicePage(state: UiState, gps: Boolean, padding: PaddingValues, read: () -> Live?, onTeach: () -> Unit, onRemove: (Device) -> Unit) = Page(padding) {
    val (device, status) = state.devices.find { (it.first.kind != null) == gps } ?: return@Page
    val live = rememberLive(read)?.status
    val pace = rememberLive { if (gps) Radio.gpsRate else Radio.obdRate }
    val rate = if (status.state != LinkState.ON) null else if (gps) (live?.rate?.takeIf { live.source == device.kind } ?: pace)?.let(Takt::gps) else pace?.let(Takt::hz)
    Infos(
        listOfNotNull(
            stringResource(R.string.device_word) to device.name, stringResource(R.string.state_word) to statusText(device, status),
            rate?.let { stringResource(if (gps) R.string.gps_rate else R.string.obd_rate) to it }
        )
    )
    Soft(stringResource(if (gps) R.string.device_gps_hint else R.string.device_obd_hint), Modifier.padding(horizontal = 4.dp))
    if (!gps) {
        val taught = CarData.taughtNow
        val known = device.offers?.contains(ObdValue.PEDAL) != false
        Heading(stringResource(R.string.obd_pedal))
        val curve = stringResource(R.string.pedal_curve)
        if (known) Infos(listOf(curve to (taught?.let(::range) ?: stringResource(R.string.pedal_untaught))), stringResource(if (taught != null) R.string.pedal_again else R.string.pedal_start) to onTeach)
        else Infos(listOf(curve to stringResource(R.string.pedal_none)))
        Soft(stringResource(if (known) R.string.pedal_hint else R.string.pedal_none_hint), Modifier.padding(horizontal = 4.dp))
    }
    var asks by remember { mutableStateOf(false) }
    TextButton({ asks = true }) { Text(stringResource(R.string.device_drop), color = MaterialTheme.colorScheme.error) }
    if (asks) AlertDialog(
        { asks = false }, title = { Text(stringResource(R.string.device_drop_ask, device.name)) }, text = { Text(stringResource(R.string.device_drop_hint)) },
        confirmButton = { TextButton({ asks = false; onRemove(device) }) { Text(stringResource(R.string.device_drop_yes)) } },
        dismissButton = { TextButton({ asks = false }) { Text(stringResource(R.string.cancel)) } }
    )
}

/** Was die Seite vom Anlernen gerade zeigt */
private data class Lesson(val step: PedalTeacher.Step, val now: Double?, val top: Double?, val engine: Boolean, val range: Pair<Double, Double>?)

/** Seite zum Anlernen des Gaspedals, siehe PedalTeacher. Solange sie offen ist, fragt der Adapter nur Pedal und Drehzahl ab. */
@Composable
fun PedalPage(state: UiState, padding: PaddingValues, onClose: () -> Unit) = Page(padding) {
    val teacher = remember { PedalTeacher() }
    DisposableEffect(Unit) {
        Radio.teacher = teacher
        onDispose { Radio.teacher = null }
    }
    val (step, value, top, engine, range) = rememberLive { Lesson(teacher.step, teacher.now, teacher.top, teacher.engine, teacher.range) }
    LaunchedEffect(range) { if (range != null) CarData.saveTaught(range) }
    val connected = state.devices.any { it.first.kind == null && it.second.state == LinkState.ON }
    val now = value.takeIf { connected }
    val busy = state.phase != Phase.OFF
    val at = if (now == null || engine || busy) 0 else step.ordinal + 1
    val colors = MaterialTheme.colorScheme
    InfoCard {
        listOf(R.string.pedal_step_park, R.string.pedal_step_rest, R.string.pedal_step_press).forEachIndexed { i, text ->
            Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Box(Modifier.size(28.dp).background(if (i < at) LIVE_GREEN else if (i == at) colors.primary else colors.surfaceContainerHigh, CircleShape), Alignment.Center) {
                    if (i < at) Icon(painterResource(R.drawable.check), null, Modifier.size(18.dp), Color.White)
                    else Text("${i + 1}", color = if (i == at) colors.onPrimary else colors.onSurfaceVariant, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                }
                Text(stringResource(text), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
    InfoCard {
        val hint = when {
            busy -> R.string.pedal_busy
            !connected -> R.string.pedal_connect
            engine -> R.string.pedal_engine
            now == null -> R.string.pedal_wait
            step == PedalTeacher.Step.REST -> R.string.pedal_rest
            step == PedalTeacher.Step.PRESS -> R.string.pedal_press
            else -> R.string.pedal_done
        }
        Text(
            stringResource(hint), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, if (busy || engine || !connected) zoneColor(Zone.IN) else if (step == PedalTeacher.Step.DONE) goodColor else colors.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Row(Modifier.padding(vertical = 6.dp)) {
            Text(now?.let { Garage.decimal(it, 1) } ?: "–", Modifier.alignByBaseline(), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.displayMedium.digits())
            Text(" %", Modifier.alignByBaseline(), colors.onSurfaceVariant, style = MaterialTheme.typography.titleLarge)
        }
        Box(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(colors.surfaceContainerHigh)) {
            fun share(v: Double?) = ((v ?: 0.0) / 100).coerceIn(0.0, 1.0).toFloat()
            Box(Modifier.fillMaxWidth(share(top)).height(12.dp).background(colors.primary.copy(alpha = 0.3f)))
            Box(Modifier.fillMaxWidth(share(now)).height(12.dp).background(colors.primary))
        }
        Soft(stringResource(R.string.pedal_value), Modifier.padding(top = 8.dp))
    }
    if (range != null) {
        Infos(listOf(stringResource(R.string.pedal_low) to "${Garage.decimal(range.first, 1)} %", stringResource(R.string.pedal_high) to "${Garage.decimal(range.second, 1)} %"))
        Soft(stringResource(R.string.pedal_saved), Modifier.padding(horizontal = 4.dp))
        Button(onClose, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.pedal_close)) }
        TextButton({ teacher.restart() }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.pedal_repeat)) }
    }
}

/** Seite zum Suchen und Verbinden, gps = true für externes GPS, sonst OBD-Adapter. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SearchPage(state: UiState, gps: Boolean, padding: PaddingValues, onAllow: () -> Unit, onPick: (Found) -> Unit) = Page(padding) {
    var all by rememberSaveable { mutableStateOf(false) }
    when (state.bluetooth) {
        Bluetooth.MISSING -> InfoCard { Text(stringResource(R.string.bluetooth_missing)) }
        Bluetooth.OFF -> InfoCard { Text(stringResource(R.string.bluetooth_off)) }
        Bluetooth.DENIED -> InfoCard {
            Text(stringResource(R.string.bluetooth_denied))
            TextButton(onAllow) { Text(stringResource(R.string.bluetooth_allow)) }
        }
        Bluetooth.ON -> {
            InfoCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LoadingIndicator()
                    Text(stringResource(if (all) R.string.search_all else if (gps) R.string.search_gps else R.string.search_obd), Modifier.weight(1f))
                }
            }
            val saved = state.devices.map { it.first.address }
            val list = state.found.filter { (if (all) !it.known else it.known && (it.kind != null) == gps) && it.address !in saved }
            if (list.isNotEmpty()) Group {
                list.forEachIndexed { i, found ->
                    SegmentedListItem(
                        onClick = { onPick(found) }, shapes = ListItemDefaults.segmentedShapes(i, list.size), colors = listColors(),
                        supportingContent = found.kind?.let { { Text(it.label) } },
                        trailingContent = {
                            Text(
                                stringResource(R.string.device_connect), color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    ) { Text(found.name) }
                }
            }
            if (!all && !gps) LinkItem(stringResource(R.string.search_missing)) { all = true }
        }
    }
    Soft(stringResource(if (gps) R.string.search_info_gps else R.string.search_info_obd), Modifier.padding(horizontal = 4.dp))
    Soft(stringResource(if (gps) R.string.search_hint_gps else R.string.search_hint_obd), Modifier.padding(horizontal = 4.dp))
}
