package de.nullhundert.app

import android.content.Context
import android.graphics.Paint
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.text.style.TextAlign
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
    run.car?.takeIf { Motor.isElectric(run) }?.let { return Motor.analyseElectric(run, it, codes) }
    val kg = run.car?.current?.kg?.let { it + 75 * ((run.info.load?.people ?: 1) - 1) + (run.info.load?.extra ?: 0.0) }
    // Gemeldet ist das Drehmoment je nach Auto und Alter der Fahrt mit oder ohne die Reibung im Motor
    val ccm = run.car?.ccm ?: 0
    return Motor.analyse(
        run.result.curve, run.info.obd, kg, run.car?.fuel, codes, CarData.gears(run), if (Runs.grossCurve) (if (run.info.net) -ccm else 0) else if (run.info.net) 0 else ccm,
        if (ccm > 0) (if (Runs.grossCurve) 0 else ccm) else if (run.info.net) null else 0
    )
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

/** Auto, Kennwerte und Messwerte einer Fahrt für die KI. info darf fehlen. most = höchstens so viele Zeilen in der Tabelle */
private fun StringBuilder.describe(context: Context, run: SavedRun, info: EngineInfo?, most: Int) {
    fun row(name: Int, value: String?) = value?.let { appendLine("${context.getString(name)}: $it") }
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
    if (info != null) {
        val axis = if (info.electric) "km/h" else rpmUnit
        info.peakPower?.let { row(if (info.measured) R.string.power_ecu else R.string.power_guess, "${number(it.value)} PS, ${it.rpm} $axis") }
        info.peakTorque?.let { row(if (info.electric) R.string.wheel_torque else R.string.torque, "${number(it.value)} Nm, ${info.plateau?.first}–${info.plateau?.second} $axis") }
        for (s in info.shifts) row(R.string.shift_word, "${shiftName(s)}, ${Units.shown(s.kmh)} ${Units.name}, ${number(s.rpm)} $rpmUnit")
        for (c in info.checks) row(title(c.key), checkText(context, c))
    }
    appendLine()
    val channels = Track.channels(run, 0f)
    val keys = run.info.obd.keys.toList()
    appendLine((listOf("s", "km/h") + keys.map { key -> context.getString(key.title) + if (key.plainUnit.isEmpty()) "" else " [${key.plainUnit}]" }).joinToString(";"))
    // Fünf Zeilen pro Sekunde, bei langen Läufen weniger, damit der Text handlich bleibt
    val every = max(2, (channels.speed.size + most - 1) / most)
    for (i in channels.speed.indices step every) {
        fun plain(v: Double, digits: Int) = String.format(java.util.Locale.ROOT, "%.${digits}f", v)
        appendLine((listOf(plain(i * 0.1, 1), plain(channels.speed[i], 1)) + keys.map { plain(channels.obd.getValue(it)[i], it.digits) }).joinToString(";"))
    }
}

/** Der Text zum Teilen mit einer KI: Frage, Auto, Kennwerte und Messwerte als Tabelle. */
fun promptFor(context: Context, run: SavedRun, info: EngineInfo): String = buildString {
    appendLine(context.getString(R.string.ai_prompt)).appendLine()
    describe(context, run, info, 160)
}.trimEnd()

/** Dasselbe für zwei Fahrten im Vergleich, infos sind null ohne Fahrzeugdaten. */
fun promptForPair(context: Context, runs: List<SavedRun>, infos: List<EngineInfo?>): String = buildString {
    appendLine(context.getString(R.string.ai_prompt_pair))
    runs.forEachIndexed { n, run ->
        appendLine().appendLine("## ${context.getString(R.string.run_number, n + 1)}, ${run.date()}")
        run.info.road?.grade?.let { appendLine("${context.getString(R.string.slope)}: ${number(it * 100, 1)} %") }
        val tens = run.steps()
        if (tens.isNotEmpty()) appendLine("${context.getString(R.string.steps)}: ${tens.joinToString { (label, seconds, _) -> "$label ${SavedRun.seconds(seconds)} s" }}")
        describe(context, run, infos[n], 100)
    }
}.trimEnd()

