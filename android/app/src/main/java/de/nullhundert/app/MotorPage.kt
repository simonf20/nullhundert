package de.nullhundert.app

import android.content.Context
import android.graphics.Paint
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

// Seite „Analyse“, gleich wie motorseite.js und motortext.js in der iPhone-App

private fun number(value: Double, digits: Int = 0) = Garage.decimal(value, digits).replace('-', '−')
private fun round50(rpm: Double) = (rpm / 50).roundToInt() * 50
private val rpmUnit get() = ObdValue.RPM.unit

/** Wertet einen Lauf aus. codes = gespeicherte Fehler, null = unbekannt. */
fun engineOf(run: SavedRun, codes: List<String>? = null): EngineInfo {
    val kg = run.car?.current?.kg?.let { it + 75 * ((run.info.load?.people ?: 1) - 1) + (run.info.load?.extra ?: 0.0) }
    val ccm = if (Runs.netTorque && !run.info.net) run.car?.ccm ?: 0 else 0
    return Motor.analyse(run.result.curve, run.info.obd, kg, run.car?.fuel, codes, CarData.gears(run), ccm)
}

@StringRes
private fun codeName(code: String): Int? = when (code) {
    "P0299" -> R.string.code_p0299
    "P0234" -> R.string.code_p0234
    "P0171" -> R.string.code_p0171
    "P0172" -> R.string.code_p0172
    "P0420" -> R.string.code_p0420
    "P0300" -> R.string.code_p0300
    "P0087" -> R.string.code_p0087
    "P0128" -> R.string.code_p0128
    "P0325" -> R.string.code_p0325
    "P0016" -> R.string.code_valve
    "P0101" -> R.string.code_maf
    "P0113" -> R.string.code_intake
    "P0118" -> R.string.code_coolant
    "P0131" -> R.string.code_lambda
    "P0135" -> R.string.code_heater_front
    "P0141" -> R.string.code_heater_rear
    "P0236" -> R.string.code_boost
    "P0335" -> R.string.code_crank
    "P0340" -> R.string.code_cam
    "P0401" -> R.string.code_egr
    "P0442" -> R.string.code_leak_small
    "P0455" -> R.string.code_leak_large
    "P0500" -> R.string.code_speed
    "P0507" -> R.string.code_idle
    "P0562" -> R.string.code_volt
    "P0700" -> R.string.code_gearbox
    else -> null
}

private fun codeWords(context: Context, code: String): String? {
    val cylinder = Regex("P030([1-9])").matchEntire(code)?.groupValues?.get(1)
    return if (cylinder != null) context.getString(R.string.code_misfire, cylinder.toInt()) else codeName(code)?.let(context::getString)
}

private fun codeText(context: Context, code: String) = codeWords(context, code)?.let { "$code ($it)" } ?: code

/** Was der Code bedeutet. Ohne bekannten Text der Bereich, zu dem er gehört. */
fun codeMeaning(context: Context, code: String): String = codeWords(context, code) ?: context.getString(
    when (code.first()) {
        'P' -> R.string.area_drive
        'C' -> R.string.area_chassis
        'B' -> R.string.area_body
        else -> R.string.area_network
    }
)

@StringRes
private fun title(key: CheckKey) = when (key) {
    CheckKey.CODES -> R.string.check_codes
    CheckKey.MIX -> R.string.check_mix
    CheckKey.MIX_GOAL -> R.string.check_mix_goal
    CheckKey.TRIM -> R.string.check_trim
    CheckKey.RETARD -> R.string.check_retard
    CheckKey.RAIL -> R.string.obd_rail
    CheckKey.COOLANT -> R.string.obd_coolant
    CheckKey.OIL -> R.string.check_oil
    CheckKey.INTAKE -> R.string.obd_intake
    CheckKey.CAT -> R.string.check_cat
    CheckKey.VOLT -> R.string.obd_volt
    CheckKey.TRIM_FULL -> R.string.check_trim_full
    CheckKey.BOOST_GOAL -> R.string.check_boost_goal
    CheckKey.THROTTLE -> R.string.obd_throttle
    CheckKey.TORQUE_GOAL -> R.string.check_torque_goal
    CheckKey.EXHAUST -> R.string.check_exhaust
    CheckKey.TREND -> R.string.check_trend
}

