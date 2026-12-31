package de.nullhundert.app

import android.os.Build
import android.view.RoundedCorner
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Zeigt auf jeder Seite, dass gemessen wird. Rot heißt außerhalb des Messbereichs, orange darin, grün Ziel erreicht. */
enum class Signal(@param:StringRes val title: Int, val spot: Spot = Spot.BAND) {
    GLOW(R.string.signal_glow, Spot.FRAME), LINE(R.string.signal_line), SWEEP(R.string.signal_sweep), SPEED(R.string.signal_speed), MIDDLE(R.string.signal_middle), LEDS(R.string.signal_leds),
    GROW(R.string.signal_grow, Spot.FRAME), SIDES(R.string.signal_sides, Spot.FRAME),
    HAZE(R.string.signal_haze, Spot.FRAME), OFF(R.string.none, Spot.NONE);

    /** Im Streifen unter der Titelleiste oder über dem ganzen Bildschirm */
    enum class Spot { BAND, FRAME, NONE }

    val inBand get() = spot == Spot.BAND
}

const val PREVIEW = 5000L // ms, so lange läuft eine Probe

/** Höhe des Streifens unter der Titelleiste. Die Kacheln beginnen erst darunter. */
val BAND = 14.dp

/** Läuft endlos von 0 bis 1, mit back hin und zurück. Ohne Animationen im System steht der Wert still. */
@Composable
private fun loop(duration: Int, back: Boolean = false): State<Float> = rememberInfiniteTransition(label = "Messung").animateFloat(
    0f, 1f,
    infiniteRepeatable(
        if (back) tween(duration) else tween(duration, easing = LinearEasing), if (back) RepeatMode.Reverse else RepeatMode.Restart
    ),
    label = "Messung"
)

private class Reading(val zone: Zone, val share: Float)

/** Zustand und Füllstand (voll beim Ziel). Eine Probe ab since spielt alle drei Farben einmal durch. */
@Composable
private fun rememberReading(goal: Split, since: Long): Reading = rememberLive {
    if (since > 0) {
        val part = min(1f, (System.currentTimeMillis() - since) / PREVIEW.toFloat())
        Reading(if (part < 0.3f) Zone.OUT else if (part < 0.7f) Zone.IN else Zone.DONE, min(1f, part / 0.7f))
    } else {
        val kmh = Runs.live?.current()?.kmh ?: 0.0
        val zone = Runs.watch.zone
        // Beim Bremsen schrumpft er mit dem Tempo
        Reading(zone, if (zone == Zone.DONE) 1f else min(1.0, if (goal.isWay) (Runs.watch.meters ?: 0.0) / goal.meters else kmh / if (goal.brakes) goal.from else goal.to).toFloat())
    }
}

@Composable
private fun smooth(share: Float): Float {
    val shown by animateFloatAsState(share, tween(120, easing = LinearEasing), label = "Tempo")
    return shown
}

/** Linie oder Leuchten im Streifen unter der Titelleiste, waagerecht mittig. since ist der Beginn einer Probe, sonst 0. */
@Composable
fun SignalBand(signal: Signal, goal: Split, since: Long) {
    val hint = stringResource(R.string.signal_on)
    val reading = rememberReading(goal, since)
    val color = zoneColor(reading.zone)
    val whole = Modifier.fillMaxSize().semantics { contentDescription = hint }
    when (signal) {
        Signal.LINE -> PulseLine(color, whole)
        Signal.SWEEP -> SweepLine(color, whole)
        Signal.SPEED -> SpeedLine(color, smooth(reading.share), whole)
        Signal.MIDDLE -> MiddleLine(color, smooth(reading.share), whole)
        Signal.LEDS -> Leds(color, reading, whole)
        else -> Unit
    }
}

private val THICK = 4.dp

