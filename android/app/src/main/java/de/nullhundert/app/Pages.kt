package de.nullhundert.app

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Alles, was die Seiten zeigen. Bei jeder Änderung in Runs neu gelesen. */
class UiState(
    val phase: Phase,
    /** Alle Läufe und die des gewählten Profils */
    val runs: List<SavedRun>,
    val own: List<SavedRun>,
    val cars: List<Car>,
    val car: Car?,
    /** Höchstwerte des Profils */
    val highest: Maxima,
    val splits: List<Split>,
    val main: Split,
    /** Auswahl der Seite „Läufe“, null = Min–Max */
    val range: Split?,
    /** Lauf, der gerade fertig wurde. */
    val finished: SavedRun?,
    val drives: List<Drive>,
    val signal: Signal,
    /** Fahrwerte beim Messen und ausgeblendete Kacheln */
    val forces: List<Force>,
    /** Auf „Messen“ bestimmt das Ziel, was zu sehen ist */
    val smart: Boolean,
    val hidden: Set<Tile>,
    val design: Design,
    val voice: Boolean,
    val carLive: Boolean,
    val stopOnDisconnect: Boolean,
    val idleMinutes: Int,
    val wallpaper: Boolean,
    /** Variante 2: Hintergrund und Kacheln getauscht */
    val swapped: Boolean,
    val ground: Ground,
    /** Der Hintergrund färbt die ganze Seite statt nur den Kopf */
    val groundWhole: Boolean,
    /** Auswahl oben nur als Symbol statt mit Text */
    val symbols: Boolean,
    val switcher: Switcher,
    val language: String,
    val mph: Boolean,
    val exactSpeed: Boolean,
    val kw: Boolean,
    val rollout: Boolean,
    val launch: Launch,
    /** Gerade läuft eine Demo. */
    val demo: Boolean,
    /** GPS-Genauigkeit in Metern */
    val accuracy: Int?,
    /** Externes GPS, das gerade misst, null = Handy */
    val gpsSource: GpsKind?,
    /** Gemerkte Geräte mit dem, was sie gerade machen */
    val devices: List<Pair<Device, LinkStatus>>,
    /** Fahrzeugdaten beim Messen, ob die übrigen mitgeschrieben werden, und was nach der Fahrt zu sehen ist */
    val measured: List<ObdValue>,
    val recordAll: Boolean,
    val obdValues: List<ObdValue>,
    val seenForces: List<Force>,
    /** Tempo vom OBD-Adapter statt vom Handy-GPS */
    val obdSpeed: Boolean,
    /** Funde der Suche */
    val found: List<Found>,
    val bluetooth: Bluetooth,
    val carStart: Boolean,
    /** Leistungskurve samt der Reibung im Motor */
    val grossCurve: Boolean,
    val shiftOn: Boolean,
    val shiftTone: Boolean,
    val shiftKind: ShiftKind,
    /** Beim Rollen scheint der Inhalt oben durch */
    val clearTop: Boolean,
    /** Mit Android Auto nach dem Verlassen startklar */
    val stay: Boolean,
    val spot: StartPoint?,
    /** Kacheln in der gewählten Reihenfolge und wie der Status aussieht */
    val tiles: List<Tile>,
    val statusLook: StatusLook,
    val statusTurns: Boolean,
    /** Farben der iPhone-App */
    val apple: Boolean,
    /** Werte unter der großen Zahl in Android Auto */
    val carValues: List<CarValue>
)

val IDLE_CHOICES = listOf(2, 5, 10, 20, 30, 0)
val CardShape = RoundedCornerShape(28.dp)
val FieldShape = RoundedCornerShape(16.dp)

fun TextStyle.digits() = copy(fontFeatureSettings = "tnum")

/** Datum und Uhrzeit in kurzer Form */
fun shortMoment(time: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Language.locale).format(Date(time))

fun format(pattern: String, time: Long): String = SimpleDateFormat(pattern, Language.locale).format(Date(time))

/** Gesetzt, solange an einem Regler gezogen wird. Dann rollt die Seite nicht. */
private val LocalHold = compositionLocalOf<MutableState<Boolean>?> { null }

/** Für Regler: Vom Berühren bis zum Loslassen bleibt die Seite stehen. */
@Composable
fun Modifier.holdsPage(): Modifier {
    val hold = LocalHold.current ?: return this
    return pointerInput(hold) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            hold.value = true
            try {
                do { val event = awaitPointerEvent(PointerEventPass.Final) } while (event.changes.any { it.pressed })
            } finally {
                hold.value = false
            }
        }
    }
}