/** Der Satz zu einem Hinweis. */
private fun checkText(context: Context, check: Check): String {
    val good = check.state == CheckState.GOOD
    val x = check.value
    val y = check.extra
    return when (check.key) {
        CheckKey.CODES -> if (check.codes.isEmpty()) context.getString(R.string.codes_none) else check.codes.joinToString { codeText(context, it) }
        CheckKey.MIX -> context.getString(if (good) R.string.mix_good else R.string.mix_lean, number(x, 2))
        CheckKey.MIX_GOAL -> context.getString(R.string.mix_goal, number(x, 2), number(y, 2))
        CheckKey.TRIM -> context.getString(if (good) R.string.trim_good else R.string.trim_much, number(x, 1))
        CheckKey.RETARD -> if (good) context.getString(R.string.retard_none) else if (check.count > 1) {
            context.getString(R.string.retard_often, check.count, number(x), "${round50(y)}", rpmUnit)
        } else context.getString(R.string.retard_some, number(x), "${round50(y)}", rpmUnit)
        CheckKey.TRIM_FULL -> context.getString(if (good) R.string.trim_good else if (x > 0) R.string.trim_lean else R.string.trim_rich, number(x, 1))
        CheckKey.BOOST_GOAL -> context.getString(if (good) R.string.boost_goal_good else R.string.boost_goal_low, number(x, 2), number(y, 2))
        CheckKey.THROTTLE -> if (good) context.getString(R.string.throttle_good) else context.getString(R.string.throttle_closes, number(y), number(x))
        CheckKey.TORQUE_GOAL -> context.getString(if (good) R.string.torque_goal_good else R.string.torque_goal_low, number(x), number(y))
        CheckKey.EXHAUST -> context.getString(R.string.up_to, number(x))
        CheckKey.TREND -> context.getString(if (good) R.string.trend_good else R.string.trend_low, (if (x > 0) "+" else "") + number(x, 1), check.count)
        CheckKey.RAIL -> context.getString(if (good) R.string.rail_good else R.string.rail_drop, number(x), number(y))
        CheckKey.COOLANT, CheckKey.OIL -> if (!good && y < 70) context.getString(R.string.still_cold, number(y)) else {
            context.getString(if (good) R.string.up_to else R.string.too_hot, number(x))
        }
        CheckKey.INTAKE -> context.getString(if (good) R.string.intake_good else R.string.intake_hot, number(y), number(x))
        CheckKey.CAT -> context.getString(R.string.up_to, number(x))
        CheckKey.VOLT -> "${number(x, 1)}–${number(y, 1)} V"
    }
}

private fun shiftName(shift: Shift) = "${shift.from ?: "?"} → ${shift.to ?: "?"}"

/** Der Text zum Teilen mit einer KI: Frage, Auto, Kennwerte und Messwerte als Tabelle. */
fun promptFor(context: Context, run: SavedRun, info: EngineInfo): String = buildString {
    fun row(name: Int, value: String?) = value?.let { appendLine("${context.getString(name)}: $it") }
    appendLine(context.getString(R.string.ai_prompt)).appendLine()
    run.car?.let { car ->
        val specs = car.current
        row(
            R.string.car_word,
            listOfNotNull(
                car.name, car.year?.toString(), if (car.ccm > 0) "${car.ccm} cm³" else null, specs.kw?.let { "${it.roundToInt()} kW" }, specs.nm?.let { "${it.roundToInt()} Nm" },
                specs.kg?.let { "${it.roundToInt()} kg" }, car.mod?.let { it.note.ifEmpty { context.getString(R.string.car_modified) } }
            ).joinToString()
        )
    }
    row(R.string.run_word, "${run.headline.title}, ${run.headlineValue} ${run.headlineUnit}")
    run.info.weather?.let { row(R.string.obd_outside, "${number(it.temperature)} °C") }
    info.peakPower?.let { row(if (info.measured) R.string.power_ecu else R.string.power_guess, "${number(it.value)} PS, ${it.rpm} $rpmUnit") }
    info.peakTorque?.let { row(R.string.torque, "${number(it.value)} Nm, ${info.plateau?.first}–${info.plateau?.second} $rpmUnit") }
    for (s in info.shifts) row(R.string.shift_word, "${shiftName(s)}, ${Units.shown(s.kmh)} ${Units.name}, ${number(s.rpm)} $rpmUnit")
    for (c in info.checks) row(title(c.key), checkText(context, c))
    appendLine()
    val channels = Track.channels(run, 0f)
    val keys = run.info.obd.keys.toList()
    appendLine((listOf("s", "km/h") + keys.map { key -> context.getString(key.title) + if (key.unit.isEmpty()) "" else " [${key.unit}]" }).joinToString(";"))
    // Fünf Zeilen pro Sekunde, bei langen Läufen weniger, damit der Text handlich bleibt
    val every = max(2, (channels.speed.size + 159) / 160)
    for (i in channels.speed.indices step every) {
        fun plain(v: Double, digits: Int) = String.format(java.util.Locale.ROOT, "%.${digits}f", v)
        appendLine((listOf(plain(i * 0.1, 1), plain(channels.speed[i], 1)) + keys.map { plain(channels.obd.getValue(it)[i], it.digits) }).joinToString(";"))
    }
}.trimEnd()

