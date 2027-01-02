package de.nullhundert.wear

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.pager.VerticalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.RadioButtonDefaults
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.VerticalPageIndicator
import androidx.wear.compose.material3.VerticalPagerScaffold
import kotlin.math.max

class WearActivity : ComponentActivity() {

    private val phone by lazy { Phone(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { WearApp(phone) } }
    }

    override fun onStart() {
        super.onStart()
        phone.open()
    }

    override fun onStop() {
        phone.close()
        super.onStop()
    }
}

private val Blue = Color(0xFF4C9BFF)
private val Orange = Color(0xFFFF9F0A)

/** Farben wie die Hauptkarte auf dem Handy, auf schwarzem Grund. */
private fun colorOf(mode: String) = when (mode) {
    "running" -> Color(0xFFFF9F0A)
    "ready" -> Color(0xFF32D76B)
    "best" -> Color(0xFFF2C037)
    "wait" -> Color(0xFFA5A5AD)
    else -> Blue
}

@Composable
fun WearApp(phone: Phone) {
    var goals by rememberSaveable { mutableStateOf(false) }
    val view = LocalView.current
    // Solange gemessen wird, bleibt das Display an
    LaunchedEffect(phone.card.on) {
        val window = (view.context as ComponentActivity).window
        if (phone.card.on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    BackHandler(goals) { goals = false }
    if (goals) {
        GoalList(phone.card) {
            phone.choose(it)
            goals = false
        }
    } else {
        // Nach oben wischen zeigt den G-Kreis
        val pages = rememberPagerState { 2 }
        // Neben dem G-Kreis steht rechts ein Höchstwert, dort wäre die Seitenanzeige im Weg
        VerticalPagerScaffold(pages, pageIndicator = { if (pages.targetPage == 0) VerticalPageIndicator(pages) }) {
            VerticalPager(pages) { if (it == 0) Measure(phone) { goals = true } else Forces(phone) }
        }
    }
}

private fun style(size: Int, weight: FontWeight = FontWeight.SemiBold) = TextStyle(fontSize = size.sp, fontWeight = weight, fontFeatureSettings = "tnum")

@Composable
private fun Measure(phone: Phone, onGoals: () -> Unit) {
    val card = phone.card
    val now = phone.now
    val running = card.mode == "running"
    // Wie im Auto steht während der Messung die Geschwindigkeit groß da, nach der Fahrt die Zeit
    val speed = running || (card.mode in listOf("wait", "ready") && now.speed != "–")
    val small = when {
        running -> now.forces.ifEmpty { card.label }
        speed -> now.forces.ifEmpty { card.detail }
        card.on && card.detail.isNotEmpty() -> "${card.label}\n${card.detail}"
        else -> card.label
    }
    val color by animateColorAsState(colorOf(card.mode), label = "Zustand")
    // Der Ring füllt sich im Lauf bis zum Ziel
    val share by animateFloatAsState(if (running) now.share else 1f, label = "Ring")
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Canvas(Modifier.fillMaxSize().padding(3.dp)) {
            val stroke = Stroke(6.dp.toPx(), cap = StrokeCap.Round)
            val inset = 3.dp.toPx()
            val area = Size(size.width - 2 * inset, size.height - 2 * inset)
            drawArc(color, 0f, 360f, false, Offset(inset, inset), area, alpha = 0.25f, style = stroke)
            drawArc(color, -90f, 360 * share, false, Offset(inset, inset), area, style = stroke)
        }
        Column(
            Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp), Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            Alignment.CenterHorizontally
        ) {
            Text(card.title, color = color, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style(14))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (speed) now.speed else card.value, Modifier.alignByBaseline(), Color.White, maxLines = 1, style = style(46, FontWeight.Bold))
                Text(if (speed) now.unit else card.unit, Modifier.alignByBaseline(), Color(0xFFA5A5AD), maxLines = 1, style = style(15))
            }
            if (running && now.seconds.isNotEmpty()) Text(now.seconds, color = Color.White, maxLines = 1, style = style(22, FontWeight.Bold))
            Text(
                small, color = Color(0xFFC8C8CE), textAlign = TextAlign.Center, maxLines = if (card.mode in listOf("wait", "ready")) 2 else 3, overflow = TextOverflow.Ellipsis,
                style = style(12, FontWeight.Normal)
            )
            // Vor der Fahrt zählt, ob alles bereit ist
            if (card.mode in listOf("wait", "ready") && now.lights.isNotEmpty()) Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                for ((name, state) in now.lights) Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).background(if (state > 1) Color(0xFFFF9F0A) else if (state > 0) Color(0xFF1FE066) else if (state < 0) Color(0xFFFF3B30) else Color(0xFF5C5C62), CircleShape))
                    Text(name, color = Color.White, maxLines = 1, style = style(11, FontWeight.Medium))
                }
            }
            if (card.hint != null) {
                Text(card.hint, Modifier.padding(top = 4.dp), Color.White, textAlign = TextAlign.Center, style = style(12))
            }
            Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(6.dp)) {
                val filled = ButtonDefaults.buttonColors(containerColor = if (card.on) Color(0xFF48484A) else Color(0xFF0060DF), contentColor = Color.White)
                Button(
                    phone::toggle, Modifier.height(40.dp), enabled = !phone.waiting, colors = filled, contentPadding = PaddingValues(horizontal = 16.dp)
                ) { Text(if (phone.waiting) "…" else card.button ?: stringResource(R.string.start), style = style(15)) }
                if (!running && card.goals.isNotEmpty()) {
                    Button(
                        onGoals, Modifier.height(40.dp), contentPadding = PaddingValues(horizontal = 12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2C2C2E), contentColor = Color.White)
                    ) { Text(card.goalTitle ?: stringResource(R.string.goal), style = style(15)) }
                }
            }
        }
    }
}

