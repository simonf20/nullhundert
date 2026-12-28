package de.nullhundert.app

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Alles, was die Seiten zeigen. Bei jeder Änderung in Runs neu gelesen. */
class UiState(
    val phase: Phase,
    /** Alle Läufe und die des gewählten Profils */
    val runs: List<SavedRun>,
    val own: List<SavedRun>,
    val cars: List<Car>,
    val car: Car?,
    /** Höchstwerte des Profils */
    val highest: Maxima,
    val splits: List<Split>,
    val main: Split,
    val voice: Boolean,
    val stopOnDisconnect: Boolean,
    val idleMinutes: Int,
    val wallpaper: Boolean,
    val language: String,
    val mph: Boolean,
    val rollout: Boolean,
    /** Gerade läuft eine Demo. */
    val demo: Boolean,
    /** GPS-Genauigkeit in Metern */
    val accuracy: Int?,
    val carStart: Boolean
)

val IDLE_CHOICES = listOf(2, 5, 10, 20, 30, 0)
private val CardShape = RoundedCornerShape(28.dp)
private val TileShape = RoundedCornerShape(20.dp)
val FieldShape = RoundedCornerShape(16.dp)

private fun TextStyle.digits() = copy(fontFeatureSettings = "tnum")

private fun format(pattern: String, time: Long): String = SimpleDateFormat(pattern, Language.locale).format(Date(time))

/** form = true hält Eingabefelder über der Tastatur. */
@Composable
fun Page(padding: PaddingValues, bottom: Int = 24, form: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(
        (if (form) Modifier.consumeWindowInsets(padding).imePadding() else Modifier)
            .verticalScroll(rememberScrollState())
            .padding(padding)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottom.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

@Composable
fun InfoCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright)
    val inner: @Composable ColumnScope.() -> Unit = { Column(Modifier.padding(20.dp), content = content) }
    if (onClick == null) {
        Card(modifier.fillMaxWidth(), shape = CardShape, colors = colors, content = inner)
    } else {
        Card(onClick, modifier.fillMaxWidth(), shape = CardShape, colors = colors, content = inner)
    }
}

@Composable
fun Soft(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

@Composable
fun Heading(text: String) = Text(
    text, Modifier.padding(start = 4.dp, top = 12.dp).semantics { heading() },
    MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall
)

@Composable
private fun Hero(value: String, unit: String) = Row {
    Text(
        value, Modifier.alignByBaseline(), fontWeight = FontWeight.Bold, maxLines = 1,
        style = MaterialTheme.typography.displayLarge.digits().copy(fontSize = 84.sp, lineHeight = 88.sp, letterSpacing = (-3).sp)
    )
    Text(unit, Modifier.alignByBaseline().padding(start = 8.dp), style = MaterialTheme.typography.headlineSmall)
}

@Composable
private fun Comparison(run: SavedRun) {
    val text = run.comparison(LocalContext.current) ?: return
    val better = run.valid && (run.gap() ?: 0.0) < 0
    Text(
        text, color = if (better) goodColor else MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = if (better) FontWeight.SemiBold else null, style = MaterialTheme.typography.bodyLarge
    )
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

@Composable
private fun Value(label: String, value: String, modifier: Modifier = Modifier) = Column(modifier) {
    Soft(label)
    Text(value, maxLines = 1, style = MaterialTheme.typography.titleLarge.digits(), fontWeight = FontWeight.SemiBold)
}

/** Liest die Live-Werte zwanzigmal pro Sekunde. */
@Composable
private fun rememberLive(read: () -> Live?): Live? {
    val latest by rememberUpdatedState(read)
    var live by remember { mutableStateOf(read()) }
    LaunchedEffect(Unit) {
        while (true) {
            live = latest()
            delay(50)
        }
    }
    return live
}

/** Tempo so groß wie möglich, darunter die Höchstwerte des Profils. */
@Composable
fun SpeedPage(state: UiState, padding: PaddingValues, onReset: () -> Unit, read: () -> Live?) = Column(Modifier.fillMaxSize().padding(padding)) {
    SpeedNow(Modifier.weight(1f), read)
    InfoCard(Modifier.padding(16.dp)) {
        fun g(value: Double) = if (value > 0) "${Garage.decimal(value, 2)} g" else "–"
        val (speed, gas, brake, side) = state.highest
        Row {
            Value(stringResource(R.string.peak_speed), if (speed > 0) "${Units.shown(speed)} ${Units.name}" else "–", Modifier.weight(1f))
            Value(stringResource(R.string.peak_gas), g(gas), Modifier.weight(1f))
        }
        Row(Modifier.padding(top = 12.dp)) {
            Value(stringResource(R.string.peak_brake), g(brake), Modifier.weight(1f))
            Value(stringResource(R.string.peak_side), g(side), Modifier.weight(1f))
        }
        if (state.demo) {
            Soft(stringResource(R.string.demo), Modifier.padding(top = 12.dp))
        } else {
            TextButton(onReset, Modifier.offset(x = (-12).dp)) { Text(stringResource(R.string.reset)) }
        }
    }
}

@Composable
private fun SpeedNow(modifier: Modifier, read: () -> Live?) {
    val live = rememberLive(read)?.takeIf { it.gps }
    val waiting = stringResource(R.string.phase_no_gps)
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val size = with(LocalDensity.current) { (maxWidth * 0.48f).toSp() }
        Column(Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                live?.let { "${Units.shown(it.kmh)}" } ?: "–", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.displayLarge.digits()
                    .copy(fontSize = size, lineHeight = size * 1.1f, letterSpacing = (-0.03).em)
            )
            Text(
                if (live == null) waiting else Units.name, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.headlineLarge
            )
        }
    }
}