/** form = true hält Eingabefelder über der Tastatur. */
@Composable
fun Page(padding: PaddingValues, bottom: Int = 24, form: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val hold = remember { mutableStateOf(false) }
    CompositionLocalProvider(LocalHold provides hold) {
        Column(
            (if (form) Modifier.consumeWindowInsets(padding).imePadding() else Modifier)
                .verticalScroll(rememberScrollState(), enabled = !hold.value)
                .padding(padding)
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottom.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
fun InfoCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    inset: Int = 20,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright)
    val inner: @Composable ColumnScope.() -> Unit = { Column(Modifier.padding(inset.dp), content = content) }
    if (onClick == null) {
        Card(modifier.fillMaxWidth(), shape = CardShape, colors = colors, content = inner)
    } else {
        Card(onClick, modifier.fillMaxWidth(), shape = CardShape, colors = colors, content = inner)
    }
}

@Composable
fun Soft(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

@Composable
fun Heading(text: String) = Text(
    text, Modifier.padding(start = 4.dp, top = 12.dp).semantics { heading() },
    MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall
)

/** Große Zahl mit Einheit. Passt sie nicht, wird sie kleiner. beside steht rechts daneben, mit einem feinen Strich abgetrennt. */
@Composable
fun Hero(value: String, unit: String, beside: (@Composable () -> Unit)? = null) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    val most = if (beside == null) 84.sp else 70.sp
    val ink = LocalContentColor.current
    val style = MaterialTheme.typography.displayLarge.digits()
        .copy(fontSize = most, lineHeight = 88.sp, letterSpacing = (-3).sp, fontWeight = FontWeight.Bold, color = ink)
    Row(Modifier.weight(1f)) {
        BasicText(
            value, Modifier.weight(1f, fill = false).alignByBaseline(), style = style, maxLines = 1, softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 40.sp, maxFontSize = most, stepSize = 2.sp)
        )
        Text(unit, Modifier.alignByBaseline().padding(horizontal = 8.dp), style = if (beside == null) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge)
    }
    if (beside != null) {
        Spacer(Modifier.size(1.5.dp, 60.dp).background(ink.copy(alpha = 0.3f), CircleShape))
        Column(Modifier.padding(start = 14.dp).widthIn(min = 88.dp)) { beside() }
    }
}

@Composable
fun Comparison(run: SavedRun) {
    val text = run.comparison(LocalContext.current) ?: return
    val better = run.valid && (run.gap() ?: 0.0) < 0
    Text(
        text, color = if (better) goodColor else MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = if (better) FontWeight.SemiBold else null, style = MaterialTheme.typography.bodyMedium
    )
}

/**
 * Ein Wert in einer kleinen Kachel. sub steht klein darunter, etwa das Maximum, more in einer weiteren Zeile. Mit onPick lässt sie sich auswählen.
 * turns wechselt per Tipp die Darstellung, die Punkte zeigen die Auswahl. Lässt sie sich auch auswählen, wählt der erste Tipp, die weiteren wechseln und der letzte wählt wieder ab.
 */
class Fact(
    val label: String, val value: String, val sub: String? = null, val picked: Boolean = false, val origin: Origin? = null,
    val onPick: (() -> Unit)? = null, val more: String? = null, val turns: Turns? = null
)

/** Fahrt, aus der ein Bestwert stammt. onShow öffnet sie. */
class Origin(val time: Long, val onShow: (() -> Unit)?)

/** Höchstens zwei Kacheln stehen nebeneinander. */
fun columnsFor(count: Int) = if (count == 1) 1 else 2

/** Was eine Kachel nacheinander zeigt: eine Richtung mit ihrem Namen in Maxima.of */
enum class Pull(val force: Force, @param:StringRes val side: Int? = null) {
    GAS(Force.GAS), BRAKE(Force.BRAKE), LEFT(Force.SIDE, R.string.side_left), RIGHT(Force.SIDE, R.string.side_right);

    fun of(max: Maxima) = when (this) {
        GAS -> max.gas
        BRAKE -> max.brake
        LEFT -> max.left
        RIGHT -> max.right
    }

    companion object {
        /** Längs zuerst, was zum Ziel passt, quer zuerst die Seite mit dem höheren Wert */
        fun order(force: Force, max: Maxima, goal: Split) = if (force == Force.GAS) {
            if (goal.brakes) listOf(BRAKE, GAS) else listOf(GAS, BRAKE)
        } else if (max.right > max.left) listOf(RIGHT, LEFT) else listOf(LEFT, RIGHT)
    }
}

