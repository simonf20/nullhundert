package de.nullhundert.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
    Group {
        listOf(true, false).forEachIndexed { i, gps ->
            val title = stringResource(if (gps) R.string.device_external else R.string.device_obd)
            val shapes = ListItemDefaults.segmentedShapes(i, 3)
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
                SegmentedListItem(
                    shapes = shapes, colors = listColors(), supportingContent = { Text(statusText(device, status)) },
                    leadingContent = if (status.state != LinkState.ON) null else {
                        { Icon(painterResource(R.drawable.check), null, tint = goodColor) }
                    },
                    trailingContent = {
                        IconButton({ actions.removeDevice(device) }) {
                            Icon(painterResource(R.drawable.close), stringResource(R.string.device_remove, device.name))
                        }
                    }
                ) { Text("$title: ${device.name}") }
            }
        }
        OpenItem(stringResource(R.string.in_car), stringResource(R.string.in_car_detail), 2, 3) { actions.configure("inCar") }
    }
    if (state.devices.any { it.first.kind == null }) {
        SwitchItem(stringResource(R.string.obd_speed), stringResource(R.string.obd_speed_detail), state.obdSpeed, 0, 1, actions.obdSpeed)
    }
    if (state.devices.any { it.first.kind == null && it.first.offers?.contains(ObdValue.PEDAL) == true } && !CarData.knowsPedal) Soft(stringResource(R.string.pedal_teach), Modifier.padding(horizontal = 4.dp))
    Soft(stringResource(R.string.devices_hint), Modifier.padding(horizontal = 4.dp))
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
