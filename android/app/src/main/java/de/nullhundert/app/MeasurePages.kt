package de.nullhundert.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Paint
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Oben Tacho oder G-Kreis, darunter eine Kachel mit den ausgewählten Messwerten und dem Maximum des Profils. */
@Composable
fun LivePage(state: UiState, padding: PaddingValues, onReset: () -> Unit, onCalibrate: () -> Unit, onObd: () -> Unit, read: () -> Live?) =
    BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        val live = rememberLive(read)
        val extra = obdFacts(rememberLive(Runs::obdView), state.highest.obd, state.highest.low, state.highest.gross)
        val forces = forceFacts(live, state.highest, state.forces, state.main)
        val shown = state.tilesOf(R.string.live).filter { it !in state.hidden && (it != Tile.VALUES || forces.size + extra.size > 0) }
        // Der Tacho nimmt, was die übrigen Kacheln frei lassen. Gerollt wird nur auf kleinen Handys mit vielen Fahrzeugdaten.
        val heights = remember { mutableStateMapOf<Tile?, Dp>() }
        val density = LocalDensity.current
        val others = shown.filter { it != Tile.DIAL } + null
        val known = others.all { it in heights }
        val rest = others.fold(0.dp) { sum, tile -> sum + (heights[tile] ?: 0.dp) + 12.dp }
        val dial = if (known) (maxHeight - 12.dp - 56.dp - rest).coerceIn(180.dp, 440.dp) else 180.dp
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally
        ) {
            for (tile in shown + null) key(tile) {
                Box(Modifier.onSizeChanged { heights[tile] = with(density) { it.height.toDp() } }, Alignment.Center) {
                    when (tile) {
                        Tile.DIAL -> SwipeCard(
                            listOf(
                                stringResource(R.string.speed) to { Dial(state.highest.speed, live?.takeIf { it.gps }) },
                                stringResource(R.string.g_forces) to { GDial(live, state.highest) },
                                stringResource(R.string.way) to { TripView() }
                            ),
                            dial
                        )
                        Tile.SOURCES_LIVE -> SourceBar(state, live, onCalibrate, onObd)
                        Tile.VALUES -> ValuesCard(forces, extra)
                        else -> Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
                            if (state.demo) Soft(stringResource(R.string.demo)) else TextButton(onReset) { Text(stringResource(R.string.reset_max)) }
                        }
                    }
                }
            }
        }
    }

internal val LIVE_GREEN = Color(0xFF00B341)
private val LOST_RED = Color(0xFFFF1A12)
internal val AMBER = Color(0xFFFF9500)
private const val RECENT = 10 * 60_000L // So lange bleibt ein verlorener OBD-Adapter rot

private const val SWAP = 420 // ms, so lange dauert der Wechsel von einer Angabe zur nächsten
private const val TURN = 5000L // ms, so lange steht jede Angabe im Statuslauf
private val BRIEF = longArrayOf(8000, 2000, 2000) // ms, während der Messung: wichtigster Wert, dann kurz die Quelle und die Abtastrate

/** Kurzer Name des OBD-Adapters für die Statuszeile */
private fun shortName(name: String) = name.split(' ', '_').first().take(9)

/**
 * Status auf „Messen“ und „Live“: GPS, Kalibrierung und OBD in einer Zeile. Der Punkt bleibt stehen, der Text daneben wechselt.
 * Vor der Messung stehen zuerst alle drei Bezeichnungen da, danach im selben Takt je ein Wert: GPS mit Quelle, Abweichung, Satelliten und Abtastrate, Kalibrierung mit RaceBox, OBD mit Adapter und Abtastrate. Was nicht bekannt ist, fällt weg. Ist das Gaspedal nicht angelernt, wechselt OBD nur mit diesem Hinweis.
 * Während der Messung steht der wichtigste Wert da, bei GPS die Abweichung, kurz dazwischen die Quelle und die Abtastrate, bei OBD die Abtastrate, kurz dazwischen „OBD“. Ohne Statuslauf wechselt ein Tipp auf GPS.
 * Orange heißt: GPS zu ungenau, Kalibrierung läuft gerade oder Gaspedal nicht angelernt. Rot heißt: kein GPS, in Fahrt nicht kalibriert oder Adapter verloren.
 * Ohne live ist kein Sensor an, etwa ohne Erlaubnis für den Standort. onCalibrate richtet den Sensor neu aus, onObd öffnet die Geräte.
 */