private val TORQUE = Color(0xFFB35A00) to Color(0xFFFF9F0A)
private val POWER = Color(0xFF0060DF) to Color(0xFF4C9BFF)

/** Orange, das sich auch auf hellen Kacheln gut lesen lässt. */
private val torqueColor @Composable get() = if (isSystemInDarkTheme()) TORQUE.second else TORQUE.first

@Composable
private fun Title(text: String, modifier: Modifier = Modifier) = Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)

/** Drehzahlbereich des Diagramms */
private fun spanOf(info: EngineInfo, other: EngineInfo?): Pair<Int, Int> {
    val rpms = (info.torque + other?.torque.orEmpty()).map { it.rpm }
    return rpms.min() / 1000 * 1000 to (rpms.max() + 999) / 1000 * 1000
}

/** Diagramm mit Griff: Darüber stehen die Werte an seiner Drehzahl, mit Vergleichsfahrt auch deren Unterschied. */
@Composable
private fun PowerChart(info: EngineInfo, other: EngineInfo?, start: Int) {
    var at by remember(info) { mutableIntStateOf(start) }
    val (from, to) = spanOf(info, other)
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val dark = isSystemInDarkTheme()
    InnerTile {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("$at $rpmUnit", Modifier.weight(1.1f).alignByBaseline(), soft, maxLines = 1, softWrap = false, style = MaterialTheme.typography.bodyMedium.digits())
            for ((rows, unit, color) in listOf(Triple(EngineInfo::torque, "Nm", TORQUE), Triple(EngineInfo::power, "PS", POWER))) {
                val mine = Motor.curveAt(rows(info), at.toDouble()) ?: 0.0
                val gap = other?.let { Motor.curveAt(rows(it), at.toDouble()) }?.let { mine.roundToInt() - it.roundToInt() }
                Text(
                    buildAnnotatedString {
                        append("${number(mine)} $unit")
                        if (gap != null) withStyle(SpanStyle(soft, 12.sp, FontWeight.Normal)) { append(" " + (if (gap > 0) "+" else if (gap == 0) "±" else "") + number(gap.toDouble())) }
                    },
                    Modifier.weight(1f).alignByBaseline(), if (dark) color.second else color.first, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
                    style = MaterialTheme.typography.bodyLarge.digits()
                )
            }
        }
    }
    PowerPlot(info, other, at.toDouble())
    val label = stringResource(R.string.obd_rpm)
    Slider(
        at.toFloat(), { at = ((it / 50).roundToInt() * 50).coerceIn(info.torque.first().rpm, info.torque.last().rpm) },
        Modifier.fillMaxWidth().padding(horizontal = 40.dp).holdsPage().semantics { contentDescription = label }, valueRange = from.toFloat()..to.toFloat()
    )
}

/** Leistung und Drehmoment über der Drehzahl, gestrichelt der Vergleichslauf. at = Drehzahl, an der der Griff steht. */
@Composable
private fun PowerPlot(info: EngineInfo, other: EngineInfo?, at: Double) {
    val dark = isSystemInDarkTheme()
    val colors = listOf(TORQUE, POWER).map { if (dark) it.second else it.first }
    val palette = cardPalette()
    val description = stringResource(R.string.power_plot)
    Canvas(Modifier.fillMaxWidth().height(230.dp).semantics { contentDescription = description }) { plot(info, other, at, colors, palette) }
}

