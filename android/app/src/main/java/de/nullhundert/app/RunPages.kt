package de.nullhundert.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RunsPage(
    state: UiState, padding: PaddingValues, onOpen: (SavedRun) -> Unit, onOpenDrive: (Drive) -> Unit, onImport: () -> Unit
) = Page(padding) {
    var everything by rememberSaveable { mutableStateOf(false) }
    val mine = if (everything) state.runs else state.own
    val range = state.range
    // Mit festem Bereich nur Läufe, die ihn enthalten. Fahrten haben keinen Bereich und stehen nur bei „Min–Max“.
    val runs = if (range != null) mine.filter { it.has(range) }.map { it.about(range) } else mine
    val owner = SavedRun.ownerOf(state.car, Runs.guest)
    val drives = if (range != null) emptyList() else if (everything) state.drives else state.drives.filter { it.owner == owner }
    Choice(listOf(false, true), everything, { everything = it }) {
        stringResource(if (it) R.string.all_runs else if (state.car != null) R.string.this_car else R.string.guest)
    }
    BestCard(mine, if (everything) state.drives else state.drives.filter { it.owner == owner }, state, onOpen, onOpenDrive)
    if (runs.isEmpty() && drives.isEmpty()) InfoCard {
        Soft(if (mine.isEmpty() || range == null) stringResource(R.string.runs_empty) else stringResource(R.string.range_none, range.title))
    }
    // Fahrten und Läufe zusammen, neueste zuerst. Ein Lauf steht über der Fahrt, zu der er gehört.
    val entries = (runs.map { Entry(it.time, run = it) } + drives.map { Entry(it.end, drive = it) }).sortedByDescending { it.end }
    for ((day, list) in entries.groupBy { dayName(it.run?.time ?: it.drive!!.time) }) {
        Heading(day)
        Group {
            list.forEachIndexed { i, entry ->
                val shapes = ListItemDefaults.segmentedShapes(i, list.size)
                if (entry.run != null) RunRow(entry.run, range, shapes, everything) { onOpen(entry.run) }
                if (entry.drive != null) DriveRow(entry.drive, shapes, everything) { onOpenDrive(entry.drive) }
            }
        }
    }
    LinkItem(stringResource(R.string.import_file), onImport)
    Soft(stringResource(R.string.import_hint), Modifier.padding(horizontal = 4.dp))
}

private class Entry(val end: Long, val run: SavedRun? = null, val drive: Drive? = null)

/** Wessen Lauf oder Fahrt das ist, nur in der Liste aller Läufe. */
@Composable
private fun Owner(car: Car?) {
    val name = car?.name ?: stringResource(R.string.guest)
    Avatar(car, 36.dp, Modifier.semantics { contentDescription = name })
}

/** Bei „Min–Max“ steht der gefahrene Bereich da, sonst die Zeit für den gewählten. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RunRow(run: SavedRun, range: Split?, shapes: ListItemShapes, showOwner: Boolean, onClick: () -> Unit) = SegmentedListItem(
    onClick = onClick, shapes = shapes, colors = listColors(),
    leadingContent = if (!showOwner) null else { { Owner(run.car) } },
    supportingContent = { Text(stringResource(R.string.clock, format("HH:mm", run.time)) + if (run.info.demo) ", ${stringResource(R.string.demo)}" else "") },
    trailingContent = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!run.valid) {
                Text(
                    stringResource(R.string.invalid_run), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge
                )
            }
            if (if (range != null) run.isBest else run.isBestAnywhere) Text(stringResource(R.string.best), color = goodColor, style = MaterialTheme.typography.labelLarge)
            if (range == null) {
                Icon(painterResource(R.drawable.chevron_next), null)
            } else {
                Text(
                    "${run.headlineValue} ${run.headlineUnit}", color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge.digits()
                )
            }
        }
    }
) { Text(range?.label ?: "${run.reach} ${Units.name}", fontWeight = FontWeight.SemiBold) }

fun distanceText(meters: Double) =
    if (meters < 1000) "${meters.roundToInt()} m" else "${Garage.decimal(Units.toUnit(meters / 1000), 1)} ${if (Units.mph) "mi" else "km"}"

/** Etwa „14:05–14:32 Uhr“. */
@Composable
private fun clockSpan(drive: Drive) =
    stringResource(R.string.clock, listOf(drive.time, drive.end).map { format("HH:mm", it) }.distinct().joinToString("–"))

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DriveRow(drive: Drive, shapes: ListItemShapes, showOwner: Boolean, onClick: () -> Unit) = SegmentedListItem(
    onClick = onClick, shapes = shapes, colors = listColors(),
    leadingContent = if (!showOwner) null else { { Owner(drive.vehicle) } },
    supportingContent = { Text(clockSpan(drive) + if (drive.demo) ", ${stringResource(R.string.demo)}" else "") },
    trailingContent = {
        Text(
            distanceText(drive.meters), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.titleLarge.digits()
        )
    }
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(painterResource(R.drawable.route), null, Modifier.size(18.dp), MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.drive_title), fontWeight = FontWeight.SemiBold)
    }
}

