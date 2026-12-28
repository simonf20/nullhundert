package de.nullhundert.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import kotlin.math.floor
import kotlin.math.max

/** Alles in Kacheln: oben Tacho oder G-Kreis, darunter die aktuellen Werte mit dem Maximum des Profils. */
@Composable
fun LivePage(state: UiState, padding: PaddingValues, onReset: () -> Unit, read: () -> Live?) = BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
    val live = rememberLive(read)
    val extra = obdFacts(rememberLive(Runs::obdView), state.highest.obd)
    val rows = 2 + (extra.size + columnsFor(extra.size) - 1) / columnsFor(extra.size)
    // Rollt nur, wenn auf kleinen Handys viele Fahrzeugdaten gewählt sind
    val dial = max(maxHeight - 56.dp - 56.dp - 94.dp * rows, 200.dp)
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally
    ) {
        SwipeCard(
            listOf(
                stringResource(R.string.speed) to { Dial(state.highest.speed, live?.takeIf { it.gps }) },
                stringResource(R.string.g_forces) to { GDial(live) }
            ),
            dial
        )
        Tiles(forceFacts(live, state.highest), inner = false)
        if (extra.isNotEmpty()) Tiles(extra, columnsFor(extra.size), inner = false)
        Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
            if (state.demo) Soft(stringResource(R.string.demo)) else TextButton(onReset) { Text(stringResource(R.string.reset_max)) }
        }
    }
}

/** Großer G-Kreis. Erst nach dem ersten Beschleunigen ist die Fahrtrichtung bekannt. */
@Composable
private fun GDial(live: Live?) = BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    if (live?.aligned != true) {
        Text(
            stringResource(R.string.live_learning), Modifier.padding(horizontal = 16.dp), MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium
        )
        return@BoxWithConstraints
    }
    val palette = cardPalette()
    val description = stringResource(R.string.live_description)
    Canvas(Modifier.size(minOf(maxWidth, maxHeight, 380.dp)).semantics { contentDescription = description }) {
        drawIntoCanvas { LivePainter.circle(it.nativeCanvas, live, size.width / 2, size.height / 2, size.width / 2 - 2 * density, density, palette) }
    }
}

private const val SWEEP = 270f // Grad, unten bleibt der Bogen offen wie beim Tacho im Logo

/** Voll ist der Tacho bei highest, dem höchsten Tempo des Profils in km/h. */
@Composable
private fun Dial(highest: Double, live: Live?) {
    val kmh = live?.kmh ?: 0.0
    val top = max(highest, kmh)
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val size = minOf(maxWidth, maxHeight, 380.dp)
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = Stroke(18.dp.toPx(), cap = StrokeCap.Round)
                val inset = 10.dp.toPx()
                val area = Size(this.size.width - 2 * inset, this.size.height - 2 * inset)
                fun arc(color: Color, share: Float) =
                    drawArc(color, 90 + (360 - SWEEP) / 2, SWEEP * share, false, Offset(inset, inset), area, style = stroke)
                arc(colors.outlineVariant, 1f)
                if (top > 0 && kmh / top > 0.005) arc(colors.primary, (kmh / top).toFloat())
            }
            Column(Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
                val number = with(LocalDensity.current) { (size * 0.38f).toSp() }
                Text(
                    if (live == null) "–" else "${Units.shown(kmh)}", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.displayLarge.digits()
                        .copy(fontSize = number, lineHeight = number * 1.1f, letterSpacing = (-0.03).em)
                )
                Text(
                    if (live == null) stringResource(R.string.phase_no_gps) else Units.name, color = colors.onSurfaceVariant,
                    style = if (live == null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall
                )
            }
        }
    }
}

/** G-Kreis, aktuelle Werte und Maxima seit dem Beginn des Laufs. */
@Composable
private fun LiveCard() {
    val now = rememberLive { Runs.live?.current() } ?: return
    val palette = cardPalette()
    val description = stringResource(R.string.live_description)
    val extra = obdFacts(rememberLive(Runs::obdView))
    InfoCard(inset = 14) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(104.dp).semantics { contentDescription = description }) {
                drawIntoCanvas { LivePainter.circle(it.nativeCanvas, now, size.width / 2, size.height / 2, size.width / 2 - 2 * density, density, palette) }
            }
            Box(Modifier.weight(1f).padding(start = 10.dp)) {
                Tiles(forceFacts(now, Maxima(now.peakSpeed, now.peakForward, now.peakBrake, now.peakSide)))
            }
        }
        if (extra.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Tiles(extra, columnsFor(extra.size))
        }
        if (!now.aligned) Soft(stringResource(R.string.live_learning), Modifier.padding(top = 10.dp))
    }
}