private fun DrawScope.plot(info: EngineInfo, other: EngineInfo?, at: Double, colors: List<Color>, palette: Palette) {
    val all = listOf(info.torque + other?.torque.orEmpty(), info.power + other?.power.orEmpty())
    val (from, to) = spanOf(info, other)
    val scales = all.map { rows -> Scale(rows.map { it.value }, 0.0, 100.0) }
    val side = 40 * density
    val bottom = size.height - 26 * density
    fun x(rpm: Int) = side + (size.width - 2 * side) * (rpm - from) / (to - from)
    fun y(v: Double, scale: Scale) = (bottom - (bottom - 14 * density) * (v - scale.min) / (scale.max - scale.min)).toFloat()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12 * density
        typeface = Faces.normal
    }
    fun write(text: String, x: Float, y: Float, color: Int, align: Paint.Align) {
        paint.color = color
        paint.textAlign = align
        drawIntoCanvas { it.nativeCanvas.drawText(text, x, y, paint) }
    }
    for (mark in scales[0].marks) {
        val level = y(mark, scales[0])
        drawLine(Color(palette.line), Offset(side, level), Offset(size.width - side, level), density)
        write(number(mark), side - 6 * density, level + 4 * density, colors[0].toArgb(), Paint.Align.RIGHT)
    }
    for (mark in scales[1].marks) write(number(mark), size.width - side + 6 * density, y(mark, scales[1]) + 4 * density, colors[1].toArgb(), Paint.Align.LEFT)
    for (rpm in from..to step if (to - from > 6000) 2000 else 1000) {
        drawLine(Color(palette.line), Offset(x(rpm), 14 * density), Offset(x(rpm), bottom), density)
        write("$rpm", x(rpm), size.height - 6 * density, palette.soft, Paint.Align.CENTER)
    }
    fun line(rows: List<RpmPoint>, i: Int, dashed: Boolean) {
        val path = Path()
        rows.forEachIndexed { n, p -> if (n == 0) path.moveTo(x(p.rpm), y(p.value, scales[i])) else path.lineTo(x(p.rpm), y(p.value, scales[i])) }
        val effect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(4 * density, 5 * density)) else null
        drawPath(path, colors[i], if (dashed) 0.7f else 1f, Stroke((if (dashed) 2 else 3) * density, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect))
    }
    if (other != null) {
        line(other.torque, 0, true)
        line(other.power, 1, true)
    }
    line(info.torque, 0, false)
    line(info.power, 1, false)
    val grip = x(at.roundToInt())
    drawLine(Color(palette.ink), Offset(grip, 14 * density), Offset(grip, bottom), 1.5f * density)
    listOf(info.torque, info.power).forEachIndexed { i, rows ->
        val center = Offset(grip, y(Motor.curveAt(rows, at) ?: return@forEachIndexed, scales[i]))
        drawCircle(Color(palette.ground), 5.5f * density, center)
        drawCircle(colors[i], 5.5f * density, center, style = Stroke(3 * density))
    }
}

@Composable
private fun RowScope.Legend(name: String, value: String, at: String, color: Pair<Color, Color>) = Column(Modifier.weight(1f)) {
    Text(name, color = if (isSystemInDarkTheme()) color.second else color.first, style = MaterialTheme.typography.labelLarge)
    Text(value, maxLines = 1, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge.digits())
    Soft(at)
}

@Composable
private fun PowerCurve(run: SavedRun, info: EngineInfo, other: EngineInfo?, heat: HeatEffect?, netTorque: Boolean) = InfoCard {
    Title(stringResource(R.string.power_curve))
    val torque = info.peakTorque
    val power = info.peakPower
    val plateau = info.plateau
    if (torque == null || power == null || plateau == null) {
        Soft(stringResource(R.string.power_missing))
        return@InfoCard
    }
    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalDivider()
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val span = if (plateau.first == plateau.second) "${plateau.first}" else "${plateau.first}–${plateau.second}"
            Legend(stringResource(R.string.torque), "${number(torque.value)} Nm", stringResource(R.string.at_rpm, span, rpmUnit), TORQUE)
            Legend(stringResource(R.string.obd_power), "${number(power.value)} PS", stringResource(R.string.at_rpm, "${power.rpm}", rpmUnit), POWER)
        }
        PowerChart(info, other, power.rpm)
        val known = (run.car?.ccm ?: 0) > 0
        val net = netTorque && known
        Soft(
            listOfNotNull(
                stringResource(if (!info.measured) R.string.power_from_weight else if (run.info.net) R.string.power_net else if (net) R.string.power_less_friction else R.string.power_reported),
                if (other != null) stringResource(R.string.power_dashed) else null,
                if (heat != null && heat.per10 < -1) stringResource(R.string.power_heat, number(-heat.per10), heat.count) else null,
                if (info.measured && !run.info.net && !known) stringResource(R.string.friction_needs_ccm) else null
            ).joinToString(" ")
        )
        if (info.measured && !run.info.net && known) SwitchLine(stringResource(R.string.friction_switch), net) { Runs.netTorque = it }
    }
}