/**
 * G-Kreis wie unter „Live“. Der Punkt zeigt, wohin es einen drückt: beim Gasgeben nach unten, beim Bremsen nach oben, in der Rechtskurve nach links.
 * Die Fläche zeigt den stärksten Wert je Richtung, außen stehen die Höchstwerte.
 */
@Composable
private fun Forces(phone: Phone) = BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
    val (push, reach, peaks, now, spots) = phone.now.circle
    val ring = minOf(maxWidth, maxHeight) * 0.68f
    Canvas(Modifier.size(ring)) {
        val middle = Offset(size.width / 2, size.height / 2)
        val radius = size.minDimension / 2 - 1.dp.toPx()
        // Der Ring ist das Ende der Skala (1,2 g), stärkere Kräfte stehen am Rand
        fun place(p: Offset) = Offset(-p.x, p.y) * (radius / max(1.2f, p.getDistance())) + middle
        drawCircle(Blue, radius, middle, alpha = 0.1f)
        drawCircle(Blue, radius, middle, alpha = 0.6f, style = Stroke(2.dp.toPx()))
        val line = 1.dp.toPx()
        for (part in listOf(1.2f, 2.4f)) drawCircle(Blue, radius / part, middle, alpha = 0.3f, style = Stroke(line))
        drawLine(Blue, middle - Offset(radius, 0f), middle + Offset(radius, 0f), line, alpha = 0.3f)
        drawLine(Blue, middle - Offset(0f, radius), middle + Offset(0f, radius), line, alpha = 0.3f)
        if (reach.size > 1) {
            val area = outline(reach.map(::place))
            drawPath(area, Blue, alpha = 0.25f)
            drawPath(area, Blue, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
            for (spot in spots) drawCircle(Blue, 1.6.dp.toPx(), place(spot))
        }
        if (push != null) {
            drawCircle(Color.Black, 7.5.dp.toPx(), place(push))
            drawCircle(Orange, 6.dp.toPx(), place(push))
        }
    }
    val side = (minOf(maxWidth, maxHeight) - ring) / 2
    for ((i, place) in listOf(Alignment.TopCenter, Alignment.CenterStart, Alignment.CenterEnd, Alignment.BottomCenter).withIndex()) {
        val value = peaks.getOrNull(i) ?: "–"
        if (i == 1 || i == 2) Column(Modifier.align(place).width(side), horizontalAlignment = Alignment.CenterHorizontally) { Peak(value) }
        else Row(Modifier.align(place).height(side), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) { Peak(value) }
    }
    // Was gerade wirkt, steht oben links im Kreis. Dort ist der Punkt nur beim Bremsen in einer Rechtskurve.
    if (push != null) Text(
        "$now g", Modifier.offset(-ring * 0.2f, -ring * 0.2f).background(Color.Black.copy(alpha = 0.7f), CircleShape).padding(horizontal = 6.dp), Orange, maxLines = 1,
        style = style(16, FontWeight.Bold)
    ) else Text(
        if (phone.card.on) phone.card.title else stringResource(R.string.forces_idle), Modifier.width(ring * 0.8f).background(Color.Black.copy(alpha = 0.6f), CircleShape),
        Color(0xFFC8C8CE), textAlign = TextAlign.Center, style = style(12, FontWeight.Normal)
    )
}

/** Weiche geschlossene Linie durch die Punkte, gleich wie GMap.outline in der Handy-App */
private fun outline(all: List<Offset>): Path {
    val n = all.size

    // Griff der Kurve am Punkt p in Richtung seiner Nachbarn, höchstens ein Drittel so lang wie das Stück bis zum nächsten Punkt
    fun grip(before: Offset, p: Offset, after: Offset, part: Float, sign: Int): Offset {
        val way = after - before
        val long = way.getDistance().coerceAtLeast(0.001f)
        return p + way * (sign * minOf(long / 8, part / 3) / long)
    }
    val path = Path()
    path.moveTo(all[0].x, all[0].y)
    for (i in 0 until n) {
        val (a, b, c, d) = listOf(all[(i + n - 1) % n], all[i], all[(i + 1) % n], all[(i + 2) % n])
        val part = (c - b).getDistance()
        val out = grip(a, b, c, part, 1)
        val into = grip(b, c, d, part, -1)
        path.cubicTo(out.x, out.y, into.x, into.y, c.x, c.y)
    }
    path.close()
    return path
}

@Composable
private fun Peak(value: String) {
    Text("max.", color = Color(0xFFA5A5AD), maxLines = 1, style = style(9, FontWeight.Normal))
    Text(value, color = Color.White, maxLines = 1, style = style(13))
}

/** Auswahl, was beim Messen groß dasteht. */
@Composable
private fun GoalList(card: Card, onChoose: (Int) -> Unit) = ScalingLazyColumn(Modifier.fillMaxSize().background(Color.Black)) {
    item { ListHeader { Text(card.goalTitle ?: stringResource(R.string.goal)) } }
    items(card.goals.withIndex().toList()) { (i, name) ->
        RadioButton(
            selected = i == card.goal, onSelect = { onChoose(i) }, modifier = Modifier.fillMaxWidth(),
            colors = RadioButtonDefaults.radioButtonColors(
                selectedContainerColor = Color(0xFF0060DF), selectedContentColor = Color.White, selectedControlColor = Color.White,
                unselectedContainerColor = Color(0xFF2C2C2E), unselectedContentColor = Color.White
            )
        ) { Text(name) }
    }
}