/** Zeilen mit Name und Wert. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Facts(rows: List<Pair<String, String>>, firstColor: Color? = null) = Group {
    rows.forEachIndexed { i, (label, value) ->
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(i, rows.size), colors = listColors(),
            trailingContent = {
                val marked = if (i == 0) firstColor else null
                Text(
                    value, color = marked ?: MaterialTheme.colorScheme.onSurface, fontWeight = if (marked != null) FontWeight.SemiBold else null,
                    style = MaterialTheme.typography.bodyLarge.digits()
                )
            }
        ) { Text(label) }
    }
}

private fun duration(seconds: Double): String {
    val whole = seconds.toInt()
    val minutes = whole / 60
    return if (minutes >= 60) String.format(Locale.ROOT, "%d:%02d h", minutes / 60, minutes % 60) else {
        String.format(Locale.ROOT, "%d:%02d min", minutes, whole % 60)
    }
}

/** Punkte einer Fahrt aus der Datei, null solange sie lädt. */
@Composable
fun rememberPoints(drive: Drive): List<DrivePoint>? = produceState<List<DrivePoint>?>(null, drive.time) {
    value = withContext(Dispatchers.IO) { Runs.drivePoints(drive.time) }
}.value

fun List<DrivePoint>.track() = map { TrackPoint(it.t, it.lat, it.lon) }

/** Seite mit einer ganzen Fahrt. */
@Composable
fun DrivePage(
    state: UiState, drive: Drive, padding: PaddingValues, onOpen: (SavedRun) -> Unit, onMap: () -> Unit, onCar: () -> Unit
) = Page(padding) {
    val points = rememberPoints(drive)?.takeIf { it.size > 1 }
    val data = remember(points) { points?.let { DriveRecorder.channels(it, drive.obd) } }
    val player = remember(data) { data?.let { Player(it.speed.size, it.step, Player.DRIVE) } }
    val (meters, unit) = distanceText(drive.meters).split(' ')
    InfoCard {
        Text("${stringResource(R.string.drive_title)}, ${clockSpan(drive)}", style = MaterialTheme.typography.titleMedium)
        Hero(meters, unit)
        if (data != null) {
            HorizontalDivider(Modifier.padding(top = 6.dp, bottom = 4.dp))
            Charts(data, shared = player)
        }
    }
    if (points != null && player != null) {
        MapCard(remember(points) { points.track() }, player, onMap)
        Places(points.first().let { Place(it.lat, it.lon) }, points.last().let { Place(it.lat, it.lon) })
    }
    val inside = state.runs.filter { it.info.demo == drive.demo && it.time >= drive.time && it.time <= drive.end + 2000 }
    BestCard(inside, listOf(drive), state, onOpen)
    if (inside.isNotEmpty()) RunLinks(inside.map { it.about(Runs.rangeFocus) }, onOpen)
    Facts(
        listOf(
            stringResource(R.string.duration) to duration(drive.seconds),
            stringResource(R.string.average) to "${Units.shown(drive.meters / max(1.0, drive.seconds) * 3.6)} ${Units.name}",
            stringResource(R.string.climb) to "${drive.climb.roundToInt()} m"
        )
    )
    CarCard(state, drive.vehicle, onCar)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RunLinks(runs: List<SavedRun>, onOpen: (SavedRun) -> Unit) = Group {
    runs.forEachIndexed { i, run ->
        SegmentedListItem(
            onClick = { onOpen(run) }, shapes = ListItemDefaults.segmentedShapes(i, runs.size), colors = listColors(),
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${run.headlineValue} ${run.headlineUnit}", color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleLarge.digits()
                    )
                    Icon(painterResource(R.drawable.chevron_next), null)
                }
            }
        ) { Text(run.headline.title) }
    }
}

