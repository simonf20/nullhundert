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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.res.painterResource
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

private const val LEFT = 36f // dp
private const val RIGHT = 36f
private const val TOP = 10f
private const val BOTTOM = 24f
private const val LONG = 120 // s, ab hier stehen Minuten an der Achse

/** Name, Wert und Einheit aller Größen an einer Stelle. Die Strecke steht schon neben der Zeit. */
fun valuesAt(data: Channels, i: Int): List<Triple<Int, String, String>> =
    Kind.all(data).filter { it.key != "way" }.map { Triple(it.brief, signed(it.values[i.coerceIn(it.values.indices)], it.digits), it.unit) }

/** Eine Größe, die sich über die Zeit zeigen lässt. low bis high ist auf der Achse immer zu sehen. */
internal class Kind(
    val key: String, @param:StringRes val title: Int, val unit: String, val digits: Int, val light: Color, val dark: Color,
    val low: Double, val high: Double, val values: List<Double>
) {
    /** Kurzer Name, die Spalten im Diagramm sind schmal. */
    val brief get() = if (key == SPEED) R.string.speed_brief else if (key == ObdValue.CAR.key) R.string.obd_car_brief else title
    val basic get() = key in BASIC

    companion object {
        const val SPEED = "speed"
        const val G = "g"
        val BASIC = listOf(SPEED, G, "height", "way")

        /** Die wichtigsten Fahrzeugdaten haben feste Farben, die übrigen nehmen, was davon frei ist. Alle zusammen sind auch bei Rot-Grün-Schwäche zu unterscheiden. */
        private val OBD = mapOf(
            ObdValue.RPM to (0xFFD3121F to 0xFFFF3B3B), ObdValue.TORQUE to (0xFF1F7F86 to 0xFF4EEDFA),
            ObdValue.POWER to (0xFF4A4600 to 0xFFADF535), ObdValue.BOOST to (0xFF76007E to 0xFFE29AC3)
        )
        private val MORE = listOf(0xFF7A5230 to 0xFFFEE5B3, 0xFF7C7C84 to 0xFFC9C9D0, 0xFF2E9E6B to 0xFF3F9A70, 0xFFA86FCB to 0xFFC65BC4)

        private fun colorOf(key: ObdValue, keys: Set<ObdValue>): Pair<Long, Long> = OBD[key] ?: run {
            val free = OBD.filterKeys { it !in keys }.values + MORE
            free[keys.filter { it !in OBD }.indexOf(key).coerceAtLeast(0) % free.size]
        }

        fun all(data: Channels): List<Kind> = listOfNotNull(
            Kind(SPEED, R.string.speed, Units.name, 0, Color(0xFF0060DF), Color(0xFF4C9BFF), 0.0, 50.0, data.speed.map { Units.toUnit(it) }),
            Kind(G, R.string.g_force, "g", 2, Color(0xFFC86400), Color(0xFFFF9F0A), 0.0, 0.5, data.g),
            data.height?.let { Kind("height", R.string.height, "m", 1, Color(0xFF2E9E6B), Color(0xFF3F9A70), -2.0, 2.0, it) },
            Kind("way", R.string.way, "m", 0, Color(0xFFA86FCB), Color(0xFFC65BC4), 0.0, 20.0, data.way)
        ) + data.obd.map { (key, values) ->
            val (light, dark) = colorOf(key, data.obd.keys)
            Kind(key.key, key.title, key.unit, key.digits, Color(light), Color(dark), key.low, key.high, if (key == ObdValue.POWER) values.map(key::shown) else values)
        }
    }
}