@Composable
private fun SourceBar(state: UiState, live: Live?, onCalibrate: () -> Unit, onObd: () -> Unit) {
    val gps = live?.status ?: GpsStatus()
    val aligned = live?.aligned == true
    val three = state.statusLook == StatusLook.THREE
    val satellites = when {
        !gps.on -> null
        state.demo -> 17
        gps.source != null && gps.source != GpsKind.OBD -> state.devices.find { it.first.kind != null }?.second?.satellites
        else -> MotionSensors.used?.takeIf { it > 0 }
    }
    val obd = if (state.demo) Runs.demoObd else state.devices.any { it.first.kind == null && it.second.state == LinkState.ON }
    val lost = Radio.obdLost > 0 && SystemClock.elapsedRealtime() - Radio.obdLost < RECENT
    val measuring = state.phase != Phase.OFF
    val spread = gps.accuracy?.takeIf { gps.on }?.let { "±${Garage.decimal(it, 1)} m" }
    val count = satellites?.let { stringResource(R.string.sats, it) }
    // Woher das Tempo kommt: externes GPS oder OBD-Adapter, sonst das Handy selbst
    val origin = gps.source?.takeIf { gps.on }?.let { if (it == GpsKind.OBD) "GPS OBD" else it.label }
    val details = listOfNotNull(spread, count)
    // Beim Tempo vom Adapter zählt dessen Abtastrate, sie steht bei OBD
    val gpsRate = gps.rate?.takeIf { gps.on && gps.source != GpsKind.OBD }?.let(Takt::gps)
    // Vorn steht immer die Bezeichnung oder während der Messung der wichtigste Wert, danach je ein Wert
    val gpsSteps = if (measuring) listOfNotNull(spread, origin ?: "GPS", gpsRate) else listOfNotNull("GPS", origin, spread, count, gpsRate)
    val pace = if (obd) Radio.obdRate?.let(Takt::hz) else null
    val untaught = obd && CarData.needsPedal
    val teach = stringResource(R.string.pedal_teach)
    val adapter = if (!obd) null else if (state.demo) stringResource(R.string.demo) else state.devices.find { it.first.kind == null }?.first?.name?.let(::shortName)

    val calibration = stringResource(R.string.calibration)
    val box = live?.boxed == true
    val levelSteps = listOfNotNull(calibration, "RaceBox".takeIf { box && !measuring })
    val hint = untaught && !measuring // wechselt für sich allein zwischen „OBD“ und dem Hinweis
    val obdSteps = if (measuring) listOfNotNull(pace, "OBD") else if (hint) listOf("OBD", teach) else listOfNotNull("OBD", adapter, pace)
    // Alle drei beginnen gemeinsam. Wer weniger zu sagen hat, zeigt danach wieder das Erste.
    val length = maxOf(gpsSteps.size, levelSteps.size, obdSteps.size)

    var turn by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.statusTurns, measuring) {
        turn = 0
        while (state.statusTurns) {
            delay(if (measuring) BRIEF[turn % BRIEF.size] else TURN)
            turn++
        }
    }
    val place = if (state.statusTurns && measuring) turn % BRIEF.size else turn
    val colors = MaterialTheme.colorScheme
    fun color(on: Boolean, off: Boolean) = if (on) LIVE_GREEN else if (off) colors.outlineVariant else LOST_RED

    @Composable
    fun RowScope.item(steps: List<String>, color: Color, spoken: String, enabled: Boolean, hint: String?, width: Float = 1f, own: Boolean = false, onClick: () -> Unit) = Column(
        Modifier.weight(width).fillMaxHeight().then(if (three) Modifier.clip(RoundedCornerShape(18.dp)).background(colors.surfaceBright) else Modifier.clip(RoundedCornerShape(12.dp)))
            .clickable(enabled = enabled, onClickLabel = hint, role = Role.Button, onClick = onClick).semantics { contentDescription = spoken }
            .heightIn(min = if (three) 44.dp else 32.dp).padding(horizontal = 3.dp, vertical = if (three) 8.dp else 2.dp),
        Arrangement.Center, Alignment.CenterHorizontally
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).background(color, CircleShape))
            // Der alte Text gleitet etwas nach oben und blendet aus, der neue kommt von unten nach. Eine neue Zahl allein bewegt nichts.
            AnimatedContent(
                (place % if (own) steps.size else length).let { steps.getOrElse(it) { steps[0] } }, Modifier.clearAndSetSemantics { }, contentAlignment = Alignment.CenterStart, label = "Status",
                contentKey = { text -> text.filterNot { it.isDigit() || it == ',' || it == '.' } },
                transitionSpec = {
                    (fadeIn(tween(SWAP * 2 / 3, SWAP / 3)) + slideInVertically(tween(SWAP)) { it / 3 } togetherWith fadeOut(tween(SWAP / 2)) + slideOutVertically(tween(SWAP)) { -it / 3 })
                        .using(SizeTransform(clip = false) { _, _ -> tween(SWAP) })
                }
            ) { text ->
                BasicText(
                    text, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall.digits().copy(color = colors.onSurface, fontSize = 14.sp), autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp, stepSize = 0.5.sp)
                )
            }
        }
    }
    val noSignal = stringResource(R.string.source_none)
    val answer = stringResource(if (aligned) R.string.yes else if (live?.settling == true) R.string.settling_word else R.string.no)
    val link = stringResource(if (obd) R.string.obd_connected else R.string.obd_missing)
    Row(
        (if (state.statusLook == StatusLook.ONE) Modifier.fillMaxWidth().background(colors.surfaceBright, RoundedCornerShape(20.dp)).padding(horizontal = 12.dp, vertical = 8.dp)
        else Modifier.fillMaxWidth().padding(horizontal = if (three) 0.dp else 8.dp)).height(IntrinsicSize.Min),
        if (three) Arrangement.spacedBy(8.dp) else Arrangement.Start
    ) {
        item(gpsSteps, if (gps.on && !gps.good) AMBER else color(gps.good, live == null), (listOfNotNull("GPS", origin) + if (gps.on) details else listOf(noSignal)).joinToString(), length > 1, null) { turn++ }
        item(levelSteps, if (live?.settling == true) AMBER else color(aligned, live == null), listOfNotNull(calibration, "RaceBox".takeIf { box }, answer).joinToString(), live != null, stringResource(R.string.learn_yes), if (three) 1f else 0.8f, onClick = onCalibrate) // kürzer als die Angaben daneben
        item(
            obdSteps,
            if (untaught) AMBER else color(obd, !lost), listOfNotNull(link, adapter, pace, teach.takeIf { untaught }).joinToString(), true, stringResource(R.string.open_devices), own = hint, onClick = onObd
        )
    }
}