/** Karte mit Weg, Auto und Abspielknopf, antippen öffnet sie groß. */
@Composable
private fun MapCard(whole: List<TrackPoint>, player: Player, onOpen: () -> Unit) {
    val track = remember(whole, player) { Track.between(whole, player.last * player.step) }
    val hint = stringResource(R.string.map_open)
    Box(Modifier.fillMaxWidth().height(200.dp).clip(CardShape)) {
        TrackMap(track, Modifier.fillMaxSize(), large = false) { Track.placeAt(track, player.at * player.step) }
        // Fängt alle Berührungen ab, damit die Seite über der Karte rollt
        Box(Modifier.fillMaxSize().clickable(onClickLabel = hint, onClick = onOpen).semantics { contentDescription = hint })
        Box(Modifier.align(Alignment.BottomStart).padding(8.dp)) { PlayButton(player) }
    }
}

/** Koordinaten von Start und Ende zum Kopieren oder Öffnen in einer Karten-App. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Places(start: Place, end: Place) = Group {
    val context = LocalContext.current
    listOf(R.string.place_start to start, R.string.place_end to end).forEachIndexed { i, (name, place) ->
        var open by remember { mutableStateOf(false) }
        val at = String.format(Locale.ROOT, "%.6f,%.6f", place.lat, place.lon)
        val label = stringResource(name)
        fun show(link: String) = try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, R.string.place_no_app, Toast.LENGTH_LONG).show()
        }
        Box {
            SegmentedListItem(
                onClick = { open = true }, shapes = ListItemDefaults.segmentedShapes(i, 2), colors = listColors(),
                trailingContent = { Text(at.replace(",", ", "), style = MaterialTheme.typography.bodyMedium.digits()) }
            ) { Text(label) }
            DropdownMenu(open, { open = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.place_copy)) }, onClick = {
                    open = false
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, at))
                    // Ab Android 13 zeigt das System selbst, was kopiert wurde
                    if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.place_copied, Toast.LENGTH_SHORT).show()
                })
                DropdownMenuItem(text = { Text(stringResource(R.string.place_google)) }, onClick = {
                    open = false
                    show("https://www.google.com/maps/search/?api=1&query=$at")
                })
                DropdownMenuItem(text = { Text(stringResource(R.string.place_other)) }, onClick = {
                    open = false
                    show("geo:$at?q=$at")
                })
            }
        }
    }
}

/** Mit welchem Auto, und der Weg, das zu ändern. */
@Composable
private fun CarCard(state: UiState, car: Car?, onCar: () -> Unit) {
    if (car != null) InfoCard {
        Text(car.name, style = MaterialTheme.typography.titleMedium)
        val change = car.mod?.let { it.note.ifEmpty { stringResource(R.string.car_modified) } }
        Soft(listOfNotNull(car.specText.ifEmpty { null }, change).joinToString(" · "))
        car.zero?.let { Soft(stringResource(R.string.maker_zero_value, Garage.decimal(it, 1), Units.dash)) }
    }
    if (state.cars.isNotEmpty()) LinkItem(stringResource(if (car == null) R.string.car_assign else R.string.car_reassign), onCar)
}

