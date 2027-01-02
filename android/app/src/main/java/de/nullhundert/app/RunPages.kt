package de.nullhundert.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar
import java.util.Locale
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
    var group by rememberSaveable { mutableIntStateOf(0) } // 0 = dieses Auto, 1 = alle, 2 = Favoriten
    val everything = group > 0
    val mine = (if (everything) state.runs else state.own).filter { group < 2 || it.info.favorite != null }
    val range = state.range
    // Mit festem Bereich nur Läufe, die ihn enthalten. Fahrten haben keinen Bereich und stehen nur bei „Min–Max“.
    val runs = if (range != null) mine.filter { it.has(range) }.map { it.about(range) } else mine
    val owner = SavedRun.ownerOf(state.car, Runs.guest)
    val allDrives = state.drives.filter { (everything || it.owner == owner) && (group < 2 || it.favorite != null) }
    val drives = if (range != null) emptyList() else allDrives
    Choice(listOf(0, 1, 2), group, { group = it }) {
        stringResource(if (it == 2) R.string.favorites else if (it == 1) R.string.all_runs else if (state.car != null) R.string.this_car else R.string.guest)
    }
    BestCard(mine, allDrives, state, onOpen, onOpenDrive)
    if (runs.isEmpty() && drives.isEmpty()) InfoCard {
        Soft(if (mine.isEmpty() || range == null) stringResource(if (group == 2) R.string.favorites_empty else R.string.runs_empty) else stringResource(R.string.range_none, range.title))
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
    supportingContent = { Text((if (run.info.given == null) "" else (range?.label ?: "${run.reach} ${Units.name}") + ", ") + stringResource(R.string.clock, format("HH:mm", run.time)) + if (run.info.demo) ", ${stringResource(R.string.demo)}" else "") },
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
) { Starred(run.info.favorite, run.info.given ?: range?.label ?: "${run.reach} ${Units.name}") }

/** Name in der Liste, bei Favoriten mit Stern davor */
@Composable
private fun Starred(favorite: String?, name: String) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    if (favorite != null) Icon(painterResource(R.drawable.star_full), null, Modifier.size(18.dp), StarColor)
    Text(name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

private val StarColor = Color(0xFFF28A00)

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
    supportingContent = { Text((if (drive.given == null) "" else "${stringResource(R.string.drive_title)}, ") + clockSpan(drive) + if (drive.demo) ", ${stringResource(R.string.demo)}" else "") },
    trailingContent = {
        Text(
            distanceText(drive.meters), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.titleLarge.digits()
        )
    }
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(painterResource(R.drawable.route), null, Modifier.size(18.dp), MaterialTheme.colorScheme.primary)
        Starred(drive.favorite, drive.given ?: stringResource(R.string.drive_title))
    }
}

/** Zeile über den Kacheln: Stern eines Favoriten und die eigene Bezeichnung. Antippen ändert sie, leer = keine. */
@Composable
private fun NameLine(starred: Boolean, name: String?, onName: (String) -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    val blue = MaterialTheme.colorScheme.primary
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = stringResource(R.string.name_change), role = Role.Button) { asking = true }.padding(horizontal = 4.dp, vertical = 6.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically
    ) {
        if (starred) Icon(painterResource(R.drawable.star_full), null, Modifier.size(20.dp), StarColor)
        if (name == null) Text(stringResource(R.string.name_add), color = blue, style = MaterialTheme.typography.bodyLarge) else {
            Text(name, Modifier.weight(1f, fill = false), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            Icon(painterResource(R.drawable.edit), null, Modifier.size(18.dp), blue)
        }
    }
    if (asking) NameDialog(name.orEmpty(), { asking = false }, onName)
}

@Composable
private fun NameDialog(name: String, onClose: () -> Unit, onName: (String) -> Unit) {
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(name, TextRange(name.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val save = {
        onClose()
        onName(text.text.trim())
    }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(save) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.name_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    text, { if (it.text.length <= LONGEST_NAME) text = it }, Modifier.fillMaxWidth().focusRequester(focus), placeholder = { Text(stringResource(R.string.name_hint)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { save() })
                )
                Soft(stringResource(R.string.name_text))
            }
        }
    )
}