/** Der kleinere Wert rechts neben der großen Zahl. */
@Composable
private fun Beside(value: String, unit: String, inline: Boolean = false) {
    if (inline) {
        val number = MaterialTheme.typography.displaySmall.digits().copy(fontSize = 40.sp)
        Row {
            Text(value, Modifier.alignByBaseline(), fontWeight = FontWeight.Bold, maxLines = 1, style = number)
            Text(" $unit", Modifier.alignByBaseline(), style = MaterialTheme.typography.titleLarge)
        }
        return
    }
    Text(value, fontWeight = FontWeight.Bold, maxLines = 1, style = MaterialTheme.typography.displaySmall.digits().copy(fontSize = 40.sp))
    Text(unit, style = MaterialTheme.typography.titleSmall)
}

/**
 * Zustand, große Zahl, was sie bedeutet, und ein Hinweis. Ohne Messung steht dahinter die Kurve aus dem Logo.
 * Während der Messung steht rechts das Tempo, im Lauf sind Tempo und Zeit vertauscht.
 */
@Composable
private fun StateCard(card: CardState, state: UiState, title: String, value: String, unit: String, label: String, detail: String?) {
    val look = stateLook(card, state.wallpaper)
    val back by animateColorAsState(look.back, label = "Fläche")
    val ink by animateColorAsState(look.ink, label = "Schrift")
    val measuring = state.phase != Phase.OFF
    Card(Modifier.fillMaxWidth(), shape = CardShape, colors = CardDefaults.cardColors(back, ink)) {
        Column(
            Modifier.fillMaxWidth().drawBehind {
                look.shine?.let { drawRect(Brush.linearGradient(0f to look.back, 0.45f to it, 1f to look.back)) }
                if (measuring) return@drawBehind
                val path = Path().apply {
                    moveTo(8f, 116f)
                    cubicTo(30f, 72f, 72f, 44f, 156f, 28f)
                }
                translate(size.width - 144 * density, size.height - 120 * density) {
                    scale(density, Offset.Zero) { drawPath(path, look.curve, style = Stroke(7f, cap = StrokeCap.Round)) }
                }
            }.padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (card == CardState.DONE || card == CardState.BEST) {
                    Icon(painterResource(R.drawable.check), null, Modifier.size(20.dp))
                } else {
                    Spacer(Modifier.size(10.dp).background(ink, CircleShape))
                }
                Text(
                    title, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium
                )
                if (state.accuracy != null) {
                    Text("${state.gpsSource?.label ?: "GPS"} ±${state.accuracy} m", style = MaterialTheme.typography.titleSmall.digits())
                }
            }
            if (measuring) {
                val speed = rememberLive { Runs.live?.current()?.let { "${Units.shown(it.kmh)}" } } ?: "–"
                if (card == CardState.RUNNING) {
                    // Zehntel reichen, die Hundertstel kommen mit dem Ergebnis
                    val time = rememberLive { Runs.watch.seconds?.let { Garage.decimal(floor(it * 10) / 10, 1) } } ?: "–"
                    Hero(speed, Units.name) { Beside(time, "s", inline = true) }
                } else {
                    Hero(value, unit) { Beside(speed, Units.name) }
                }
            } else {
                Hero(value, unit)
            }
            Text(label, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
            if (detail != null) {
                Text(detail, Modifier.fillMaxWidth(if (measuring) 1f else 0.62f), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun MainCard(state: UiState) {
    val card = MainCard.of(LocalContext.current)
    StateCard(card.state, state, card.title, card.value, card.unit, card.label, card.detail)
}

@Composable
fun MeasurePage(state: UiState, padding: PaddingValues, onOpen: (SavedRun) -> Unit) = Page(padding, bottom = 96) {
    val run = state.own.firstOrNull()
    MainCard(state)
    if (state.phase != Phase.OFF) LiveCard()
    // Während des Laufs zählt nur, was gerade passiert
    if (state.phase == Phase.RUNNING) return@Page
    if (run == null) {
        InfoCard { Soft(stringResource(R.string.no_runs)) }
        return@Page
    }
    InfoCard(onClick = { onOpen(run) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (run.info.demo) "${stringResource(R.string.demo)}, ${run.headline.label}" else stringResource(R.string.last_run, run.headline.label),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                "${run.headlineValue} ${run.headlineUnit}", fontWeight = FontWeight.SemiBold, maxLines = 1,
                style = MaterialTheme.typography.titleLarge.digits()
            )
            Icon(painterResource(R.drawable.chevron_next), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // Steht sonst schon in der Hauptkarte
        if (state.finished?.time != run.time) Comparison(run)
        Curve(run, 160)
    }
    BestCard(state.own, state.drives.filter { it.owner == SavedRun.ownerOf(state.car, Runs.guest) }, state.splits)
}

/** Seiten zum Wischen: Zeiten, Maxima, Wege und Fahrzeugdaten. Leere Seiten fehlen. runs und drives sind schon ausgesucht. */
@Composable
private fun ValueCard(runs: List<SavedRun>, drives: List<Drive>, splits: List<Split>, times: List<Fact>, timesName: Int, waysName: Int, mark: String = "") {
    val top = Maxima.of(runs, drives)
    val ways = splits.mapNotNull { split -> runs.mapNotNull { it.way(split) }.minOrNull()?.let { Fact(split.label, "${Garage.decimal(it, 1)} m") } }
    fun force(value: Double) = if (value > 0) "${Garage.decimal(value, 2)} g" else "–"
    val pages = listOf(
        timesName to times,
        R.string.maxima to listOf(
            Fact(stringResource(R.string.top_speed), "${Units.toUnit(top.speed).toInt()} ${Units.name}"),
            Fact(stringResource(R.string.acceleration), force(top.gas)), Fact(stringResource(R.string.deceleration), force(top.brake)),
            Fact(stringResource(R.string.lateral), force(top.side))
        ),
        waysName to ways,
        R.string.obd_data to top.obd.map { (key, value) -> Fact(stringResource(key.title), "${key.text(value)} ${key.unit}") }
    ).filter { it.second.isNotEmpty() }
    SwipeCard(pages.map { (title, facts) -> stringResource(title) + mark to { Tiles(facts, columnsFor(facts.size)) } })
}

/** Bestwerte aus mehreren Läufen und Fahrten. */
@Composable
fun BestCard(allRuns: List<SavedRun>, allDrives: List<Drive>, splits: List<Split>) {
    if (allRuns.isEmpty() && allDrives.isEmpty()) return
    // Demos zählen nur, solange es nichts anderes gibt
    val demo = allRuns.all { it.info.demo } && allDrives.all { it.demo }
    val runs = allRuns.filter { it.info.demo == demo && it.valid }
    val times = splits.filter { !it.brakes }.mapNotNull { split -> Runs.bestRun(split, runs)?.let { Fact(split.label, it.text(split)) } }
    val mark = if (demo) " (${stringResource(R.string.demo)})" else ""
    ValueCard(runs, allDrives.filter { it.demo == demo }, splits, times, R.string.best_times, R.string.shortest_ways, mark)
}

/** Werte eines Laufs. Die angetippte Zeit steht oben groß und bestimmt die Diagramme. */
@Composable
fun RunValues(run: SavedRun, splits: List<Split>, onPick: (Split) -> Unit) {
    val times = run.timings().map { (split, timing) ->
        // Zwei Standardabweichungen: Der wahre Wert liegt meist in diesem Bereich.
        val range = if (timing.sigma.isNaN()) null else "±${SavedRun.seconds(timing.sigma * 2)} s"
        Fact(split.label, "${SavedRun.seconds(timing.seconds)} s", range, split == run.headline) { onPick(split) }
    }
    ValueCard(listOf(run), emptyList(), splits, times, R.string.times, R.string.ways)
}

@Composable
private fun Curve(run: SavedRun, height: Int) {
    val palette = cardPalette()
    val description = stringResource(R.string.curve_description, Units.toUnit(run.result.topSpeed).toInt(), Units.name)
    Canvas(
        Modifier.fillMaxWidth().padding(top = 12.dp).height(height.dp).semantics { contentDescription = description }
    ) {
        val best = run.best()
        val shift = if (best != null) run.startIndex() - best.crossingOf(run.headline) else 0f
        drawIntoCanvas {
            CurvePainter(density, palette).draw(
                it.nativeCanvas, run.result.curve, 0f, 8 * density, size.width, size.height - 10 * density,
                CurvePainter.dots(run), best?.result?.curve.orEmpty(), shift
            )
        }
    }
}