/** So oft angetippt, gilt für „Messen“ und „Live“ */
private val turned = mutableStateMapOf<Force, Int>()

/** Die gewünschten Fahrwerte in ihrer Reihenfolge: groß der aktuelle Wert, darunter das Maximum. goal = Ziel der Messung */
@Composable
fun forceFacts(live: Live?, max: Maxima, wanted: List<Force>, goal: Split): List<Fact> {
    val known = live?.aligned == true

    // Der Sensor ist schneller als das GPS, von dem die Maxima kommen. Darum liegt das Maximum nie unter dem aktuellen Wert.
    @Composable
    fun pull(force: Force): Fact {
        val at = turned[force] ?: 0
        val pull = Pull.order(force, max, goal)[at]
        val now = if (!known) 0.0 else max(
            0.0, when (pull) {
                Pull.GAS -> live.forward
                Pull.BRAKE -> -live.forward
                Pull.LEFT -> -live.right
                Pull.RIGHT -> live.right
            }
        )
        val high = max(pull.of(max), now)
        val most = stringResource(R.string.max_value, if (high > 0.005) Garage.decimal(high, 2) else "–")
        return Fact(
            stringResource(pull.force.title), if (known) "${Garage.decimal(now, 2)} g" else "–", pull.side?.let { stringResource(it) + ", " + most } ?: most,
            turns = Turns(at, 2) { turned[force] = 1 - at }
        )
    }
    val kmh = live?.takeIf { it.gps }?.kmh
    val speed = max(max.speed, kmh ?: 0.0)
    val measuring = Runs.phase != Phase.OFF
    return wanted.map {
        when (it) {
            Force.SPEED -> Fact(
                stringResource(it.title), if (kmh != null) "${Units.fine(kmh)} ${Units.name}" else "–",
                stringResource(R.string.max_value, if (speed > 0) Units.fine(speed) else "–")
            )
            Force.GAS, Force.BRAKE -> pull(Force.GAS)
            Force.SIDE -> pull(it)
            // Beim Messen zählt die Strecke ab Beginn des Messbereichs, sonst seit dem Zurücksetzen
            Force.WAY -> Fact(
                stringResource(it.title), (if (measuring) Runs.covered else Runs.trip.meters)?.let(::distanceText) ?: "– m",
                stringResource(if (measuring) R.string.in_range else R.string.since_reset)
            )
            Force.SLOPE -> {
                val hill = Runs.hill.view()
                val text = hill.grade?.let { grade -> (if (grade <= -0.0005) "−" else "") + Garage.decimal(abs(grade) * 100, 1) } ?: "–"
                Fact(stringResource(it.title), "$text %", stringResource(if (hill.range) R.string.in_range else R.string.at_present))
            }
            Force.POWER -> {
                val now = Runs.effort.now
                val peak = Runs.effort.peak
                fun text(kw: Double) = "${Units.toPower(Garage.toPs(kw)).roundToInt()}"
                if (now == null && peak == 0.0) Fact(stringResource(it.title), "– ${Units.powerName}", stringResource(if (known) R.string.weight_missing else R.string.not_calibrated)) else Fact(
                    stringResource(it.title), "${now?.let(::text) ?: "–"} ${Units.powerName}", stringResource(R.string.max_value, if (peak > 0) text(peak) else "–"),
                    turns = Units.turnsOf(ObdValue.POWER, false)
                )
            }
        }
    }
}

/** Fahrzeugdaten des OBD-Adapters, leer ohne. Was gerade fehlt, steht als Strich. */
@Composable
fun obdFacts(view: ObdView, max: Map<ObdValue, Double> = view.max, min: Map<ObdValue, Double> = view.min, gross: Map<ObdValue, Double> = view.gross): List<Fact> = view.keys.map { key ->
    val full = listOfNotNull(gross[key], view.gross[key]).maxOrNull()?.takeIf { it > 0 }
    val most = listOfNotNull(max[key], view.max[key]).maxOrNull()
    val least = if (key in ObdValue.LOW) stringResource(R.string.min_value, key.text(listOfNotNull(min[key], view.min[key]).minOrNull())) + " · " else ""
    val whole = full != null && Units.friction
    // Beim angelernten Gaspedal der Pedalweg, nach dem Antippen der Wert vom Auto
    val taught = view.taught.takeIf { key == ObdValue.PEDAL }
    fun share(v: Double?) = if (taught != null && v != null && !Units.direct) PedalTeacher.share(taught, v) else v
    Fact(
        stringResource(key.title), "${key.text(share(if (whole) view.full[key] ?: view.now[key] else view.now[key]))} ${key.unit}", least + stringResource(R.string.max_value, key.text(share(if (whole) full else most))),
        more = if (taught != null) pedalLine() else full?.let { frictionLine() }, turns = Units.turnsOf(key, full != null, taught != null)
    )
}