private val TORQUE = Color(0xFFB35A00) to Color(0xFFFF9F0A)
private val POWER = Color(0xFF0060DF) to Color(0xFF4C9BFF)

/** Orange, das sich auch auf hellen Kacheln gut lesen lässt. */
internal val torqueColor @Composable get() = if (isSystemInDarkTheme()) TORQUE.second else TORQUE.first

@Composable
private fun Title(text: String, modifier: Modifier = Modifier) = Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)

/** Untere Achse: Drehzahl, bei Elektroautos ohne Drehzahl das Tempo in der gewählten Einheit */
private class Axis(val round: Int, val step: Int, val unit: String, val wide: Int, val ticks: Pair<Int, Int>)

private val EngineInfo.axis get() = if (electric) Axis(20, 1, Units.name, 150, 20 to 50) else Axis(1000, 50, rpmUnit, 6000, 1000 to 2000)

/** Bringt die Kurven in die gewählten Einheiten. */
private fun EngineInfo.inUnit(): EngineInfo {
    if (!(electric && Units.mph) && !Units.kw) return this
    fun turn(x: Int) = if (electric) Units.toUnit(x.toDouble()).roundToInt() else x
    fun turn(rows: List<RpmPoint>) = rows.map { RpmPoint(turn(it.rpm), it.value) }
    return EngineInfo(lag, parts, turn(torque), turn(power).map { RpmPoint(it.rpm, Units.toPower(it.value)) }, plateau?.let { turn(it.first) to turn(it.second) }, measured, shifts, shiftTime, boost, checks, details, electric, full, weightless, pedal)
}

/** Bereich der unteren Achse */
private fun spanOf(info: EngineInfo, other: EngineInfo?): Pair<Int, Int> {
    val all = (info.torque + other?.torque.orEmpty()).map { it.rpm }
    val round = info.axis.round
    return (if (info.electric) 0 else all.min() / round * round) to (all.max() + round - 1) / round * round
}

