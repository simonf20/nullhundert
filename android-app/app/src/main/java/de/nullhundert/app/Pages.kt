package de.nullhundert.app

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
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
    color: Color = MaterialTheme.colorScheme.surfaceBright,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = CardDefaults.cardColors(containerColor = color)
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
    val description = stringResource(R.string.curve_description, run.result.topSpeed.toInt())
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

@Composable
private fun LiveCard() {
    var live by remember { mutableStateOf(Runs.live?.current()) }
    LaunchedEffect(Unit) {
        while (true) {
            live = Runs.live?.current()
            delay(50)
        }
    }
    val now = live ?: return
    val palette = cardPalette()
    val hint = stringResource(R.string.live_learning_short)
    val description = stringResource(R.string.live_description)
    InfoCard {
        Canvas(Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = description }) {
            drawIntoCanvas { LivePainter.phone(it.nativeCanvas, now, size.width, size.height, density, hint, palette) }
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

@Composable
fun MeasurePage(state: UiState, padding: PaddingValues, onOpen: (SavedRun) -> Unit) = Page(padding, bottom = 96) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val run = state.runs.firstOrNull()
    val ready = state.phase.canGo
    val color by animateColorAsState(if (ready) colors.primaryContainer else colors.surfaceBright, label = "Zustand")
    InfoCard(color = color) {
        Text(
            state.phase.title(context), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge
        )
        // Während des Laufs zählt nur das Tempo in der Live-Anzeige
        if (state.phase != Phase.RUNNING) {
            Hero(run?.headlineValue ?: "–", run?.headlineUnit ?: if (state.main.brakes) "m" else "s")
        }
        Text(state.phase.detail(context), style = MaterialTheme.typography.bodyLarge)
    }
    if (state.phase != Phase.OFF) LiveCard()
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
        Text("${run.headline.label} km/h", style = MaterialTheme.typography.titleMedium)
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
            ) { Text("${split.label} km/h") }
        }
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
            ) { Text("${split.label} km/h") }
        }
        SegmentedListItem(
            onClick = actions.newSplit,
            shapes = ListItemDefaults.segmentedShapes(state.splits.size, state.splits.size + 1),
            colors = listColors(),
            leadingContent = { Icon(painterResource(R.drawable.add), null) }
        ) { Text(stringResource(R.string.range_add)) }
    }
    Soft(stringResource(R.string.ranges_hint), Modifier.padding(horizontal = 4.dp))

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
    Tab("runs", R.string.runs, R.drawable.tab_runs),
    Tab("settings", R.string.settings, R.drawable.tab_settings)
)
val IconSize = Modifier.size(24.dp)
