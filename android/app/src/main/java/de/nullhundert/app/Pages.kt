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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import kotlinx.coroutines.delay

/** Alles, was die Seiten zeigen. Bei jeder Änderung in Runs neu gelesen. */
class UiState(
    val phase: Phase,
    val runs: List<SavedRun>,
    val splits: List<Split>,
    val main: Split,
    val voice: Boolean,
    val stopOnDisconnect: Boolean,
    val idleMinutes: Int,
    val wallpaper: Boolean,
    val language: String,
    val mph: Boolean,
    val rollout: Boolean,
    val carStart: Boolean
)

val IDLE_CHOICES = listOf(2, 5, 10, 20, 30, 0)
private val CardShape = RoundedCornerShape(28.dp)
private val TileShape = RoundedCornerShape(20.dp)

private fun TextStyle.digits() = copy(fontFeatureSettings = "tnum")

private fun format(pattern: String, time: Long): String = SimpleDateFormat(pattern, Language.locale).format(Date(time))

@Composable
private fun Page(padding: PaddingValues, bottom: Int = 24, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(padding)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottom.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

@Composable
private fun InfoCard(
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
private fun Soft(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Heading(text: String) = Text(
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
    val better = (run.gap() ?: 0.0) < 0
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

/** Nur das Tempo, so groß wie möglich. */
@Composable
fun SpeedPage(padding: PaddingValues, read: () -> Live?) {
    val live = rememberLive(read)?.takeIf { it.gps }
    val waiting = stringResource(R.string.phase_no_gps)
    BoxWithConstraints(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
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
private fun StateCard(look: StateLook, title: String, detail: String, number: @Composable () -> Unit) {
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
                    title, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium
                )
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
    val run = state.runs.firstOrNull()
    val running = state.phase == Phase.RUNNING
    StateCard(stateLook(state.phase, state.wallpaper), state.phase.title(context), state.phase.detail(context)) {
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
                stringResource(R.string.last_run, run.headline.label), Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium
            )
            Icon(painterResource(R.drawable.chevron_next), null, tint = colors.onSurfaceVariant)
        }
        Comparison(run)
        Curve(run, 160)
    }
    for (pair in run.timings().keys.filter { it != run.headline }.take(4).chunked(2)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (split in pair) {
                Card(Modifier.weight(1f), shape = TileShape, colors = CardDefaults.cardColors(colors.surfaceBright)) {
                    Value(split.label, run.text(split), Modifier.padding(16.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun listColors() = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright)

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), content = content)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RunsPage(state: UiState, padding: PaddingValues, onOpen: (SavedRun) -> Unit) = Page(padding) {
    val best = state.splits.mapNotNull { split -> Runs.bestRun(split)?.let { split to it.text(split) } }
    if (state.runs.isEmpty()) InfoCard { Soft(stringResource(R.string.runs_empty)) }
    if (best.isNotEmpty()) InfoCard {
        Text(stringResource(R.string.best_values), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        for (part in best.chunked(3)) {
            Row(Modifier.padding(top = 12.dp)) {
                for ((split, text) in part) Value(split.label, text, Modifier.weight(1f))
                if (part.size < 3) Spacer(Modifier.weight((3 - part.size).toFloat()))
            }
        }
    }
    for ((day, list) in state.runs.groupBy { dayName(it.time) }) {
        Heading(day)
        Group {
            list.forEachIndexed { i, run ->
                SegmentedListItem(
                    onClick = { onOpen(run) },
                    shapes = ListItemDefaults.segmentedShapes(i, list.size),
                    colors = listColors(),
                    supportingContent = { Text(stringResource(R.string.clock, format("HH:mm", run.time))) },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
fun RunPage(run: SavedRun, padding: PaddingValues) = Page(padding) {
    InfoCard {
        Text("${run.headline.label} ${Units.name}", style = MaterialTheme.typography.titleMedium)
        Hero(run.headlineValue, run.headlineUnit)
        Comparison(run)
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
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SwitchItem(text: String, detail: String?, checked: Boolean, index: Int, count: Int, onChange: (Boolean) -> Unit) =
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
private fun <T> Choice(items: List<T>, chosen: T, onChoose: (T) -> Unit, label: @Composable (T) -> String) =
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
    val carStart: () -> Unit,
    val newSplit: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsPage(state: UiState, padding: PaddingValues, actions: SettingsActions) = Page(padding) {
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
    Soft(stringResource(R.string.unit_hint), Modifier.padding(horizontal = 4.dp))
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
    Soft(stringResource(R.string.language_hint), Modifier.padding(horizontal = 4.dp))

    if (canUseWallpaperColors) {
        Heading(stringResource(R.string.look))
        SwitchItem(
            stringResource(R.string.wallpaper), stringResource(R.string.wallpaper_detail), state.wallpaper, 0, 1, actions.wallpaper
        )
    }
    Soft(stringResource(R.string.safety), Modifier.padding(horizontal = 4.dp, vertical = 12.dp))
}

data class Tab(val key: String, val title: Int, @param:DrawableRes val icon: Int)

val TABS = listOf(
    Tab("measure", R.string.car_tab_measure, R.drawable.tab_measure),
    Tab("speed", R.string.speed, R.drawable.tab_speed),
    Tab("runs", R.string.runs, R.drawable.tab_runs),
    Tab("settings", R.string.settings, R.drawable.tab_settings)
)
val IconSize = Modifier.size(24.dp)
