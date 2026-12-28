package de.nullhundert.app

import android.graphics.Paint
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val LEFT = 36f // dp
private const val RIGHT = 36f
private const val TOP = 10f
private const val BOTTOM = 24f
private const val LONG = 120 // s, ab hier stehen Minuten an der Achse

/** Eine Größe, die sich über die Zeit zeigen lässt. low bis high ist auf der Achse immer zu sehen. */
private class Kind(
    val key: String, @param:StringRes val title: Int, val unit: String, val digits: Int, val light: Color, val dark: Color,
    val low: Double, val high: Double, val values: List<Double>
) {
    val basic get() = key in BASIC

    companion object {
        const val SPEED = "speed"
        const val G = "g"
        val BASIC = listOf(SPEED, G, "height", "way")

        /** Farben der Fahrzeugdaten, der Reihe nach */
        private val OBD = listOf(
            0xFFC4281C to 0xFFFF9A91, 0xFF00707A to 0xFF4FD5E0, 0xFFA3195B to 0xFFFF7DB4, 0xFF5B5F00 to 0xFFD3D84A,
            0xFF3D4F9E to 0xFFA9B6FF, 0xFF6B4A2B to 0xFFD9AE84
        )

        fun all(data: Channels): List<Kind> = listOfNotNull(
            Kind(SPEED, R.string.speed, Units.name, 0, Color(0xFF0060DF), Color(0xFFAFC6FF), 0.0, 50.0, data.speed.map { Units.toUnit(it) }),
            Kind(G, R.string.g_force, "g", 2, Color(0xFFB35A00), Color(0xFFFF9F0A), 0.0, 0.5, data.g),
            data.height?.let { Kind("height", R.string.height, "m", 1, Color(0xFF1B7A35), Color(0xFF7BDB8E), -2.0, 2.0, it) },
            Kind("way", R.string.way, "m", 0, Color(0xFF7A3FC2), Color(0xFFD3B4FF), 0.0, 20.0, data.way)
        ) + data.obd.entries.mapIndexed { i, (key, values) ->
            val (light, dark) = OBD[i % OBD.size]
            Kind(key.key, key.title, key.unit, key.digits, Color(light), Color(dark), key.low, key.high, values)
        }
    }
}

/** Runde Teilung für eine Achse mit etwa vier Strichen. */
private class Scale(values: List<Double>, low: Double, high: Double) {
    private val step: Double
    val min: Double
    val max: Double
    val marks: List<Double>
    val digits: Int

    init {
        val least = min(low, values.min())
        val most = max(high, values.max())
        val raw = (most - least) / 4
        val power = 10.0.pow(floor(log10(raw)))
        step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * power }.first { it >= raw * 0.999 }
        min = floor(least / step + 1e-9) * step
        marks = generateSequence(min) { it + step }.takeWhile { it < most + step * 0.999 }.map { Math.round(it / step) * step }.toList()
        max = marks.last()
        digits = (0..1).find { abs(step * 10.0.pow(it) - Math.round(step * 10.0.pow(it))) < 1e-6 } ?: 2
    }
}

private fun signed(value: Double, digits: Int) =
    Garage.decimal(if (abs(value) < 0.5 * 10.0.pow(-digits)) 0.0 else value, digits).replace('-', '−')

/** Kurze Zeiten in Sekunden, lange als Minuten:Sekunden. */
private fun timeText(seconds: Double, long: Boolean, digits: Int): String {
    if (!long) return signed(seconds, digits)
    val whole = seconds.roundToInt()
    return String.format(Locale.ROOT, "%d:%02d", whole / 60, whole % 60)
}

private class Series(val values: List<Double>, val color: Color, kind: Kind, val ghost: List<Offset> = emptyList()) {
    val scale = Scale(values, kind.low, kind.high)
}

/** Diagramme zu einem Lauf, ab dem Beginn des Abschnitts gezählt, gestrichelt der bisher beste Lauf. */
@Composable
fun RunCharts(run: SavedRun) {
    val (zero, finish) = run.span()
    val data = remember(run, zero) { Track.channels(run, zero) }
    val best = run.best()
    val shift = if (best != null) zero - best.crossingOf(run.headline) else 0f
    val ghost = best?.result?.curve.orEmpty().mapIndexed { i, v -> Offset(i + shift, Units.toUnit(v.toDouble()).toFloat()) }
    Charts(data, zero, finish, ghost)
}

