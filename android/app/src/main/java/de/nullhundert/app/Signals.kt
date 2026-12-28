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
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Zeigt auf jeder Seite, dass gemessen wird. Vorübergehend mehrere Varianten zur Auswahl in den Einstellungen. */
enum class Signal(@param:StringRes val title: Int) {
    DOT(R.string.signal_dot), LINE(R.string.signal_line), SWEEP(R.string.signal_sweep), SPEED(R.string.signal_speed),
    HEART(R.string.signal_heart), GLOW(R.string.signal_glow)
}

const val PREVIEW = 4000L // ms, so lange läuft eine Probe

/** Läuft endlos von 0 bis 1, mit back hin und zurück. Ohne Animationen im System steht der Wert still. */
@Composable
private fun loop(duration: Int, back: Boolean = false): State<Float> = rememberInfiniteTransition(label = "Messung").animateFloat(
    0f, 1f,
    infiniteRepeatable(
        if (back) tween(duration) else tween(duration, easing = LinearEasing), if (back) RepeatMode.Reverse else RepeatMode.Restart
    ),
    label = "Messung"
)

/** Neben dem Seitennamen. */
@Composable
fun SignalDot(modifier: Modifier) {
    val pulse by loop(700, back = true)
    val color = recordColor
    val hint = stringResource(R.string.signal_on)
    Canvas(modifier.size(12.dp).semantics { contentDescription = hint }) { drawCircle(color, alpha = 0.25f + 0.75f * pulse) }
}

/** Linie direkt unter der Titelleiste. since ist der Beginn einer Probe, sonst 0. */
@Composable
fun SignalLine(signal: Signal, highest: Double, since: Long, modifier: Modifier) {
    val hint = stringResource(R.string.signal_on)
    val whole = modifier.fillMaxWidth().semantics { contentDescription = hint }
    when (signal) {
        Signal.LINE -> PulseLine(whole)
        Signal.SWEEP -> SweepLine(whole)
        Signal.SPEED -> SpeedLine(highest, since, whole)
        Signal.HEART -> HeartLine(whole)
        else -> Unit
    }
}

@Composable
private fun PulseLine(modifier: Modifier) {
    val pulse by loop(800, back = true)
    val color = recordColor
    Canvas(modifier.height(4.dp)) {
        val width = size.width * (0.55f + 0.45f * pulse)
        drawRoundRect(
            color, Offset((size.width - width) / 2, 0f), Size(width, size.height), CornerRadius(size.height / 2), alpha = 0.25f + 0.75f * pulse
        )
    }
}

/** Ein Licht mit Schweif wandert von links nach rechts. */
@Composable
private fun SweepLine(modifier: Modifier) {
    val way by loop(1500)
    val color = recordColor
    Canvas(modifier.height(4.dp).clipToBounds()) {
        drawRect(color, alpha = 0.18f)
        val tail = size.width / 2
        val from = -tail + (size.width + tail) * way
        drawRect(Brush.horizontalGradient(listOf(color.copy(alpha = 0f), color), from, from + tail), Offset(from, 0f), Size(tail, size.height))
    }
}

/** Wächst mit dem Tempo, voll beim Höchsttempo des Profils. */
@Composable
private fun SpeedLine(highest: Double, since: Long, modifier: Modifier) {
    val color = recordColor
    val wanted = rememberLive {
        if (since > 0) {
            sin(min(1.0, (System.currentTimeMillis() - since) / PREVIEW.toDouble()) * PI).toFloat()
        } else {
            val kmh = Runs.live?.current()?.kmh ?: 0.0
            (kmh / max(30.0, max(highest, kmh))).toFloat()
        }
    }
    val share by animateFloatAsState(wanted, tween(120, easing = LinearEasing), label = "Tempo")
    Canvas(modifier.height(4.dp)) {
        drawRect(color, alpha = 0.18f)
        drawRoundRect(color, Offset.Zero, Size(max(8 * density, size.width * share), size.height), CornerRadius(size.height / 2))
    }
}

/** Ein Schlag, 180 × 24 Punkte. */
private val BEAT = listOf(
    70f to 0f, 6f to -4f, 6f to 4f, 8f to 0f, 5f to 4f, 7f to -20f, 8f to 22f, 5f to -6f, 12f to 0f, 7f to -5f, 8f to 5f, 38f to 0f
)

@Composable
private fun HeartLine(modifier: Modifier) {
    val way by loop(1100)
    val color = recordColor
    val path = remember { Path() }
    Canvas(modifier.height(15.dp).clipToBounds()) {
        path.reset()
        var x = -180 * way
        path.moveTo(x * density, 18 / 24f * size.height)
        while (x * density < size.width) {
            for ((dx, dy) in BEAT) {
                x += dx
                path.relativeLineTo(dx * density, dy / 24f * size.height)
            }
        }
        drawPath(path, color, style = Stroke(2.5f * density, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Der ganze Bildschirmrand leuchtet. */
@Composable
fun SignalFrame() {
    val pulse by loop(1100, back = true)
    val color = recordColor
    val hint = stringResource(R.string.signal_on)
    Canvas(Modifier.fillMaxSize().semantics { contentDescription = hint }) {
        val strength = 0.35f + 0.65f * pulse
        val corner = CornerRadius(40 * density)
        for (width in listOf(6f, 14f, 24f, 36f, 50f)) drawRoundRect(color, cornerRadius = corner, style = Stroke(width * density), alpha = 0.13f * strength)
        drawRoundRect(color, cornerRadius = corner, style = Stroke(6 * density), alpha = strength)
    }
}