@Composable
private fun stateColor(state: CheckState) = when (state) {
    CheckState.GOOD -> goodColor
    CheckState.WATCH -> zoneColor(Zone.IN)
    CheckState.BAD -> MaterialTheme.colorScheme.error
}

/** Hinweise zum Zustand. Auffälliges steht oben, der Rest klappt auf. */
@Composable
private fun Health(checks: List<Check>) {
    var open by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val odd = checks.filter { it.state != CheckState.GOOD }.sortedByDescending { it.state }
    val fine = checks.filter { it.state == CheckState.GOOD }
    InfoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title(stringResource(R.string.condition), Modifier.weight(1f))
            if (odd.isEmpty() && fine.isNotEmpty()) Text(stringResource(R.string.state_good), color = goodColor, style = MaterialTheme.typography.labelLarge)
        }
        if (checks.isEmpty()) Soft(stringResource(R.string.condition_none))
        for (check in odd + if (open) fine else emptyList()) {
            Row(Modifier.padding(top = 12.dp).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.padding(top = 7.dp).size(10.dp).background(stateColor(check.state), CircleShape))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(title(check.key)), style = MaterialTheme.typography.bodyLarge)
                    Soft(checkText(context, check))
                }
                if (check.state != CheckState.GOOD) {
                    Text(stringResource(if (check.state == CheckState.BAD) R.string.state_bad else R.string.state_watch), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        if (fine.isNotEmpty()) {
            TextButton({ open = !open }, contentPadding = PaddingValues(0.dp)) {
                Text(if (open) stringResource(R.string.show_less) else if (fine.size == 1) stringResource(R.string.fine_one) else stringResource(R.string.fine_more, fine.size))
            }
        }
    }
}

@Composable
private fun Shifts(info: EngineInfo) {
    val time = info.shiftTime ?: return
    // Alle Balken haben dieselbe Skala, damit sie sich vergleichen lassen
    val all = info.shifts.flatMap { listOfNotNull(it.rpm.toDouble(), it.best?.rpm?.toDouble()) }
    val low = all.min() * 0.6
    val high = all.max() * 1.04
    fun place(rpm: Double) = ((rpm - low) / (high - low)).toFloat()
    InfoCard(inset = 14) {
        Row(Modifier.padding(start = 6.dp, end = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Title(stringResource(R.string.shift_points), Modifier.weight(1f))
            Soft(if (time < 0.05) stringResource(R.string.shift_quick) else stringResource(R.string.shift_time, number(time, 1)))
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (shift in info.shifts) InnerTile {
                val best = shift.best
                val early = best != null && best.rpm - shift.rpm > 250
                val late = best != null && !best.late && shift.rpm - best.rpm > 250
                val color = if (best == null) MaterialTheme.colorScheme.primary else if (early || late) torqueColor else goodColor
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(shiftName(shift), Modifier.width(58.dp).alignByBaseline(), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium.digits())
                    Text(
                        "${number(shift.rpm)} $rpmUnit", Modifier.weight(1f).alignByBaseline(), fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.titleLarge.digits().copy(fontSize = 20.sp)
                    )
                    if (best != null) Text(
                        stringResource(if (early) R.string.shift_later else if (late) R.string.shift_earlier else R.string.shift_fits),
                        Modifier.alignByBaseline(), color, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium
                    )
                }
                GaugeBar(place(shift.rpm.toDouble()), best?.let { place(it.rpm.toDouble()) }, color)
                Row {
                    val load = shift.load?.let { ", ${stringResource(R.string.load_value, number(it))}" }.orEmpty()
                    Soft("${Units.shown(shift.kmh)} ${Units.name}$load", Modifier.weight(1f))
                    if (best != null) Soft(stringResource(if (best.late) R.string.shift_from else R.string.shift_ideal, "${best.rpm}"))
                }
            }
        }
        Soft(stringResource(R.string.shift_hint), Modifier.padding(start = 6.dp, end = 6.dp, top = 10.dp))
    }
}

/** Zeile mit Schalter in einer Karte. */
@Composable
private fun SwitchLine(text: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange), verticalAlignment = Alignment.CenterVertically
) {
    Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    Switch(on, null)
}