private const val LONGEST_NAME = 60 // Zeichen

/** Knopf am Ende der Seite, der eine Fahrt zum Favoriten macht */
@Composable
private fun FavoriteCard(on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(CardShape).background(MaterialTheme.colorScheme.surfaceBright).clickable(role = Role.Button) { onChange(!on) }.padding(horizontal = 20.dp, vertical = 16.dp),
    Arrangement.spacedBy(10.dp), Alignment.CenterVertically
) {
    val blue = MaterialTheme.colorScheme.primary
    Icon(painterResource(if (on) R.drawable.star_full else R.drawable.star), null, Modifier.size(22.dp), if (on) StarColor else blue)
    Text(stringResource(if (on) R.string.favorite_remove else R.string.favorite_add), color = blue, style = MaterialTheme.typography.bodyLarge)
}

/** Zeilen mit Name, Wert und einem blasseren Zusatz, etwa der Unsicherheit. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Facts(rows: List<Triple<String, String, String?>>, firstColor: Color? = null) = Group {
    rows.forEachIndexed { i, (label, value, spread) ->
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(i, rows.size), colors = listColors(),
            // Ein langer Text, etwa der Auslöser, steht unter der Bezeichnung
            supportingContent = if (value.length > LONG_FACT) { { Text(value, style = MaterialTheme.typography.bodyMedium.digits()) } } else null,
            trailingContent = if (value.length > LONG_FACT) null else { {
                val marked = if (i == 0) firstColor else null
                Text(
                    buildAnnotatedString {
                        append(value)
                        if (spread != null) withStyle(SpanStyle(MaterialTheme.colorScheme.onSurfaceVariant, 12.5.sp)) { append(" $spread") }
                    },
                    color = marked ?: MaterialTheme.colorScheme.onSurface, fontWeight = if (marked != null) FontWeight.SemiBold else null,
                    style = MaterialTheme.typography.bodyLarge.digits()
                )
            } }
        ) { Text(label) }
    }
}

private const val LONG_FACT = 24 // Zeichen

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
    val data = remember(points) { points?.let { DriveRecorder.channels(it, drive.obd).travel(CarData.taught(drive.owner)) } }
    val player = remember(data) { data?.let { Player(it.speed.size, it.step, Player.DRIVE) } }
    val (meters, unit) = distanceText(drive.meters).split(' ')
    NameLine(drive.favorite != null, drive.given) { Runs.rename(drive, it) }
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
    }
    val inside = state.runs.filter { it.info.demo == drive.demo && it.time >= drive.time && it.time <= drive.end + 2000 }
    BestCard(inside, listOf(drive), state, onOpen)
    ForceCard(remember(points) { points.orEmpty().let { all -> GMap.of(all.track(), all.map { it.kmh }) } }, false)
    if (inside.isNotEmpty()) RunLinks(inside.map { it.about(Runs.rangeFocus) }, onOpen)
    Facts(
        listOf(
            Triple(stringResource(R.string.duration), duration(drive.seconds), null),
            Triple(stringResource(R.string.average), "${Units.fine(drive.meters / max(1.0, drive.seconds) * 3.6)} ${Units.name}", null),
            Triple(stringResource(R.string.climb), "${drive.climb.roundToInt()} m", null)
        )
    )
    CarCard(state, drive.vehicle, onCar)
    FavoriteCard(drive.favorite != null) { Runs.favor(drive, it) }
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
private fun MapCard(whole: List<TrackPoint>, player: Player, onOpen: () -> Unit, below: Pair<Int, () -> Unit>? = null) {
    val track = remember(whole, player) { Track.between(whole, player.last * player.step) }
    val hint = stringResource(R.string.map_open)
    Column(Modifier.clip(CardShape).background(MaterialTheme.colorScheme.surfaceBright)) {
        Box(Modifier.fillMaxWidth().height(200.dp).clip(RectangleShape)) {
        TrackMap(track, Modifier.fillMaxSize(), large = false) { Track.placeAt(track, player.at * player.step) }
        // Fängt alle Berührungen ab, damit die Seite über der Karte rollt
        Box(Modifier.fillMaxSize().clickable(onClickLabel = hint, onClick = onOpen).semantics { contentDescription = hint })
        Box(Modifier.align(Alignment.TopStart).padding(8.dp)) { PlayButton(player) }
        }
        if (below != null) Row(Modifier.fillMaxWidth().clickable(onClick = below.second).padding(horizontal = 20.dp, vertical = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(stringResource(below.first), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyLarge)
            Icon(painterResource(R.drawable.chevron_next), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Koordinaten von Start und Ende zum Kopieren oder Öffnen in einer Karten-App. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Places(start: Place, end: Place) = Group {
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
        car.zero?.let { Soft(stringResource(R.string.maker_zero_value, Garage.decimal(it, 1), "-")) }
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
    // Mit 1-ft-Rollout nur einmal, für das Ende des gewählten Abschnitts: Zeit und Weg zählen erst nach dem ersten Fuß
    val rollout = run.rollout
    val (name, whole, way) = run.topStep(list)
    // Klein daneben die Zeit für die letzten 10
    val times = list.mapIndexed { i, (label, seconds) ->
        Step(label, SavedRun.seconds(seconds), if (i == 0) "" else "+${SavedRun.seconds(took[i])}")
    }
    val pages = listOf<Pair<String, @Composable () -> Unit>>(
        stringResource(R.string.steps) to { StepTable(times, name, SavedRun.seconds(whole - rollout), "s") },
        stringResource(R.string.step_ways) to {
            StepTable(list.mapIndexed { i, (label, _, meters) ->
                Step(label, Garage.decimal(meters, 1), if (i == 0) "" else "+${Garage.decimal(meters - list[i - 1].third, 1)}")
            }, name, Garage.decimal(way - RunAnalyzer.ONE_FOOT, 1), "m")
        },
        stringResource(R.string.by_way) to {
            Column(Modifier.padding(horizontal = 6.dp)) {
                HorizontalDivider(Modifier.padding(top = 4.dp, bottom = 6.dp))
                marks.forEachIndexed { i, (name, end) ->
                    if (i > 0) HorizontalDivider()
                    StepRow(name, "${SavedRun.seconds(end.seconds)} s", "${Units.fine(end.kmh)} ${Units.name}")
                }
                val (mark, end) = run.topMark(marks)
                HorizontalDivider()
                RolledRow(mark, "${SavedRun.seconds(end.seconds - rollout)} s", Modifier.align(Alignment.End))
            }
        }
    )
    SwipeCard(if (marks.isEmpty()) pages.dropLast(1) else pages)
    Soft(stringResource(R.string.rollout_small), Modifier.padding(horizontal = 4.dp))
}

/** more ist der Zuwachs zum Schritt davor. */
private class Step(val label: String, val value: String, val more: String)