/** Runde Teilung für eine Achse mit etwa vier Strichen. */
class Scale(values: List<Double>, low: Double, high: Double) {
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

internal fun signed(value: Double, digits: Int) =
    Garage.decimal(if (abs(value) < 0.5 * 10.0.pow(-digits)) 0.0 else value, digits).replace('-', '−')

/** Unterschied zur Differenzmarke, immer mit Vorzeichen. */
private fun change(value: Double, digits: Int) =
    if (abs(value) < 0.5 * 10.0.pow(-digits)) "±" + Garage.decimal(0.0, digits) else (if (value > 0) "+" else "") + signed(value, digits)

/** Kurze Zeiten in Sekunden, lange als Minuten:Sekunden. */
private fun timeText(seconds: Double, long: Boolean, digits: Int): String {
    if (!long) return signed(seconds, digits)
    val whole = seconds.roundToInt()
    return String.format(Locale.ROOT, "%d:%02d", whole / 60, whole % 60)
}

/** Punkt der Vergleichsfahrt: Stelle auf dem Raster, Wert und Weg in m. */
class GhostPoint(val x: Float, val value: Float, val way: Float)

/** own = Die gestrichelte Kurve gehört zu einer zweiten Fahrt und hat dieselbe Farbe. */
private class Series(val values: List<Double>, val color: Color, kind: Kind, val ghost: List<GhostPoint> = emptyList(), val own: Boolean = false) {
    val scale = Scale(if (own) values + ghost.map { it.value.toDouble() } else values, kind.low, kind.high)
}

/** Alle Größen einer zweiten Fahrt im Raster der ersten. start und zero sind die Stellen, an denen beide beginnen, step ist der Abstand der ersten. */
private fun ghostsOf(data: Channels, start: Float, zero: Float, step: Double): Map<String, List<GhostPoint>> = Kind.all(data).associate { kind ->
    kind.key to kind.values.mapIndexed { i, v -> GhostPoint(((i - start) * data.step / step).toFloat() + zero, v.toFloat(), data.way[i].toFloat()) }
}

/** Diagramm zu einem Lauf, ab dem Beginn des Abschnitts gezählt, gestrichelt der bisher beste Lauf. Von den Fahrzeugdaten nur die ausgewählten. */
@Composable
fun RunCharts(run: SavedRun, wanted: List<ObdValue>, part: Boolean, jump: Jump?, player: Player? = null) {
    val (start, stop) = run.span()
    val zero = Track.finer(run, start)
    val finish = Track.finer(run, stop)
    val data = remember(run, zero, wanted) { Track.channels(run, start, detail = true).only(wanted) }
    val best = run.best()
    val ghost = remember(best, zero, Units.mph) {
        if (best == null) emptyList() else {
            val from = best.crossingOf(run.headline)
            ghostsOf(Track.channels(best, from, detail = true).only(emptyList()), Track.finer(best, from), zero, data.step).getValue(Kind.SPEED)
        }
    }
    // Ein angetippter Abschnitt steht allein im Diagramm, mit etwas Rand
    val pad = max(2, ((finish - zero) * 0.08f).roundToInt())
    val from = if (part) max(0, zero.toInt() - pad) else 0
    val to = if (part) minOf(data.speed.size, finish.toInt() + pad + 2) else data.speed.size
    val seen = remember(data, from, to) { data.cut(from, to) }
    key(from, to, jump?.id) {
        // Ein angetippter Abschnitt oder Höchstwert setzt den Griff an seine Stelle
        LaunchedEffect(Unit) { player?.seek(jump?.at ?: finish) }
        Charts(
            seen, zero - from, (jump?.at ?: finish) - from, mapOf(Kind.SPEED to ghost.map { GhostPoint(it.x - from, it.value, it.way) }), listOfNotNull("speed", jump?.key).distinct(),
            axis = true, byDistance = run.headline.isWay, shared = player, offset = from, ghostName = best?.let { stringResource(R.string.dashed_best, it.date()) }
        )
    }
}

/** Zwei Fahrten in einem Diagramm, die zweite gestrichelt. Beide beginnen am Anfang ihres Abschnitts bei 0. front = 0 oder 1 hebt eine hervor, ihre Werte stehen darüber. */
@Composable
fun PairCharts(run: SavedRun, other: SavedRun, wanted: List<ObdValue>, front: Int) {
    val (start, stop) = run.span()
    val from = other.span().first
    val zero = Track.finer(run, start)
    val data = remember(run.time, start, wanted) { Track.channels(run, start, detail = true).only(wanted) }
    val ghosts = remember(run.time, other.time, start, wanted, Units.mph, Units.kw) {
        ghostsOf(Track.channels(other, from, detail = true).only(wanted), Track.finer(other, from), zero, data.step)
    }
    Charts(data, zero, Track.finer(run, stop), ghosts, axis = true, byDistance = run.headline.isWay, pair = true, front = front)
}

private fun Channels.cut(from: Int, to: Int) = Channels(
    step, speed.subList(from, to), g.subList(from, to), height?.subList(from, to), way.subList(from, to), obd.mapValues { it.value.subList(from, to) }
)

/** Mit dem Pedalweg statt des Werts vom Auto, sobald das Gaspedal angelernt ist */
fun Channels.travel(taught: Pair<Double, Double>?) =
    if (taught == null) this else Channels(step, speed, g, height, way, obd.mapValues { (key, values) -> if (key == ObdValue.PEDAL) values.map { PedalTeacher.share(taught, it) } else values })

/** Nur diese Fahrzeugdaten, in dieser Reihenfolge */
fun Channels.only(keys: List<ObdValue>) = Channels(step, speed, g, height, way, keys.mapNotNull { key -> obd[key]?.let { key to it } }.toMap())

/** Fahrzeugdaten eines Laufs mit Tempo, für die Motoranalyse. Vorausgewählt ist die wichtigste Größe der Gruppe, das Tempo dazu. */
@Composable
fun EngineCharts(run: SavedRun, keys: List<ObdValue>) {
    val data = remember(run.time, keys) { Track.channels(run, 0f, detail = true).only(keys) }
    Charts(data, start = (data.speed.size - 1) / 2f, picked = listOf(keys[0].key, Kind.SPEED), basic = listOf(Kind.SPEED))
}

/**
 * Diagramm mit freier Auswahl der Größen, darunter der Griff auf der Zeitachse.
 * shared ist die Stelle, die sich das Diagramm mit der Karte teilt. Es beginnt um offset Werte später.
 * ghosts sind Vergleichskurven je Größe. Mit pair gehören sie zu einer zweiten Fahrt. front = 0 oder 1 ist dann die hervorgehobene, darüber stehen ihre Werte und der Unterschied zur anderen.
 * axis erlaubt die Strecke als untere Achse, byDistance beginnt damit.
 * zero ist die Stelle mit Zeit 0, start die erste Stelle des Griffs, picked die Vorauswahl. basic sind die Größen außer den Fahrzeugdaten.
 */
@Composable
fun Charts(
    data: Channels, zero: Float = 0f, start: Float = 0f, ghosts: Map<String, List<GhostPoint>> = emptyMap(), picked: List<String> = listOf("speed"), basic: List<String> = listOf("speed", "g", "height", "way"),
    axis: Boolean = false, byDistance: Boolean = false, shared: Player? = null, offset: Int = 0, pair: Boolean = false, ghostName: String? = null, front: Int = 0
) {
    val count = data.speed.size
    val dark = isSystemInDarkTheme()
    val own = remember(data) { Player(count, data.step, Player.RUN, start) }
    val player = shared ?: own
    val handle = (player.at - if (shared != null) offset else 0).coerceIn(0f, count - 1f)
    val marker = handle.roundToInt().coerceIn(0, count - 1)
    var marked by rememberSaveable(count) { mutableStateOf<Int?>(null) } // Differenzmarke
    val mark = marked
    var byWay by rememberSaveable(byDistance) { mutableStateOf(byDistance) }
    val way = data.way.takeIf { axis && byWay }
    var mixed by rememberSaveable(picked) { mutableStateOf(picked) }
    val series = remember(data, dark, ghosts, Units.mph, Units.kw) {
        Kind.all(data).filter { !it.basic || it.key in basic }.map { it to Series(it.values, if (dark) it.dark else it.light, it, ghosts[it.key].orEmpty(), pair && it.key in ghosts) }
    }
    val long = (count - 1) * data.step > LONG
    val exact = if (data.step < 0.05) 2 else 1 // Nachkommastellen der Zeit, so fein wie die Kurve
    val time = timeText((marker - zero) * data.step, long, if (long) 1 else exact)
    // Die Zeile über den Werten zählt wie die untere Achse: in Sekunden oder in Metern
    val (placeText, placeUnit) = if (way != null) signed(way[marker], 0) to " m" else time to if (long) "" else " s"
    var closed by remember { mutableStateOf(Runs.chartsClosed) }

    /** Wert der zweiten Fahrt zur selben Zeit oder nach derselben Strecke. */
    fun twin(one: Series, spot: Int): Double? {
        val goal = way?.get(spot)?.toFloat() ?: spot.toFloat()
        fun at(p: GhostPoint) = if (way != null) p.way else p.x
        val n = one.ghost.indexOfFirst { at(it) >= goal }
        return if (n < 0 || (n == 0 && at(one.ghost[0]) > goal + 1)) null else one.ghost[n].value.toDouble()
    }
    val colors = MaterialTheme.colorScheme

    Column(Modifier.padding(top = 10.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Row {
                Text(stringResource(R.string.at_time), Modifier.alignByBaseline().padding(end = 5.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(placeText, Modifier.alignByBaseline(), fontWeight = FontWeight.Bold, maxLines = 1, style = MaterialTheme.typography.titleLarge.digits())
                if (placeUnit.isNotEmpty()) Text(placeUnit, Modifier.alignByBaseline(), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
            }
            Text(
                when {
                    mark == null -> ""
                    way != null -> change(way[marker] - way[mark], 0) + " m"
                    long -> (if (marker < mark) "−" else "+") + timeText(abs(marker - mark) * data.step, true, 1)
                    else -> change((marker - mark) * data.step, exact) + " s"
                },
                Modifier.weight(1f), colors.primary, maxLines = 1, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium.digits()
            )
            FilledTonalButton({ marked = if (mark == null) marker else null }) {
                Text(stringResource(if (mark == null) R.string.mark_set else R.string.mark_remove))
            }
        }
        HorizontalDivider(Modifier.padding(bottom = 10.dp))
        // Alle Werte in drei gleich breiten Spalten
        val wide = 3
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (row in series.chunked(wide)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((kind, one) in row) {
                        val back = one.own && front == 1 // Die zweite Fahrt steht vorn
                        val mine = one.values[marker]
                        val theirs = if (one.own) twin(one, marker) else null
                        val now = if (back) theirs else mine
                        val before = mark?.let { if (back) twin(one, it) else one.values[it] }
                        val rest = if (back) mine else theirs
                        ValueCell(
                            kind, one, now, if (now == null || before == null) null else change(now - before, kind.digits), series.size > 1 && kind.key in mixed,
                            if (!one.own) null else if (now == null || rest == null) "–" else change(now - rest, kind.digits)
                        )
                    }
                    repeat(wide - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        val palette = cardPalette()
        // Sind die gewählten Größen nicht dabei, etwa bei einem anderen Lauf, steht das Tempo da
        val shown = series.filter { it.first.key in mixed }.ifEmpty { series.take(1) }.map { it.second }
        if (ghostName != null && Kind.SPEED in mixed) Text("┄ $ghostName", Modifier.padding(top = 10.dp), colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Canvas(Modifier.fillMaxWidth().padding(top = 10.dp).height(210.dp)) { plot(shown, zero, data.step, marker, mark, palette, colors.primary, way, if (pair && front == 1) shown.map { twin(it, marker) } else null) }
        val label = stringResource(R.string.moment)
        Slider(
            if (way == null) handle else shareOf(way, marker.toFloat()), {
                val next = if (way == null) it else (way.indexOfFirst { m -> m >= way.first() + it * (way.last() - way.first()) }.takeIf { i -> i >= 0 } ?: (count - 1)).toFloat()
                player.seek(next + if (shared != null) offset else 0)
            },
            Modifier.fillMaxWidth().padding(start = LEFT.dp, end = RIGHT.dp).holdsPage().semantics {
                contentDescription = label
                stateDescription = placeText + placeUnit
            },
            valueRange = 0f..(if (way == null) count - 1f else 1f)
        )
        if (axis) Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            for ((name, on) in listOf(R.string.time to false, R.string.way to true)) Box(
                Modifier.height(34.dp).clip(CircleShape).background(if (byWay == on) colors.surfaceContainerHigh else Color.Transparent)
                    .selectable(byWay == on, role = Role.RadioButton) { byWay = on }.padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(stringResource(name), color = if (byWay == on) colors.onSurface else colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
            }
        }
        if (series.size > 1) {
            HorizontalDivider()
            FoldRow(closed) {
                closed = it
                Runs.chartsClosed = it
            }
        }
        if (series.size > 1 && !closed) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (row in series.chunked(3)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for ((kind, one) in row) {
                            val on = kind.key in mixed
                            Box(
                                Modifier.weight(1f).height(34.dp).clip(CircleShape).background(colors.surfaceContainerHigh)
                                    .border(2.dp, if (on) one.color else Color.Transparent, CircleShape)
                                    .toggleable(on, role = Role.Checkbox) { mixed = if (it) mixed + kind.key else (mixed - kind.key).ifEmpty { mixed } }
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    stringResource(kind.brief), color = if (on) one.color else colors.onSurfaceVariant, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                        if (row.size < 3 && series.size > 3) Spacer(Modifier.weight((3 - row.size).toFloat()))
                    }
                }
            }
        }
    }
}

/** Zeile, die die Auswahl der Werte ein- und ausklappt */
@Composable
private fun FoldRow(closed: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().height(44.dp).clickable(role = Role.Button) { onChange(!closed) }, verticalAlignment = Alignment.CenterVertically
) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Text(stringResource(R.string.chart_values), Modifier.weight(1f), soft, style = MaterialTheme.typography.labelLarge)
    Icon(painterResource(R.drawable.chevron_down), null, Modifier.size(20.dp).rotate(if (closed) 0f else 180f), soft)
}

/** Nur die Kurven mit dem Strich an der Stelle des Players, für die große Karte. Antippen wählt die Größen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlainChart(data: Channels, zero: Float, player: Player) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    val dark = isSystemInDarkTheme()
    val colors = MaterialTheme.colorScheme
    val palette = cardPalette()
    var mixed by rememberSaveable { mutableStateOf(listOf(Kind.SPEED)) }
    val series = remember(data, dark, Units.mph, Units.kw) { Kind.all(data).map { it to Series(it.values, if (dark) it.dark else it.light, it) } }
    val shown = series.filter { it.first.key in mixed }.map { it.second }
    val spot = player.at.roundToInt().coerceIn(0, data.speed.size - 1)
    // Eine Zeile mit den Werten im Diagramm, bei mehr als vier die zuletzt gewählten
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val row = mixed.takeLast(4).mapNotNull { key -> series.find { it.first.key == key } }
        for ((kind, one) in row) Column(Modifier.weight(1f).then(if (kind.key == ObdValue.POWER.key) Modifier.clickable(role = Role.Button, onClick = Units::turnPower) else Modifier)) {
            Text(stringResource(kind.brief), color = one.color, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
            Row {
                Text(signed(kind.values[spot], kind.digits), Modifier.alignByBaseline(), maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium.digits())
                Text(" ${kind.unit}", Modifier.alignByBaseline(), colors.onSurfaceVariant, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall)
            }
        }
        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
    }
    Canvas(Modifier.fillMaxWidth().height(150.dp)) { plot(shown, zero, data.step, spot, null, palette, colors.primary) }
    var closed by remember { mutableStateOf(Runs.chartsClosed) }
    FoldRow(closed) {
        closed = it
        Runs.chartsClosed = it
    }
    if (!closed) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((kind, one) in series) {
            val on = kind.key in mixed
            Box(
                Modifier.height(32.dp).clip(CircleShape).background(colors.surfaceContainerHigh).border(1.5.dp, if (on) one.color else Color.Transparent, CircleShape)
                    .toggleable(on, role = Role.Checkbox) { mixed = if (it) mixed + kind.key else (mixed - kind.key).ifEmpty { mixed } }.padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) { Text(stringResource(kind.brief), color = if (on) one.color else colors.onSurfaceVariant, maxLines = 1, style = MaterialTheme.typography.labelMedium) }
        }
    }
}

/** on = Die Größe steht gerade im Diagramm, dann liegt sie auf einer Fläche in ihrer Farbe. second ist der Unterschied zur anderen Fahrt. Ein Tipp auf die Leistung wechselt die Einheit. */
@Composable
private fun RowScope.ValueCell(kind: Kind, one: Series, now: Double?, difference: String?, on: Boolean, second: String?) = Cell(
    stringResource(kind.brief), now?.let { signed(it, kind.digits) } ?: "–", kind.unit, one.color,
    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).then(if (kind.key == ObdValue.POWER.key) Modifier.clickable(role = Role.Button, onClick = Units::turnPower) else Modifier).background(if (on) one.color.copy(alpha = if (isSystemInDarkTheme()) 0.2f else 0.12f) else Color.Transparent, RoundedCornerShape(12.dp)).padding(horizontal = 8.dp, vertical = 5.dp),
    difference, on, second
)

@Composable
private fun Cell(label: String, value: String, unit: String, color: Color, modifier: Modifier, difference: String?, on: Boolean, second: String?) = Column(modifier) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(label, color = if (on) MaterialTheme.colorScheme.onSurface else soft, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
    }
    Row {
        Text(
            value, Modifier.alignByBaseline(), maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.titleMedium.digits()
        )
        Text(" $unit", Modifier.alignByBaseline(), soft, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
    }
    if (second != null) Text("Δ $second", color = soft, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium.digits())
    if (difference != null) Text(difference, color = MaterialTheme.colorScheme.primary, maxLines = 1, style = MaterialTheme.typography.labelLarge.digits())
}

private val EVERY = listOf(0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 30.0, 60.0, 120.0, 300.0, 600.0, 1200.0, 1800.0)

private val APART = listOf(2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000, 5000) // m

/** Anteil der ganzen Strecke an einer Stelle des Rasters. */
private fun shareOf(way: List<Double>, i: Float): Float {
    val at = i.toInt().coerceIn(0, way.size - 1)
    val next = way[min(at + 1, way.size - 1)]
    return ((way[at] + (next - way[at]) * (i - at) - way.first()) / max(1.0, way.last() - way.first())).toFloat().coerceIn(0f, 1f)
}

/** Die erste Größe steht an der linken Achse, die zweite an der rechten. mark ist die Stelle der Differenzmarke. Mit way zählt die untere Achse Meter statt Sekunden. */
private fun DrawScope.plot(series: List<Series>, zero: Float, step: Double, marker: Int, mark: Int?, palette: Palette, accent: Color, way: List<Double>? = null, twins: List<Double?>? = null) {
    val count = series.firstOrNull()?.values?.size ?: return
    val left = LEFT * density
    val right = size.width - RIGHT * density
    val top = TOP * density
    val bottom = size.height - BOTTOM * density
    fun place(share: Float) = left + (right - left) * share
    fun x(i: Float) = place(if (way != null) shareOf(way, i) else i / max(1, count - 1))
    fun y(one: Series, v: Double) = (bottom - (bottom - top) * (v - one.scale.min) / (one.scale.max - one.scale.min)).toFloat()

    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12 * density
        typeface = Faces.normal
    }
    fun write(text: String, x: Float, y: Float, color: Int, align: Paint.Align) {
        paint.color = color
        paint.textAlign = align
        drawIntoCanvas { it.nativeCanvas.drawText(text, x, y, paint) }
    }

    val grid = Color(palette.line)
    val at = x(marker.toFloat())
    val from = mark?.let { x(it.toFloat()) }
    if (from != null) drawRect(accent.copy(alpha = 0.12f), Offset(min(from, at), top), Size(abs(at - from), bottom - top))
    series.take(2).forEachIndexed { side, one ->
        for (value in one.scale.marks) {
            val level = y(one, value)
            if (side == 0) drawLine(grid, Offset(left, level), Offset(right, level), density)
            val color = if (series.size > 1) one.color.toArgb() else palette.soft
            val text = signed(value, one.scale.digits)
            if (side == 0) write(text, left - 6 * density, level + 4 * density, color, Paint.Align.RIGHT)
            else write(text, right + 6 * density, level + 4 * density, color, Paint.Align.LEFT)
        }
    }
    val seconds = (count - 1) * step
    val meters = if (way != null) way.last() - way.first() else 0.0
    // Teilung der unteren Achse, über der Zeit oder über der Strecke
    val ticks = ArrayList<Pair<Float, String>>()
    if (way != null) {
        val apart = APART.find { meters / it <= 6 } ?: 10_000
        var tick = ceil(way.first() / apart) * apart
        while (tick <= way.last() + 1e-6) {
            ticks += place(((tick - way.first()) / max(1.0, meters)).toFloat()) to "${tick.roundToInt()}"
            tick += apart
        }
    } else {
        val every = EVERY.find { seconds / it <= 6 } ?: 3600.0
        var tick = ceil(-zero * step / every) * every
        while (tick <= seconds - zero * step + 1e-6) {
            ticks += x((tick / step + zero).toFloat()) to timeText(tick, seconds > LONG, if (every < 1) 1 else 0)
            tick += every
        }
    }
    for ((at, text) in ticks) {
        drawLine(grid, Offset(at, top), Offset(at, bottom), density)
        write(text, at, size.height - 4 * density, palette.soft, Paint.Align.CENTER)
    }

    for (one in series) {
        val ghost = Path()
        var drawing = false
        for (p in one.ghost) {
            val share = if (way != null) ((p.way - way.first()) / max(1.0, meters)).toFloat() else p.x / max(1, count - 1)
            if (share !in 0f..1f || p.value > one.scale.max) continue
            if (drawing) ghost.lineTo(place(share), y(one, p.value.toDouble())) else ghost.moveTo(place(share), y(one, p.value.toDouble()))
            drawing = true
        }
        val dash = PathEffect.dashPathEffect(floatArrayOf((if (twins != null) 7 else 4) * density, 5 * density))
        if (drawing) drawPath(ghost, if (!one.own) Color(palette.ghost) else if (twins != null) one.color else one.color.copy(alpha = 0.5f), style = Stroke((if (twins != null) 3 else 2) * density, cap = StrokeCap.Round, pathEffect = dash))
    }
    for (one in series) {
        val path = Path()
        one.values.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(0f), y(one, v)) else path.lineTo(x(i.toFloat()), y(one, v)) }
        // Fläche nur bei einer einzelnen Größe, sonst verdecken sie sich
        if (series.size == 1 && twins == null && one.scale.min == 0.0 && one.values.size > 1) {
            val area = Path().apply { addPath(path); lineTo(x(one.values.lastIndex.toFloat()), bottom); lineTo(x(0f), bottom); close() }
            drawPath(area, Brush.verticalGradient(listOf(one.color.copy(alpha = 0.34f), one.color.copy(alpha = 0.02f)), top, bottom))
        }
        drawPath(path, if (twins != null) one.color.copy(alpha = 0.5f) else one.color, style = Stroke((if (twins != null) 2 else 3) * density, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    if (mark != null && from != null) {
        drawLine(accent, Offset(from, top), Offset(from, bottom), 2 * density, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5 * density, 4 * density)))
        if (twins == null) for (one in series) drawCircle(accent, 4 * density, Offset(from, y(one, one.values[mark])))
    }
    drawLine(Color(palette.ink), Offset(at, top), Offset(at, bottom), 1.5f * density)
    series.forEachIndexed { i, one ->
        val center = Offset(at, y(one, twins?.getOrNull(i) ?: one.values[marker]))
        drawCircle(Color(palette.ground), 5.5f * density, center)
        drawCircle(one.color, 5.5f * density, center, style = Stroke(3 * density))
    }
}
