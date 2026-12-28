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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Ob sich Geräte suchen lassen. */
enum class Bluetooth { ON, OFF, DENIED, MISSING }

/** Was ein Gerät gerade macht. */
@Composable
private fun statusText(device: Device, status: LinkStatus) = when (status.state) {
    LinkState.OFF -> stringResource(R.string.device_off)
    LinkState.DENIED -> stringResource(R.string.device_denied)
    LinkState.SEARCH -> stringResource(R.string.device_search)
    LinkState.CAR -> stringResource(R.string.device_car)
    LinkState.STRANGE -> stringResource(R.string.device_strange)
    LinkState.ON -> if (device.kind == null) stringResource(R.string.device_on) else {
        if (status.fix) stringResource(R.string.device_satellites, status.satellites) else stringResource(R.string.device_no_fix)
    }
}

/** Abschnitt in den Einstellungen: GPS-Gerät, OBD-Adapter und welche Fahrzeugdaten zu sehen sind. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DeviceSettings(state: UiState, actions: SettingsActions) {
    Heading(stringResource(R.string.devices))
    val list = state.devices
    val count = list.size + (if (list.size < 2) 1 else 0) + 1
    Group {
        list.forEachIndexed { i, (device, status) ->
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(i, count), colors = listColors(),
                supportingContent = { Text(statusText(device, status)) },
                leadingContent = if (status.state != LinkState.ON) null else {
                    { Icon(painterResource(R.drawable.check), null, tint = goodColor) }
                },
                trailingContent = {
                    IconButton({ actions.removeDevice(device) }) {
                        Icon(painterResource(R.drawable.close), stringResource(R.string.device_remove, device.name))
                    }
                }
            ) { Text(device.name) }
        }
        if (list.size < 2) {
            SegmentedListItem(
                onClick = actions.addDevice, shapes = ListItemDefaults.segmentedShapes(list.size, count), colors = listColors(),
                leadingContent = { Icon(painterResource(R.drawable.add), null) }
            ) { Text(stringResource(if (list.isEmpty()) R.string.device_add else R.string.device_add_more)) }
        }
        SegmentedListItem(
            onClick = actions.chooseValues, shapes = ListItemDefaults.segmentedShapes(count - 1, count), colors = listColors(),
            supportingContent = {
                val names = state.obdValues.map { stringResource(it.title) }.joinToString().ifEmpty { stringResource(R.string.none) }
                Text(names, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            trailingContent = { Icon(painterResource(R.drawable.chevron_next), null) }
        ) { Text(stringResource(R.string.obd_choose)) }
    }
    Soft(stringResource(R.string.devices_hint), Modifier.padding(horizontal = 4.dp))
}

/** Seite zum Suchen und Verbinden. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SearchPage(state: UiState, padding: PaddingValues, onAllow: () -> Unit, onPick: (Found) -> Unit) = Page(padding) {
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
                    Text(stringResource(if (all) R.string.search_all else R.string.search_running), Modifier.weight(1f))
                }
            }
            val saved = state.devices.map { it.first.address }
            val list = state.found.filter { it.known != all && it.address !in saved }
            if (list.isNotEmpty()) Group {
                list.forEachIndexed { i, found ->
                    SegmentedListItem(
                        onClick = { onPick(found) }, shapes = ListItemDefaults.segmentedShapes(i, list.size), colors = listColors(),
                        supportingContent = if (all) null else {
                            { Text(found.kind?.let { stringResource(R.string.device_gps, it.label) } ?: stringResource(R.string.device_obd)) }
                        },
                        trailingContent = {
                            Text(
                                stringResource(R.string.device_connect), color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    ) { Text(found.name) }
                }
            }
            if (!all) LinkItem(stringResource(R.string.search_missing)) { all = true }
            Soft(stringResource(R.string.search_hint), Modifier.padding(horizontal = 4.dp))
        }
    }
}

/** Seite mit den Fahrzeugdaten. Kennt die App das Auto schon, stehen nur die Werte da, die es liefert. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ValuesPage(state: UiState, padding: PaddingValues, onChange: (List<ObdValue>) -> Unit) = Page(padding) {
    val offers = state.devices.find { it.first.kind == null }?.first?.offers
    val keys = ObdValue.entries.filter { offers == null || it in offers }
    val chosen = state.obdValues.filter { it in keys }
    Group {
        keys.forEachIndexed { i, key ->
            val on = key in chosen
            SegmentedListItem(
                checked = on, onCheckedChange = { onChange(if (it) chosen + key else chosen - key) },
                enabled = on || chosen.size < ObdValue.MOST,
                shapes = ListItemDefaults.segmentedShapes(i, keys.size), colors = listColors(),
                supportingContent = { Text(key.unit) },
                trailingContent = if (on) { { Icon(painterResource(R.drawable.check), null) } } else null
            ) { Text(stringResource(key.title)) }
        }
    }
    val hint = stringResource(if (offers != null) R.string.obd_offers else R.string.obd_unknown)
    Soft("${stringResource(R.string.obd_most, ObdValue.MOST)} $hint", Modifier.padding(horizontal = 4.dp))
}