/** Ob die Kachel den Pedalweg oder den Wert vom Auto zeigt */
@Composable
fun pedalLine() = stringResource(if (Units.direct) R.string.pedal_direct else R.string.pedal_travel)

/** Ob Drehmoment und Leistung die Reibung im Motor enthalten */
@Composable
fun frictionLine() = stringResource(if (Units.friction) R.string.with_friction else R.string.less_friction)

/** Kacheln in gleich breiten Spalten. inner = true in einer Karte, sonst stehen sie für sich auf der Seite. */
@Composable
fun Tiles(facts: List<Fact>, columns: Int = 2, inner: Boolean = true, big: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val small = if (big) MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 18.sp) else if (inner) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in facts.chunked(columns)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (fact in row) {
                    val shape = RoundedCornerShape(if (inner) 14.dp else 20.dp)
                    val turns = fact.turns
                    val choice = if (fact.onPick == null) turns?.let { Modifier.clip(shape).clickable(role = Role.Button, onClick = it.next) } ?: Modifier else {
                        Modifier.clip(shape).border(2.dp, if (fact.picked) colors.primary else Color.Transparent, shape).selectable(fact.picked, role = Role.RadioButton) {
                            if (turns == null || !fact.picked || turns.at == turns.count - 1) fact.onPick()
                            if (fact.picked) turns?.next?.invoke()
                        }
                    }
                    Column(
                        Modifier.weight(1f).background(if (inner) colors.surfaceContainerHigh else colors.surfaceBright, shape).then(choice)
                            .padding(horizontal = if (big) 12.dp else if (inner) 10.dp else 14.dp, vertical = if (big) 9.dp else if (inner) 8.dp else 12.dp)
                    ) {
                        BasicText(
                            fact.label, maxLines = 1, softWrap = false, style = small.copy(color = if (fact.picked) colors.primary else colors.onSurfaceVariant),
                            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = small.fontSize, stepSize = 0.5.sp)
                        )
                        // Die Punkte stehen unten rechts in der letzten Zeile, damit Name und Wert Platz haben
                        val lines = listOfNotNull(fact.sub, fact.more)

                        @Composable
                        fun line(last: Boolean, content: @Composable (Modifier) -> Unit) = if (turns == null || !last) content(Modifier) else {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                content(Modifier.weight(1f))
                                repeat(turns.count) { Box(Modifier.size(5.dp).background(if (it == turns.at) colors.primary else colors.outlineVariant, CircleShape)) }
                            }
                        }
                        line(lines.isEmpty()) {
                            BasicText(
                                fact.value, it, maxLines = 1, softWrap = false,
                                style = MaterialTheme.typography.titleLarge.digits().copy(fontWeight = FontWeight.SemiBold, color = colors.onSurface),
                                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = if (big) 24.sp else if (inner) 20.sp else 24.sp, stepSize = 1.sp)
                            )
                        }
                        lines.forEachIndexed { i, text ->
                            line(i == lines.lastIndex) {
                                BasicText(
                                    text, it, maxLines = 1, softWrap = false, style = small.digits().copy(color = colors.onSurfaceVariant),
                                    autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = small.fontSize, stepSize = 0.5.sp)
                                )
                            }
                        }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * Karte mit mehreren Seiten zum Wischen. Links steht der Name der Seite, rechts ein Punkt je Seite.
 * height gilt für den Inhalt, ohne Angabe bestimmt ihn die höchste Seite.
 */