/** Schalter für die Empfehlung beim Fahren, darunter ihre Anzeige und woher die Schaltpunkte stammen. */
@Composable
private fun ShiftSwitch(run: SavedRun, info: EngineInfo, state: UiState, onTry: () -> Unit) {
    val saved = CarData.shiftTable(run)
    val points = remember(info) { Motor.shiftPoints(info, CarData.gears(run)) }
    val on = state.shiftOn && saved != null
    if (points.isEmpty() && !on) return
    InfoCard {
        SwitchLine(stringResource(R.string.shift_advice), on) {
            if (it) CarData.saveShifts(run, points)
            Runs.shiftOn = it
            if (it) onTry()
        }
        if (on && points.isNotEmpty() && saved.time != run.time) TextButton({
            CarData.saveShifts(run, points)
            Runs.shiftOn = true
        }, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.shift_take)) }
    }
    val kinds = ShiftKind.free(state.signal)
    if (on && kinds.size > 1) Choice(kinds, state.shiftKind.beside(state.signal), {
        Runs.shiftKind = it
        onTry()
    }) { stringResource(it.title) }
    Soft(stringResource(if (on) R.string.shift_advice_on else R.string.shift_advice_off), Modifier.padding(horizontal = 4.dp))
}

/** Kachel über die ganze Breite einer Karte. */
@Composable
private fun InnerTile(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(14.dp))
        .padding(horizontal = 12.dp, vertical = 9.dp).semantics(mergeDescendants = true) {}, content = content
)

