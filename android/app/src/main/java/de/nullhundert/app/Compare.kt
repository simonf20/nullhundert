package de.nullhundert.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

// Ansicht „Vergleich“ der Analyse, gleich wie vergleich.js in der iPhone-App: zwei Fahrten nebeneinander, die zweite ist überall gestrichelt.

/** Eine Zeile im Vergleich. more = mehr ist besser, null = weder noch, least = ab diesem Unterschied zählt es. */
internal class Versus(val name: String, val a: Double?, val b: Double?, val unit: String, val digits: Int, val more: Boolean?, val least: Double = 0.0) {
    private val step get() = 10.0.pow(digits)
    private val difference get() = ((a!! * step).roundToInt() - (b!! * step).roundToInt()) / step // aus den gezeigten Werten, sonst passt sie manchmal nicht dazu
    private val level get() = abs(difference) < 0.5 / step

    /** Beide Werte und der Unterschied */
    val texts get() = listOf(number(a!!, digits), number(b!!, digits), if (level) "±0" else (if (difference > 0) "+" else "") + number(difference, digits))

    /** Ob der Unterschied für die erste Fahrt gut ist, null = zu klein oder weder noch */
    val good get() = if (more == null || level || abs(difference) < least) null else (difference > 0) == more
}

/** Bei diesen Werten sagt das Mittel mehr als der höchste. */
private val AVERAGED = setOf(
    ObdValue.TIMING, ObdValue.MIX, ObdValue.LAMBDA, ObdValue.TRIM_SHORT, ObdValue.TRIM_LONG, ObdValue.VOLT, ObdValue.TANK, ObdValue.ETHANOL, ObdValue.BATTERY, ObdValue.OUTSIDE
)

private fun number(value: Double, digits: Int) = Garage.decimal(value, digits).replace('-', '−')

/** Die beiden Fahrten: gewählt, sonst die der Analyse oder die neueste, dazu die passendste andere. */
fun pairOf(state: UiState, engine: Long, first: Long, second: Long): Pair<SavedRun?, SavedRun?> {
    val all = state.analysed.map { it.about(Runs.rangeFocus) }
    val a = all.find { it.time == first } ?: all.find { it.time == engine } ?: all.firstOrNull(Motor::hasEngine) ?: all.firstOrNull() ?: return null to null
    val rest = all.filter { it.time != a.time }
    val b = rest.find { it.time == second } ?: rest.find { it.info.demo == a.info.demo && Spots.alike(a, it) }
        ?: Motor.partnerFor(a, rest) { each -> each.takeIf { it.valid }?.measure(a.headline) } ?: rest.firstOrNull()
    return a to b
}

/** Strich wie in den Diagrammen */
@Composable
private fun Mark(dashed: Boolean, color: Color) = Row(Modifier.width(24.dp), Arrangement.spacedBy(3.dp)) {
    for (width in if (dashed) listOf(6, 6, 6) else listOf(24)) Box(Modifier.size(width.dp, 3.dp).background(color, CircleShape))
}

