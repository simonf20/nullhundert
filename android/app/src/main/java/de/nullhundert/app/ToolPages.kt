package de.nullhundert.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs
import kotlinx.coroutines.launch

// Werkzeuge unter „Analyse“, dazu Startkarten und Neuerungen, gleich wie werkzeugseite.js, willkommen.js und neues.js in der iPhone-App

private val TOOLS = listOf(
    Triple("level", R.string.level_time, R.string.level_detail), Triple("power", R.string.tool_power, R.string.tool_power_detail),
    Triple("codes", R.string.check_codes, R.string.tool_codes_detail)
)

/** Liste der Werkzeuge. onOpen bekommt "level", "power" oder "codes". */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ToolList(onOpen: (String) -> Unit) = Group {
    TOOLS.forEachIndexed { i, (key, name, detail) ->
        SegmentedListItem(
            onClick = { onOpen(key) }, shapes = ListItemDefaults.segmentedShapes(i, TOOLS.size), colors = listColors(),
            supportingContent = { Text(stringResource(detail)) }, trailingContent = { Icon(painterResource(R.drawable.chevron_next), null) }
        ) { Text(stringResource(name), fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun Hint(text: String) = Soft(text, Modifier.padding(horizontal = 4.dp))

/** Zeile mit Auswahlmenü. items bekommt eine Funktion zum Schließen. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Pick(label: String, value: String, items: @Composable (() -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        SegmentedListItem(
            onClick = { open = true }, shapes = ListItemDefaults.segmentedShapes(0, 1), colors = listColors(),
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(value, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyLarge.digits())
                    Icon(painterResource(R.drawable.chevron_down), null)
                }
            }
        ) { Text(label) }
        DropdownMenu(open, { open = false }) { items { open = false } }
    }
}

/** Auswahl des Abschnitts, nur Beschleunigungen. */
@Composable
private fun splitPick(state: UiState): Split? {
    val rising = state.splits.filter { !it.brakes && !it.isWay }
    var key by rememberSaveable { mutableStateOf("") }
    val split = rising.find { it.key == key } ?: rising.find { it == Split(0, 100) } ?: rising.firstOrNull()
    if (split == null) Hint(stringResource(R.string.no_rising)) else Pick(stringResource(R.string.one_range), split.title) { close ->
        for (each in rising) DropdownMenuItem(
            text = { Text(each.title) }, onClick = {
                key = each.key
                close()
            },
            trailingIcon = if (each == split) { { Icon(painterResource(R.drawable.check), null) } } else null
        )
    }
    return split
}

@Composable
private fun ResultCard(title: String, value: String, unit: String, detail: String?, onClick: (() -> Unit)? = null) = InfoCard((if (onClick == null) Modifier else Modifier.clip(CardShape).clickable(onClick = onClick)).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    Row {
        Text(value, Modifier.alignByBaseline(), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.displayMedium.digits())
        Text(" $unit", Modifier.alignByBaseline(), style = MaterialTheme.typography.titleLarge)
    }
    if (detail != null) Text(detail, style = MaterialTheme.typography.bodyLarge)
}

/** Korrigierte Zeit aus gemessener Zeit und Steigung. */
@Composable
fun LevelPage(state: UiState, padding: PaddingValues) = Page(padding, form = true) {
    var time by rememberSaveable { mutableStateOf("") }
    var slope by rememberSaveable { mutableStateOf("") }
    var down by rememberSaveable { mutableStateOf(false) }
    val split = splitPick(state)
    Halves { half ->
        Field(R.string.level_input, time, half, "s", placeholder = Garage.decimal(4.5, 1)) { time = it }
        Field(if (down) R.string.slope_down else R.string.slope, slope, half, "%", placeholder = Garage.decimal(1.5, 1)) { slope = it }
    }
    Choice(listOf(false, true), down, { down = it }) { stringResource(if (it) R.string.way_down else R.string.way_up) }
    val seconds = Garage.parse(time)?.takeIf { it in 0.5..200.0 }
    val percent = Garage.parse(slope)?.takeIf { it in 0.0..30.0 }
    if (split != null && seconds != null && percent != null) {
        val level = Tools.level(split, seconds, (if (down) -percent else percent) / 100)
        if (level == null) Hint(stringResource(R.string.level_wrong)) else {
            val off = level - seconds
            val amount = SavedRun.seconds(abs(off))
            ResultCard(
                stringResource(R.string.level_title), SavedRun.seconds(level), "s",
                if (abs(off) < 0.005) stringResource(R.string.level_same) else stringResource(if (off < 0) R.string.level_faster else R.string.level_slower, amount)
            )
        }
    }
    Hint(stringResource(R.string.level_hint))
}

/** Leistung aus einem gespeicherten Lauf oder einer eingetippten Zeit. */
@Composable
fun PowerPage(state: UiState, padding: PaddingValues, onLoad: (SavedRun) -> Unit) = Page(padding, form = true) {
    val runs = state.own.map { it.about(Runs.rangeFocus) }.filter { !it.headline.brakes && !it.headline.isWay }.take(20)
    val car = state.car
    var typed by rememberSaveable { mutableStateOf(runs.isEmpty()) }
    var chosen by rememberSaveable { mutableStateOf(0L) }
    Choice(listOf(false, true), typed, { typed = it }) { stringResource(if (it) R.string.from_time else R.string.from_run) }
    if (!typed) {
        val run = runs.find { it.time == chosen } ?: runs.firstOrNull()
        if (run == null) {
            InfoCard { Soft(stringResource(R.string.from_run_empty)) }
            return@Page
        }
        Pick(run.date(), "${run.headline.label}, ${run.headlineValue} ${run.headlineUnit}") { close ->
            for (each in runs) RunItem(each, each.time == run.time) {
                chosen = each.time
                close()
            }
        }
        PowerEstimate.of(run, state.runs)?.let { PowerCard(it) { onLoad(run) } }
        return@Page
    }
    var time by rememberSaveable { mutableStateOf("") }
    var weight by rememberSaveable(car?.id) { mutableStateOf(car?.current?.kg?.let { Garage.decimal(it, 0) }.orEmpty()) }
    var drive by rememberSaveable(car?.id) { mutableStateOf(car?.drive) }
    val split = splitPick(state)
    Halves { half ->
        Field(R.string.level_input, time, half, "s", placeholder = Garage.decimal(4.5, 1)) { time = it }
        Field(R.string.weight_driver, weight, half, "kg", placeholder = "1500") { weight = it }
    }
    val drives = Garage.DRIVES.toMap()
    Choice<String?>(Garage.DRIVES.map { it.first }, drive, { drive = if (it == drive) null else it }) { stringResource(drives.getValue(it.orEmpty())) }
    val seconds = Garage.parse(time)?.takeIf { it in 0.5..200.0 }
    val kg = Garage.parse(weight)?.takeIf { it in 100.0..10_000.0 }
    if (split != null && seconds != null && kg != null) {
        val power = remember(split, seconds, kg, drive) { Tools.power(split, seconds, kg, drive, car?.fuel == "E") }
        if (power == null) Hint(stringResource(R.string.from_time_wrong)) else {
            ResultCard(
                stringResource(R.string.power_estimated), "${rounded(power.kw)}", Units.powerName,
                "${rounded(power.low)}–${rounded(power.high)} ${Units.powerName}", Units::turnPower
            )
        }
    }
    if (split != null && split.from < 80) Hint(stringResource(R.string.from_time_grip))
    Hint(stringResource(R.string.from_time_hint))
}

private val EXAMPLE = Codes(listOf("P0299"), listOf("P0171"), emptyList())

private fun moment(time: Long) = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Language.locale).format(Date(time))

/** Fehlerspeicher des OBD-Adapters auslesen und löschen. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CodesPage(state: UiState, padding: PaddingValues, onConnect: () -> Unit) = Page(padding) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var example by remember { mutableStateOf<Codes?>(null) }
    var asking by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Int?>(null) }
    val (device, status) = state.devices.find { it.first.kind == null } ?: (null to null)
    val shown = example ?: device?.codes?.let { Codes(it, device.pending, device.permanent) }
    if (device == null && example == null) {
        InfoCard { Text(stringResource(R.string.codes_intro)) }
        LinkItem(stringResource(R.string.motor_connect), onConnect)
        LinkItem(stringResource(R.string.codes_example)) { example = EXAMPLE }
        return@Page
    }
    val connected = status?.state == LinkState.ON
    val off = state.phase == Phase.OFF
    val open = shown?.run { stored + pending }.orEmpty().distinct()
    val clean = shown != null && open.isEmpty() && shown.permanent.isEmpty()
    InfoCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (busy) LoadingIndicator() else if (clean) Icon(painterResource(R.drawable.check), null, tint = goodColor)
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        busy -> stringResource(R.string.codes_busy)
                        shown == null -> stringResource(R.string.codes_unread)
                        clean -> stringResource(R.string.codes_none)
                        open.size == 1 -> stringResource(R.string.codes_one)
                        else -> stringResource(R.string.codes_count, open.size)
                    },
                    style = MaterialTheme.typography.titleMedium
                )
                val since = device?.codesAt?.let { stringResource(R.string.codes_read_at, moment(it)) }
                Soft(
                    if (example != null || device == null || status == null) stringResource(R.string.codes_sample)
                    else listOfNotNull(if (connected) null else statusText(device, status), since).joinToString(" · ").ifEmpty { statusText(device, status) }
                )
            }
        }
    }
    if (shown != null) {
        CodeGroup(R.string.codes_stored, shown.stored)
        CodeGroup(R.string.codes_pending, shown.pending)
        CodeGroup(R.string.codes_permanent, shown.permanent)
    }
    if (!busy && example == null && connected && off) LinkItem(stringResource(R.string.codes_read)) {
        busy = true
        scope.launch {
            val found = Radio.readCodes()
            busy = false
            if (found != null) Runs.saveCodes(found) else problem = R.string.codes_silent
        }
    }
    if (!busy && open.isNotEmpty() && (example != null || connected && off)) LinkItem(stringResource(R.string.codes_clear)) { asking = true }
    if (example != null) LinkItem(stringResource(R.string.codes_example_end)) { example = null }
    if (connected && !off) Hint(stringResource(R.string.codes_measuring))
    if (example == null) device?.cleared?.let { Hint(stringResource(R.string.codes_cleared, moment(it.time), it.codes.joinToString())) }
    if (shown?.permanent.orEmpty().isNotEmpty()) Hint(stringResource(R.string.codes_permanent_hint))
    Hint(stringResource(R.string.codes_hint))

    if (asking) AlertDialog(
        onDismissRequest = { asking = false }, title = { Text(stringResource(R.string.codes_clear_question)) }, text = { Text(stringResource(R.string.codes_clear_text)) },
        confirmButton = {
            TextButton({
                asking = false
                if (example != null) example = Codes(emptyList(), emptyList(), emptyList()) else {
                    busy = true
                    scope.launch {
                        val answer = Radio.clearCodes()
                        busy = false
                        if (answer.state == ClearState.OK) Runs.saveCodes(answer.codes ?: Codes(emptyList(), emptyList(), emptyList()), Cleared(System.currentTimeMillis(), open))
                        else problem = when (answer.state) {
                            ClearState.RUNNING -> R.string.codes_running
                            ClearState.REFUSED -> R.string.codes_refused
                            else -> R.string.codes_silent
                        }
                    }
                }
            }) { Text(stringResource(R.string.codes_clear_yes)) }
        },
        dismissButton = { TextButton({ asking = false }) { Text(stringResource(R.string.cancel)) } }
    )
    problem?.let { text ->
        AlertDialog(
            onDismissRequest = { problem = null }, title = { Text(stringResource(R.string.codes_failed)) }, text = { Text(stringResource(text)) },
            confirmButton = { TextButton({ problem = null }) { Text(stringResource(R.string.ok)) } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CodeGroup(title: Int, codes: List<String>) {
    if (codes.isEmpty()) return
    val context = LocalContext.current
    Heading(stringResource(title))
    Group {
        codes.forEachIndexed { i, code ->
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(i, codes.size), colors = listColors(),
                leadingContent = { Text(code, Modifier.width(64.dp), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge.digits()) }
            ) { Text(codeMeaning(context, code)) }
        }
    }
}

/** Neuerungen der letzten Versionen. */
@Composable
fun NewsPage(version: String, padding: PaddingValues) = Page(padding) {
    listOf(version to R.array.news_1_28, "1.27" to R.array.news_1_27, "1.26" to R.array.news_1_26, "1.25" to R.array.news_1_25, "1.24" to R.array.news_1_24, "1.23" to R.array.news_1_23, "1.22" to R.array.news_1_22, "1.21" to R.array.news_1_21, "1.20" to R.array.news_1_20, "1.19" to R.array.news_1_19, "1.18" to R.array.news_1_18, "1.17" to R.array.news_1_17, "1.16" to R.array.news_1_16, "1.15" to R.array.news_1_15, "1.14" to R.array.news_1_14, "1.13" to R.array.news_1_13, "1.12" to R.array.news_1_12, "1.11" to R.array.news_1_11).forEach { (name, points) ->
        InfoCard {
            Text(stringResource(R.string.version, name), Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.titleMedium)
            for (point in stringArrayResource(points)) Row(Modifier.padding(vertical = 4.dp)) {
                Soft("•", Modifier.width(16.dp))
                Text(point, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

// --- Tutorial ---

private class Ink(val line: Color, val soft: Color, val ink: Color, val ground: Color, val card: Color, val accent: Color)

private fun DrawScope.path(d: String, color: Color, width: Float, fill: Color? = null, dash: PathEffect? = null) {
    val path = PathParser().parsePathString(d).toPath()
    if (fill != null) drawPath(path, fill, style = Fill)
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
}

private fun DrawScope.words(text: String, x: Float, y: Float, size: Float, color: Color, center: Boolean = false, right: Boolean = false) = drawIntoCanvas {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.color = color.toArgb()
    paint.textSize = size
    paint.typeface = Faces.bold
    if (center || right) paint.textAlign = if (right) android.graphics.Paint.Align.RIGHT else android.graphics.Paint.Align.CENTER
    it.nativeCanvas.drawText(text, x, y, paint)
}

val Amber = Color(0xFFFF9F0A)

private val Ready = Color(0xFF1B7A35)

// Dieselben Zeichen wie in der App, 26 mal 26
private const val GEAR = "M4 8h9M19 8h3M4 18h3M13 18h9M13.4 8a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0-5.2 0M7.4 18a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0-5.2 0"
private const val CAR = "M4 17.5v-4.5l2.4-5.5h13.2L22 13v4.5zM4 13h18M7 17.5v2.5M19 17.5v2.5"
private val TAB_SIGNS = listOf(
    "M4.5 15a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0M13 15v-4.5M10.5 3h5M13 3v3.5", "M5 20a10 10 0 1 1 16 0M13 14l4-5",
    "M8 9V6.5h7V9M11.5 6.5V4M9 4h5M6.5 9h9l2.5 3h2.5v-2h2v9h-2v-2H18l-2.5 3H9l-2.5-3zM6.5 14h-3M3.5 11v6", "M9 7h12M9 13h12M9 19h12M4.5 7h.01M4.5 13h.01M4.5 19h.01"
)

/** Ein Zeichen der App, x und y sind seine Mitte */
private fun DrawScope.sign(d: String, x: Float, y: Float, color: Color) = translate(x - 13, y - 13) { path(d, color, 2.2f) }

private fun DrawScope.box(x: Float, y: Float, width: Float, height: Float, radius: Float, color: Color, border: Color? = null) {
    drawRoundRect(color, Offset(x, y), Size(width, height), CornerRadius(radius))
    if (border != null) drawRoundRect(border, Offset(x, y), Size(width, height), CornerRadius(radius), Stroke(6f))
}

/** Unterer Rand der App mit den vier Reitern, tab ist hervorgehoben. Darüber liegt der Inhalt, 260 mal 130. */
private fun DrawScope.tabs(ink: Ink, tab: Int) {
    box(10f, 142f, 240f, 46f, 23f, ink.ground)
    TAB_SIGNS.forEachIndexed { i, d ->
        if (i == tab) box(18f + i * 57, 146f, 53f, 38f, 19f, ink.accent)
        sign(d, 44.5f + i * 57, 165f, if (i == tab) ink.card else ink.soft)
    }
}

private fun seconds(value: Double) = "${Garage.decimal(value, 2)} s"

private class Card(val title: Int, val text: Int, val draw: DrawScope.(Ink) -> Unit)

/** Kleine Zeichnungen, 260 mal 190. Auf der App steht, wo etwas zu finden ist. */
private fun startCards(ready: String) = listOf(
    Card(R.string.guide_prepare, R.string.guide_prepare_text) { ink ->
        path("M40 164h180", ink.line, 8f)
        path("M108 164v-20h44v20M80 128v26M180 128v26", ink.soft, 8f)
        box(92f, 22f, 76f, 126f, 14f, ink.ground, ink.accent)
        path("M106 118C116 90 132 72 154 60", Amber, 7f)
    },
    Card(R.string.car_tab_measure, R.string.guide_measure_text) { ink ->
        tabs(ink, 0)
        box(10f, 4f, 240f, 126f, 22f, Ready)
        drawCircle(Color.White, 6f, Offset(36f, 34f))
        words(ready, 50f, 41f, 20f, Color.White)
        words("0", 30f, 106f, 56f, Color.White)
        words("km/h", 72f, 106f, 20f, Color.White)
    },
    Card(R.string.live, R.string.guide_live_text) { ink ->
        tabs(ink, 1)
        path("M34 112a50 50 0 1 1 76 0", ink.line, 9f)
        path("M34 112a50 50 0 0 1 56-79", Amber, 9f)
        words("86", 72f, 90f, 36f, ink.ink, center = true)
        words("km/h", 72f, 110f, 14f, ink.soft, center = true)
        for (radius in listOf(48f, 24f)) drawCircle(ink.line, radius, Offset(188f, 74f), style = Stroke(4f))
        path("M188 74v32", Amber, 6f)
        drawCircle(Amber, 9f, Offset(188f, 106f))
    },
    Card(R.string.runs, R.string.guide_runs_text) { ink ->
        tabs(ink, 3)
        listOf("0-100 km/h" to 4.03, "80-120 km/h" to 2.71, "0-200 km/h" to 14.66).forEachIndexed { i, (name, value) ->
            box(10f, 4f + i * 43, 240f, 38f, 12f, ink.ground)
            words(name, 24f, 28.5f + i * 43, 15f, ink.soft)
            words(seconds(value), 236f, 29f + i * 43, 17f, ink.ink, right = true)
        }
    },
    Card(R.string.settings, R.string.guide_settings_text) { ink ->
        tabs(ink, -1)
        drawCircle(ink.accent, 16f, Offset(28f, 24f))
        translate(18f, 14f) { scale(0.77f, Offset.Zero) { path(CAR, ink.card, 2.4f) } }
        box(54f, 17f, 84f, 14f, 7f, ink.line)
        drawCircle(ink.accent, 22f, Offset(228f, 24f))
        sign(GEAR, 228f, 24f, ink.card)
        for ((y, width) in listOf(62f to 104f, 98f to 74f)) {
            box(10f, y, 240f, 30f, 11f, ink.ground)
            box(24f, y + 10, width, 10f, 5f, ink.line)
            path("M230 ${y + 9}l6 6-6 6", ink.soft, 3f)
        }
    }
)

private val PRO_CARDS = listOf(
    Card(R.string.guide_more, R.string.guide_devices_text) { ink ->
        box(24f, 76f, 92f, 74f, 16f, ink.ground, ink.accent)
        path("M52 58a26 26 0 0 1 36 0M40 42a44 44 0 0 1 60 0", ink.accent, 6f)
        words("GPS", 70f, 121f, 22f, ink.ink, center = true)
        path("M150 76h86l-12 74h-62z", Amber, 6f, fill = ink.ground)
        words("OBD", 193f, 121f, 22f, ink.ink, center = true)
    },
    Card(R.string.pro_car, R.string.guide_car_text) { ink ->
        box(14f, 38f, 160f, 108f, 16f, ink.ground, ink.soft)
        box(28f, 52f, 132f, 80f, 10f, ink.accent)
        words("0-100 km/h", 94f, 84f, 14f, ink.card, center = true)
        words(seconds(4.03), 94f, 114f, 28f, ink.card, center = true)
        path("M204 66v-26h28v26M204 122v26h28v-26", ink.soft, 6f, fill = ink.line)
        drawCircle(ink.ground, 31f, Offset(218f, 94f))
        drawCircle(ink.accent, 31f, Offset(218f, 94f), style = Stroke(6f))
        words(Garage.decimal(4.0, 1), 218f, 100f, 17f, ink.ink, center = true)
    },
    Card(R.string.motor, R.string.guide_engine_text) { ink ->
        tabs(ink, 2)
        path("M20 10v112h222", ink.line, 5f)
        path("M36 84C54 40 82 34 124 34S204 42 232 64", Amber, 7f)
        path("M36 110C86 92 136 44 186 24C204 17 220 20 232 28", ink.accent, 7f)
    },
    Card(R.string.share, R.string.guide_share_text) { ink ->
        box(66f, 10f, 120f, 170f, 12f, ink.ground)
        box(78f, 22f, 96f, 40f, 8f, ink.accent)
        words(seconds(4.03), 126f, 49f, 19f, ink.card, center = true)
        path("M82 108C104 84 134 76 170 72", Amber, 5f)
        path("M82 128h88M82 144h88M82 160h56", ink.line, 6f)
        drawCircle(ink.accent, 27f, Offset(196f, 146f))
        translate(184f, 134f) {
            path("M8.6 10.7l6.8-3.9M8.6 13.3l6.8 3.9M6 14.6a2.6 2.6 0 1 0 0-5.2a2.6 2.6 0 0 0 0 5.2M18 8.1a2.6 2.6 0 1 0 0-5.2a2.6 2.6 0 0 0 0 5.2M18 21.1a2.6 2.6 0 1 0 0-5.2a2.6 2.6 0 0 0 0 5.2", ink.card, 2f)
        }
    }
)

/** Tutorial in Karten: beim allerersten Öffnen, mit pro zu den Funktionen von PRO. onDone kommt nach der letzten Karte und beim Überspringen. */
@Composable
fun GuidePage(padding: PaddingValues, pro: Boolean, onDone: () -> Unit) {
    val ready = stringResource(R.string.phase_ready)
    val cards = remember(pro, ready) { if (pro) PRO_CARDS else startCards(ready) }
    val pager = rememberPagerState { cards.size }
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val ink = Ink(colors.outlineVariant, colors.onSurfaceVariant, colors.onSurface, colors.surfaceContainerHigh, colors.surfaceContainerLowest, colors.primary)
    Column(Modifier.fillMaxSize().padding(padding).padding(bottom = 8.dp)) {
        HorizontalPager(pager, Modifier.weight(1f)) { page ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 16.dp), Arrangement.spacedBy(14.dp),
                Alignment.CenterHorizontally
            ) {
                Box(Modifier.background(ink.card, CardShape).padding(horizontal = 20.dp, vertical = 24.dp)) {
                    Canvas(Modifier.size(260.dp, 190.dp)) { scale(density, Offset.Zero) { cards[page].draw(this, ink) } }
                }
                Spacer(Modifier.height(4.dp))
                Text(stringResource(cards[page].title), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(cards[page].text), color = colors.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
            }
        }
        val place = stringResource(R.string.guide_page, pager.currentPage + 1, cards.size)
        Row(Modifier.fillMaxWidth().padding(vertical = 18.dp).semantics { contentDescription = place }, Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            repeat(cards.size) { Box(Modifier.size(8.dp).background(if (it == pager.currentPage) colors.primary else colors.outlineVariant, CircleShape)) }
        }
        val last = pager.currentPage == cards.lastIndex
        Button({ if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 56.dp)) {
            Text(stringResource(if (last) R.string.guide_go else R.string.next), style = MaterialTheme.typography.titleMedium)
        }
        // Auf der letzten Karte bleibt der Platz frei, damit „Fertig“ nicht springt
        Box(Modifier.fillMaxWidth().padding(top = 4.dp).height(48.dp), Alignment.Center) {
            if (!last) TextButton(onDone) { Text(stringResource(R.string.guide_skip), style = MaterialTheme.typography.titleMedium) }
        }
    }
}