/** Der gemerkte Startpunkt: wie weit es noch ist, groß genug für einen kurzen Blick. */
@Composable
private fun SpotCard(spot: StartPoint, state: UiState) {
    val context = LocalContext.current
    val near = rememberLive { Runs.near }.takeIf { state.phase != Phase.OFF }
    val colors = MaterialTheme.colorScheme
    val color = when (near?.state) {
        Near.HERE -> goodColor
        Near.AHEAD -> colors.primary
        Near.PAST, Near.AGAINST -> zoneColor(Zone.IN)
        else -> colors.onSurfaceVariant
    }
    InfoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.spot_title), style = MaterialTheme.typography.titleMedium)
                state.runs.find { it.time == spot.time }?.let { Soft(stringResource(R.string.spot_as, "${it.headline.label}, ${it.headlineValue} ${it.headlineUnit}")) }
            }
            if (near != null) {
                val (value, unit) = if (near.state == Near.HERE) stringResource(if (spot.rolling) R.string.spot_now else R.string.spot_point) to "" else Spots.distance(near.meters).split(' ').let { it[0] to " ${it[1]}" }
                Text(value, Modifier.alignByBaseline(), color, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineMedium.digits())
                Text(unit, Modifier.alignByBaseline(), color, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
            }
        }
        if (near != null) Text(Spots.text(context, near, spot.rolling), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
        if (near != null && (near.state == Near.AHEAD || near.state == Near.HERE)) Box(
            Modifier.fillMaxWidth().padding(top = 8.dp).height(8.dp).background(colors.surfaceContainerHigh, CircleShape)
        ) {
            val share = if (near.state == Near.HERE) 1f else (1 - near.meters / 500).coerceIn(0.03, 1.0).toFloat()
            Box(Modifier.fillMaxWidth(share).height(8.dp).background(color, CircleShape))
        }
        Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(16.dp)) {
            TextButton({
                val target = String.format(java.util.Locale.ROOT, "%.6f,%.6f", spot.lat, spot.lon)
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&travelmode=driving&destination=$target")))
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(context, R.string.place_no_app, Toast.LENGTH_LONG).show()
                }
            }, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.spot_drive)) }
            TextButton({ Runs.spot = null }, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.spot_remove)) }
        }
    }
}

/** Eine Karte mit den ausgewählten Messwerten */
@Composable
private fun ValuesCard(forces: List<Fact>, extra: List<Fact>) = InfoCard(inset = 14) {
    if (forces.isNotEmpty()) Tiles(forces, columnsFor(forces.size), big = true)
    if (forces.isNotEmpty() && extra.isNotEmpty()) Spacer(Modifier.height(8.dp))
    if (extra.isNotEmpty()) Tiles(extra, columnsFor(extra.size), big = true)
}