/** Diagramm mit Griff: Darüber stehen die Werte an seiner Drehzahl, mit Vergleichsfahrt auch deren Unterschied. */
@Composable
private fun PowerChart(info: EngineInfo, other: EngineInfo?, start: Int, dashed: Boolean) {
    // Beim Umschalten im Vergleich bleibt der Griff stehen
    var picked by remember(if (other == null) info.torque else Unit) { mutableIntStateOf(start) }
    val at = picked.coerceIn(info.torque.first().rpm, info.torque.last().rpm)
    val (from, to) = spanOf(info, other)
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val dark = isSystemInDarkTheme()
    InnerTile {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("$at ${info.axis.unit}", Modifier.weight(1.1f).alignByBaseline(), soft, maxLines = 1, softWrap = false, style = MaterialTheme.typography.bodyMedium.digits())
            for ((rows, unit, color) in listOf(Triple(EngineInfo::torque, "Nm", TORQUE), Triple(EngineInfo::power, Units.powerName, POWER))) {
                val mine = Motor.curveAt(rows(info), at.toDouble()) ?: 0.0
                val gap = other?.let { Motor.curveAt(rows(it), at.toDouble()) }?.let { mine.roundToInt() - it.roundToInt() }
                Text(
                    buildAnnotatedString {
                        append("${number(mine)} $unit")
                        if (gap != null) withStyle(SpanStyle(soft, 12.sp, FontWeight.Normal)) { append(" " + (if (gap > 0) "+" else if (gap == 0) "±" else "") + number(gap.toDouble())) }
                    },
                    Modifier.weight(1f).alignByBaseline().then(if (color == POWER) Modifier.clickable(role = Role.Button, onClick = Units::turnPower) else Modifier), if (dark) color.second else color.first, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
                    textAlign = if (color == POWER) TextAlign.End else null, style = MaterialTheme.typography.bodyLarge.digits()
                )
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    PowerPlot(info, other, at.toDouble(), dashed)
    val label = stringResource(if (info.electric) R.string.speed else R.string.obd_rpm)
    val step = info.axis.step
    Slider(
        at.toFloat(), { picked = ((it / step).roundToInt() * step).coerceIn(info.torque.first().rpm, info.torque.last().rpm) },
        Modifier.fillMaxWidth().padding(horizontal = 40.dp).holdsPage().semantics { contentDescription = label }, valueRange = from.toFloat()..to.toFloat()
    )
}

/** Leistung und Drehmoment über der Drehzahl. other = die nicht hervorgehobene Fahrt im Vergleich, dashed: Hervorgehoben ist die zweite, sie ist immer gestrichelt. at = Drehzahl, an der der Griff steht. */
@Composable
private fun PowerPlot(info: EngineInfo, other: EngineInfo?, at: Double, dashed: Boolean) {
    val dark = isSystemInDarkTheme()
    val colors = listOf(TORQUE, POWER).map { if (dark) it.second else it.first }
    val palette = cardPalette()
    val description = stringResource(if (info.electric) R.string.power_plot_speed else R.string.power_plot)
    Canvas(Modifier.fillMaxWidth().height(230.dp).semantics { contentDescription = description }) { plot(info, other, at, dashed, colors, palette) }
}

private fun DrawScope.plot(info: EngineInfo, other: EngineInfo?, at: Double, dashed: Boolean, colors: List<Color>, palette: Palette) {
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
    val axis = info.axis
    for (rpm in from..to step if (to - from > axis.wide) axis.ticks.second else axis.ticks.first) {
        drawLine(Color(palette.line), Offset(x(rpm), 14 * density), Offset(x(rpm), bottom), density)
        write("$rpm", x(rpm), size.height - 6 * density, palette.soft, Paint.Align.CENTER)
    }
    fun line(rows: List<RpmPoint>, i: Int, back: Boolean) {
        val path = Path()
        rows.forEachIndexed { n, p -> if (n == 0) path.moveTo(x(p.rpm), y(p.value, scales[i])) else path.lineTo(x(p.rpm), y(p.value, scales[i])) }
        val effect = if (dashed != back) PathEffect.dashPathEffect(floatArrayOf(5 * density, 6 * density)) else null
        drawPath(path, colors[i], if (back) 0.4f else 1f, Stroke((if (back) 2 else 3) * density, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect))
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

/** right: Der Block steht rechts, seine Zeilen beginnen trotzdem alle an derselben Stelle. */
@Composable
private fun RowScope.Legend(name: String, value: String, at: String, color: Pair<Color, Color>, right: Boolean = false, more: String? = null) = Box(
    Modifier.weight(1f).then(if (color == POWER) Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = Units::turnPower) else Modifier), if (right) Alignment.TopEnd else Alignment.TopStart
) {
    Column(horizontalAlignment = if (right) Alignment.End else Alignment.Start) {
        Text(name, color = if (isSystemInDarkTheme()) color.second else color.first, style = MaterialTheme.typography.labelLarge)
        Text(value, maxLines = 1, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge.digits())
        Soft(at)
        if (more != null) Text(more, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, style = MaterialTheme.typography.bodySmall.digits())
    }
}

/** run und raw sind die gezeigte, im Vergleich die hervorgehobene Fahrt, second ist dann die andere. front = 0 oder 1 sagt, welche hervorgehoben ist, onFront wählt sie. heat gibt es nur bei einer einzelnen Fahrt. */
@Composable
internal fun PowerCurve(run: SavedRun, raw: EngineInfo, second: EngineInfo? = null, heat: HeatEffect? = null, grossCurve: Boolean = Runs.grossCurve, front: Int = 0, onFront: ((Int) -> Unit)? = null) = InfoCard {
    val info = raw.inUnit()
    val other = second?.inUnit()
    Title(stringResource(R.string.power_curve))
    val torque = info.peakTorque
    val power = info.peakPower
    val plateau = info.plateau
    if (torque == null || power == null || plateau == null) {
        Soft(stringResource(if (info.electric) R.string.power_missing_electric else if (info.weightless) R.string.power_missing_weight else R.string.power_missing))
        return@InfoCard
    }
    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (onFront != null) RunChips(front, onFront) else HorizontalDivider()
        // Höchste Werte ohne und mit Reibung, sie stehen unabhängig vom Schalter da
        val ccm = if (info.measured) run.car?.ccm ?: 0 else 0
        fun peaks(more: Int) = info.torque.map { it.rpm to it.value + more * Obd.friction(ccm, it.rpm.toDouble()) }.let { rows -> rows.maxOf { it.second } to Units.toPower(rows.maxOf { (rpm, nm) -> nm * rpm / 7023.5 }) }
        val net = if (ccm > 0) peaks(if (grossCurve) -1 else 0) else torque.value to power.value
        val gross = if (ccm > 0) peaks(if (grossCurve) 0 else 1) else null
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val span = if (plateau.first == plateau.second) "${plateau.first}" else "${plateau.first}–${plateau.second}"
            val unit = info.axis.unit
            Legend(stringResource(if (info.electric) R.string.wheel_torque else R.string.torque), "${number(net.first)} Nm", stringResource(R.string.at_rpm, span, unit), TORQUE, more = gross?.let { stringResource(R.string.gross_value, "${number(it.first)} Nm") })
            Legend(stringResource(R.string.obd_power), "${number(net.second)} ${Units.powerName}", stringResource(R.string.at_rpm, "${power.rpm}", unit), POWER, right = true, more = gross?.let { stringResource(R.string.gross_value, "${number(it.second)} ${Units.powerName}") })
        }
        PowerChart(info, other, power.rpm, front == 1)
        if (info.pedal != null || !info.full) Soft(
            listOfNotNull(
                info.pedal?.let { stringResource(R.string.power_pedal, number(it)) },
                if (!info.full) stringResource(R.string.power_partial) else if ((info.pedal ?: 100.0) < 92) stringResource(R.string.power_counts) else null,
            ).joinToString(" ")
        )
        val known = (run.car?.ccm ?: 0) > 0
        val without = if (known) !grossCurve else run.info.net
        Soft(
            listOfNotNull(
                stringResource(
                    if (info.electric) R.string.power_electric else if (!info.measured) R.string.power_from_weight
                    else if (without) R.string.power_less_friction else R.string.power_reported
                ),
                if (heat != null && heat.per10 < -1) stringResource(R.string.power_heat, number(Units.toPower(-heat.per10)), heat.count, Units.powerName) else null,
                if (info.measured && !run.info.net && !known) stringResource(R.string.friction_needs_ccm) else null
            ).joinToString(" ")
        )
        if (info.measured && known) SwitchLine(stringResource(R.string.friction_switch), without) { Runs.grossCurve = !it }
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
    InfoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title(stringResource(R.string.shift_points), Modifier.weight(1f))
            Soft(if (time < 0.05) stringResource(R.string.shift_quick) else stringResource(R.string.shift_time, number(time, 1)))
        }
        info.shifts.forEachIndexed { i, shift ->
            if (i > 0) HorizontalDivider()
            Column(Modifier.padding(vertical = 15.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(4.dp)) {
                val best = shift.best
                val early = best != null && best.rpm - shift.rpm > 250
                val late = best != null && !best.late && shift.rpm - best.rpm > 250
                val color = if (best == null) MaterialTheme.colorScheme.primary else if (early || late) torqueColor else goodColor
                Row {
                    Text(shiftName(shift), Modifier.weight(1f).alignByBaseline(), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium.digits())
                    Text("${number(shift.rpm)} $rpmUnit", Modifier.alignByBaseline(), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge.digits().copy(fontSize = 20.sp))
                }
                GaugeBar(place(shift.rpm), best?.let { place(it.rpm.toDouble()) }, color)
                Row {
                    if (best != null) Text(
                        stringResource(if (early) R.string.shift_later else if (late) R.string.shift_earlier else R.string.shift_fits),
                        Modifier.weight(1f).alignByBaseline(), color, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium
                    )
                    Soft(
                        if (best == null) "${Units.shown(shift.kmh)} ${Units.name}" else stringResource(if (best.late) R.string.shift_from else R.string.shift_ideal, number(best.rpm.toDouble())),
                        Modifier.alignByBaseline()
                    )
                }
            }
        }
        Soft(stringResource(R.string.shift_hint))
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
private fun ShiftSwitch(run: SavedRun, info: EngineInfo, state: UiState, onTry: () -> Unit, onPro: () -> Unit) {
    val saved = CarData.shiftTable(run)
    val points = remember(info) { Motor.shiftPoints(info, CarData.gears(run)) }
    val on = state.shiftOn && saved != null
    if (info.electric) return
    if (points.isEmpty() && !on) {
        Soft(stringResource(if (info.torque.isEmpty()) R.string.shift_no_curve else if (!info.full) R.string.shift_needs_full else R.string.shift_no_gears), Modifier.padding(horizontal = 4.dp))
        return
    }
    InfoCard {
        SwitchLine(stringResource(R.string.shift_advice), on) {
            if (!Pro.on) onPro() else {
                if (it) CarData.saveShifts(run, points)
                Runs.shiftOn = it
                if (it) onTry()
            }
        }
        if (on) SwitchLine(stringResource(R.string.shift_tone), state.shiftTone) {
            Runs.shiftTone = it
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

/** Welche Hinweise zu welcher Seite gehören */
private val TOPICS = mapOf(
    R.string.obd_boost to setOf(CheckKey.BOOST_GOAL), R.string.check_torque_goal to setOf(CheckKey.TORQUE_GOAL), R.string.detail_knock to setOf(CheckKey.RETARD),
    R.string.detail_mixture to setOf(CheckKey.MIX, CheckKey.MIX_GOAL, CheckKey.TRIM, CheckKey.TRIM_FULL), R.string.detail_supply to setOf(CheckKey.RAIL),
    R.string.detail_mix to setOf(CheckKey.MIX, CheckKey.MIX_GOAL, CheckKey.TRIM, CheckKey.TRIM_FULL, CheckKey.RAIL), R.string.detail_air to setOf(CheckKey.THROTTLE),
    R.string.detail_heat to setOf(CheckKey.INTAKE, CheckKey.COOLANT, CheckKey.OIL), R.string.check_exhaust to setOf(CheckKey.EXHAUST, CheckKey.CAT), R.string.obd_volt to setOf(CheckKey.VOLT)
)

/** Bewertung einer Seite: Auffälliges mit Text, sonst ein kurzes „Unauffällig“. */
@Composable
private fun Verdict(checks: List<Check>) {
    if (checks.isEmpty()) return
    val context = LocalContext.current
    val odd = checks.filter { it.state != CheckState.GOOD }
    @Composable
    fun line(state: CheckState, name: String, words: String?) = Row(Modifier.padding(horizontal = 6.dp).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.padding(top = 6.dp).size(10.dp).background(stateColor(state), CircleShape))
        Text(buildAnnotatedString {
            withStyle(SpanStyle(MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)) { append(name) }
            if (words != null) append(": $words")
        }, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
    if (odd.isEmpty()) line(CheckState.GOOD, stringResource(R.string.state_good), null)
    for (check in odd) line(check.state, stringResource(title(check.key)), checkText(context, check))
}

/** Einzelheiten zum Wischen, von Ladedruck bis Bordspannung. Es gibt nur Seiten, zu denen das Auto Werte gemeldet hat. */
@Composable
private fun Details(details: List<DetailGroup>, checks: List<Check>) {
    if (details.isEmpty()) return
    SwipeCard(details.map { group ->
        stringResource(group.title) to @Composable {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Tiles(group.items.map { Fact(stringResource(it.name), "${number(it.value, it.digits)} ${it.unit}") })
                Verdict(checks.filter { it.key in TOPICS[group.title].orEmpty() })
                if (group.title == R.string.detail_knock) Soft(stringResource(R.string.knock_hint), Modifier.padding(horizontal = 6.dp))
            }
        }
    })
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
private fun Values(run: SavedRun, wanted: List<ObdValue>) {
    val there = wanted.filter { it in run.info.obd }
    val groups = ValueGroup.entries.filter { group -> group.keys.any { it in there } }
    var picked by rememberSaveable { mutableStateOf(ValueGroup.DRIVE) }
    val group = if (picked in groups) picked else groups.firstOrNull() ?: return
    Heading(stringResource(R.string.courses))
    if (groups.size > 1) Choice(groups, group, { picked = it }) { stringResource(it.title) }
    InfoCard { EngineCharts(run, group.keys.filter { it in there }) }
}

@Composable
internal fun stateName(run: SavedRun) = run.info.car?.mod?.let { it.note.ifEmpty { stringResource(R.string.car_modified) } } ?: stringResource(R.string.stock_word)

internal fun driven(run: SavedRun) = PowerEstimate.of(run, Runs.all)?.takeIf { it.missing == null }?.let { Garage.toPs(it.kw) }

/** Ein Lauf im Menü. */
@Composable
fun RunItem(run: SavedRun, picked: Boolean, note: String? = null, onPick: () -> Unit) = DropdownMenuItem(
    text = { Text("${run.date()}: ${run.headline.label}, ${run.headlineValue} ${run.headlineUnit}" + if (note != null) ", $note" else "") }, onClick = onPick,
    trailingIcon = if (picked) { { Icon(painterResource(R.drawable.check), null) } } else null
)

/** Läufe des Profils, die sich auswerten lassen, mit dem Hauptwert der Seite „Läufe“. */
/** Fahrten des Profils für die Analyse. Ohne Pro nur Demos. */
val UiState.analysed get() = if (Pro.on) own else own.filter { it.info.demo }

fun engineRuns(state: UiState) = state.analysed.filter(Motor::hasEngine).map { it.about(Runs.rangeFocus) }

/** Motoranalyse nach dem Lauf. */
@Composable
fun MotorPage(
    state: UiState, padding: PaddingValues, chosen: Long, onOpen: (SavedRun) -> Unit, onShare: (String) -> Unit, onDemo: () -> Unit, onConnect: () -> Unit,
    view: Int, onShiftTry: () -> Unit, onTool: (String) -> Unit, onPro: () -> Unit, compare: @Composable () -> Unit
) = Page(padding) {
    if (!Pro.on) ProCard(onPro)
    if (view == 2) {
        ToolList(onTool)
        return@Page
    }
    if (view == 1) {
        compare()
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
    val learned = Runs.learned
    val info = remember(run.time, adapter?.codes, learned, state.cars, state.grossCurve) { engineOf(run, if (run.info.demo) emptyList() else adapter?.codes) }
    // Fahrten mit demselben Umbau, für den Einfluss der Wärme und den Vergleich mit früher
    val alike = remember(run.time, runs.size, state.grossCurve) {
        runs.filter { it.info.demo == run.info.demo && it.info.car?.mod == run.info.car?.mod }.take(12).mapNotNull { each -> engineOf(each).fullPower?.let { each to it } }
    }
    val heat = remember(alike) { Motor.heatEffect(alike.mapNotNull { (each, ps) -> each.info.obd[ObdValue.INTAKE]?.let { it.first().value to ps } }) }
    val trend = Motor.trendCheck(info.fullPower, alike.filter { it.first.time < run.time }.map { it.second })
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
    val checks = info.checks + listOfNotNull(trend)
    if (!info.electric || checks.isNotEmpty()) Health(checks)
    PowerCurve(run, info, null, heat, state.grossCurve)
    Shifts(info)
    ShiftSwitch(run, info, state, onShiftTry, onPro)
    Details(info.details, info.checks)
    Values(run, state.obdValues)
    val context = LocalContext.current
    LinkItem(stringResource(R.string.ai_share)) { onShare(promptFor(context, run, info)) }
    Soft(stringResource(R.string.ai_hint), Modifier.padding(horizontal = 4.dp))
    Soft(stringResource(R.string.motor_hint), Modifier.padding(horizontal = 4.dp))
}