/** Legende im Vergleich: Antippen hebt eine der beiden Fahrten hervor. front = 0 oder 1 */
@Composable
internal fun RunChips(front: Int, onFront: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.padding(top = 8.dp).offset(x = (-8).dp), Arrangement.spacedBy(6.dp)) {
        for (n in 0..1) Row(
            Modifier.height(36.dp).clip(CircleShape).background(if (front == n) colors.surfaceContainerHigh else Color.Transparent).selectable(front == n, role = Role.RadioButton) { onFront(n) }.padding(horizontal = 12.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically
        ) {
            Mark(n > 0, if (front == n) colors.primary else colors.onSurfaceVariant)
            Text(stringResource(R.string.run_number, n + 1), color = if (front == n) colors.onSurface else colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Eine Tabelle des Vergleichs. unit = Einheit der Spalten, eine andere steht hinter dem Namen. */
internal class PairTable(val key: String, val title: String, val rows: List<Versus>, val note: String?, val unit: String)

/** Fahrzeugdaten, die beide Fahrten haben, soweit sie in den Einstellungen gewählt sind */
internal fun sharedValues(a: SavedRun, b: SavedRun) = Runs.obdValues.filter { it in a.info.obd && it in b.info.obd }

/** Ob sich das Fahrzeug zwischen beiden Fahrten geändert hat */
internal fun modified(a: SavedRun, b: SavedRun) = a.info.car?.mod != b.info.car?.mod

/** Wie gut sich beide Fahrten nach ihrem Startpunkt vergleichen lassen. null ohne Ort. */
internal fun placeNote(context: Context, a: SavedRun, b: SavedRun) = Spots.apart(a, b)?.let { (meters, sameWay) ->
    if (!sameWay) context.getString(R.string.compare_turned) else if (meters <= 50) context.getString(R.string.compare_same, meters)
    else context.getString(R.string.compare_apart, Spots.distance(meters.toDouble()))
}

/** Alle Tabellen des Vergleichs, für die Ansicht und den Bericht. x und y = Auswertung beider Motoren oder null */
internal fun pairTables(context: Context, a: SavedRun, b: SavedRun, x: EngineInfo?, y: EngineInfo?): List<PairTable> = buildList {
    fun table(key: String, title: String, rows: List<Versus>, note: String? = null, unit: String = "") {
        val seen = rows.filter { it.a != null && it.b != null && it.a.isFinite() && it.b.isFinite() }
        if (seen.isNotEmpty()) add(PairTable(key, title, seen, note, unit))
    }
    val twin = b.about(a.headline)
    val ups = Runs.splits.filter { !it.brakes }
    fun seconds(run: SavedRun, split: Split) = run.about(split).takeIf { it.has(split) }?.measure(split)
    val wanted = sharedValues(a, b)
    table(
        "times", context.getString(R.string.times),
        ups.map { Versus(it.title, seconds(a, it), seconds(b, it), "s", 2, false, 0.05) } +
            Runs.splits.filter { it.brakes }.map { Versus(it.title, seconds(a, it), seconds(b, it), "m", 1, false, 0.5) },
        if (Runs.rollout) context.getString(R.string.rollout_used) else null, "s"
    )
    table("ways", context.getString(R.string.ways), ups.filter { !it.isWay }.map { Versus(it.title, a.way(it), b.way(it), "m", 1, false, 0.5) }, unit = "m")
    fun roll(run: SavedRun) = if (Runs.rollout) run.rollout else 0.0
    val marks = b.marks().toMap()
    val there = context.getString(R.string.speed_there)
    table("marks", context.getString(R.string.by_way), a.marks().flatMap { (name, x) ->
        val y = marks[name] ?: return@flatMap emptyList()
        listOf(
            Versus(name, x.seconds - roll(a), y.seconds - roll(b), "s", 2, false, 0.05),
            Versus(there, Units.toUnit(x.kmh), Units.toUnit(y.kmh), Units.name, 1, true, 0.5)
        )
    }, unit = "s")
    val tens = b.steps().associateBy { it.first }
    table("steps", context.getString(R.string.steps), a.steps().map { (label, x) -> Versus("$label ${Units.name}", x - roll(a), tens[label]?.second?.minus(roll(b)), "s", 2, false, 0.05) }, unit = "s")
    table("stepWays", context.getString(R.string.step_ways), a.steps().map { (label, _, way) -> Versus("$label ${Units.name}", way, tens[label]?.third, "m", 1, false, 0.5) }, unit = "m")
    val high = listOf(a, b).map { Maxima.of(listOf(it)) }
    // Drehmoment und Leistung folgen dem Schalter in der Leistungskurve
    fun Maxima.whole(key: ObdValue) = if (Runs.grossCurve) gross[key] else null
    fun Maxima.top(key: ObdValue) = if (key == ObdValue.TORQUE || key == ObdValue.POWER) whole(key) ?: obd[key] else null
    fun general(run: SavedRun, key: ObdValue) = CarData.travel(run, key).let { if (key in AVERAGED) it.average() else it.max() }
    // Bei Drehmoment und Leistung steht dabei, ob die Reibung im Motor abgezogen ist
    val texts = context.getString(R.string.less_friction) to context.getString(R.string.with_friction)
    fun kind(key: ObdValue): String {
        if (key != ObdValue.TORQUE && key != ObdValue.POWER) return ""
        val net = listOf(a, b).mapIndexed { i, run -> high[i].whole(key) == null && (run.info.net || (run.car?.ccm ?: 0) > 0) }
        return if (net[0] == net[1]) ", " + (if (net[0]) texts.first else texts.second) else ""
    }
    table(
        "peaks", context.getString(R.string.peaks),
        Force.single(Runs.seenForces).map { force ->
            fun of(m: Maxima) = when (force) {
                Force.SPEED -> Units.toUnit(m.speed)
                Force.GAS -> m.gas
                Force.BRAKE -> m.brake
                else -> m.side
            }
            Versus(context.getString(force.title), of(high[0]), of(high[1]), if (force == Force.SPEED) Units.name else "g", if (force == Force.SPEED) 0 else 2, null)
        } + wanted.filter { it != ObdValue.GEAR && it != ObdValue.CAR }.map {
            Versus(context.getString(if (it in AVERAGED) R.string.value_mean else R.string.value_max, context.getString(it.title)) + kind(it), it.shown(high[0].top(it) ?: general(a, it)), it.shown(high[1].top(it) ?: general(b, it)), it.unit, it.digits, null)
        }
    )

    // Angaben des Fahrzeugs je nach Schalter in der Leistungskurve mit oder ohne Reibung, aus der Fahrt immer ohne
    val less = listOf(a, b).map { if ((it.car?.ccm ?: 0) > 0) !Runs.grossCurve else it.info.net }
    val told = x?.measured == true && y?.measured == true && less[0] == less[1]
    fun reported(name: Int) = context.getString(name).let { if (told) context.getString(R.string.via_obd, it) + ", " + context.getString(if (less[0]) R.string.less_friction else R.string.with_friction) else it }
    table(
        "engine", context.getString(R.string.engine_word), listOf(
            Versus(context.getString(R.string.power_driven) + ", " + context.getString(R.string.less_friction), driven(a)?.let(Units::toPower), driven(twin)?.let(Units::toPower), Units.powerName, 0, true, 10.0),
            Versus(reported(R.string.power), x?.peakPower?.value?.let(Units::toPower), y?.peakPower?.value?.let(Units::toPower), Units.powerName, 0, true, 5.0),
            Versus(if (x?.electric == true) context.getString(R.string.wheel_torque) else reported(R.string.torque), x?.peakTorque?.value, y?.peakTorque?.value, "Nm", 0, true, 8.0),
            Versus(context.getString(R.string.obd_boost), x?.boost?.max, y?.boost?.max, "bar", 2, null),
            Versus(context.getString(R.string.boost_time), x?.boost?.build, y?.boost?.build, "s", 1, false, 0.15),
            Versus(context.getString(R.string.detail_intake), a.info.obd[ObdValue.INTAKE]?.first()?.value, b.info.obd[ObdValue.INTAKE]?.first()?.value, "°C", 0, null),
            Versus(context.getString(R.string.shift_duration), x?.shiftTime, y?.shiftTime, "s", 2, false, 0.05)
        ), if (modified(a, b)) context.getString(R.string.comparison_tuned) else null
    )
    if (x != null && y != null) {
        table("shifts", context.getString(R.string.shift_points), x.shifts.mapNotNull { one ->
            y.shifts.find { it.from == one.from && it.to == one.to }?.let { Versus("${one.from ?: "?"} → ${one.to ?: "?"}", one.rpm, it.rpm, ObdValue.RPM.unit, 0, null) }
        }, unit = ObdValue.RPM.unit)
    }
}

/** Die Einheit der Spalten steht oben, eine andere in Klammern hinter dem Namen */
@Composable
private fun Table(table: PairTable) {
    val unit = table.unit
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    InfoCard {
        Text(table.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        HorizontalDivider(Modifier.padding(top = 10.dp, bottom = 6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Spacer(Modifier.weight(2.7f))
            for (name in listOf(stringResource(R.string.run_number, 1), stringResource(R.string.run_number, 2), "Δ")) {
                Text(if (unit.isEmpty()) name else "$name\n[$unit]", Modifier.weight(1f), soft, textAlign = TextAlign.End, maxLines = 2, style = MaterialTheme.typography.labelMedium)
            }
        }
        table.rows.forEachIndexed { i, row ->
            if (i > 0) HorizontalDivider()
            Row((if (row.unit == Units.powerName) Modifier.clickable(role = Role.Button, onClick = Units::turnPower) else Modifier).padding(vertical = 8.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(buildAnnotatedString {
                    append(row.name)
                    if (row.unit.isNotEmpty() && row.unit != unit) withStyle(SpanStyle(fontSize = 11.sp)) { append(" [${row.unit.replace("/", "\u2060/\u2060")}]") }
                }, Modifier.weight(2.7f), soft, maxLines = 3, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp))
                row.texts.forEachIndexed { n, value ->
                    val ink = if (n < 2) MaterialTheme.colorScheme.onSurface else row.good.let { if (it == null) soft else if (it) goodColor else torqueColor }
                    Text(
                        value, Modifier.weight(1f), ink, textAlign = TextAlign.End, maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium.digits()
                    )
                }
            }
        }
        if (table.note != null) Soft(table.note, Modifier.padding(top = 6.dp))
    }
}

/** onPick(0 oder 1, Lauf) wählt eine der Fahrten. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CompareView(state: UiState, a: SavedRun?, b: SavedRun?, onPick: (Int, SavedRun) -> Unit, onSwap: () -> Unit, onShare: (String) -> Unit, onDemo: () -> Unit) {
    if (a == null || b == null) {
        InfoCard {
            Text(stringResource(R.string.compare_title), style = MaterialTheme.typography.titleMedium)
            Soft(stringResource(R.string.compare_two), Modifier.padding(top = 4.dp))
        }
        LinkItem(stringResource(R.string.motor_demo), onDemo)
        return
    }
    val changed = modified(a, b)
    val blue = MaterialTheme.colorScheme.primary
    val choices = state.analysed.map { it.about(Runs.rangeFocus) }.take(30)
    val same = stringResource(R.string.spot_same)
    Group {
        listOf(a, b).forEachIndexed { n, run ->
            var open by remember { mutableStateOf(false) }
            Box {
                SegmentedListItem(
                    onClick = { open = true }, shapes = ListItemDefaults.segmentedShapes(n, 3), colors = listColors(),
                    leadingContent = { Mark(n > 0, blue) },
                    supportingContent = { Text(run.date() + if (changed) ", ${stateName(run)}" else "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingContent = { Icon(painterResource(R.drawable.chevron_down), null) }
                ) { Text(run.starred + "${run.headline.label}, ${run.headlineValue} ${run.headlineUnit}", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                DropdownMenu(open, { open = false }) {
                    for (each in choices) RunItem(each, each.time == run.time, if (n > 0 && each.time != a.time && Spots.alike(a, each)) same else null) {
                        open = false
                        onPick(n, each)
                    }
                }
            }
        }
        SegmentedListItem(onClick = onSwap, shapes = ListItemDefaults.segmentedShapes(2, 3), colors = listColors()) { Text(stringResource(R.string.swap), color = blue) }
    }
    placeNote(LocalContext.current, a, b)?.let { Soft(it, Modifier.padding(horizontal = 4.dp)) }

    var front by rememberSaveable { mutableIntStateOf(0) } // hervorgehobene Fahrt in den Diagrammen
    val motor = Motor.hasEngine(a) && Motor.hasEngine(b)
    val x = remember(a.time, state.cars, state.grossCurve, Runs.learned) { if (motor) engineOf(a) else null }
    val y = remember(b.time, state.cars, state.grossCurve, Runs.learned) { if (motor) engineOf(b) else null }
    if (x != null && y != null) {
        if (x.torque.isNotEmpty() && y.torque.isNotEmpty() && x.electric == y.electric) {
            PowerCurve(if (front == 0) a else b, if (front == 0) x else y, if (front == 0) y else x, grossCurve = state.grossCurve, front = front) { front = it }
        }
    }
    val wanted = sharedValues(a, b)
    InfoCard {
        Text(stringResource(R.string.courses), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        RunChips(front) { front = it }
        PairCharts(a, b, wanted, front)
    }

    val context = LocalContext.current
    for (table in pairTables(context, a, b, x, y)) Table(table)
    LinkItem(stringResource(R.string.ai_share)) { onShare(promptForPair(context, listOf(a, b), listOf(x, y))) }
    Soft(stringResource(R.string.ai_hint_pair), Modifier.padding(horizontal = 4.dp))
}