/** Höchstwert neben Tacho oder G-Kreis: klein „max.“, darunter die Zahl. */
@Composable
private fun MaxText(value: String, modifier: Modifier, align: Alignment.Horizontal = Alignment.Start) = Column(modifier, horizontalAlignment = align) {
    Text(stringResource(R.string.max_value, "").trim(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    Text(value, maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium.digits())
}

/** Großer G-Kreis, außen die Höchstwerte in der Richtung, in die der Punkt dann zeigt. Erst nach dem ersten Beschleunigen ist die Fahrtrichtung bekannt. */
@Composable
private fun GDial(live: Live?, highest: Maxima, still: Boolean = false) = BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    if (live == null || !still && !live.aligned) {
        Text(
            stringResource(R.string.live_learning), Modifier.padding(horizontal = 16.dp), MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium
        )
        return@BoxWithConstraints
    }
    val palette = cardPalette()
    val rim = dialBlue.toArgb()
    val description = stringResource(R.string.live_description)
    // Der Sensor ist schneller als das GPS, von dem die Höchstwerte kommen
    fun high(most: Double, now: Double) = max(most, now).let { if (it > 0.005) Garage.decimal(it, 2) else "–" }

    @Composable
    fun line(value: String) = Row(Modifier.height(24.dp)) {
        Text(
            stringResource(R.string.max_value, ""), Modifier.alignByBaseline(), MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium
        )
        Text(value, Modifier.alignByBaseline().padding(start = 2.dp), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium.digits())
    }
    val side = 56.dp
    val size = minOf(maxWidth - side * 2, maxHeight - 48.dp, 340.dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        line(high(max(highest.brake, live.map.reach { -it.forward }), -live.forward))
        Row(verticalAlignment = Alignment.CenterVertically) {
            // In der Rechtskurve drückt es nach links
            MaxText(high(max(highest.right, live.map.reach { it.right }), live.right), Modifier.width(side).padding(end = 8.dp), Alignment.End)
            Canvas(Modifier.size(size).semantics { contentDescription = description }) {
                drawIntoCanvas { LivePainter.circle(it.nativeCanvas, live, this.size.width / 2, this.size.height / 2, this.size.width / 2 - 2 * density, density, palette, rim) }
            }
            MaxText(high(max(highest.left, live.map.reach { -it.right }), -live.right), Modifier.width(side).padding(start = 8.dp))
        }
        line(high(max(highest.gas, live.map.reach { it.forward }), live.forward))
    }
}

/** Karte mit den höchsten G-Kräften einer Fahrt je Richtung. estimated = aus dem GPS berechnet */
@Composable
fun ForceCard(points: List<GPoint>, estimated: Boolean) {
    if (points.isEmpty()) return
    val live = remember(points) { Live(0.0, false, 0.0, 0.0, 0.0, 0.0, 0.0, map = points) }
    InfoCard {
        Text(stringResource(R.string.g_forces), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        HorizontalDivider(Modifier.padding(top = 10.dp, bottom = 12.dp))
        Box(Modifier.fillMaxWidth().height(290.dp)) { GDial(live, Maxima(), still = true) }
        if (estimated) Text(stringResource(R.string.forces_estimated), Modifier.padding(top = 10.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

/** Zurückgelegte Strecke, darunter das Höhenprofil über der Strecke. */
@Composable
private fun TripView() {
    val meters = rememberLive { Runs.trip.meters }
    val trip = Runs.trip
    val colors = MaterialTheme.colorScheme
    val blue = dialBlue
    val soft = colors.onSurfaceVariant.toArgb()
    val grid = colors.outlineVariant
    val (number, unit) = distanceText(meters).split(' ')
    fun whole(m: Double) = "${if (m < -0.5) "−" else ""}${abs(m).roundToInt()} m"
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row {
            Text(number, Modifier.alignByBaseline(), fontWeight = FontWeight.Bold, maxLines = 1, style = MaterialTheme.typography.displaySmall.digits().copy(fontSize = 40.sp))
            Text(" $unit", Modifier.alignByBaseline(), color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleLarge)
        }
        val height = trip.height
        Text(
            if (height == null) stringResource(R.string.height_unknown) else stringResource(R.string.height_now, whole(height), whole(trip.up), whole(trip.down)),
            Modifier.padding(bottom = 8.dp), colors.onSurfaceVariant, maxLines = 1, style = MaterialTheme.typography.bodyMedium.digits()
        )
        val all = trip.points.map { it.way to it.height } + listOfNotNull(height?.let { meters to it })
        if (all.size < 3) return@Column Text(
            stringResource(R.string.profile_empty), Modifier.padding(top = 16.dp), colors.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium
        )
        val description = stringResource(R.string.profile)
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = description }) {
            val left = 44.dp.toPx()
            val right = size.width - 6.dp.toPx()
            val top = 8.dp.toPx()
            val bottom = size.height - 20.dp.toPx()
            val high = all.maxOf { it.second }
            val low = all.minOf { it.second }
            val middle = (high + low) / 2
            val span = max(20.0, (high - low) * 1.15) // flache Strecken bleiben flach
            val start = all.first().first
            fun x(m: Double) = left + ((right - left) * (m - start) / max(1.0, meters - start)).toFloat()
            fun y(h: Double) = top + ((bottom - top) * (middle + span / 2 - h) / span).toFloat()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 12.dp.toPx()
                typeface = Faces.normal
                color = soft
            }
            fun write(text: String, at: Float, base: Float, align: Paint.Align) {
                paint.textAlign = align
                drawIntoCanvas { it.nativeCanvas.drawText(text, at, base, paint) }
            }
            for (h in listOf(middle + span / 2, middle, middle - span / 2)) {
                drawLine(grid, Offset(left, y(h)), Offset(right, y(h)), 1.dp.toPx())
                write("${h.roundToInt()}", left - 8.dp.toPx(), y(h) + 4.dp.toPx(), Paint.Align.RIGHT)
            }
            val line = Path().apply { all.forEachIndexed { i, (m, h) -> if (i == 0) moveTo(x(m), y(h)) else lineTo(x(m), y(h)) } }
            val area = Path().apply {
                addPath(line)
                lineTo(x(all.last().first), bottom)
                lineTo(left, bottom)
                close()
            }
            drawPath(area, Brush.verticalGradient(listOf(blue.copy(alpha = 0.34f), blue.copy(alpha = 0.02f)), top, bottom))
            drawPath(line, blue, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(Amber, 5.dp.toPx(), Offset(x(all.last().first), y(all.last().second)))
            write(distanceText(start), left, size.height - 3.dp.toPx(), Paint.Align.LEFT)
            write(distanceText(meters), right, size.height - 3.dp.toPx(), Paint.Align.RIGHT)
        }
    }
}

private const val SWEEP = 270f // Grad, unten bleibt der Bogen offen wie beim Tacho im Logo

/** Voll ist der Tacho bei highest, dem höchsten Tempo des Profils in km/h. Es steht rechts am Ende des Bogens. */
@Composable
private fun Dial(highest: Double, live: Live?) {
    val kmh = live?.kmh ?: 0.0
    val top = max(highest, kmh)
    val colors = MaterialTheme.colorScheme
    val blue = dialBlue
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val size = minOf(maxWidth, maxHeight, (maxWidth / 2 - 54.dp) / 0.354f, 380.dp) // rechts bleibt Platz für das Maximum
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = Stroke(16.dp.toPx(), cap = StrokeCap.Round)
                val inset = 8.dp.toPx()
                val area = Size(this.size.width - 2 * inset, this.size.height - 2 * inset)
                fun arc(brush: Brush, share: Float) =
                    drawArc(brush, 90 + (360 - SWEEP) / 2, SWEEP * share, false, Offset(inset, inset), area, style = stroke)
                arc(SolidColor(blue.copy(alpha = 0.24f)), 1f)
                // Der Höchstwert am Ende des Bogens, orange wie die Nadel im Logo
                val end = this.size.width / 2 + area.width / 2 * 0.7071f
                if (top > 0) drawCircle(Amber, 4.dp.toPx(), Offset(end, end))
                val fresh = Brush.linearGradient(listOf(Color(0xFF0060DF), blue), Offset(0f, this.size.height), Offset(this.size.width, 0f))
                if (top > 0 && kmh / top > 0.005) arc(fresh, (kmh / top).toFloat())
            }
            Column(Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
                val number = with(LocalDensity.current) { (size * if (Units.exact) 0.29f else 0.38f).toSp() }
                Text(
                    if (live == null) "–" else Units.fine(kmh), maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.displayLarge.digits()
                        .copy(fontSize = number, lineHeight = number * 1.1f, letterSpacing = (-0.03).em)
                )
                Text(
                    if (live == null) stringResource(R.string.phase_no_gps) else Units.name, color = colors.onSurfaceVariant,
                    style = if (live == null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge
                )
            }
            if (top > 0) {
                val end = size / 2 + (size / 2 - 8.dp) * 0.707f // Ende des Bogens, waagerecht wie senkrecht
                MaxText(
                    Units.fine(top),
                    Modifier.align(Alignment.TopStart).wrapContentSize(Alignment.TopStart, unbounded = true).offset(end + 24.dp, end - 14.dp)
                )
            }
        }
    }
}

/** Messwerte während der Messung mit den Maxima seit dem Beginn des Laufs */
@Composable
private fun LiveCard(state: UiState) {
    val (wanted, obd) = state.liveChoice()
    val now = rememberLive { Runs.live?.current() } ?: return
    val extra = if (obd) obdFacts(rememberLive(Runs::obdView)) else emptyList()
    val forces = forceFacts(now, Maxima(now.peakSpeed, now.peakForward, now.peakBrake, now.peakSide, left = now.peakLeft, right = now.peakRight), wanted, state.main)
    if (forces.isNotEmpty() || extra.isNotEmpty()) ValuesCard(forces, extra)
}

/** Ein kleinerer Wert rechts neben der großen Zahl. */
@Composable
private fun Beside(value: String, unit: String) = Row {
    Text(value, Modifier.alignByBaseline(), fontWeight = FontWeight.Bold, maxLines = 1, style = MaterialTheme.typography.headlineMedium.digits().copy(fontSize = 27.sp, lineHeight = 34.sp))
    Text(" $unit", Modifier.alignByBaseline(), maxLines = 1, style = MaterialTheme.typography.titleMedium)
}

/**
 * Zustand, große Zahl, was sie bedeutet, und ein Hinweis. Ohne Messung steht dahinter die Kurve aus dem Logo.
 * Rechts steht immer das Tempo. Im Lauf steht es groß da, rechts Zeit und Weg. Ist das Ziel eine Strecke, tauschen Weg und Tempo.
 * side ist der zweite Wert eines fertigen Laufs.
 */
@Composable
private fun StateCard(card: CardState, state: UiState, title: String, value: String, unit: String, side: Pair<String, String>?, label: String, detail: String?, read: () -> Live?) {
    val look = stateLook(card, state.wallpaper)
    val back by animateColorAsState(look.back, label = "Fläche")
    val ink by animateColorAsState(look.ink, label = "Schrift")
    val measuring = state.phase != Phase.OFF
    Card(Modifier.fillMaxWidth(), shape = CardShape, colors = CardDefaults.cardColors(back, ink)) {
        Column(
            Modifier.fillMaxWidth().drawBehind {
                val shine = look.shine
                drawRect(if (shine != null) Brush.linearGradient(0f to look.from, 0.45f to shine, 1f to look.to) else Brush.linearGradient(listOf(look.from, look.to)))
                if (measuring || side != null) return@drawBehind
                val path = Path().apply {
                    moveTo(8f, 116f)
                    cubicTo(30f, 72f, 72f, 44f, 156f, 28f)
                }
                translate(size.width - 144 * density, size.height - 120 * density) {
                    scale(density, Offset.Zero) {
                        val area = Path().apply { addPath(path); lineTo(156f, 120f); lineTo(6f, 120f); close() }
                        drawPath(area, Brush.verticalGradient(listOf(look.curve.copy(alpha = 0.32f), look.curve.copy(alpha = 0f)), 28f, 120f))
                        drawPath(path, look.curve, style = Stroke(7f, cap = StrokeCap.Round))
                    }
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
            }
            val speed = rememberLive { read()?.takeIf { it.gps }?.let { Units.fine(it.kmh) } } ?: "–"
            if (measuring && card == CardState.RUNNING) {
                // Zehntel reichen, die Hundertstel kommen mit dem Ergebnis
                val time = rememberLive { Runs.watch.seconds?.let { Garage.decimal(floor(it * 10) / 10, 1) } } ?: "–"
                val way = rememberLive { Runs.watch.meters?.let { "${it.roundToInt()}" } } ?: "–"
                val byWay = state.main.isWay
                Hero(if (byWay) way else speed, if (byWay) "m" else Units.name) {
                    Beside(time, "s")
                    if (byWay) Beside(speed, Units.name) else Beside(way, "m")
                }
            } else Hero(value, unit) {
                if (side != null) Beside(side.first, side.second)
                Beside(speed, Units.name)
            }
            Text(label, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
            if (detail != null) {
                // Neben der Kurve steht der Hinweis kleiner
                val beside = !measuring && side == null
                // Ein feiner Strich hebt den Hinweis ab. Neben der Kurve ist er nur so breit wie der Text.
                HorizontalDivider(Modifier.fillMaxWidth(if (beside) 0.6f else 1f).padding(top = 8.dp, bottom = 7.dp), color = ink.copy(alpha = 0.35f))
                Text(
                    detail, Modifier.fillMaxWidth(if (beside) 0.6f else 1f),
                    style = if (beside) MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.sp) else MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
private fun MainCard(state: UiState, read: () -> Live?) {
    val card = MainCard.of(LocalContext.current)
    StateCard(card.state, state, card.title, card.value, card.unit, card.side, card.label, card.detail, read)
}

@Composable
fun MeasurePage(state: UiState, padding: PaddingValues, read: () -> Live?, onCalibrate: () -> Unit, onObd: () -> Unit, onOpenDrive: (Drive) -> Unit, onOpen: (SavedRun) -> Unit) = Page(padding, bottom = 96) {
    val run = state.own.firstOrNull()
    val shown = state.tilesOf(R.string.car_tab_measure).filter { it !in state.hidden }
    // Der gemerkte Startpunkt gehört zur Hauptkachel
    val spot = state.spot?.takeIf { state.phase != Phase.RUNNING }
    if (Tile.MAIN !in shown && spot != null) SpotCard(spot, state)
    // Während des Laufs zählt nur, was gerade passiert
    val after = state.phase != Phase.RUNNING
    for (tile in shown) key(tile) {
        when (tile) {
            Tile.MAIN -> {
                MainCard(state, read)
                if (spot != null) SpotCard(spot, state)
            }
            Tile.SOURCES -> SourceBar(state, rememberLive(read), onCalibrate, onObd)
            Tile.LIVE -> if (state.phase != Phase.OFF) LiveCard(state)
            Tile.LAST -> if (after) {
                if (run == null) InfoCard { Soft(stringResource(R.string.no_runs)) } else LastRun(run, state, onOpen)
            }
            Tile.BEST -> if (after) {
                if (run != null) BestCard(state.own, state.drives.filter { it.owner == SavedRun.ownerOf(state.car, Runs.guest) }, state, onOpen, onOpenDrive)
                else if (Tile.LAST !in shown) InfoCard { Soft(stringResource(R.string.no_runs)) }
            }
            else -> Unit
        }
    }
}

@Composable
private fun LastRun(run: SavedRun, state: UiState, onOpen: (SavedRun) -> Unit) = InfoCard(onClick = { onOpen(run) }) {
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
    if (state.finished?.time != run.time || Tile.MAIN in state.hidden) Comparison(run)
    Curve(run, 160)
}

/** Seiten zum Wischen: Zeiten, Maxima, Wege und Fahrzeugdaten. Leere Seiten fehlen. runs und drives sind schon ausgesucht, forces und obdValues die gewünschten Messwerte. */
@Composable
private fun ValueCard(
    runs: List<SavedRun>, drives: List<Drive>, splits: List<Split>, times: List<Fact>, timesName: Int, waysName: Int, mark: String = "",
    goal: Split, forces: List<Force> = Force.SEEN, obdValues: List<ObdValue> = ObdValue.entries,
    act: (String) -> Choice? = { null }
) {
    val top = Maxima.of(runs, drives)
    val learned = Runs.learned
    val taught = remember(learned, runs, drives) { runs.firstOrNull()?.let(CarData::taught) ?: drives.firstOrNull()?.let { CarData.taught(it.owner) } }
    val ways = splits.filter { !it.isWay }.mapNotNull { split -> runs.mapNotNull { it.way(split) }.minOrNull()?.let { way ->
            Fact(split.label, "${Garage.decimal(way, 1)} m").with(act("w${split.key}"))
        }
    }
    fun force(value: Double) = if (value > 0) "${Garage.decimal(value, 2)} g" else "–"
    val turned = remember { mutableStateMapOf<Force, Int>() }

    @Composable
    fun named(force: Force, id: String, value: Double, sub: String? = null, turns: Turns? = null) =
        Fact(stringResource(R.string.max_value, stringResource(force.title)).replaceFirstChar(Char::uppercase), force(value), sub, turns = turns).with(if (value > 0) act(id) else null)

    /** Höchstwert, bei längs und quer zum Umschalten */
    @Composable
    fun peak(force: Force): Fact {
        if (force == Force.SPEED) return Fact(stringResource(R.string.top_speed), "${Units.fineTop(top.speed)} ${Units.name}").with(if (top.speed > 0) act(force.name) else null)
        // Läufe von früher kennen die Seite nicht immer
        if (force == Force.SIDE && !(top.side > 0 && max(top.left, top.right) > top.side - 0.005)) return named(force, force.name, top.side)
        val order = Pull.order(force, top, goal)
        val at = turned[force] ?: 0
        val now = order[at]
        return named(now.force, now.name, now.of(top), now.side?.let { stringResource(it) }, Turns(at, 2) {
            turned[force] = 1 - at
            // Ist der Wert gewählt, wandert die Auswahl mit
            if (at == 0 && act(now.name)?.picked == true && order[1].of(top) > 0) act(order[1].name)?.onPick?.invoke()
        })
    }
    val pages = listOf(
        timesName to times,
        waysName to ways,
        R.string.dynamics to forces.map { peak(it) },
        R.string.obd_peaks to obdValues.mapNotNull { key -> top.obd[key]?.let { key to it } }.map { (key, value) ->
            val gross = top.gross[key]
            val travel = taught.takeIf { key == ObdValue.PEDAL }
            Fact(
                stringResource(key.title), "${key.text(if (travel != null && !Units.direct) PedalTeacher.share(travel, value) else if (gross != null && Units.friction) gross else value)} ${key.unit}",
                travel?.let { pedalLine() } ?: gross?.let { frictionLine() } ?: top.low[key]?.let { stringResource(R.string.min_value, key.text(it)) },
                turns = Units.turnsOf(key, gross != null, travel != null)
            ).with(act(key.key))
        }
    ).filter { it.second.isNotEmpty() }
    if (pages.isEmpty()) return
    val picked = pages.flatMap { it.second }.find { it.origin != null }
    SwipeCard(pages.map { (title, facts) -> stringResource(title) + mark to { Tiles(facts, columnsFor(facts.size)) } }) {
        picked?.origin?.let { OriginRow(picked, it) }
    }
}

/** Zeile unter den Bestwerten: aus welcher Fahrt der gewählte Wert stammt. */
@Composable
private fun OriginRow(fact: Fact, origin: Origin) = Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp)) {
    HorizontalDivider()
    Row(
        (if (origin.onShow == null) Modifier else Modifier.clickable(onClick = origin.onShow)).padding(vertical = 8.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("${fact.label}: ${fact.value}", maxLines = 1, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium.digits())
            Text(shortMoment(origin.time), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, style = MaterialTheme.typography.bodySmall.digits())
        }
        if (origin.onShow != null) {
            Text(stringResource(R.string.open_drive), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            Icon(painterResource(R.drawable.chevron_next), null, Modifier.size(20.dp), MaterialTheme.colorScheme.primary)
        }
    }
}

/** Was beim Antippen einer Kachel passiert. */
private class Choice(val picked: Boolean, val origin: Origin? = null, val onPick: () -> Unit)

private fun Fact.with(choice: Choice?) = if (choice == null) this else Fact(label, value, sub, choice.picked, choice.origin, choice.onPick, more, turns)

/** Wert zu einem Namen aus Force oder dem Schlüssel eines Fahrzeugwerts. */
private fun Maxima.of(id: String): Double? = when (id) {
    Force.SPEED.name -> speed
    Force.GAS.name -> gas
    Force.BRAKE.name -> brake
    Force.SIDE.name -> side
    Pull.LEFT.name -> left
    Pull.RIGHT.name -> right
    else -> obd.entries.find { it.key.key == id }?.value
}

/** Bestwerte aus mehreren Läufen und Fahrten. Ein Tipp auf einen Wert zeigt unten, wann er gefallen ist, und führt von dort zur Fahrt oder Aufzeichnung. Ein zweiter wählt ihn wieder ab. */
@Composable
fun BestCard(allRuns: List<SavedRun>, allDrives: List<Drive>, state: UiState, onOpen: (SavedRun) -> Unit, onOpenDrive: ((Drive) -> Unit)? = null) {
    if (allRuns.isEmpty() && allDrives.isEmpty()) return
    // Demos zählen nur, solange es nichts anderes gibt
    val demo = allRuns.all { it.info.demo } && allDrives.all { it.demo }
    val runs = allRuns.filter { it.info.demo == demo && it.valid }
    val drives = allDrives.filter { it.demo == demo }

    /** Lauf oder Aufzeichnung, aus der ein Wert stammt */
    fun sourceOf(id: String): Any? {
        state.splits.find { id == "t${it.key}" }?.let { return Runs.bestRun(it, runs) }
        state.splits.find { id == "w${it.key}" }?.let { split -> return runs.filter { it.way(split) != null }.minByOrNull { it.way(split) ?: 0.0 } }
        val all = runs.map { it to Maxima.of(listOf(it), emptyList()).of(id) } + drives.map { it to Maxima.of(emptyList(), listOf(it)).of(id) }
        return all.filter { it.second != null }.maxByOrNull { it.second ?: 0.0 }?.first
    }
    var chosen by remember { mutableStateOf("") }
    fun act(id: String): Choice {
        val source = if (chosen == id) sourceOf(id) else null
        val open: (() -> Unit)? = when (source) {
            is SavedRun -> { { onOpen(source) } }
            is Drive -> onOpenDrive?.let { { it(source) } }
            else -> null
        }
        val time = (source as? SavedRun)?.time ?: (source as? Drive)?.time
        return Choice(chosen == id, time?.let { Origin(it, open) }) { chosen = if (chosen == id) "" else id }
    }
    val times = state.splits.filter { !it.brakes }.mapNotNull { split -> Runs.bestRun(split, runs)?.let { Fact(split.label, it.text(split), it.about(split).endSpeed).with(act("t${split.key}")) } }
    val mark = if (demo) " (${stringResource(R.string.demo)})" else ""
    ValueCard(runs, drives, state.splits, times, R.string.best_times, R.string.shortest_ways, mark, state.main, state.seenForces, state.obdValues, ::act)
}

/** Tempo am Ende einer Strecke, für die Zeile unter der Zeit. */
private val SavedRun.endSpeed get() = if (headline.isWay) headlineSide?.let { (value, unit) -> "$value $unit" } else null

/** Stelle im Lauf, an der ein Höchstwert steht. at zählt auf dem Raster der Kurve, key ist die Größe im Diagramm. */
class Jump(val id: String, val at: Float, val key: String)

private fun placeOf(id: String, run: SavedRun): Jump? {
    val data = Track.channels(run, 0f, detail = true)
    val (key, list) = when (id) {
        Force.SPEED.name -> "speed" to data.speed
        Force.GAS.name -> "g" to data.g
        Force.BRAKE.name -> "g" to data.g.map { -it }
        else -> id to (data.obd.entries.find { it.key.key == id }?.value ?: return null)
    }
    return Jump(id, list.indices.maxBy { list[it] }.toFloat(), key)
}

/** Werte eines Laufs. Zeit und Weg bestimmen den Abschnitt im Diagramm darunter, Höchstwerte die Stelle. Die Querbeschleunigung hat dort keine Kurve. */
@Composable
fun RunValues(run: SavedRun, splits: List<Split>, picked: String?, jump: Jump?, onPick: (Split) -> Unit, onJump: (Jump?) -> Unit) {
    fun act(id: String): Choice? {
        splits.find { id == "w${it.key}" }?.let { split -> return Choice(split.key == picked) { onPick(split) } }
        if (id in listOf(Force.SIDE.name, Pull.LEFT.name, Pull.RIGHT.name)) return null
        return Choice(jump?.id == id) { onJump(if (jump?.id == id) null else placeOf(id, run)) }
    }
    val times = run.timings().map { (split, timing) ->
        // Zwei Standardabweichungen: Der wahre Wert liegt meist in diesem Bereich.
        val range = if (split.isWay) run.about(split).endSpeed else if (timing.sigma.isNaN()) null else "±${SavedRun.seconds(timing.sigma * 2)} s"
        Fact(split.label, "${SavedRun.seconds(timing.seconds)} s", range, split.key == picked, onPick = { onPick(split) })
    }
    ValueCard(listOf(run), emptyList(), splits, times, R.string.times, R.string.ways, act = ::act, goal = run.headline, forces = Runs.seenForces, obdValues = Runs.obdValues)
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
