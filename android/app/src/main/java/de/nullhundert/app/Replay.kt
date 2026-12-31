package de.nullhundert.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Stelle in einer Fahrt, die sich abspielen lässt. Karte, Diagramm und Messwerte teilen sie sich, gleich wie abspielen.js in der iPhone-App.
 * at zählt in Werten ab dem Anfang, step ist ihr Abstand in Sekunden. Am Ende bleibt es stehen, dann beginnt es von vorn.
 */
class Player(count: Int, val step: Double, private val speeds: List<Float>, start: Float = 0f) {
    val last = max(0, count - 1).toFloat()
    var at by mutableFloatStateOf(start.coerceIn(0f, last))
        private set
    var playing by mutableStateOf(false)
        private set
    var rate by mutableFloatStateOf(speeds[0])
        private set

    fun seek(next: Float) {
        at = next.coerceIn(0f, last)
    }

    fun toggle() {
        if (!playing && at >= last) at = 0f
        playing = !playing
    }

    fun faster() {
        rate = speeds[(speeds.indexOf(rate) + 1) % speeds.size]
    }

    /** Läuft, solange der Knopf dafür zu sehen ist. */
    suspend fun run() {
        var before = withFrameMillis { it }
        try {
            while (playing) {
                val now = withFrameMillis { it }
                seek(at + ((now - before) / 1000.0 / step * rate).toFloat())
                before = now
                if (at >= last) playing = false
            }
        } finally {
            playing = false
        }
    }

    companion object {
        val RUN = listOf(1f, 0.5f, 0.25f)
        val DRIVE = listOf(10f, 30f, 1f)
    }
}

/** Knopf zum Abspielen und Anhalten, daneben das Tempo. */
@Composable
fun PlayButton(player: Player) {
    LaunchedEffect(player, player.playing) { if (player.playing) player.run() }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledIconButton(player::toggle) {
            Icon(painterResource(if (player.playing) R.drawable.pause else R.drawable.play), stringResource(if (player.playing) R.string.replay_pause else R.string.replay_play))
        }
        val shown = when (player.rate) {
            0.5f -> "½"
            0.25f -> "¼"
            else -> "${player.rate.roundToInt()}"
        }
        val hint = stringResource(R.string.replay_speed, shown)
        Box(
            Modifier.widthIn(min = 44.dp).height(34.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(onClick = player::faster).semantics { contentDescription = hint }.padding(horizontal = 10.dp),
            Alignment.Center
        ) { Text("$shown×", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium.digits()) }
    }
}

private fun clock(seconds: Double, long: Boolean) =
    if (long) String.format(Locale.ROOT, "%d:%02d", seconds.toInt() / 60, seconds.toInt() % 60) else "${Garage.decimal(seconds, 1)} s"

/**
 * Große Karte mit Auto und Zeitleiste, darunter zum Blättern Diagramm, Messwerte und die Koordinaten aus places. Nach unten wischen klappt sie ein.
 * zero = Stelle, an der die Zeit 0 ist.
 */
@Composable
fun ReplayPage(data: Channels, whole: List<TrackPoint>, zero: Float, speeds: List<Float>, modifier: Modifier, places: Pair<Place, Place>) {
    val player = remember(data) { Player(data.speed.size, data.step, speeds) }
    val track = remember(player, whole) { Track.between(whole, player.last * data.step) }
    Box(modifier) {
        // Die Karte liegt in fester Größe hinter der Schublade, sonst zeichnete sie sich beim Einklappen ständig neu
        var covered by remember { mutableIntStateOf(0) }
        if (covered > 0) TrackMap(track, Modifier.fillMaxSize(), large = true, covered = { covered }) { Track.placeAt(track, player.at * data.step) }
        var open by rememberSaveable { mutableStateOf(true) }
        var pulled by remember { mutableFloatStateOf(0f) }
        val fold = stringResource(if (open) R.string.fold else R.string.unfold)
        Column(
            Modifier.align(Alignment.BottomCenter).onSizeChanged { covered = it.height }.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceBright, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .draggable(rememberDraggableState { pulled += it }, Orientation.Vertical, onDragStarted = { pulled = 0f }, onDragStopped = { speed ->
                    val way = pulled + speed * 0.1f
                    if (abs(way) > 60) open = way < 0
                })
                .padding(horizontal = 16.dp).padding(bottom = 12.dp)
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).clip(CircleShape).clickable(onClickLabel = fold, role = Role.Button) { open = !open }.semantics { contentDescription = fold }.padding(horizontal = 20.dp, vertical = 9.dp)) {
                Box(Modifier.size(38.dp, 5.dp).background(MaterialTheme.colorScheme.outlineVariant, CircleShape))
            }
            val seconds = (player.at - zero) * data.step
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlayButton(player)
                Spacer(Modifier.weight(1f))
                val meters = data.way[player.at.roundToInt()]
                Text(
                    if (abs(meters) < 10_000) "${signed(meters, 0)} m" else "${signed(meters / 1000, 1)} km", Modifier.padding(end = 14.dp), MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge.digits()
                )
                Text(
                    (if (seconds < -0.05) "−" else "") + clock(abs(seconds), player.last * data.step > 90), fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge.digits()
                )
            }
            val label = stringResource(R.string.moment)
            Slider(player.at, player::seek, Modifier.fillMaxWidth().semantics { contentDescription = label }, valueRange = 0f..max(1f, player.last))
            AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                val pager = rememberPagerState(1) { 3 }
                val scope = rememberCoroutineScope()
                Column {
                    Box(Modifier.padding(top = 4.dp, bottom = 18.dp)) {
                        Choice(listOf(0, 1, 2), pager.targetPage, { scope.launch { pager.animateScrollToPage(it) } }, MaterialTheme.colorScheme.surfaceContainerHigh) {
                            stringResource(listOf(R.string.chart, R.string.values_word, R.string.places)[it])
                        }
                    }
                    HorizontalPager(pager, Modifier.animateContentSize(), pageSpacing = 16.dp, verticalAlignment = Alignment.Top) { page ->
                        when (page) {
                            0 -> PlainChart(data, zero, player)
                            1 -> ValueGrid(data, player)
                            else -> Places(places.first, places.second)
                        }
                    }
                }
            }
        }
    }
}

/** Alle Werte passen ohne Rollen hinein, bei vielen in vier Spalten und etwas kleiner. */
@Composable
private fun ValueGrid(data: Channels, player: Player) {
    val values = valuesAt(data, player.at.roundToInt())
    val columns = if (values.size > 9) 4 else 3
    val big = if (columns == 4) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleMedium
    val small = if (columns == 4) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium
    Column(verticalArrangement = Arrangement.spacedBy(if (columns == 4) 4.dp else 8.dp)) {
        for (row in values.chunked(columns)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((name, value, unit) in row) Column(Modifier.weight(1f).then(if (name == R.string.obd_power) Modifier.clickable(role = Role.Button, onClick = Units::turnPower) else Modifier)) {
                Text(stringResource(name), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false, style = small)
                Row {
                    Text(value, Modifier.alignByBaseline(), maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold, style = big.digits())
                    Text(" $unit", Modifier.alignByBaseline(), MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false, style = small)
                }
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