/**
 * Eine Seite je Größe zum Durchwischen, zuletzt eine mit freier Auswahl. Darunter der Griff auf der Zeitachse.
 * zero ist die Stelle mit Zeit 0, start die erste Stelle des Griffs.
 */
@Composable
fun Charts(data: Channels, zero: Float = 0f, start: Float = 0f, ghost: List<Offset> = emptyList()) {
    val count = data.speed.size
    val dark = isSystemInDarkTheme()
    val scope = rememberCoroutineScope()
    var handle by remember(data) { mutableFloatStateOf(start.coerceIn(0f, count - 1f)) }
    val marker = handle.roundToInt().coerceIn(0, count - 1)
    var mixed by rememberSaveable { mutableStateOf(listOf(Kind.SPEED, Kind.G)) }
    val series = remember(data, dark, ghost, Units.mph) {
        Kind.all(data).map { it to Series(it.values, if (dark) it.dark else it.light, it, if (it.key == Kind.SPEED) ghost else emptyList()) }
    }
    val pager = rememberPagerState { series.size + 1 }
    val long = (count - 1) * data.step > LONG
    val time = timeText((marker - zero) * data.step, long, 1)
    val colors = MaterialTheme.colorScheme

    Column(Modifier.padding(top = 14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Cell(stringResource(R.string.time), time, if (long) "" else "s", colors.onSurfaceVariant, Modifier.weight(0.85f))
            for ((kind, one) in series.filter { it.first.basic }) ValueCell(kind, one, marker)
        }
        val extras = series.filter { !it.first.basic }
        val wide = if (extras.size == 4) 4 else 3
        for (row in extras.chunked(wide)) {
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((kind, one) in row) ValueCell(kind, one, marker)
                if (row.size < wide && extras.size > wide) Spacer(Modifier.weight((wide - row.size).toFloat()))
            }
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            val page = pager.currentPage
            Text(
                stringResource(series.getOrNull(page)?.first?.title ?: R.string.own_chart), Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium
            )
            for (i in 0..series.size) {
                val name = stringResource(series.getOrNull(i)?.first?.title ?: R.string.own_chart)
                Box(
                    Modifier.size(20.dp, 36.dp).clickable(onClickLabel = name) { scope.launch { pager.animateScrollToPage(i) } }
                        .semantics { contentDescription = name },
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.size(8.dp).background(if (i == page) colors.primary else colors.outlineVariant, CircleShape))
                }
            }
        }
        HorizontalPager(pager) { page ->
            val shown = series.getOrNull(page)?.let { listOf(it.second) }
                ?: series.filter { it.first.key in mixed }.map { Series(it.second.values, it.second.color, it.first) }
            val palette = cardPalette()
            Canvas(Modifier.fillMaxWidth().height(210.dp)) { plot(shown, zero, data.step, marker, palette) }
        }
        val label = stringResource(R.string.moment)
        Slider(
            handle, { handle = it },
            Modifier.fillMaxWidth().padding(start = LEFT.dp, end = RIGHT.dp).semantics {
                contentDescription = label
                stateDescription = if (long) time else "$time s"
            },
            valueRange = 0f..count - 1f
        )
        if (pager.currentPage == series.size) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (row in series.chunked(4)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for ((kind, one) in row) {
                            val on = kind.key in mixed
                            Box(
                                Modifier.weight(1f).height(44.dp).clip(CircleShape).background(colors.surfaceContainer)
                                    .border(2.dp, if (on) one.color else Color.Transparent, CircleShape)
                                    .toggleable(on, role = Role.Checkbox) { mixed = if (it) mixed + kind.key else (mixed - kind.key).ifEmpty { mixed } }
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    stringResource(kind.title), color = if (on) one.color else colors.onSurfaceVariant, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                        if (row.size < 4 && series.size > 4) Spacer(Modifier.weight((4 - row.size).toFloat()))
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.ValueCell(kind: Kind, one: Series, marker: Int) = Cell(
    stringResource(kind.title), signed(one.values[marker], kind.digits), kind.unit, one.color,
    Modifier.weight(if (kind.key == Kind.SPEED || kind.key == ObdValue.RPM.key) 1.35f else 1f)
)

@Composable
private fun Cell(label: String, value: String, unit: String, color: Color, modifier: Modifier) = Column(modifier) {
    Text(label, color = color, maxLines = 1, style = MaterialTheme.typography.labelMedium)
    Row {
        Text(
            value, Modifier.alignByBaseline(), maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.titleMedium.digits()
        )
        Text(
            " $unit", Modifier.alignByBaseline(), MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

private val EVERY = listOf(0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 30.0, 60.0, 120.0, 300.0, 600.0, 1200.0, 1800.0)

/** Die erste Größe steht an der linken Achse, die zweite an der rechten. */
private fun DrawScope.plot(series: List<Series>, zero: Float, step: Double, marker: Int, palette: Palette) {
    val count = series.firstOrNull()?.values?.size ?: return
    val left = LEFT * density
    val right = size.width - RIGHT * density
    val top = TOP * density
    val bottom = size.height - BOTTOM * density
    fun x(i: Float) = left + (right - left) * i / max(1, count - 1)
    fun y(one: Series, v: Double) = (bottom - (bottom - top) * (v - one.scale.min) / (one.scale.max - one.scale.min)).toFloat()

    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12 * density }
    fun write(text: String, x: Float, y: Float, color: Int, align: Paint.Align) {
        paint.color = color
        paint.textAlign = align
        drawIntoCanvas { it.nativeCanvas.drawText(text, x, y, paint) }
    }

    val grid = Color(palette.line)
    series.take(2).forEachIndexed { side, one ->
        for (mark in one.scale.marks) {
            val at = y(one, mark)
            if (side == 0) drawLine(grid, Offset(left, at), Offset(right, at), density)
            val color = if (series.size > 1) one.color.toArgb() else palette.soft
            val text = signed(mark, one.scale.digits)
            if (side == 0) write(text, left - 6 * density, at + 4 * density, color, Paint.Align.RIGHT)
            else write(text, right + 6 * density, at + 4 * density, color, Paint.Align.LEFT)
        }
    }
    val seconds = (count - 1) * step
    val every = EVERY.find { seconds / it <= 6 } ?: 3600.0
    var tick = ceil(-zero * step / every) * every
    while (tick <= seconds - zero * step + 1e-6) {
        val text = timeText(tick, seconds > LONG, if (every < 1) 1 else 0)
        write(text, x((tick / step + zero).toFloat()), size.height - 4 * density, palette.soft, Paint.Align.CENTER)
        tick += every
    }

    for (one in series) {
        val ghost = Path()
        var drawing = false
        for (p in one.ghost) {
            if (p.x < 0 || p.x > count - 1 || p.y > one.scale.max) continue
            if (drawing) ghost.lineTo(x(p.x), y(one, p.y.toDouble())) else ghost.moveTo(x(p.x), y(one, p.y.toDouble()))
            drawing = true
        }
        val dash = PathEffect.dashPathEffect(floatArrayOf(4 * density, 5 * density))
        if (drawing) drawPath(ghost, Color(palette.ghost), style = Stroke(2 * density, cap = StrokeCap.Round, pathEffect = dash))
    }
    for (one in series) {
        val path = Path()
        one.values.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(0f), y(one, v)) else path.lineTo(x(i.toFloat()), y(one, v)) }
        drawPath(path, one.color, style = Stroke(3 * density, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    val at = x(marker.toFloat())
    drawLine(Color(palette.ink), Offset(at, top), Offset(at, bottom), 1.5f * density)
    for (one in series) {
        val center = Offset(at, y(one, one.values[marker]))
        drawCircle(Color(palette.ground), 5.5f * density, center)
        drawCircle(one.color, 5.5f * density, center, style = Stroke(3 * density))
    }
}
