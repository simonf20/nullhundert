package de.nullhundert.app

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min

/** share wächst von 0 bis 1, ab 1 ist es Zeit (now). */
class ShiftAdvice(val share: Double, val now: Boolean, val next: Int)

/** Anzeige der Schaltempfehlung. like = Anzeigen beim Messen, denen sie zu ähnlich sähe. */
enum class ShiftKind(@param:StringRes val title: Int, private val like: Set<Signal> = emptySet()) {
    ARROW(R.string.shift_arrow), BAR(R.string.shift_bar, setOf(Signal.SPEED, Signal.MIDDLE)),
    EDGE(R.string.shift_edge, setOf(Signal.GLOW, Signal.GROW, Signal.SIDES, Signal.HAZE));

    companion object {
        fun free(signal: Signal) = entries.filter { signal !in it.like }
    }

    /** Diese Anzeige, oder die erste freie. */
    fun beside(signal: Signal) = if (signal in like) free(signal).first() else this
}

/**
 * Schaltempfehlung während der Fahrt, gleich wie schalten.js in der iPhone-App. Den Gang liefert der OBD-Adapter.
 * Wann es so weit ist, entscheidet das Tempo: Es kommt öfter als die Drehzahl, und im selben Gang gehört zu jedem Tempo eine feste Drehzahl.
 */
object ShiftCoach {
    private const val REACT = 0.35 // s, so lange brauchen Mensch und Getriebe
    private const val RISE = 0.85 // ab diesem Anteil des Schalttempos wächst der Balken
    private const val PUSH = 0.08 // g, darunter beschleunigt das Auto nicht richtig
    private const val PEDAL = 60 // %, mit weniger Gas gilt der Schaltpunkt nicht

    fun advice(points: List<ShiftPoint>?, kmh: Double, forward: Double, gear: Int?, pedal: Double?): ShiftAdvice? {
        val point = points?.find { it.gear == gear } ?: return null
        if (if (pedal != null) pedal < PEDAL else forward < PUSH) return null
        val ahead = kmh + max(0.0, forward) * 9.81 * 3.6 * REACT
        val share = min(1.0, (ahead / point.kmh - RISE) / (1 - RISE))
        return if (share > 0) ShiftAdvice(share, share >= 1, point.gear + 1) else null
    }
}

const val SHIFT_PREVIEW = 2600L // ms

/** Liegt über dem Bildschirm. Blau, damit es sich von Rot, Orange und Grün der Messanzeige abhebt. since ist der Beginn einer Probe, sonst 0. */
@Composable
fun ShiftHint(kind: ShiftKind, since: Long) {
    val state = rememberLive {
        val part = (System.currentTimeMillis() - since) / SHIFT_PREVIEW.toDouble()
        val advice = if (part < 1) ShiftAdvice(min(1.0, part * 1.8), part > 0.55, 3) else CarData.advice(Runs.live ?: Runs.viewer)
        advice?.let { it to (System.currentTimeMillis() / 100 % 2 == 0L) }
    } ?: return
    val (advice, lit) = state
    if (kind != ShiftKind.BAR && !advice.now) return
    val blue = MaterialTheme.colorScheme.primary
    val label = stringResource(R.string.shift_into, advice.next)
    val named = Modifier.semantics { contentDescription = label }
    when (kind) {
        ShiftKind.EDGE -> Box(named.fillMaxSize().alpha(if (lit) 1f else 0.15f).border(12.dp, blue, displayCorners().let { (a, b, c, d) -> RoundedCornerShape(a, b, c, d) }))
        ShiftKind.BAR -> Box(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, bottom = 176.dp), Alignment.BottomCenter) {
            Box(named.fillMaxWidth().height(20.dp).background(MaterialTheme.colorScheme.surfaceBright, CircleShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape).padding(2.dp), Alignment.Center) {
                Box(Modifier.fillMaxWidth(advice.share.toFloat()).fillMaxHeight().alpha(if (advice.now && !lit) 0.25f else 1f).background(blue, CircleShape))
            }
        }
        ShiftKind.ARROW -> Box(Modifier.fillMaxSize(), Alignment.Center) {
            Row(
                named.alpha(if (lit) 1f else 0.8f).background(Color(0xFF0060DF), RoundedCornerShape(32.dp)).padding(horizontal = 34.dp, vertical = 10.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically
            ) {
                Text("▲", color = Color.White, fontSize = 40.sp)
                Text("${advice.next}", color = Color.White, fontSize = 68.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