/** Zeiten und Wege in 10er-Schritten, dazu Zeit und Tempo nach festen Strecken. */
@Composable
private fun Steps(run: SavedRun) {
    val list = run.steps()
    if (list.size < 3) return
    val marks = run.marks()
    val took = list.mapIndexed { i, (_, seconds) -> seconds - (list.getOrNull(i - 1)?.second ?: 0.0) }
    // Klein unter jedem Wert derselbe mit 1-ft-Rollout: Zeit und Weg zählen erst nach dem ersten Fuß
    val rollout = run.rollout
    // Klein daneben die Zeit für die letzten 10
    val times = list.mapIndexed { i, (label, seconds) ->
        Step(label, "${SavedRun.seconds(seconds)} s", if (i == 0) "" else "+${SavedRun.seconds(took[i])}", "${SavedRun.seconds(seconds - rollout)} s")
    }
    val pages = listOf<Pair<String, @Composable () -> Unit>>(
        stringResource(R.string.steps) to { StepTable(times) },
        stringResource(R.string.step_ways) to {
            StepTable(list.mapIndexed { i, (label, _, meters) ->
                Step(label, "${Garage.decimal(meters, 1)} m", if (i == 0) "" else "+${Garage.decimal(meters - list[i - 1].third, 1)}", "${Garage.decimal(meters - RunAnalyzer.ONE_FOOT, 1)} m")
            })
        },
        stringResource(R.string.by_way) to {
            Column(Modifier.padding(horizontal = 6.dp)) {
                HorizontalDivider(Modifier.padding(top = 4.dp, bottom = 6.dp))
                marks.forEachIndexed { i, (name, end) ->
                    if (i > 0) HorizontalDivider()
                    StepRow(name, "${SavedRun.seconds(end.seconds)} s, ${Units.shown(end.kmh)} ${Units.name}", "${SavedRun.seconds(end.seconds - rollout)} s")
                }
            }
        }
    )
    SwipeCard(if (marks.isEmpty()) pages.dropLast(1) else pages)
    Soft(stringResource(R.string.rollout_small), Modifier.padding(horizontal = 4.dp))
}

/** more ist der Zuwachs zum Schritt davor, rolled derselbe Wert mit 1-ft-Rollout. */
private class Step(val label: String, val value: String, val more: String, val rolled: String)

/** Zwei gleich breite Spalten mit einem Strich dazwischen. */
@Composable
private fun StepTable(rows: List<Step>) = Column(Modifier.padding(horizontal = 6.dp)) {
    HorizontalDivider(Modifier.padding(top = 4.dp, bottom = 5.dp))
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        rows.chunked((rows.size + 1) / 2).forEachIndexed { side, part ->
            if (side > 0) VerticalDivider(Modifier.padding(vertical = 8.dp))
            Column(Modifier.weight(1f)) {
                for (step in part) {
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            step.label, Modifier.weight(1f).alignByBaseline(), MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false,
                            style = MaterialTheme.typography.bodyMedium.digits()
                        )
                        Text(
                            step.more, Modifier.alignByBaseline(), MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false,
                            style = MaterialTheme.typography.labelSmall.digits()
                        )
                        Text(
                            step.value, Modifier.widthIn(min = 52.dp).alignByBaseline(), textAlign = TextAlign.End, maxLines = 1, softWrap = false,
                            style = MaterialTheme.typography.bodyLarge.digits()
                        )
                    }
                    RolledRow(step.rolled, Modifier.padding(bottom = 6.dp))
                    HorizontalDivider()
                }
            }
        }
    }
}

/** Klein: derselbe Wert mit 1-ft-Rollout */
@Composable
private fun RolledRow(value: String, modifier: Modifier = Modifier) = Row(modifier) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Text("1 ft", Modifier.weight(1f), soft, style = MaterialTheme.typography.labelSmall)
    Text(value, color = soft, maxLines = 1, style = MaterialTheme.typography.labelMedium.digits())
}