/** Balken bis at mit einer Marke bei best, beide von 0 bis 1. */
@Composable
private fun GaugeBar(at: Float, best: Float?, color: Color) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val mark = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 4.dp).height(11.dp)) {
        val bar = 5.dp.toPx()
        val top = (size.height - bar) / 2
        val round = CornerRadius(bar / 2)
        drawRoundRect(track, Offset(0f, top), Size(size.width, bar), round)
        drawRoundRect(color, Offset(0f, top), Size(size.width * at, bar), round)
        if (best != null) drawRect(mark, Offset(size.width * best - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
    }
}

@Composable
private fun Boost(boost: BoostInfo) = InfoCard(inset = 14) {
    Title(stringResource(R.string.obd_boost), Modifier.padding(start = 6.dp, bottom = 8.dp))
    val facts = listOfNotNull(
        Fact(stringResource(R.string.boost_max), "${number(boost.max, 2)} bar"), Fact(stringResource(R.string.boost_at), "${round50(boost.rpm)} $rpmUnit"),
        boost.build?.let { Fact(stringResource(R.string.boost_build), "${number(it, 1)} s") },
        boost.buildRpm?.let { Fact(stringResource(R.string.boost_there), "${round50(it)} $rpmUnit") }
    )
    Tiles(facts, columnsFor(facts.size))
}

private enum class ValueGroup(@param:StringRes val title: Int, val keys: List<ObdValue>) {
    DRIVE(R.string.group_drive, listOf(ObdValue.RPM, ObdValue.GEAR, ObdValue.TORQUE, ObdValue.TORQUE_GOAL, ObdValue.POWER, ObdValue.BOOST, ObdValue.BOOST_GOAL, ObdValue.PEDAL, ObdValue.THROTTLE)),
    BURN(
        R.string.group_burn,
        listOf(ObdValue.TIMING, ObdValue.MIX, ObdValue.LAMBDA, ObdValue.RAIL, ObdValue.INJECT, ObdValue.TRIM_SHORT, ObdValue.FUEL, ObdValue.MAF, ObdValue.LOAD)
    ),
    HEAT(R.string.group_heat, listOf(ObdValue.INTAKE, ObdValue.COOLANT, ObdValue.OIL, ObdValue.EXHAUST, ObdValue.CAT_FRONT, ObdValue.CAT_REAR))
}

@Composable
private fun Values(run: SavedRun) {
    val groups = ValueGroup.entries.filter { group -> group.keys.any { it in run.info.obd } }
    var picked by rememberSaveable { mutableStateOf(ValueGroup.DRIVE) }
    val group = if (picked in groups) picked else groups.firstOrNull() ?: return
    Heading(stringResource(R.string.courses))
    if (groups.size > 1) Choice(groups, group, { picked = it }) { stringResource(it.title) }
    InfoCard { EngineCharts(run, group.keys.filter { it in run.info.obd }) }
}

@Composable
private fun stateName(run: SavedRun) = run.info.car?.mod?.let { it.note.ifEmpty { stringResource(R.string.car_modified) } } ?: stringResource(R.string.stock_word)

/** Eine Zeile im Vergleich. more = mehr ist besser, null = weder noch, least = ab diesem Unterschied zählt es. */
private class Versus(val name: String, val a: Double?, val b: Double?, val unit: String, val digits: Int, val more: Boolean?, val least: Double)

@Composable
private fun Compare(run: SavedRun, info: EngineInfo, partner: SavedRun?, other: EngineInfo?, choices: List<SavedRun>, onChoose: (SavedRun) -> Unit) = InfoCard(inset = if (partner == null) 20 else 14) {
    if (partner == null || other == null) {
        Title(stringResource(R.string.comparison))
        Soft(stringResource(R.string.comparison_none))
        return@InfoCard
    }
    val changed = run.info.car?.mod != partner.info.car?.mod
    var open by remember { mutableStateOf(false) }
    Row(Modifier.padding(start = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Title(stringResource(R.string.comparison))
            Soft(stringResource(R.string.compared_with, partner.date() + if (changed) ", ${stateName(partner)}" else ""))
        }
        Box {
            TextButton({ open = true }) { Text(stringResource(R.string.change)) }
            DropdownMenu(open, { open = false }) {
                for (each in choices) RunItem(each, each.time == partner.time) {
                    open = false
                    onChoose(each)
                }
            }
        }
    }
    val split = run.headline
    val twin = partner.about(split)
    val rows = listOfNotNull(
        Versus(split.label, run.measure(split), twin.measure(split), "s", 2, false, 0.05),
        if (split == Split.WAYS[1]) null else Versus(stringResource(R.string.quarter), run.quarter()?.seconds, partner.quarter()?.seconds, "s", 2, false, 0.05),
        Versus(stringResource(R.string.obd_power), info.peakPower?.value, other.peakPower?.value, "PS", 0, true, 5.0),
        Versus(stringResource(R.string.power_driven), driven(run), driven(partner), "PS", 0, true, 10.0),
        Versus(stringResource(R.string.torque), info.peakTorque?.value, other.peakTorque?.value, "Nm", 0, true, 8.0),
        Versus(stringResource(R.string.obd_boost), info.boost?.max, other.boost?.max, "bar", 2, null, 0.0),
        Versus(stringResource(R.string.boost_time), info.boost?.build, other.boost?.build, "s", 1, false, 0.15),
        Versus(stringResource(R.string.obd_intake), run.info.obd[ObdValue.INTAKE]?.first()?.value, partner.info.obd[ObdValue.INTAKE]?.first()?.value, "°C", 0, null, 0.0)
    ).filter { it.a != null && it.b != null }

    Row(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val names = if (changed) listOf(stateName(run), stateName(partner)) else listOf(stringResource(R.string.this_run), stringResource(R.string.other_run))
        for (name in names + stringResource(R.string.difference)) Text(
            name, Modifier.weight(1f), MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in rows) InnerTile {
            val step = 10.0.pow(row.digits)
            val difference = ((row.a!! * step).roundToInt() - (row.b!! * step).roundToInt()) / step // aus den gezeigten Werten, sonst passt sie manchmal nicht dazu
            val counts = row.more != null && abs(difference) >= row.least
            val shown = if (abs(difference) < 0.5 / step) "±0" else (if (difference > 0) "+" else "") + number(difference, row.digits)
            Text(row.name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(number(row.a, row.digits), number(row.b, row.digits), shown).forEachIndexed { i, value ->
                    val soft = MaterialTheme.colorScheme.onSurfaceVariant
                    val ink = if (i < 2) MaterialTheme.colorScheme.onSurface else if (!counts) soft else if ((difference > 0) == row.more) goodColor else torqueColor
                    Text(
                        buildAnnotatedString {
                            append(value)
                            withStyle(SpanStyle(soft, 13.sp, FontWeight.Normal)) { append(" ${row.unit}") }
                        },
                        Modifier.weight(1f), ink, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
                        style = MaterialTheme.typography.titleMedium.digits().copy(fontSize = 18.sp)
                    )
                }
            }
        }
    }
    if (changed) Soft(stringResource(R.string.comparison_tuned), Modifier.padding(start = 6.dp, end = 6.dp, top = 10.dp))
}

/** Leistung aus Beschleunigung, Gewicht und Luftwiderstand in PS. */
private fun driven(run: SavedRun) = PowerEstimate.of(run, Runs.all)?.takeIf { it.missing == null }?.let { Garage.toPs(it.kw) }

/** Ein Lauf im Menü. */
@Composable
fun RunItem(run: SavedRun, picked: Boolean, onPick: () -> Unit) = DropdownMenuItem(
    text = { Text("${run.date()}: ${run.headline.label}, ${run.headlineValue} ${run.headlineUnit}") }, onClick = onPick,
    trailingIcon = if (picked) { { Icon(painterResource(R.drawable.check), null) } } else null
)

/** Läufe des Profils, die sich auswerten lassen, mit dem Hauptwert der Seite „Läufe“. */
fun engineRuns(state: UiState) = state.own.filter(Motor::hasEngine).map { it.about(Runs.rangeFocus) }

/** Motoranalyse nach dem Lauf. */
@Composable
fun MotorPage(
    state: UiState, padding: PaddingValues, chosen: Long, onOpen: (SavedRun) -> Unit, onShare: (String) -> Unit, onDemo: () -> Unit, onConnect: () -> Unit,
    tools: Boolean, onShiftTry: () -> Unit, onTool: (String) -> Unit
) = Page(padding) {
    if (tools) {
        ToolList(onTool)
        return@Page
    }
    val runs = engineRuns(state)
    val run = runs.find { it.time == chosen } ?: runs.firstOrNull()
    val adapter = state.devices.find { it.first.kind == null }?.first
    if (run == null) {
        InfoCard {
            Title(stringResource(R.string.motor_question))
            Soft(stringResource(R.string.motor_empty), Modifier.padding(top = 4.dp))
            if (adapter?.offers?.contains(ObdValue.RPM) == false) Soft(stringResource(R.string.motor_no_rpm), Modifier.padding(top = 8.dp))
        }
        if (adapter == null) LinkItem(stringResource(R.string.motor_connect), onConnect)
        LinkItem(stringResource(R.string.motor_demo), onDemo)
        return@Page
    }
    var other by rememberSaveable(run.time) { mutableStateOf(0L) }
    val rest = runs.filter { it.time != run.time }
    val partner = rest.find { it.time == other } ?: Motor.partnerFor(run, rest) { each -> each.takeIf { it.valid }?.measure(run.headline) }
    val learned = Runs.learned
    val info = remember(run.time, adapter?.codes, learned, state.cars, state.netTorque) { engineOf(run, if (run.info.demo) emptyList() else adapter?.codes) }
    val against = remember(partner?.time, learned, state.cars, state.netTorque) { partner?.let { engineOf(it) } }
    // Fahrten mit demselben Umbau, für den Einfluss der Wärme und den Vergleich mit früher
    val alike = remember(run.time, runs.size, state.netTorque) {
        runs.filter { it.info.demo == run.info.demo && it.info.car?.mod == run.info.car?.mod }.take(12).mapNotNull { each -> engineOf(each).peakPower?.let { each to it.value } }
    }
    val heat = remember(alike) { Motor.heatEffect(alike.mapNotNull { (each, ps) -> each.info.obd[ObdValue.INTAKE]?.let { it.first().value to ps } }) }
    val trend = Motor.trendCheck(info.peakPower?.value, alike.filter { it.first.time < run.time }.map { it.second })
    InfoCard(onClick = { onOpen(run) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(run.headline.title, style = MaterialTheme.typography.titleMedium)
                Soft((if (run.info.demo) "${stringResource(R.string.demo)}, " else "") + run.date())
            }
            Text("${run.headlineValue} ${run.headlineUnit}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge.digits())
            Icon(painterResource(R.drawable.chevron_next), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Health(info.checks + listOfNotNull(trend))
    PowerCurve(run, info, against?.takeIf { it.torque.isNotEmpty() }, heat, state.netTorque)
    Shifts(info)
    ShiftSwitch(run, info, state, onShiftTry)
    info.boost?.let { Boost(it) }
    Compare(run, info, partner, against, rest.take(20)) { other = it.time }
    Values(run)
    val context = LocalContext.current
    LinkItem(stringResource(R.string.ai_share)) { onShare(promptFor(context, run, info)) }
    Soft(stringResource(R.string.ai_hint), Modifier.padding(horizontal = 4.dp))
    Soft(stringResource(R.string.motor_hint), Modifier.padding(horizontal = 4.dp))
}