@Composable
private fun LiveCard(running: Boolean) {
    val now = rememberLive { Runs.live?.current() } ?: return
    val palette = cardPalette()
    val hint = stringResource(R.string.live_learning_short)
    val description = stringResource(R.string.live_description)
    InfoCard {
        Canvas(Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = description }) {
            drawIntoCanvas { LivePainter.phone(it.nativeCanvas, now, size.width, size.height, density, hint, palette, running) }
        }
        if (now.aligned) {
            Row(Modifier.padding(top = 12.dp)) {
                Value(stringResource(R.string.peak_gas), "${LivePainter.g(now.peakForward)} g", Modifier.weight(1f))
                Value(stringResource(R.string.peak_brake), "${LivePainter.g(now.peakBrake)} g", Modifier.weight(1f))
                Value(stringResource(R.string.peak_side), "${LivePainter.g(now.peakSide)} g", Modifier.weight(1f))
            }
            TextButton({ Runs.live?.resetPeaks() }) { Text(stringResource(R.string.live_reset)) }
        } else {
            Soft(stringResource(R.string.live_learning))
        }
    }
}

/** Zustand, große Zahl und Hinweis, dahinter die Kurve aus dem Logo. */
@Composable
private fun StateCard(look: StateLook, title: String, detail: String, accuracy: Int?, number: @Composable () -> Unit) {
    val back by animateColorAsState(look.back, label = "Fläche")
    val ink by animateColorAsState(look.ink, label = "Schrift")
    val curve by animateColorAsState(look.curve, label = "Kurve")
    Card(Modifier.fillMaxWidth(), shape = CardShape, colors = CardDefaults.cardColors(back, ink)) {
        Column(
            Modifier.fillMaxWidth().drawBehind {
                val path = Path().apply {
                    moveTo(8f, 116f)
                    cubicTo(30f, 72f, 72f, 44f, 156f, 28f)
                }
                translate(size.width - 144 * density, size.height - 120 * density) {
                    scale(density, Offset.Zero) { drawPath(path, curve, style = Stroke(7f, cap = StrokeCap.Round)) }
                }
            }.padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.size(10.dp).background(ink, CircleShape))
                Text(
                    title, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium
                )
                if (accuracy != null) {
                    Text(stringResource(R.string.gps_now, "$accuracy"), style = MaterialTheme.typography.titleSmall.digits())
                }
            }
            number()
            Text(detail, Modifier.fillMaxWidth(0.6f), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
fun MeasurePage(state: UiState, padding: PaddingValues, onOpen: (SavedRun) -> Unit) = Page(padding, bottom = 96) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val run = state.own.firstOrNull()
    val running = state.phase == Phase.RUNNING
    StateCard(stateLook(state.phase, state.wallpaper), state.phase.title(context), state.phase.detail(context), state.accuracy) {
        if (running) {
            Hero(rememberLive { Runs.live?.current() }?.let { "${Units.shown(it.kmh)}" } ?: "–", Units.name)
        } else {
            Hero(run?.headlineValue ?: "–", run?.headlineUnit ?: if (state.main.brakes) "m" else "s")
        }
    }
    if (state.phase != Phase.OFF) LiveCard(running)
    if (run == null) {
        InfoCard { Soft(stringResource(R.string.no_runs)) }
        return@Page
    }
    InfoCard(onClick = { onOpen(run) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (run.info.demo) "${stringResource(R.string.demo)}, ${run.headline.label}" else stringResource(R.string.last_run, run.headline.label),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium
            )
            Icon(painterResource(R.drawable.chevron_next), null, tint = colors.onSurfaceVariant)
        }
        Comparison(run)
        Curve(run, 160)
    }
    val power = PowerEstimate.of(run, state.own)?.takeIf { it.missing == null }
    val tiles = run.timings().keys.filter { it != run.headline }.take(4).map { it.label to run.text(it) } +
        listOfNotNull(power?.let { stringResource(R.string.power_tile) to "≈ ${roundPs(it.kw)} PS" })
    for (pair in tiles.chunked(2)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for ((label, value) in pair) {
                Card(Modifier.weight(1f), shape = TileShape, colors = CardDefaults.cardColors(colors.surfaceBright)) {
                    Value(label, value, Modifier.padding(16.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun listColors() = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright)

@Composable
fun Group(content: @Composable ColumnScope.() -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), content = content)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RunsPage(state: UiState, padding: PaddingValues, onOpen: (SavedRun) -> Unit) = Page(padding) {
    var everything by rememberSaveable { mutableStateOf(false) }
    val runs = if (everything) state.runs else state.own
    val valid = Runs.counted(runs)
    val best = state.splits.mapNotNull { split -> Runs.bestRun(split, valid)?.let { split to it.text(split) } }
    Choice(listOf(false, true), everything, { everything = it }) {
        stringResource(if (it) R.string.all_runs else if (state.car != null) R.string.this_car else R.string.guest)
    }
    if (runs.isEmpty()) InfoCard { Soft(stringResource(R.string.runs_empty)) }
    if (best.isNotEmpty()) InfoCard {
        val mark = if (valid.first().info.demo) " (${stringResource(R.string.demo)})" else ""
        Text(stringResource(R.string.best_values) + mark, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        for (part in best.chunked(3)) {
            Row(Modifier.padding(top = 12.dp)) {
                for ((split, text) in part) Value(split.label, text, Modifier.weight(1f))
                if (part.size < 3) Spacer(Modifier.weight((3 - part.size).toFloat()))
            }
        }
        val top = Peaks(valid)
        HorizontalDivider(Modifier.padding(top = 12.dp))
        Row(Modifier.padding(top = 12.dp)) {
            Value(stringResource(R.string.top_speed), "${Units.toUnit(top.speed).toInt()} ${Units.name}", Modifier.weight(1f))
            Value(stringResource(R.string.peak_gas), "${Garage.decimal(top.gas, 2)} g", Modifier.weight(1f))
            Value(stringResource(R.string.peak_brake), "${Garage.decimal(top.brake, 2)} g", Modifier.weight(1f))
        }
    }
    for ((day, list) in runs.groupBy { dayName(it.time) }) {
        Heading(day)
        Group {
            list.forEachIndexed { i, run ->
                SegmentedListItem(
                    onClick = { onOpen(run) },
                    shapes = ListItemDefaults.segmentedShapes(i, list.size),
                    colors = listColors(),
                    leadingContent = if (!everything) null else {
                        {
                            val name = run.car?.name ?: stringResource(R.string.guest)
                            Avatar(run.car, 36.dp, Modifier.semantics { contentDescription = name })
                        }
                    },
                    supportingContent = { Text(stringResource(R.string.clock, format("HH:mm", run.time)) + if (run.info.demo) ", ${stringResource(R.string.demo)}" else "") },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (!run.valid) {
                                Text(
                                    stringResource(R.string.invalid_run), color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            if (run.isBest) {
                                Text(stringResource(R.string.best), color = goodColor, style = MaterialTheme.typography.labelLarge)
                            }
                            Text(
                                "${run.headlineValue} ${run.headlineUnit}", color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge.digits()
                            )
                        }
                    }
                ) { Text(run.headline.label, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
private fun dayName(time: Long): String {
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -1) }.timeInMillis
    return when (format("yyyyMMdd", time)) {
        format("yyyyMMdd", System.currentTimeMillis()) -> stringResource(R.string.today)
        format("yyyyMMdd", yesterday) -> stringResource(R.string.yesterday)
        else -> format(if (Language.locale.language == "de") "EE, dd.MM.yyyy" else "EEE, d MMM yyyy", time)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RunPage(state: UiState, run: SavedRun, padding: PaddingValues, onLoad: () -> Unit, onCar: () -> Unit) = Page(padding) {
    InfoCard {
        Text("${run.headline.label} ${Units.name}", style = MaterialTheme.typography.titleMedium)
        Hero(run.headlineValue, run.headlineUnit)
        Comparison(run)
        run.info.weather?.let { Soft(weatherText(it)) }
        Curve(run, 200)
    }
    val timings = run.timings().toList()
    Group {
        timings.forEachIndexed { i, (split, timing) ->
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(i, timings.size),
                colors = listColors(),
                // Zwei Standardabweichungen: Der wahre Wert liegt meist in diesem Bereich.
                supportingContent = if (timing.sigma.isNaN()) null else {
                    { Text(String.format(Language.locale, "±%.2f s", timing.sigma * 2)) }
                },
                trailingContent = {
                    Text(
                        (if (split.brakes) "${run.text(split)}  " else "") + "${SavedRun.seconds(timing.seconds)} s",
                        color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleLarge.digits()
                    )
                }
            ) { Text("${split.label} ${Units.name}") }
        }
    }
    if (timings.any { (split) -> Runs.usesRollout(split) }) {
        Soft(stringResource(R.string.rollout_used), Modifier.padding(horizontal = 4.dp))
    }
    if (run.rated) Quality(run)
    PowerEstimate.of(run, state.runs)?.let { PowerCard(it, onLoad) }
    val car = run.car
    if (car != null) InfoCard {
        Text(car.name, style = MaterialTheme.typography.titleMedium)
        val change = car.mod?.let { it.note.ifEmpty { stringResource(R.string.car_modified) } }
        Soft(listOfNotNull(car.specText.ifEmpty { null }, change).joinToString(" · "))
        car.zero?.let { Soft(stringResource(R.string.maker_zero_value, Garage.decimal(it, 1))) }
    }
    if (state.cars.isNotEmpty()) LinkItem(stringResource(if (car == null) R.string.car_assign else R.string.car_reassign), onCar)
}

/** Ob der Lauf zählt, dazu GPS und Steigung. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Quality(run: SavedRun) = Group {
    val road = run.info.road ?: return@Group
    val slope = road.grade?.let { "${slopeText(LocalContext.current, it)} ±${Garage.decimal(road.gradeSigma * 100, 1)}" }
    val rows = listOf(
        stringResource(R.string.verdict) to stringResource(if (run.valid) R.string.valid_run else R.string.invalid_run),
        "GPS" to "±${road.accuracy?.roundToInt()} m",
        stringResource(R.string.road) to (slope ?: stringResource(R.string.slope_unknown))
    )
    rows.forEachIndexed { i, (label, value) ->
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(i, rows.size), colors = listColors(),
            trailingContent = {
                val color = if (i > 0) MaterialTheme.colorScheme.onSurface else if (run.valid) goodColor else MaterialTheme.colorScheme.error
                Text(value, color = color, fontWeight = if (i == 0) FontWeight.SemiBold else null, style = MaterialTheme.typography.bodyLarge.digits())
            }
        ) { Text(label) }
    }
}

/** Etwa „5 °C, Wind 18 km/h (Station Ingolstadt, DWD)“. */
@Composable
private fun weatherText(weather: Weather): String {
    val wind = weather.wind?.let { stringResource(R.string.wind, "${Units.shown(it)}", Units.name) }
    val values = listOfNotNull("${weather.temperature.roundToInt()} °C", wind).joinToString()
    val station = weather.station ?: return "$values (DWD)"
    // Stationen heißen beim DWD teils „KOESCHING“
    val name = if (station != station.uppercase()) station else {
        Regex("(^|[\\s/(-])\\p{L}").replace(station.lowercase()) { it.value.uppercase() }
    }
    return stringResource(R.string.weather_station, values, name)
}

/** Auf 5 gerundet, genauer ist die Schätzung nicht. */
private fun roundPs(kw: Double) = (Garage.toPs(kw) / 5).roundToInt() * 5

/** Geschätzte Motorleistung mit Bereich, oder der Grund, warum es keine gibt. */
@Composable
private fun PowerCard(power: Power, onLoad: () -> Unit) = InfoCard {
    Text(stringResource(R.string.power_estimated), style = MaterialTheme.typography.titleMedium)
    if (power.missing != null) {
        Soft(stringResource(power.missing))
        return@InfoCard
    }
    Text("${roundPs(power.kw)} PS", style = MaterialTheme.typography.displaySmall.digits(), fontWeight = FontWeight.Bold)
    Text("${roundPs(power.low)}–${roundPs(power.high)} PS", style = MaterialTheme.typography.bodyLarge)
    val basis = stringResource(if (power.paired) R.string.power_both else R.string.power_full)
    Soft(listOfNotNull(basis, power.hint?.let { stringResource(it) }).joinToString(" "), Modifier.padding(top = 4.dp))
    TextButton(onLoad, Modifier.offset(x = (-12).dp)) { Text(stringResource(R.string.load_open)) }
}

/** Einzelne Zeile, die etwas öffnet. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LinkItem(text: String, onClick: () -> Unit) = SegmentedListItem(
    onClick = onClick, shapes = ListItemDefaults.segmentedShapes(0, 1), colors = listColors(),
    trailingContent = { Icon(painterResource(R.drawable.chevron_next), null) }
) { Text(text) }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SwitchItem(text: String, detail: String?, checked: Boolean, index: Int, count: Int, onChange: (Boolean) -> Unit) =
    SegmentedListItem(
        checked = checked, onCheckedChange = onChange,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = listColors(),
        supportingContent = detail?.let { { Text(it) } },
        trailingContent = { Switch(checked, null) }
    ) { Text(text) }

/** Verbundene Knöpfe, von denen genau einer gewählt ist. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> Choice(items: List<T>, chosen: T, onChoose: (T) -> Unit, label: @Composable (T) -> String) =
    Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        items.forEachIndexed { i, item ->
            ToggleButton(
                checked = item == chosen, onCheckedChange = { onChoose(item) },
                modifier = Modifier.weight(1f).height(48.dp),
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    items.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = ToggleButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceBright),
                contentPadding = PaddingValues(0.dp)
            ) { Text(label(item), maxLines = 1) }
        }
    }

class SettingsActions(
    val voice: (Boolean) -> Unit,
    val stopOnDisconnect: (Boolean) -> Unit,
    val idleMinutes: (Int) -> Unit,
    val wallpaper: (Boolean) -> Unit,
    val language: (String) -> Unit,
    val mph: (Boolean) -> Unit,
    val rollout: (Boolean) -> Unit,
    val demo: () -> Unit,
    val editCar: (Car) -> Unit,
    val addCar: () -> Unit,
    val carStart: () -> Unit,
    val newSplit: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsPage(state: UiState, padding: PaddingValues, actions: SettingsActions) = Page(padding) {
    Heading(stringResource(R.string.garage))
    GarageList(state.cars, actions.editCar, actions.addCar)

    Heading(stringResource(R.string.ranges))
    Group {
        state.splits.forEachIndexed { i, split ->
            val isMain = split == state.main
            SegmentedListItem(
                selected = isMain, onClick = { Runs.chooseMain(split) },
                shapes = ListItemDefaults.segmentedShapes(i, state.splits.size + 1),
                colors = listColors(),
                supportingContent = if (isMain) { { Text(stringResource(R.string.main_split)) } } else null,
                trailingContent = if (state.splits.size < 2) null else {
                    {
                        IconButton({ Runs.removeSplit(split) }) {
                            Icon(painterResource(R.drawable.close), stringResource(R.string.range_remove, split.label))
                        }
                    }
                }
            ) { Text("${split.label} ${Units.name}") }
        }
        SegmentedListItem(
            onClick = actions.newSplit,
            shapes = ListItemDefaults.segmentedShapes(state.splits.size, state.splits.size + 1),
            colors = listColors(),
            leadingContent = { Icon(painterResource(R.drawable.add), null) }
        ) { Text(stringResource(R.string.range_add)) }
    }
    Soft(stringResource(R.string.ranges_hint), Modifier.padding(horizontal = 4.dp))

    Heading(stringResource(R.string.unit))
    Choice(listOf(false, true), state.mph, actions.mph) { if (it) "mph" else "km/h" }
    SwitchItem(stringResource(R.string.rollout), stringResource(R.string.rollout_detail), state.rollout, 0, 1, actions.rollout)

    Heading(stringResource(R.string.in_car))
    Group {
        val count = if (state.carStart) 2 else 3
        SwitchItem(stringResource(R.string.voice), null, state.voice, 0, count, actions.voice)
        SwitchItem(stringResource(R.string.stop_on_disconnect), null, state.stopOnDisconnect, 1, count, actions.stopOnDisconnect)
        if (!state.carStart) {
            SegmentedListItem(
                onClick = actions.carStart, shapes = ListItemDefaults.segmentedShapes(2, count), colors = listColors(),
                supportingContent = { Text(stringResource(R.string.car_start_off)) },
                trailingContent = { Icon(painterResource(R.drawable.chevron_next), null) }
            ) { Text(stringResource(R.string.car_start_button)) }
        }
    }
    if (state.carStart) Soft(stringResource(R.string.car_start_on), Modifier.padding(horizontal = 4.dp))

    Heading(stringResource(R.string.idle_heading))
    Choice(IDLE_CHOICES, state.idleMinutes, actions.idleMinutes) {
        if (it == 0) stringResource(R.string.idle_never) else "$it"
    }

    Heading(stringResource(R.string.language))
    Choice(Language.CHOICES, state.language, actions.language) {
        when (it) {
            "de" -> "Deutsch"
            "en" -> "English"
            else -> stringResource(R.string.language_auto)
        }
    }

    if (canUseWallpaperColors) {
        Heading(stringResource(R.string.look))
        SwitchItem(
            stringResource(R.string.wallpaper), stringResource(R.string.wallpaper_detail), state.wallpaper, 0, 1, actions.wallpaper
        )
    }
    if (state.phase == Phase.OFF) LinkItem(stringResource(R.string.demo_play), actions.demo)
    Soft(stringResource(R.string.safety), Modifier.padding(horizontal = 4.dp))
    Soft(stringResource(R.string.weather_hint), Modifier.padding(horizontal = 4.dp))
}

data class Tab(val key: String, val title: Int, @param:DrawableRes val icon: Int)

val TABS = listOf(
    Tab("measure", R.string.car_tab_measure, R.drawable.tab_measure),
    Tab("speed", R.string.speed, R.drawable.tab_speed),
    Tab("runs", R.string.runs, R.drawable.tab_runs),
    Tab("settings", R.string.settings, R.drawable.tab_settings)
)
val IconSize = Modifier.size(24.dp)