@Composable
private fun StepRow(label: String, value: String, rolled: String) = Column(Modifier.padding(vertical = 7.dp)) {
    Row {
        Soft(label, Modifier.weight(1f).alignByBaseline())
        Text(value, Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyLarge.digits())
    }
    RolledRow(rolled)
}

@Composable
private fun dayName(time: Long): String {
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -1) }.timeInMillis
    return when (format("yyyyMMdd", time)) {
        format("yyyyMMdd", System.currentTimeMillis()) -> stringResource(R.string.today)
        format("yyyyMMdd", yesterday) -> stringResource(R.string.yesterday)
        else -> format(if (Language.locale.language == "de") "EE, dd.MM.yyyy" else "EEE, d MMM yyyy", time)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RunPage(
    state: UiState, opened: SavedRun, padding: PaddingValues, onLoad: () -> Unit, onCar: () -> Unit, onMap: () -> Unit, onEngine: (() -> Unit)?, onSpot: () -> Unit
) = Page(padding) {
    // Angetippter Abschnitt, er bestimmt die große Zahl und die Diagramme
    var picked by rememberSaveable(opened.time) { mutableStateOf<String?>(null) }
    val run = opened.about(picked?.let(Split::parse) ?: Runs.rangeFocus)
    val timings = run.timings().toList()
    var jump by remember(opened.time) { mutableStateOf<Jump?>(null) } // angetippter Höchstwert
    val player = remember(opened.time) { Player(Track.finer(opened, opened.result.curve.size - 1f).toInt() + 1, Track.stepOf(opened), Player.RUN) }
    RunValues(
        run, state.splits, jump,
        onPick = {
            picked = if (picked == it.key) null else it.key
            jump = null
        },
        onJump = {
            picked = null
            jump = it
        }
    )
    if (timings.isNotEmpty()) Soft(stringResource(R.string.range_tap), Modifier.padding(horizontal = 4.dp))
    if (timings.any { (split) -> Runs.usesRollout(split) }) {
        Soft(stringResource(R.string.rollout_used), Modifier.padding(horizontal = 4.dp))
    }
    InfoCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(run.headline.title, style = MaterialTheme.typography.titleLarge)
                Comparison(run)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${run.headlineValue} ${run.headlineUnit}", style = MaterialTheme.typography.headlineMedium.digits(), fontWeight = FontWeight.Bold, maxLines = 1)
                run.headlineSide?.let { (value, unit) ->
                    Text("$value $unit", color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium.digits())
                }
            }
        }
        run.info.weather?.let { Soft(weatherText(it), Modifier.padding(top = 10.dp)) }
        HorizontalDivider(Modifier.padding(top = 14.dp, bottom = 4.dp))
        RunCharts(run, state.obdValues, picked != null, jump, player)
    }
    if (run.info.track.size > 1) MapCard(remember(opened.time) { Track.course(opened.info.track, Track.channels(opened, 0f, detail = true).way, Track.stepOf(opened)) }, player, onMap)
    if (run.rated) Quality(run)
    if (onEngine != null) LinkItem(stringResource(R.string.motor_open), onEngine)
    Steps(run)
    if (run.info.track.isNotEmpty()) {
        val (from, to) = run.span()
        Places(Track.placeAt(run.info.track, from * 0.1), Track.placeAt(run.info.track, to * 0.1))
    }
    if (!run.info.demo && Spots.of(opened) != null) {
        LinkItem(stringResource(if (state.spot?.time == run.time) R.string.spot_forget else R.string.spot_next), onSpot)
        Soft(stringResource(R.string.spot_next_hint), Modifier.padding(horizontal = 4.dp))
    }
    PowerEstimate.of(run, state.runs)?.let { PowerCard(it, onLoad) }
    CarCard(state, run.car, onCar)
}