/** Linie der Breite width ab left, in der Mitte des Streifens. */
private fun DrawScope.bar(color: Color, left: Float, width: Float, alpha: Float = 1f) {
    val high = THICK.toPx()
    drawRoundRect(color, Offset(left, (size.height - high) / 2), Size(width, high), CornerRadius(high / 2), alpha = alpha)
}

@Composable
private fun PulseLine(color: Color, modifier: Modifier) {
    val pulse by loop(800, back = true)
    Canvas(modifier) {
        val width = size.width * (0.55f + 0.45f * pulse)
        bar(color, (size.width - width) / 2, width, 0.3f + 0.7f * pulse)
    }
}

/** Ein Licht mit Schweif wandert von links nach rechts. */
@Composable
private fun SweepLine(color: Color, modifier: Modifier) {
    val way by loop(1500)
    Canvas(modifier.clipToBounds()) {
        bar(color, 0f, size.width, 0.18f)
        val tail = size.width / 2
        val from = -tail + (size.width + tail) * way
        val high = THICK.toPx()
        drawRect(
            Brush.horizontalGradient(listOf(color.copy(alpha = 0f), color), from, from + tail),
            Offset(from, (size.height - high) / 2), Size(tail, high)
        )
    }
}

/** Wächst mit dem Tempo, voll beim Ziel. */
@Composable
private fun SpeedLine(color: Color, share: Float, modifier: Modifier) = Canvas(modifier) {
    bar(color, 0f, size.width, 0.18f)
    bar(color, 0f, max(8 * density, size.width * share))
}

/** Wächst mit dem Tempo von der Mitte nach außen. */
@Composable
private fun MiddleLine(color: Color, share: Float, modifier: Modifier) = Canvas(modifier) {
    bar(color, 0f, size.width, 0.18f)
    val width = max(8 * density, size.width * share)
    bar(color, (size.width - width) / 2, width)
}

private const val LEDS = 6 // je Seite

/** Leuchten wie im Rennlenkrad: gehen von außen nach innen an und blinken beim Ziel. */
@Composable
private fun Leds(color: Color, reading: Reading, modifier: Modifier) {
    val blink by loop(140, back = true)
    Canvas(modifier) {
        val lit = (reading.share * LEDS).roundToInt()
        val strength = if (reading.zone == Zone.DONE) 0.15f + 0.85f * blink else 1f
        val gap = 6 * density
        val edge = 16 * density
        val high = 8 * density
        val width = (size.width - 2 * edge - gap * (2 * LEDS - 1)) / (2 * LEDS)
        for (i in 0 until 2 * LEDS) {
            val on = min(i, 2 * LEDS - 1 - i) < lit
            drawRoundRect(
                color, Offset(edge + i * (width + gap), (size.height - high) / 2), Size(width, high), CornerRadius(high / 2),
                alpha = (if (on) 1f else 0.18f) * strength
            )
        }
    }
}

/** Balken links und rechts, die mit dem Tempo steigen. */
@Composable
private fun Sides(color: Color, share: Float, modifier: Modifier) = Canvas(modifier) {
    val width = 7 * density
    val top = size.height * 0.12f // die runden Ecken bleiben frei
    val long = size.height * 0.76f
    val filled = max(width, long * share)
    for (x in listOf(0f, size.width - width)) {
        drawRoundRect(color, Offset(x, top), Size(width, long), CornerRadius(width / 2), alpha = 0.18f)
        drawRoundRect(color, Offset(x, top + long - filled), Size(width, filled), CornerRadius(width / 2))
    }
}

/** Weicher Schein in der Farbe des Zustands, oben und unten. */
@Composable
private fun Haze(color: Color, modifier: Modifier) {
    val pulse by loop(1400, back = true)
    Canvas(modifier) {
        val none = color.copy(alpha = 0f)
        val strong = color.copy(alpha = 0.6f)
        drawRect(Brush.verticalGradient(0f to strong, 0.22f to none, 0.78f to none, 1f to strong), alpha = 0.45f + 0.55f * pulse)
    }
}

