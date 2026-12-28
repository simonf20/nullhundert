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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import kotlin.math.floor
import kotlin.math.max

/** Tempo im Tacho, darunter Kräfte und Fahrzeugdaten, jeweils mit dem Maximum des Profils. */
@Composable
fun LivePage(state: UiState, padding: PaddingValues, onReset: () -> Unit, read: () -> Live?) = BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
    val live = rememberLive(read)
    val extra = obdFacts(rememberLive(Runs::obdView), state.highest.obd)
    val rows = 1 + (extra.size + columnsFor(extra.size) - 1) / columnsFor(extra.size)
    // Rollt nur, wenn auf kleinen Handys viele Fahrzeugdaten gewählt sind
    val dial = max(maxHeight - 56.dp - 96.dp * rows, 230.dp)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Gauge(Modifier.height(dial), state.highest.speed, live?.takeIf { it.gps })
        Tiles(forceFacts(live, state.highest), 3, inner = false)
        if (extra.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Tiles(extra, columnsFor(extra.size), inner = false)
        }
        Box(Modifier.height(56.dp), contentAlignment = Alignment.Center) {
            if (state.demo) Soft(stringResource(R.string.demo)) else TextButton(onReset) { Text(stringResource(R.string.reset_max)) }
        }
    }
}

private const val SWEEP = 270f // Grad, unten bleibt der Bogen offen wie beim Tacho im Logo

/** Voll ist der Tacho bei highest, dem höchsten Tempo des Profils in km/h. */
@Composable
private fun Gauge(modifier: Modifier, highest: Double, live: Live?) {
    val kmh = live?.kmh ?: 0.0
    val top = max(highest, kmh)
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), contentAlignment = Alignment.BottomCenter) {
        val size = minOf(maxWidth, maxHeight, 420.dp)
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = Stroke(18.dp.toPx(), cap = StrokeCap.Round)
                val inset = 14.dp.toPx()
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
            if (highest > 0) {
                Text(
                    stringResource(R.string.gauge_max, Units.shown(top)), Modifier.align(Alignment.BottomEnd).padding(bottom = size * 0.02f),
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleSmall.digits()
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
            Canvas(Modifier.size(116.dp).semantics { contentDescription = description }) {
                drawIntoCanvas { LivePainter.circle(it.nativeCanvas, now, size.width / 2, size.height / 2, size.width / 2 - 2 * density, density, palette) }
            }
            Box(Modifier.weight(1f).padding(start = 12.dp)) {
                val speed = Fact(
                    stringResource(R.string.speed), "${Units.shown(now.kmh)} ${Units.name}",
                    stringResource(R.string.max_value, "${Units.shown(max(now.peakSpeed, now.kmh))}")
                )
                Tiles(listOf(speed) + forceFacts(now, Maxima(0.0, now.peakForward, now.peakBrake, now.peakSide)))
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
private fun Beside(value: String, unit: String) {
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
                    Hero(speed, Units.name) { Beside(time, "s") }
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

/** Der fertige Lauf, die laufende Zeit oder die Zeit, die es zu schlagen gilt. */
@Composable
private fun MainCard(state: UiState) {
    val context = LocalContext.current
    val running = state.phase == Phase.RUNNING
    val finished = state.finished
    if (finished != null && !running) {
        val gap = finished.gap()
        val record = finished.isBest && gap != null
        val split = finished.headline
        val better = if (!record) null else {
            if (split.brakes) "${Garage.decimal(-gap, 1)} m" else "${SavedRun.seconds(-gap)} s"
        }
        StateCard(
            if (record) CardState.BEST else CardState.DONE, state,
            stringResource(if (record) R.string.finished_best else R.string.finished), finished.headlineValue, finished.headlineUnit,
            "${split.label} ${Units.name}", better?.let { stringResource(R.string.better_by, it) } ?: finished.comparison(context)
        )
        return
    }
    val main = state.main
    val target = Runs.bestRun(main, Runs.counted(state.own))?.text(main)
    val known = stringResource(if (main.brakes) R.string.best_braking else R.string.best_time)
    val title = state.phase.title(context)
    val detail = state.phase.detail(context)
    val plain = "${main.label} ${Units.name}"
    if (running) {
        StateCard(CardState.RUNNING, state, title, "", "", target?.let { "$known: $it" } ?: plain, detail)
        return
    }
    val card = if (state.phase == Phase.OFF) CardState.OFF else if (state.phase.canGo) CardState.READY else CardState.WAIT
    StateCard(
        card, state, title, target?.substringBefore(' ') ?: "–", if (main.brakes) "m" else "s",
        if (target != null) "$known, ${main.label}" else plain, detail
    )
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
    BestCard(state.own, state.splits)
}

/** Bestwerte aller Abschnitte, dazu Höchsttempo und G-Kräfte. */
@Composable
fun BestCard(runs: List<SavedRun>, splits: List<Split>) {
    val valid = Runs.counted(runs)
    val best = splits.mapNotNull { split -> Runs.bestRun(split, valid)?.let { split to it.text(split) } }
    if (best.isEmpty()) return
    InfoCard(inset = 14) {
        val mark = if (valid.first().info.demo) " (${stringResource(R.string.demo)})" else ""
        Text(
            stringResource(R.string.best_values) + mark, Modifier.padding(start = 6.dp, bottom = 12.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium
        )
        Tiles(best.map { (split, text) -> Fact(split.label, text) }, columnsFor(best.size))
        val top = Peaks(valid)
        Spacer(Modifier.height(16.dp))
        Tiles(
            listOf(
                Fact(stringResource(R.string.top_speed), "${Units.toUnit(top.speed).toInt()} ${Units.name}"),
                Fact(stringResource(R.string.peak_gas), "${Garage.decimal(top.gas, 2)} g"),
                Fact(stringResource(R.string.peak_brake), "${Garage.decimal(top.brake, 2)} g")
            ),
            3
        )
    }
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