/** Ob der Lauf zählt, dazu GPS, Steigung und Höhe. */
@Composable
private fun Quality(run: SavedRun) {
    val road = run.info.road ?: return
    val slope = road.grade?.let {
        val sign = if (it < 0) "−" else "+"
        "$sign${Garage.decimal(abs(it) * 100, 1)} % ±${Garage.decimal(road.gradeSigma * 100, 1)}"
    }
    fun height(meters: Int) = "${if (meters < 0) "−" else ""}${abs(meters)} m"
    val rows = listOfNotNull(
        stringResource(R.string.verdict) to stringResource(if (run.valid) R.string.valid_run else R.string.invalid_run),
        run.headlineSide?.takeIf { !run.headline.brakes }?.let { (value, unit) ->
            (if (run.headline.isWay) stringResource(R.string.speed_after, run.headline.label) else "${stringResource(R.string.way)} ${run.headline.label}") to "$value $unit"
        },
        stringResource(R.string.gps_source) to (if (run.info.gps == GpsKind.OBD) "Android + OBD" else run.info.gps?.label ?: "Android"),
        stringResource(R.string.gyro_source) to (if (run.info.boxed) GpsKind.RACEBOX.label else "Android"),
        stringResource(R.string.place_accuracy) to "±${road.accuracy?.let { if (run.info.gps != null) Garage.decimal(it, 1) else "${it.roundToInt()}" }} m",
        stringResource(R.string.slope) to (slope ?: stringResource(R.string.slope_unknown)),
        Tools.level(run)?.let { stringResource(R.string.level_time) to "${SavedRun.seconds(it.seconds)} s ±${SavedRun.seconds(it.sigma)}" },
        road.altitude?.let { stringResource(R.string.altitude) to height(it.roundToInt()) }
    )
    Facts(rows, if (run.valid) goodColor else MaterialTheme.colorScheme.error)
}

/** Etwa „5 °C, Wind 18 km/h (Station Ingolstadt, DWD)“. */
@Composable
private fun weatherText(weather: Weather): String {
    val wind = weather.wind?.let { stringResource(R.string.wind, "${Units.shown(it)}", Units.name) }
    val values = listOfNotNull("${weather.temperature.roundToInt()} °C", wind).joinToString()
    val station = weather.station ?: return "$values (DWD)"
    // Stationen heißen beim DWD teils „KOESCHING“
    val name = if (station != station.uppercase()) station else {
        Regex("(^|[\\s/(-])\\p{L}").replace(station.lowercase()) { it.value.uppercase() }
    }
    return stringResource(R.string.weather_station, values, name)
}

/** Auf 5 gerundet, genauer ist die Schätzung nicht. */
internal fun roundPs(kw: Double) = (Garage.toPs(kw) / 5).roundToInt() * 5

/** Geschätzte Motorleistung mit Bereich, oder der Grund, warum es keine gibt. */
@Composable
internal fun PowerCard(power: Power, onLoad: () -> Unit) = InfoCard {
    Text(stringResource(R.string.power_estimated), style = MaterialTheme.typography.titleMedium)
    if (power.missing != null) {
        Soft(stringResource(power.missing), Modifier.padding(top = 6.dp))
        return@InfoCard
    }
    HorizontalDivider(Modifier.padding(top = 10.dp, bottom = 8.dp))
    Text("${roundPs(power.kw)} PS", style = MaterialTheme.typography.headlineSmall.digits(), fontWeight = FontWeight.Bold)
    Text("${roundPs(power.low)}–${roundPs(power.high)} PS", style = MaterialTheme.typography.bodyLarge)
    val basis = stringResource(if (power.paired) R.string.power_both else R.string.power_full)
    Soft(listOfNotNull(basis, power.hint?.let { stringResource(it) }).joinToString(" "), Modifier.padding(top = 4.dp))
    TextButton(onLoad, Modifier.offset(x = (-12).dp)) { Text(stringResource(R.string.load_open)) }
}