/** Eckenradien des Displays in Pixeln: oben links, oben rechts, unten rechts, unten links */
@Composable
fun displayCorners(): List<Float> {
    val view = LocalView.current
    if (Build.VERSION.SDK_INT >= 31) {
        val insets = view.rootWindowInsets
        return listOf(RoundedCorner.POSITION_TOP_LEFT, RoundedCorner.POSITION_TOP_RIGHT, RoundedCorner.POSITION_BOTTOM_RIGHT, RoundedCorner.POSITION_BOTTOM_LEFT).map {
            insets?.getRoundedCorner(it)?.radius?.toFloat() ?: 0f
        }
    }
    // Vorher steht der Radius nur in den Werten des Herstellers
    val resources = view.resources
    fun size(name: String) = resources.getIdentifier(name, "dimen", "android").takeIf { it != 0 }?.let(resources::getDimensionPixelSize)?.takeIf { it > 0 }?.toFloat()
    val all = size("rounded_corner_radius") ?: 0f
    val top = size("rounded_corner_radius_top") ?: all
    val bottom = size("rounded_corner_radius_bottom") ?: all
    return listOf(top, top, bottom, bottom)
}

/** Der Bildschirmrand leuchtet, ganz oder so weit, wie das Tempo reicht. */
@Composable
fun SignalFrame(signal: Signal, goal: Split, since: Long) {
    val hint = stringResource(R.string.signal_on)
    val reading = rememberReading(goal, since)
    val color = zoneColor(reading.zone)
    val whole = Modifier.fillMaxSize().semantics { contentDescription = hint }
    when (signal) {
        Signal.GLOW -> Glow(color, whole)
        Signal.GROW -> Grow(color, smooth(reading.share), whole)
        Signal.SIDES -> Sides(color, smooth(reading.share), whole)
        Signal.HAZE -> Haze(color, whole)
        else -> Unit
    }
}

@Composable
private fun Glow(color: Color, modifier: Modifier) {
    val corners = displayCorners()
    val pulse by loop(1100, back = true)
    Canvas(modifier) {
        val strength = 0.35f + 0.65f * pulse
        val (a, b, c, d) = corners.map { CornerRadius(it) }
        val edge = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), a, b, c, d)) }
        for (width in listOf(6f, 14f, 24f, 36f, 50f)) drawPath(edge, color, 0.13f * strength, Stroke(width * density))
        drawPath(edge, color, strength, Stroke(6 * density))
    }
}

/** Beginnt unten in der Mitte und wächst auf beiden Seiten nach oben, bis er sich oben schließt. */
@Composable
private fun Grow(color: Color, share: Float, modifier: Modifier) {
    val measure = remember { PathMeasure() }
    val corners = displayCorners()
    Canvas(modifier) {
        val middle = size.width / 2
        for (right in listOf(true, false)) {
            val x = if (right) size.width else 0f
            val top = min(corners[if (right) 1 else 0], middle)
            val low = min(corners[if (right) 2 else 3], middle)
            fun inner(r: Float) = if (right) x - r else x + r
            fun corner(r: Float, y: Float) = Rect(Offset(inner(r), y), r)
            val turn = if (right) -90f else 90f
            val whole = Path().apply {
                moveTo(middle, size.height)
                lineTo(inner(low), size.height)
                if (low > 0) arcTo(corner(low, size.height - low), 90f, turn, false)
                lineTo(x, top)
                if (top > 0) arcTo(corner(top, top), if (right) 0f else 180f, turn, false)
                lineTo(middle, 0f)
            }
            measure.setPath(whole, false)
            val part = Path()
            measure.getSegment(0f, measure.length * max(0.02f, share), part, true)
            for ((width, alpha) in listOf(30f to 0.12f, 18f to 0.22f, 8f to 1f)) drawPath(part, color, alpha, Stroke(width * density))
        }
    }
}