@Composable
fun SwipeCard(pages: List<Pair<String, @Composable () -> Unit>>, height: Dp? = null, footer: @Composable () -> Unit = {}) {
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val at = min(pager.currentPage, pages.lastIndex)
    Card(Modifier.fillMaxWidth(), shape = CardShape, colors = CardDefaults.cardColors(containerColor = colors.surfaceBright)) {
        Row(Modifier.padding(start = 20.dp, end = 14.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                pages[at].first, Modifier.weight(1f).semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium
            )
            if (pages.size > 1) pages.forEachIndexed { i, (name) ->
                Box(
                    // Viele Punkte rücken zusammen, damit der Titel Platz hat
                    Modifier.size(if (pages.size > 6) 12.dp else 20.dp, 28.dp).clickable(onClickLabel = name) { scope.launch { pager.animateScrollToPage(i) } }
                        .semantics { contentDescription = name },
                    contentAlignment = Alignment.Center
                ) { Box(Modifier.size(if (pages.size > 6) 7.dp else 8.dp).background(if (i == at) colors.primary else colors.outlineVariant, CircleShape)) }
            }
        }
        // Beim Wischen wächst oder schrumpft die Karte von einer Seite zur nächsten
        val tall = remember { mutableStateMapOf<Int, Int>() }
        val fits = Modifier.clipToBounds().layout { measurable, constraints ->
            val now = tall[pager.currentPage]
            val shift = pager.currentPageOffsetFraction
            val next = tall[pager.currentPage + if (shift > 0) 1 else -1] ?: now
            val wanted = if (now == null || next == null) null else (now + (next - now) * abs(shift)).roundToInt()
            val placeable = measurable.measure(if (wanted == null) constraints else constraints.copy(minHeight = wanted, maxHeight = wanted))
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }
        HorizontalPager(
            pager, if (height != null) Modifier.height(height) else fits, beyondViewportPageCount = pages.size, verticalAlignment = Alignment.Top
        ) { i ->
            val own = if (height != null) Modifier else Modifier.wrapContentHeight(Alignment.Top, unbounded = true).onSizeChanged { tall[i] = it.height }
            Box(own.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) { pages[i].second() }
        }
        footer()
    }
}

/** Liest einen laufend veränderten Wert zwanzigmal pro Sekunde. */
@Composable
fun <T> rememberLive(read: () -> T): T {
    val latest by rememberUpdatedState(read)
    var value by remember { mutableStateOf(read()) }
    LaunchedEffect(Unit) {
        while (true) {
            value = latest()
            delay(50)
        }
    }
    return value
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun listColors() = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright)

@Composable
fun Group(content: @Composable ColumnScope.() -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), content = content)

/** Einzelne Zeile, die etwas öffnet. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LinkItem(text: String, onClick: () -> Unit) = SegmentedListItem(
    onClick = onClick, shapes = ListItemDefaults.segmentedShapes(0, 1), colors = listColors(),
    trailingContent = { Icon(painterResource(R.drawable.chevron_next), null) }
) { Text(text) }

/** Schieberegler, dessen Stand außen liegt */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ValueSlider(value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier, range: ClosedFloatingPointRange<Float> = 0f..1f) {
    val slider = remember(range) { SliderState(value, trackRange = range) }
    SideEffect { slider.value = value }
    Slider(slider, onValueChange = onChange, modifier = modifier)
}

