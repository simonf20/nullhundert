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
import androidx.compose.foundation.layout.imePadding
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
            val (first, second) = powerTexts()
            ResultCard(
                stringResource(R.string.power_estimated), "${if (Units.kw) round5(power.kw) else roundPs(power.kw)}", Units.powerName,
                "${second(power.kw, power.kw)}, ${first(power.low, power.high)} (${second(power.low, power.high)})", Units::turnPower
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

// --- Startkarten ---

private class Ink(val line: Color, val soft: Color, val ink: Color, val ground: Color, val card: Color, val accent: Color)

private fun DrawScope.path(d: String, color: Color, width: Float, fill: Color? = null, dash: PathEffect? = null) {
    val path = PathParser().parsePathString(d).toPath()
    if (fill != null) drawPath(path, fill, style = Fill)
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
}

private fun DrawScope.words(text: String, x: Float, y: Float, size: Float, color: Color, center: Boolean = false) = drawIntoCanvas {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.color = color.toArgb()
    paint.textSize = size
    paint.typeface = Faces.bold
    if (center) paint.textAlign = android.graphics.Paint.Align.CENTER
    it.nativeCanvas.drawText(text, x, y, paint)
}

val Amber = Color(0xFFFF9F0A)

/** Kleine Zeichnungen, 260 mal 190. */
private fun DrawScope.picture(page: Int, ink: Ink, ready: String) {
    when (page) {
        0 -> {
            path("M40 164h180", ink.line, 8f)
            path("M108 164v-20h44v20M80 128v26M180 128v26", ink.soft, 8f)
            drawRoundRect(ink.ground, Offset(92f, 22f), Size(76f, 126f), CornerRadius(14f))
            drawRoundRect(ink.accent, Offset(92f, 22f), Size(76f, 126f), CornerRadius(14f), Stroke(6f))
            path("M106 118C116 90 132 72 154 60", Amber, 7f)
        }
        1 -> {
            drawCircle(ink.ground, 66f, Offset(130f, 95f))
            drawCircle(ink.line, 66f, Offset(130f, 95f), style = Stroke(4f))
            drawCircle(ink.line, 32f, Offset(130f, 95f), style = Stroke(4f))
            path("M130 78V22M112 40l18-20l18 20", ink.accent, 8f)
            drawCircle(Amber, 11f, Offset(130f, 95f))
            drawCircle(Color(0xFF1B7A35), 20f, Offset(190f, 146f))
            path("M181 147l7 7l12-14", Color.White, 5f)
        }
        2 -> {
            drawRoundRect(Color(0xFF1B7A35), Offset(30f, 34f), Size(200f, 122f), CornerRadius(22f))
            drawCircle(Color.White, 6f, Offset(54f, 62f))
            words(ready, 70f, 69f, 20f, Color.White)
            words("0", 50f, 130f, 52f, Color.White)
            words("km/h", 90f, 130f, 20f, Color.White)
        }
        3 -> {
            path("M36 58h188", ink.soft, 4f, dash = PathEffect.dashPathEffect(floatArrayOf(2f, 12f)))
            path("M36 160C84 112 132 76 224 44", Amber, 12f)
            drawCircle(ink.card, 11f, Offset(184f, 58f))
            drawCircle(ink.accent, 11f, Offset(184f, 58f), style = Stroke(6f))
            words("${Garage.decimal(4.03, 2)} s", 196f, 102f, 30f, ink.ink, center = true)
        }
        4 -> {
            path("M36 24v132h192", ink.line, 6f)
            path("M44 148C84 96 134 62 220 44", ink.accent, 9f)
            path("M44 150C92 110 142 84 220 72", Amber, 7f, dash = PathEffect.dashPathEffect(floatArrayOf(4f, 14f)))
            words("−${Garage.decimal(0.12, 2)} s", 176f, 134f, 26f, ink.ink, center = true)
        }
        else -> {
            drawRoundRect(ink.ground, Offset(24f, 76f), Size(92f, 74f), CornerRadius(16f))
            drawRoundRect(ink.accent, Offset(24f, 76f), Size(92f, 74f), CornerRadius(16f), Stroke(6f))
            path("M52 58a26 26 0 0 1 36 0M40 42a44 44 0 0 1 60 0", ink.accent, 6f)
            words("GPS", 70f, 121f, 22f, ink.ink, center = true)
            path("M150 76h86l-12 74h-62z", Amber, 6f, fill = ink.ground)
            words("OBD", 193f, 121f, 22f, ink.ink, center = true)
        }
    }
}

private val CARDS = listOf(
    R.string.guide_mount to R.string.guide_mount_text, R.string.guide_level to R.string.guide_level_text, R.string.start to R.string.guide_start_text,
    R.string.guide_drive to R.string.guide_drive_text, R.string.guide_after to R.string.guide_after_text, R.string.guide_more to R.string.guide_more_text
)

/** Karten zum Durchwischen, beim ersten Öffnen und später unter „Kurzanleitung“. */
@Composable
fun GuidePage(padding: PaddingValues, onDone: () -> Unit) {
    val pager = rememberPagerState { CARDS.size }
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val ink = Ink(colors.outlineVariant, colors.onSurfaceVariant, colors.onSurface, colors.surfaceContainerHigh, colors.surfaceContainerLowest, colors.primary)
    val ready = stringResource(R.string.phase_ready)
    Column(Modifier.fillMaxSize().padding(padding).padding(bottom = 16.dp)) {
        HorizontalPager(pager, Modifier.weight(1f)) { page ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 16.dp), Arrangement.spacedBy(14.dp),
                Alignment.CenterHorizontally
            ) {
                Box(Modifier.background(ink.card, CardShape).padding(horizontal = 20.dp, vertical = 24.dp)) {
                    Canvas(Modifier.size(260.dp, 190.dp)) { scale(density, Offset.Zero) { picture(page, ink, ready) } }
                }
                Spacer(Modifier.height(4.dp))
                Text(stringResource(CARDS[page].first), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(CARDS[page].second), color = colors.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
            }
        }
        val place = stringResource(R.string.guide_page, pager.currentPage + 1, CARDS.size)
        Row(Modifier.fillMaxWidth().padding(vertical = 18.dp).semantics { contentDescription = place }, Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            repeat(CARDS.size) { Box(Modifier.size(8.dp).background(if (it == pager.currentPage) colors.primary else colors.outlineVariant, CircleShape)) }
        }
        val last = pager.currentPage == CARDS.lastIndex
        Button({ if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 56.dp)) {
            Text(stringResource(if (last) R.string.guide_go else R.string.next), style = MaterialTheme.typography.titleMedium)
        }
    }
}