/** Zwei gleich breite Spalten mit einem Strich dazwischen, oben die Einheiten, rechts unten klein name mit 1-ft-Rollout. */
@Composable
private fun StepTable(rows: List<Step>, name: String, rolled: String, unit: String) = Column(Modifier.padding(horizontal = 6.dp)) {
    HorizontalDivider(Modifier.padding(top = 4.dp, bottom = 5.dp))
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        rows.chunked((rows.size + 1) / 2).forEachIndexed { side, part ->
            if (side > 0) VerticalDivider(Modifier.padding(vertical = 8.dp))
            Column(Modifier.weight(1f)) {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween) {
                    for (text in listOf("[${Units.name}]", "[$unit]")) Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
                for (step in part) {
                    Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            step.label, Modifier.weight(1f).alignByBaseline(), MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false,
                            style = MaterialTheme.typography.bodyMedium.digits()
                        )
                        Text(
                            step.more, Modifier.alignByBaseline(), MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false,
                            style = MaterialTheme.typography.labelSmall.digits().copy(fontSize = 9.5.sp)
                        )
                        Text(
                            step.value, Modifier.widthIn(min = 52.dp).alignByBaseline(), textAlign = TextAlign.End, maxLines = 1, softWrap = false,
                            style = MaterialTheme.typography.bodyLarge.digits()
                        )
                    }
                    HorizontalDivider()
                }
                if (side > 0) RolledRow(name, rolled, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun RolledRow(name: String, value: String, modifier: Modifier = Modifier) = Row(modifier.padding(vertical = 10.dp), Arrangement.SpaceBetween) {
    Text(
        buildAnnotatedString {
            append(name)
            withStyle(SpanStyle(fontSize = 11.sp)) { append(" (1 ft)") }
        },
        Modifier.padding(end = 8.dp).alignByBaseline(), MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false,
        style = MaterialTheme.typography.bodyMedium.digits()
    )
    Text(value, Modifier.alignByBaseline(), maxLines = 1, softWrap = false, style = MaterialTheme.typography.bodyLarge.digits())
}

@Composable
private fun StepRow(label: String, value: String, second: String) = Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Soft(label, Modifier.weight(1f))
    Text(value, style = MaterialTheme.typography.bodyLarge.digits())
    VerticalDivider(Modifier.padding(horizontal = 12.dp).height(18.dp))
    Text(second, Modifier.widthIn(min = 84.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.bodyLarge.digits())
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
    NameLine(opened.info.favorite != null, opened.info.given) { Runs.rename(opened, it) }
    RunValues(
        run, state.splits, picked, jump,
        onPick = {
            picked = if (picked == it.key) null else it.key
            jump = null
        },
        onJump = {
            picked = null
            jump = it
        }
    )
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
    val spot = if (run.info.demo || Spots.of(opened) == null) null else (if (state.spot?.time == run.time) R.string.spot_forget else R.string.spot_next) to onSpot
    if (run.info.track.size > 1) MapCard(remember(opened.time) { Track.course(opened.info.track, Track.channels(opened, 0f, detail = true).way, Track.stepOf(opened)) }, player, onMap, spot)
    if (run.rated) Quality(run)
    if (onEngine != null) LinkItem(stringResource(R.string.motor_open), onEngine)
    Steps(run)
    ForceCard(opened.forces, opened.info.forces.isEmpty())
    PowerEstimate.of(run, state.runs)?.let { PowerCard(it, onLoad) }
    CarCard(state, run.car, onCar)
    FavoriteCard(opened.info.favorite != null) { Runs.favor(opened, it) }
}

/** Ob der Lauf zählt, dazu GPS, Steigung und Höhe. */
@Composable
private fun Quality(run: SavedRun) =
    Facts(qualityRows(LocalContext.current, run), if (run.valid) goodColor else MaterialTheme.colorScheme.error)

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
internal fun round5(kw: Double) = (kw / 5).roundToInt() * 5

/** Eine Leistung in kW, gerundet in der gewählten Einheit */
internal fun rounded(kw: Double) = if (Units.kw) round5(kw) else roundPs(kw)

/** Geschätzte Motorleistung mit Bereich, oder der Grund, warum es keine gibt. */
@Composable
internal fun PowerCard(power: Power, onLoad: () -> Unit) = InfoCard {
    Text(stringResource(R.string.power_estimated), style = MaterialTheme.typography.titleMedium)
    if (power.missing != null) {
        Soft(stringResource(power.missing), Modifier.padding(top = 6.dp))
        return@InfoCard
    }
    HorizontalDivider(Modifier.padding(top = 10.dp, bottom = 8.dp))
    Column(Modifier.clickable(role = Role.Button, onClick = Units::turnPower)) {
        Text("${rounded(power.kw)} ${Units.powerName}", style = MaterialTheme.typography.headlineSmall.digits(), fontWeight = FontWeight.Bold)
        Text("${rounded(power.low)}–${rounded(power.high)} ${Units.powerName}", style = MaterialTheme.typography.bodyLarge)
    }
    val basis = stringResource(if (power.paired) R.string.power_both else R.string.power_full)
    Soft(listOfNotNull(basis, power.hint?.let { stringResource(it) }).joinToString(" "), Modifier.padding(top = 12.dp))
    TextButton(onLoad, Modifier.offset(x = (-12).dp)) { Text(stringResource(R.string.load_open)) }
}
