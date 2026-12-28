package de.nullhundert.app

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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min

/**
 * Zeigt auf jeder Seite, dass gemessen wird. Vorübergehend mehrere Varianten zur Auswahl in den Einstellungen.
 * Die Farbe sagt bei allen dasselbe, siehe zoneColor.
 */
enum class Signal(@param:StringRes val title: Int) {
    DOT(R.string.signal_dot), LINE(R.string.signal_line), SWEEP(R.string.signal_sweep), SPEED(R.string.signal_speed),
    GLOW(R.string.signal_glow), GROW(R.string.signal_grow);

    /** Läuft im Streifen unter der Titelleiste, sonst am Bildschirmrand. */
    val inBand get() = this != GLOW && this != GROW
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
        Reading(zone, if (zone == Zone.DONE) 1f else min(1.0, kmh / if (goal.brakes) goal.from else goal.to).toFloat())
    }
}

@Composable
private fun smooth(share: Float): Float {
    val shown by animateFloatAsState(share, tween(120, easing = LinearEasing), label = "Tempo")
    return shown
}

/** Punkt oder Linie im Streifen unter der Titelleiste, waagerecht mittig. since ist der Beginn einer Probe, sonst 0. */
@Composable
fun SignalBand(signal: Signal, goal: Split, since: Long) {
    val hint = stringResource(R.string.signal_on)
    val reading = rememberReading(goal, since)
    val color = zoneColor(reading.zone)
    val whole = Modifier.fillMaxSize().semantics { contentDescription = hint }
    when (signal) {
        Signal.DOT -> Dot(color, whole)
        Signal.LINE -> PulseLine(color, whole)
        Signal.SWEEP -> SweepLine(color, whole)
        Signal.SPEED -> SpeedLine(color, smooth(reading.share), whole)
        else -> Unit
    }
}

private val THICK = 4.dp

@Composable
private fun Dot(color: Color, modifier: Modifier) {
    val pulse by loop(700, back = true)
    Canvas(modifier) { drawCircle(color, 5.5f * density, alpha = 0.3f + 0.7f * pulse) }
}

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

private const val CORNER = 40 // dp

/** Der Bildschirmrand leuchtet, ganz oder so weit, wie das Tempo reicht. */
@Composable
fun SignalFrame(signal: Signal, goal: Split, since: Long) {
    val hint = stringResource(R.string.signal_on)
    val reading = rememberReading(goal, since)
    val color = zoneColor(reading.zone)
    val whole = Modifier.fillMaxSize().semantics { contentDescription = hint }
    if (signal == Signal.GLOW) Glow(color, whole)
    if (signal == Signal.GROW) Grow(color, smooth(reading.share), whole)
}

@Composable
private fun Glow(color: Color, modifier: Modifier) {
    val pulse by loop(1100, back = true)
    Canvas(modifier) {
        val strength = 0.35f + 0.65f * pulse
        val corner = CornerRadius(CORNER * density)
        for (width in listOf(6f, 14f, 24f, 36f, 50f)) drawRoundRect(color, cornerRadius = corner, style = Stroke(width * density), alpha = 0.13f * strength)
        drawRoundRect(color, cornerRadius = corner, style = Stroke(6 * density), alpha = strength)
    }
}

/** Beginnt unten in der Mitte und wächst auf beiden Seiten nach oben, bis er sich oben schließt. */
@Composable
private fun Grow(color: Color, share: Float, modifier: Modifier) {
    val measure = remember { PathMeasure() }
    Canvas(modifier) {
        val middle = size.width / 2
        val r = min(CORNER * density, middle)
        for (right in listOf(true, false)) {
            val x = if (right) size.width else 0f
            val inner = if (right) x - r else x + r
            val whole = Path().apply {
                moveTo(middle, size.height)
                lineTo(inner, size.height)
                quadraticTo(x, size.height, x, size.height - r)
                lineTo(x, r)
                quadraticTo(x, 0f, inner, 0f)
                lineTo(middle, 0f)
            }
            measure.setPath(whole, false)
            val part = Path()
            measure.getSegment(0f, measure.length * max(0.02f, share), part, true)
            for ((width, alpha) in listOf(30f to 0.12f, 18f to 0.22f, 8f to 1f)) drawPath(part, color, alpha, Stroke(width * density))
        }
    }
}