/** Zeile in den Einstellungen, die eine Seite öffnet, mit dem Stand darunter */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OpenItem(text: String, detail: String, index: Int, count: Int, onClick: () -> Unit) = SegmentedListItem(
    onClick = onClick, shapes = ListItemDefaults.segmentedShapes(index, count), colors = listColors(),
    supportingContent = { Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    trailingContent = { Icon(painterResource(R.drawable.chevron_next), null) }
) { Text(text) }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SwitchItem(text: String, detail: String?, checked: Boolean, index: Int, count: Int, onChange: (Boolean) -> Unit) =
    SegmentedListItem(
        checked = checked, onCheckedChange = onChange,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = listColors(),
        supportingContent = detail?.let { { Text(it) } },
        trailingContent = { Switch(checked, null) }
    ) { Text(text) }

/** Verbundene Knöpfe, von denen genau einer gewählt ist. Antippen oder mit dem Finger darüberziehen. back = Farbe der übrigen, in einer Karte etwas dunkler als sie */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> Choice(items: List<T>, chosen: T, onChoose: (T) -> Unit, back: Color = MaterialTheme.colorScheme.surfaceBright, height: Dp = 48.dp, label: @Composable (T) -> String) {
    var over by remember { mutableIntStateOf(-1) } // Knopf unter dem Finger beim Ziehen
    val choose by rememberUpdatedState(onChoose)
    val list by rememberUpdatedState(items)
    val now by rememberUpdatedState(chosen)
    Row(
        Modifier.pointerInput(items.size) {
            fun at(x: Float) = (x / size.width * list.size).toInt().coerceIn(0, list.lastIndex)
            detectHorizontalDragGestures(
                onDragStart = { over = at(it.x) }, onDragCancel = { over = -1 },
                onDragEnd = {
                    val item = list.getOrNull(over)
                    over = -1
                    if (item != null && item != now) choose(item)
                }
            ) { change, _ ->
                change.consume()
                over = at(change.position.x)
            }
        }, horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        items.forEachIndexed { i, item ->
            ToggleButton(
                checked = if (over >= 0) i == over else item == chosen, onCheckedChange = { onChoose(item) },
                modifier = Modifier.weight(1f).height(height),
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    items.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = LocalPicked.current.let { (picked, ink) ->
                    ToggleButtonDefaults.colors(containerColor = back, checkedContainerColor = picked, checkedContentColor = ink)
                },
                contentPadding = PaddingValues(0.dp)
            ) { Text(label(item), maxLines = 1) }
        }
    }
}

class SettingsActions(
    val voice: (Boolean) -> Unit,
    val carLive: (Boolean) -> Unit,
    val stopOnDisconnect: (Boolean) -> Unit,
    val idleMinutes: (Int) -> Unit,
    val wallpaper: (Boolean) -> Unit,
    val apple: (Boolean) -> Unit,
    val swapped: (Boolean) -> Unit,
    val ground: (Ground) -> Unit,
    val groundWhole: (Boolean) -> Unit,
    val clearTop: (Boolean) -> Unit,
    val stay: (Boolean) -> Unit,
    val symbols: (Boolean) -> Unit,
    val switcher: (Switcher) -> Unit,
    val signal: (Signal) -> Unit,
    val language: (String) -> Unit,
    val mph: (Boolean) -> Unit,
    val exactSpeed: (Boolean) -> Unit,
    val kw: (Boolean) -> Unit,
    val rollout: (Boolean) -> Unit,
    val launch: (Launch) -> Unit,
    val design: (Design) -> Unit,
    /** Öffnet "goal", "start", "inCar", "look", "language", "measured", "values", "tiles", "guide", "guidePro" oder "news". */
    val configure: (String) -> Unit,
    val demo: () -> Unit,
    val version: String,
    val editCar: (Car) -> Unit,
    val addCar: () -> Unit,
    val carStart: () -> Unit,
    /** true = externes GPS, false = OBD-Adapter */
    val addDevice: (Boolean) -> Unit,
    /** Seite eines verbundenen Geräts, true = externes GPS */
    val openDevice: (Boolean) -> Unit,
    val obdSpeed: (Boolean) -> Unit,
    val newSplit: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsPage(state: UiState, padding: PaddingValues, actions: SettingsActions, part: String, target: String) = Page(padding) {
    when (part) {
        "goal" -> GoalSettings(state, actions)
        "start" -> StartSettings(state, actions)
        "inCar" -> CarSettings(state, actions)
        "look" -> LookSettings(state, actions)
        "language" -> LanguageSettings(state, actions)
        else -> AllSettings(state, actions, target)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
/** target = devices oder garage rollt die Seite gleich dorthin. */
@Composable
private fun AllSettings(state: UiState, actions: SettingsActions, target: String) {
    val devices = remember { BringIntoViewRequester() }
    val garage = remember { BringIntoViewRequester() }
    LaunchedEffect(target) { if (target == "devices") devices.bringIntoView() else if (target == "garage") garage.bringIntoView() }
    val pro = if (!Pro.on) R.string.pro_row else if (Pro.owned.isEmpty()) R.string.pro_row_test else R.string.pro_row_have
    val proRow = @Composable { Group { OpenItem(stringResource(R.string.pro_name), stringResource(pro), 0, 1) { actions.configure("pro") } } }
    if (!Pro.on) proRow() // Freigeschaltet steht es weiter unten

    Heading(stringResource(R.string.set_measure))
    Group {
        OpenItem(stringResource(R.string.values_during), valueNames(state.forces, state.measured), 0, 4) { actions.configure("measured") }
        OpenItem(stringResource(R.string.set_goal), state.main.title, 1, 4) { actions.configure("goal") }
        val sense = stringResource(state.launch.title)
        OpenItem(
            stringResource(R.string.set_start),
            if (state.idleMinutes == 0) stringResource(R.string.set_start_never, sense) else stringResource(R.string.set_start_detail, sense, state.idleMinutes), 2, 4
        ) { actions.configure("start") }
        SwitchItem(stringResource(R.string.voice), stringResource(R.string.voice_detail), state.voice, 3, 4, actions.voice)
    }

    Heading(stringResource(R.string.set_display))
    Group {
        val rows = configRows(state)
        rows.forEachIndexed { i, (key, name, detail) -> OpenItem(stringResource(name), detail, i, rows.size + 2) { actions.configure(key) } }
        OpenItem(
            stringResource(R.string.set_look), "${stringResource(state.design.title)}, ${stringResource(state.signal.title)}", rows.size, rows.size + 2
        ) { actions.configure("look") }
        OpenItem(stringResource(R.string.set_language), "${languageName(state.language)}, ${Units.name}, ${if (state.kw) "kW" else "PS"}", rows.size + 1, rows.size + 2) { actions.configure("language") }
    }

    Column(Modifier.bringIntoViewRequester(devices), Arrangement.spacedBy(12.dp)) { DeviceSettings(state, actions) }

    Column(Modifier.bringIntoViewRequester(garage), Arrangement.spacedBy(12.dp)) {
        Heading(stringResource(R.string.garage))
        GarageList(state.cars, actions.editCar, actions.addCar)
    }

    if (Pro.on) {
        Spacer(Modifier.height(8.dp))
        proRow()
    }

    Heading(stringResource(R.string.set_help))
    if (state.phase == Phase.OFF) LinkItem(stringResource(R.string.demo_play), actions.demo)
    LinkItem(stringResource(R.string.guide)) { actions.configure("guide") }
    LinkItem(stringResource(R.string.guide_pro)) { actions.configure("guidePro") }
    LinkItem("${stringResource(R.string.news)} (${actions.version})") { actions.configure("news") }
    Soft(stringResource(R.string.safety), Modifier.padding(horizontal = 4.dp))
    Soft(stringResource(R.string.weather_hint), Modifier.padding(horizontal = 4.dp))
    Soft(stringResource(if (GoogleTrackMap.usable(LocalContext.current)) R.string.map_hint_google else R.string.map_hint), Modifier.padding(horizontal = 4.dp))
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GoalSettings(state: UiState, actions: SettingsActions) {
    Group {
        state.splits.forEachIndexed { i, split ->
            val isMain = split == state.main
            SegmentedListItem(
                selected = isMain, onClick = { Runs.chooseMain(split) },
                shapes = ListItemDefaults.segmentedShapes(i, state.splits.size + 1),
                colors = listColors(),
                supportingContent = if (isMain) { { Text(stringResource(R.string.goal)) } } else null,
                trailingContent = if (state.splits.size < 2) null else {
                    {
                        IconButton({ Runs.removeSplit(split) }) {
                            Icon(painterResource(R.drawable.close), stringResource(R.string.range_remove, split.label))
                        }
                    }
                }
            ) { Text(split.title) }
        }
        SegmentedListItem(
            onClick = actions.newSplit,
            shapes = ListItemDefaults.segmentedShapes(state.splits.size, state.splits.size + 1),
            colors = listColors(),
            leadingContent = { Icon(painterResource(R.drawable.add), null) }
        ) { Text(stringResource(R.string.range_add)) }
    }
    Soft(stringResource(R.string.ranges_hint), Modifier.padding(horizontal = 4.dp))
}

@Composable
private fun StartSettings(state: UiState, actions: SettingsActions) {
    Heading(stringResource(R.string.launch))
    Choice(Launch.entries, state.launch, actions.launch) { stringResource(it.title) }
    Soft(stringResource(R.string.launch_hint), Modifier.padding(horizontal = 4.dp))

    SwitchItem(stringResource(R.string.rollout), stringResource(R.string.rollout_detail), state.rollout, 0, 1, actions.rollout)

    Heading(stringResource(R.string.idle_heading))
    Choice(IDLE_CHOICES, state.idleMinutes, actions.idleMinutes) {
        if (it == 0) stringResource(R.string.idle_never) else "$it"
    }
}

@Composable
private fun LookSettings(state: UiState, actions: SettingsActions) {
    Heading(stringResource(R.string.look))
    Choice(Design.entries, state.design, actions.design) { stringResource(it.title) }
    Choice(listOf(false, true), state.swapped, actions.swapped) { stringResource(if (it) R.string.variant_2 else R.string.variant_1) }
    Soft(stringResource(R.string.variant_hint), Modifier.padding(horizontal = 4.dp))
    Heading(stringResource(R.string.ground))
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        val dark = isSystemInDarkTheme()
        for (ground in Ground.entries) {
            val on = ground == state.ground
            val name = stringResource(ground.title)
            Box(
                Modifier.size(46.dp).clip(CircleShape).selectable(on, role = Role.RadioButton) { actions.ground(ground) }
                    .semantics { contentDescription = name }
                    .border(2.5.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape).padding(5.dp)
                    .background(ground.color(dark) ?: if (dark) Color.Black else Color(0xFFEEEDF1), CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            )
        }
    }
    Choice(listOf(false, true), state.groundWhole, actions.groundWhole) { stringResource(if (it) R.string.ground_whole else R.string.ground_head) }
    Group {
        val count = if (canUseWallpaperColors) 2 else 1
        SwitchItem(stringResource(R.string.apple_colors), stringResource(R.string.apple_colors_detail), state.apple, 0, count, actions.apple)
        if (canUseWallpaperColors) SwitchItem(stringResource(R.string.wallpaper), stringResource(R.string.wallpaper_detail), state.wallpaper, 1, count, actions.wallpaper)
    }
    Heading(stringResource(R.string.switcher))
    Choice(Switcher.entries, state.switcher, actions.switcher) { stringResource(it.title) }
    Heading(stringResource(R.string.top_bar))
    Choice(listOf(true, false), state.clearTop, actions.clearTop) { stringResource(if (it) R.string.top_clear else R.string.top_solid) }
    Soft(stringResource(R.string.top_hint), Modifier.padding(horizontal = 4.dp))
    Heading(stringResource(R.string.top_menu))
    Choice(listOf(true, false), state.symbols, actions.symbols) { stringResource(if (it) R.string.menu_symbol else R.string.menu_text) }
    Soft(stringResource(R.string.menu_hint), Modifier.padding(horizontal = 4.dp))
    Heading(stringResource(R.string.status))
    Choice(StatusLook.entries, state.statusLook, { Runs.statusLook = it }) { stringResource(it.title) }
    SwitchItem(stringResource(R.string.status_turns), stringResource(R.string.status_turns_detail), state.statusTurns, 0, 1) { Runs.statusTurns = it }
    Heading(stringResource(R.string.signal_heading))
    SignalPicker(state, actions.signal)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CarSettings(state: UiState, actions: SettingsActions) {
    Group {
        val count = if (state.carStart) 3 else 4
        SwitchItem(stringResource(R.string.car_live), null, state.carLive, 0, count, actions.carLive)
        SwitchItem(stringResource(R.string.stop_on_disconnect), null, state.stopOnDisconnect, 1, count, actions.stopOnDisconnect)
        SwitchItem(stringResource(R.string.stay_heading), null, state.stay, 2, count, actions.stay)
        if (!state.carStart) {
            SegmentedListItem(
                onClick = actions.carStart, shapes = ListItemDefaults.segmentedShapes(3, count), colors = listColors(),
                supportingContent = { Text(stringResource(R.string.car_start_off)) },
                trailingContent = { Icon(painterResource(R.drawable.chevron_next), null) }
            ) { Text(stringResource(R.string.car_start_button)) }
        }
    }
    if (state.carStart) Soft(stringResource(R.string.car_start_on), Modifier.padding(horizontal = 4.dp))
    Soft(stringResource(R.string.stay_hint), Modifier.padding(horizontal = 4.dp))
    if (state.carLive) CarPicker(state)
}

@Composable
private fun LanguageSettings(state: UiState, actions: SettingsActions) {
    Heading(stringResource(R.string.language))
    Choice(Language.CHOICES, state.language, actions.language) { languageName(it) }

    Heading(stringResource(R.string.speed))
    Choice(listOf(false, true), state.mph, actions.mph) { if (it) "mph" else "km/h" }
    Group { SwitchItem(stringResource(R.string.exact_speed), null, state.exactSpeed, 0, 1, actions.exactSpeed) }
    Heading(stringResource(R.string.power))
    Choice(listOf(false, true), state.kw, actions.kw) { if (it) "kW" else "PS" }
    Soft(stringResource(R.string.power_tap), Modifier.padding(horizontal = 4.dp))
}

private val Launch.title get() = when (this) {
    Launch.LOW -> R.string.launch_low
    Launch.NORMAL -> R.string.launch_normal
    Launch.HIGH -> R.string.launch_high
}

private val Design.title get() = when (this) {
    Design.AUTO -> R.string.language_auto
    Design.LIGHT -> R.string.design_light
    Design.DARK -> R.string.design_dark
}

@Composable
private fun languageName(key: String) = when (key) {
    "de" -> "Deutsch"
    "en" -> "English"
    else -> stringResource(R.string.language_auto)
}

data class Tab(val key: String, val title: Int, @param:DrawableRes val icon: Int)

val TABS = listOf(
    Tab("measure", R.string.car_tab_measure, R.drawable.tab_measure),
    Tab("speed", R.string.live, R.drawable.tab_speed),
    Tab("motor", R.string.motor, R.drawable.tab_motor),
    Tab("runs", R.string.runs, R.drawable.tab_runs)
)
val IconSize = Modifier.size(24.dp)
