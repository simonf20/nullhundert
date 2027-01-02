package de.nullhundert.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class Imported(val time: Long, val drive: Boolean)

/** Offene Eingaben. Sie bleiben, wenn Android die Oberfläche neu aufbaut, etwa beim Wechsel auf Dunkel. */
class Editing : ViewModel() {
    var picker by mutableStateOf<Picker?>(null)
    var car by mutableStateOf<CarForm?>(null)
    var load by mutableStateOf<LoadForm?>(null)

    /** Eingelesene Aufzeichnung, die gleich aufgeht: Lauf oder Fahrt. */
    var imported by mutableStateOf<Imported?>(null)

    /** Neues Auto, zu dem die bisherigen Läufe gehören könnten. */
    var adopting by mutableStateOf<Car?>(null)
}

class MainActivity : ComponentActivity() {

    private var state by mutableStateOf<UiState?>(null)
    private val onChange: () -> Unit = { refresh() }
    /** Name und Inhalt der Datei, für die gerade der Speicherort gesucht wird. */
    private var exporting: (() -> String)? = null
    private val editing by lazy { ViewModelProvider(this)[Editing::class.java] }

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { source ->
        val form = editing.car
        if (source != null && form != null) lifecycleScope.launch {
            try {
                val name = Photos.keep(this@MainActivity, source, form.car.id)
                editing.car = editing.car?.copy(photo = name)
            } catch (e: IOException) {
                toast(R.string.photo_failed)
            }
        }
    }

    private val saveCsv = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv"), ::export)
    private val saveGpx = registerForActivityResult(ActivityResultContracts.CreateDocument("application/gpx+xml"), ::export)
    private val openFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { source ->
        if (source != null) readFile(source)
    }
    private val startPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasLocation) MeasureService.start(this, wantedDemo) else toast(R.string.permission_needed)
        wantedDemo = null
    }
    private var wantedDemo: DemoKind? = null

    // Android verlangt erst den normalen Standort und danach getrennt den im Hintergrund.
    private val carPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        refresh()
        if (!MeasureService.canStartInCar(this)) toast(R.string.car_start_denied)
    }
    private val carPermissionFirst = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasLocation) carPermission.launch(MeasureService.BACKGROUND_LOCATION) else toast(R.string.car_start_denied)
    }

    private val speedPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasLocation) updateSpeed() else toast(R.string.permission_needed)
    }

    private val radioPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { Radio.update() }

    private fun connect(found: Found) = Runs.saveDevice(Device(found.address, found.name, found.kind))

    // „Messen“ und „Live“ zeigen GPS und Sensor auch ohne den Dienst, aber nur, solange sie zu sehen sind.
    private val speed = LiveTracker()
    private val speedSensors by lazy {
        MotionSensors(this, {
            speed.onImu(it)
            if (++samples % 5 == 0 && counting) {
                ShiftTone.update(speed)
                Runs.watchEffort(speed)
            }
        }, {
            if (it.between) speed.quick(it) else {
                val fix = if (counting) CarData.fix(it) else it
                speed.onFix(fix)
                if (counting) {
                    Runs.trip.onFix(fix)
                    Runs.hill.onFix(fix)
                    Runs.watchMaxima(fix)
                }
            }
        }, onAir = {
            if (counting) {
                Runs.trip.onAir(it)
                Runs.hill.onAir(it)
            }
        }, onObd = { t, values -> if (counting) CarData.take(t, values) }, onSensor = { speed.moved(it) })
    }
    private val version by lazy { packageManager.getPackageInfo(packageName, 0).versionName.orEmpty() }
    private var samples = 0
    private var showsSpeed = false
    private var visible = false
    private var speedRuns = false

    /** Strecke, Höchstwerte und Gänge zählen nur auf „Live“. */
    private var onLive = false
    private var counting = false

    private val hasLocation
        get() = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    override fun attachBaseContext(base: Context) = super.attachBaseContext(Language.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Runs.init(this)
        Radio.init(this)
        WatchLink.init(this)
        ShiftTone.init(this)
        enableEdgeToEdge()
        refresh()
        setContent {
            state?.let { NullhundertTheme(it.apple, it.wallpaper, it.swapped, it.ground, it.groundWhole, it.switcher) { App(it) } }
        }
    }

    override fun onStart() {
        super.onStart()
        Runs.addListener(onChange)
        visible = true
        Radio.show(true)
        WeatherLoader.update()
        updateSpeed()
    }

    override fun onResume() {
        super.onResume()
        // Rechte können sich gerade in den Einstellungen geändert haben
        refresh()
        Pro.refresh()
        MeasureService.comeBack(this)
    }

    override fun onPause() {
        // Nur hier darf der Dienst noch starten. Ein Neuaufbau der Oberfläche zählt nicht als Verlassen.
        if (!isChangingConfigurations) MeasureService.leave(this)
        super.onPause()
    }

    override fun onStop() {
        Runs.removeListener(onChange)
        visible = false
        Radio.show(false)
        updateSpeed()
        super.onStop()
    }

    private fun refresh() {
        state = UiState(
            Runs.shownPhase, Runs.all, Runs.own, Runs.cars, Runs.car, Runs.highest,
            Runs.splits, Runs.main, Runs.range, Runs.finished, Runs.shownDrives, Runs.signal, Runs.forces, Runs.smart, Runs.hidden, Runs.design, Runs.voice, Runs.carLive, Runs.stopOnDisconnect, Runs.idleMinutes,
            Runs.wallpaper, Runs.swapped, Runs.ground, Runs.groundWhole, Runs.symbols, Runs.switcher, Runs.language, Runs.mph, Runs.exactSpeed, Runs.kw, Runs.rollout, Runs.launch,
            Runs.demo, Runs.accuracy, Runs.gpsSource, listOfNotNull(Runs.gps, Runs.obd).map { it to Radio.status(it) }, Runs.measured, Runs.recordAll, Runs.obdValues, Runs.seenForces, Runs.obdSpeed,
            Radio.found.orEmpty(),
            if (!Radio.exists) Bluetooth.MISSING else if (!Radio.allowed) Bluetooth.DENIED else if (!Radio.isOn) Bluetooth.OFF else Bluetooth.ON,
            MeasureService.canStartInCar(this), Runs.grossCurve, Runs.shiftOn, Runs.shiftTone, Runs.shiftKind,
            Runs.clearTop, Runs.stay, Runs.spot, Runs.tiles, Runs.statusLook, Runs.statusTurns, Runs.apple, Runs.carValues
        )
        keepScreenOn()
    }

    private fun keepScreenOn() {
        if (Runs.phase == Phase.OFF && !counting) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun updateSpeed() {
        val wanted = showsSpeed && visible && hasLocation
        if (counting && !(wanted && onLive)) {
            counting = false
            speed.draws = false
            CarData.remember()
            Runs.saveTrip()
            Runs.viewer = null
        }
        if (wanted != speedRuns) {
            if (wanted) {
                speed.restart(Runs.lastTracker ?: speed)
                Runs.lastTracker = speed
                speedRuns = speedSensors.start(speed.onBox)
            }
            if (!wanted || !speedRuns) {
                speedSensors.stop()
                speedRuns = false
            }
        }
        if (speedRuns && onLive && !counting) {
            counting = true
            speed.draws = true
            speed.resetPeaks()
            Runs.beginTrip()
            Runs.log.reset()
            CarData.recall()
            Runs.viewer = speed
        }
        keepScreenOn()
    }

    /** „Messen“ fragt nicht nach dem Standort, das macht erst der Start. */
    private fun showSpeed(on: Boolean, live: Boolean) {
        showsSpeed = on
        onLive = live
        if (on && live && !hasLocation) speedPermission.launch(LOCATION) else updateSpeed()
    }

    private fun change(action: () -> Unit) {
        action()
        refresh()
    }

    /** Merkt den Startpunkt dieser Fahrt oder vergisst ihn wieder. */
    private fun keepSpot(run: SavedRun) {
        if (Runs.spot?.time == run.time) Runs.spot = null else {
            Runs.spot = Spots.of(run)
            // Dasselbe Ziel wie damals, sonst ließen sich die Fahrten nicht vergleichen
            if (run.headline in Runs.splits) Runs.chooseMain(run.headline)
            Toast.makeText(this, getString(R.string.spot_kept_text, Runs.main.title), Toast.LENGTH_LONG).show()
        }
    }

    private fun calibrate() {
        Runs.relearn?.invoke() ?: speed.calibrate()
    }

    private fun chooseLanguage(choice: String) {
        if (choice == Runs.language) return
        Runs.language = choice
        Language.wrap(applicationContext)
        Runs.languageChanged()
        recreate()
    }

    private fun chooseDesign(design: Design) {
        if (design == Runs.design) return
        Runs.design = design
        recreate()
    }

    /** Nach zweimaligem Ablehnen fragt Android nicht mehr, dann hilft nur diese Seite. */
    private fun openAppSettings() = startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

    private fun toast(text: Int) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private fun toggle() = if (Runs.phase != Phase.OFF) MeasureService.stop(this) else start(null)

    /** Auch die Demo läuft über den Messdienst, und der darf nur mit Standort starten. */
    private fun start(demo: DemoKind?) {
        if (hasLocation) {
            MeasureService.start(this, demo)
        } else {
            wantedDemo = demo
            startPermission.launch(
                if (Build.VERSION.SDK_INT >= 33) LOCATION + "android.permission.POST_NOTIFICATIONS" else LOCATION
            )
        }
    }

    private fun stamp(time: Long) = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(Date(time))

    private fun csv(run: SavedRun) = Exchange.runLine(run) + "\n" + (Runs.rawFile(run)?.readText() ?: CsvExport.curve(run))

    /** Öffnet den Speichern-Dialog von Android, dafür braucht die App keine Dateirechte. */
    private fun askWhereToSave(name: String, time: Long, gpx: Boolean, content: () -> String) {
        exporting = content
        val file = name + stamp(time)
        try {
            if (gpx) saveGpx.launch("$file.gpx") else saveCsv.launch("$file.csv")
        } catch (e: ActivityNotFoundException) {
            toast(R.string.export_failed)
        }
    }

    private fun save(run: SavedRun, gpx: Boolean) = askWhereToSave("nullhundert_", run.time, gpx) {
        if (gpx) Exchange.runGpx(run, "${run.about(Runs.rangeFocus).headlineText}, ${run.date()}") else csv(run)
    }

    private fun save(drive: Drive, gpx: Boolean) = askWhereToSave("nullhundert_fahrt_", drive.time, gpx) {
        val points = Runs.drivePoints(drive.time)
        if (gpx) Exchange.driveGpx(drive, points, "${getString(R.string.drive_title)} ${date(drive.time)}") else Exchange.driveCsv(drive, points)
    }

    /** Welche Datei gerade entsteht. Ein PDF braucht einen Moment. */
    private var preparing by mutableStateOf<ShareKind?>(null)

    private fun titleOf(run: SavedRun) = run.info.given?.let { "$it: " }.orEmpty() + "${run.about(Runs.rangeFocus).headlineText}, ${run.date()}"
    private fun titleOf(drive: Drive) = drive.given?.let { "$it: " }.orEmpty() + "${getString(R.string.drive_title)} ${date(drive.time)}"

    private fun share(run: SavedRun, kind: ShareKind, place: Boolean) {
        if (kind == ShareKind.LINK) return shareText("${titleOf(run)}\n" + Report(Language.wrap(this)).let { it.link(it.placed(it.of(run), place)) })
        if (kind == ShareKind.SAVE_CSV || kind == ShareKind.SAVE_GPX) return save(run, kind == ShareKind.SAVE_GPX)
        val title = titleOf(run)
        share("nullhundert_", run.time, kind, title) { report ->
            when (kind) {
                ShareKind.PDF, ShareKind.PAGE -> report.page(report.placed(report.of(run), place), kind == ShareKind.PDF)
                ShareKind.GPX -> Exchange.runGpx(run, title)
                else -> csv(run)
            }
        }
    }

    private fun share(drive: Drive, kind: ShareKind, place: Boolean) {
        if (kind == ShareKind.LINK) return shareText("${titleOf(drive)}\n" + Report(Language.wrap(this)).let { it.link(it.placed(it.of(drive, Runs.drivePoints(drive.time)), place)) })
        if (kind == ShareKind.SAVE_CSV || kind == ShareKind.SAVE_GPX) return save(drive, kind == ShareKind.SAVE_GPX)
        val title = titleOf(drive)
        share("nullhundert_fahrt_", drive.time, kind, title) { report ->
            val points = Runs.drivePoints(drive.time)
            when (kind) {
                ShareKind.PDF, ShareKind.PAGE -> report.page(report.placed(report.of(drive, points), place), kind == ShareKind.PDF)
                ShareKind.GPX -> Exchange.driveGpx(drive, points, title)
                else -> Exchange.driveCsv(drive, points)
            }
        }
    }

    /** Bericht zum Vergleich zweier Fahrten */
    private fun share(a: SavedRun, b: SavedRun, kind: ShareKind, place: Boolean) =
        share("nullhundert_vergleich_", a.time, kind, getString(R.string.comparison)) { report -> report.page(if (kind.full) report.full(a, b, place) else report.of(a, b), kind.isPdf) }

    /** Erzeugt die Datei und öffnet die Auswahl von Android. */
    private fun share(name: String, time: Long, kind: ShareKind, title: String, content: (Report) -> String) {
        if (preparing != null) return
        preparing = kind
        lifecycleScope.launch {
            try {
                val report = Report(Language.wrap(this@MainActivity))
                val file = withContext(Dispatchers.IO) { Sharing.file(this@MainActivity, "$name${stamp(time)}.${kind.ending}") }
                val text = withContext(Dispatchers.Default) { content(report) }
                if (kind.isPdf) Sharing.pdf(this@MainActivity, text, file) else withContext(Dispatchers.IO) { file.writeText(text) }
                Sharing.send(this@MainActivity, file, kind, if (kind == ShareKind.SEND) report.message(title) else null)
            } catch (e: IOException) {
                Log.w("Nullhundert", "Teilen nicht möglich", e)
                toast(R.string.share_failed)
            } finally {
                preparing = null
            }
        }
    }

    private fun export(target: Uri?) {
        val content = exporting
        exporting = null
        if (target == null || content == null) return
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                try {
                    val stream = contentResolver.openOutputStream(target)
                    stream?.use { it.write(content().toByteArray()) }
                    stream != null
                } catch (e: IOException) {
                    false
                }
            }
            toast(if (saved) R.string.export_done else R.string.export_failed)
        }
    }

    private fun shareText(text: String) =
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))

    private fun chooseFile() = try {
        openFile.launch(arrayOf("*/*"))
    } catch (e: ActivityNotFoundException) {
        toast(R.string.import_failed)
    }

    private fun readFile(source: Uri) {
        lifecycleScope.launch {
            val found = withContext(Dispatchers.IO) {
                try {
                    val bytes = contentResolver.openInputStream(source)?.use { it.readNBytesUpTo(MAX_FILE + 1) }
                    if (bytes == null || bytes.size > MAX_FILE) null else Exchange.read(bytes.decodeToString())
                } catch (e: IOException) {
                    null
                } catch (e: SecurityException) {
                    null
                }
            }
            val run = found?.run
            val drive = found?.drive
            val known = when {
                run != null -> Runs.all.any { it.time == run.time }.also { if (!it) Runs.addRun(run) }
                drive != null -> Runs.drives.any { it.time == drive.time }.also { if (!it) Runs.addDrive(drive, found.points) }
                else -> return@launch toast(R.string.import_failed)
            }
            if (known) toast(R.string.import_known)
            editing.imported = Imported(run?.time ?: drive!!.time, run == null)
        }
    }

    /** InputStream.readNBytes gibt es erst ab Android 13. */
    private fun InputStream.readNBytesUpTo(most: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val part = ByteArray(65_536)
        while (out.size() < most) {
            val n = read(part)
            if (n < 0) break
            out.write(part, 0, n)
        }
        return out.toByteArray()
    }

    private fun date(time: Long) = shortMoment(time)

    // --- Garage ---

    private fun editCar(car: Car) {
        editing.car = CarForm(car, isNew = Runs.cars.none { it.id == car.id })
    }

    private fun closeCar() {
        editing.picker = null
        editing.car = null
        Photos.tidy(this)
    }

    private fun choosePhoto() = try {
        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    } catch (e: ActivityNotFoundException) {
        toast(R.string.photo_failed)
    }

    private fun saveCar(form: CarForm) {
        if (form.make.isBlank() && form.model.isBlank()) {
            editing.car = form.copy(error = null, nameless = true)
            return
        }
        val car = try {
            form.read()
        } catch (e: InvalidValue) {
            editing.car = form.copy(error = e, nameless = false)
            return
        }
        val first = Runs.cars.isEmpty()
        Runs.saveCar(car)
        closeCar()
        if (first && Runs.loose.isNotEmpty()) editing.adopting = car
    }

    private fun openLoad(run: SavedRun) {
        editing.load = LoadForm(run.time, run.info.weather?.temperature, run.info.load ?: Runs.lastLoad ?: Load())
    }

    private fun saveLoad(form: LoadForm) {
        try {
            Runs.saveLoad(form.time, form.read())
            editing.load = null
        } catch (e: InvalidValue) {
            editing.load = form.copy(error = e)
        }
    }

    /** Eine Eingabe zurück. false heißt: Es war keine offen. */
    private fun closeEditing(): Boolean {
        when {
            editing.car != null -> {
                // Aus der Liste gewählt: zurück zum letzten Schritt der Auswahl
                editing.car = null
                if (editing.picker == null) closeCar()
            }
            editing.picker != null -> editing.picker = editing.picker?.back()
            editing.load != null -> editing.load = null
            else -> return false
        }
        return true
    }

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun App(state: UiState) {
        var tab by rememberSaveable { mutableStateOf("measure") }
        var openedTime by rememberSaveable { mutableStateOf(0L) }
        var dialog by rememberSaveable { mutableStateOf("") }
        var openedDrive by rememberSaveable { mutableStateOf(0L) }
        var mapOpen by rememberSaveable { mutableStateOf(false) }
        /** Gewählter Lauf der Seite „Analyse“, 0 = der neueste */
        var engineRun by rememberSaveable { mutableStateOf(0L) }
        var setup by rememberSaveable { mutableStateOf(false) }
        /** Seite „Nullhundert Pro“ und Seite „Teilen“ */
        var paywall by rememberSaveable { mutableStateOf(false) }
        var sharing by rememberSaveable { mutableStateOf(false) }
        /** Öffnet, was zu Pro gehört, sonst die Seite dazu. Mit der Demo lässt sich alles ansehen. */
        fun withPro(free: Boolean = false, action: () -> Unit) {
            if (Pro.on || free) action() else paywall = true
        }
        /** Seite aus den Einstellungen: "goal", "start", "inCar", "look", "language", "gps", "obd", "gpsDevice", "obdDevice", "pedal", "values", "tiles" oder leer */
        var sub by rememberSaveable { mutableStateOf(if (Runs.firstStart) "guide" else "") }
        // Erst das Tutorial zum Start, dann das zu PRO. Eine Messung geht vor.
        LaunchedEffect(Pro.on, sub, state.phase) {
            if (sub != "guide" && state.phase == Phase.OFF && Pro.guideDue(Runs.firstStart)) {
                paywall = false
                sub = "guidePro"
            }
        }
        /** Ansicht der Seite „Analyse“: 0 = Fahrt, 1 = Vergleich, 2 = Werkzeuge */
        var view by rememberSaveable { mutableStateOf(0) }
        /** Gewählte Fahrten im Vergleich, 0 = noch keine */
        var firstRun by rememberSaveable { mutableStateOf(0L) }
        var secondRun by rememberSaveable { mutableStateOf(0L) }
        var preview by remember { mutableStateOf(0L) }
        var shiftPreview by remember { mutableStateOf(0L) } // dasselbe für die Schaltempfehlung
        LaunchedEffect(shiftPreview) {
            if (shiftPreview == 0L) return@LaunchedEffect
            if (state.shiftTone) {
                delay((SHIFT_PREVIEW * 0.55).toLong())
                ShiftTone.play()
                delay((SHIFT_PREVIEW * 0.45).toLong())
            } else delay(SHIFT_PREVIEW)
            shiftPreview = 0L
        }
        val opened = state.runs.find { it.time == openedTime }
        val drive = state.drives.find { it.time == openedDrive }
        val pair = if (tab == "motor" && view == 1) pairOf(state, engineRun, firstRun, secondRun) else null to null // die beiden Fahrten im Vergleich
        val form = editing.car
        val picker = editing.picker
        val load = editing.load
        val page = when {
            paywall -> "pro"
            form != null -> "car"
            picker != null -> "picker"
            load != null -> "load"
            sharing && (opened != null || drive != null) -> "share"
            sharing && tab == "motor" && view == 1 && pair.second != null -> "share"
            mapOpen && (opened != null || drive != null) -> "map"
            opened != null -> "run"
            drive != null -> "drive"
            sub.isNotEmpty() -> sub
            setup -> "settings"
            else -> tab
        }
        val inTab = page == tab
        /** Wo die Einstellungen gleich aufgehen: devices, garage oder leer */
        var target by rememberSaveable { mutableStateOf("") }
        val openObd = {
            if (state.devices.any { it.first.kind == null }) {
                // Die Einstellungen liegen darunter
                target = "devices"
                setup = true
                sub = "obdDevice"
            } else withPro { sub = "obd" }
        }
        // Die Ansichten der „Analyse“ machen beim schnellen Rollen nach unten Platz
        val density = LocalDensity.current.density
        var away by remember(page, view) { mutableStateOf(false) }
        val rolling = remember(page, view) {
            object : NestedScrollConnection {
                private val hiding = Hiding()

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (page == "motor") away = hiding.moved(-consumed.y / density, SystemClock.uptimeMillis())
                    return Offset.Zero
                }
            }
        }
        fun goBack() {
            if (paywall) paywall = false else if (!closeEditing()) when (page) {
                "share" -> sharing = false
                "map" -> mapOpen = false
                "run" -> openedTime = 0L // Kam der Lauf aus einer Fahrt, steht die wieder da
                "drive" -> openedDrive = 0L
                "pedal" -> sub = "obdDevice"
                "settings" -> {
                    setup = false
                    target = ""
                }
                else -> sub = ""
            }
        }
        val back = { goBack() }
        LaunchedEffect(editing.imported) {
            val found = editing.imported ?: return@LaunchedEffect
            if (found.drive) openedDrive = found.time else openedTime = found.time
            editing.imported = null
        }
        // Ein fertiger Lauf bleibt groß stehen, bis die App für den nächsten bereit ist
        val settled = state.phase == Phase.OFF || (state.phase.canGo && state.phase != Phase.RUNNING)
        LaunchedEffect(state.finished?.time, settled) {
            val run = state.finished
            if (run == null || !settled) return@LaunchedEffect
            delay(max(0, run.time + Runs.SHOW_RESULT - System.currentTimeMillis()))
            Runs.clearFinished()
        }
        LaunchedEffect(preview) {
            if (preview == 0L) return@LaunchedEffect
            delay(PREVIEW)
            preview = 0L
        }
        val signal = state.signal.takeIf { it != Signal.OFF && (state.phase != Phase.OFF || preview > 0) }
        BackHandler(!inTab || tab != "measure") { if (inTab) tab = "measure" else back() }
        val watching = (page == "speed" || page == "measure") && state.phase == Phase.OFF
        LaunchedEffect(watching, page == "speed") { showSpeed(watching, page == "speed") }
        val searching = page == "gps" || page == "obd"
        DisposableEffect(searching) {
            if (searching) {
                Radio.search(true)
                if (!Radio.allowed) radioPermission.launch(Radio.permissions)
            }
            onDispose { if (Radio.found != null) Radio.search(false) }
        }
        // Nach einer Pause beginnt „Live“ von vorn
        LaunchedEffect(state.phase, tab) {
            while (true) {
                Runs.freshLive()
                delay(60_000)
            }
        }
        val ground = MaterialTheme.colorScheme.surfaceContainer
        val scroll = key(page) { TopAppBarDefaults.exitUntilCollapsedScrollBehavior() }
        val glass = rememberGlass()
        val bar = barColor
        val head = state.ground.takeIf { !state.groundWhole }?.head(isSystemInDarkTheme()) ?: bar
        Box {
            Scaffold(
                Modifier.nestedScroll(scroll.nestedScrollConnection).nestedScroll(rolling),
                containerColor = ground,
                topBar = {
                    // Formulare bekommen immer eine deckende Kopfleiste, sonst stehen Titel und Feld übereinander
                    Column(if (state.clearTop && form == null && load == null) Modifier.clearOver(head) else Modifier.glassOver(glass, head, ground)) {
                        MediumFlexibleTopAppBar(
                            title = {
                                val name = when {
                                    page == "pro" -> stringResource(R.string.pro_name)
                                    page == "share" -> stringResource(R.string.share)
                                    form != null -> stringResource(if (form.isNew) R.string.car_new else R.string.car_edit)
                                    picker != null -> stringResource(picker.title)
                                    load != null -> stringResource(R.string.load)
                                    page == "map" -> stringResource(R.string.map)
                                    opened != null -> opened.date()
                                    drive != null -> date(drive.time)
                                    page == "settings" -> stringResource(R.string.settings)
                                    page in SUB_TITLES -> stringResource(SUB_TITLES.getValue(page))
                                    else -> stringResource(TABS.first { it.key == tab }.title)
                                }
                                Text(name)
                            },
                            subtitle = picker?.chosen?.takeIf { form == null && it.isNotEmpty() }?.let { { Text(it) } },
                            navigationIcon = {
                                if (!inTab) {
                                    IconButton(back) {
                                        Icon(painterResource(R.drawable.chevron_back), stringResource(R.string.back))
                                    }
                                } else {
                                    ProfileMenu(state) {
                                        target = "garage"
                                        setup = true
                                    }
                                }
                            },
                            actions = {
                                if (page == "pro" || page == "share") Unit else if (form != null) {
                                    if (!form.isNew) {
                                        IconButton({ dialog = "deleteCar" }) {
                                            Icon(painterResource(R.drawable.delete), stringResource(R.string.delete_yes))
                                        }
                                    }
                                    SaveButton { saveCar(form) }
                                } else if (load != null) {
                                    SaveButton { saveLoad(load) }
                                } else if (page == "run" && opened != null) {
                                    IconButton({ withPro(opened.info.demo) { sharing = true } }) {
                                        Icon(painterResource(R.drawable.share), stringResource(R.string.share))
                                    }
                                    IconButton({ dialog = "delete" }) {
                                        Icon(painterResource(R.drawable.delete), stringResource(R.string.delete))
                                    }
                                } else if (page == "drive" && drive != null) {
                                    IconButton({ withPro(drive.demo) { sharing = true } }) {
                                        Icon(painterResource(R.drawable.share), stringResource(R.string.share))
                                    }
                                    IconButton({ dialog = "deleteDrive" }) {
                                        Icon(painterResource(R.drawable.delete), stringResource(R.string.drive_delete))
                                    }
                                } else if (page == "measure") {
                                    SplitMenu(state.main, state.splits, R.string.change_goal, R.drawable.menu_goal.takeIf { state.symbols }, Runs::chooseMain)
                                } else if (page == "motor" && view == 0) {
                                    EngineMenu(state, engineRun) { engineRun = it.time }
                                } else if (page == "motor" && view == 1 && pair.second != null) {
                                    IconButton({ withPro(pair.first?.info?.demo == true && pair.second?.info?.demo == true) { sharing = true } }) {
                                        Icon(painterResource(R.drawable.share), stringResource(R.string.share))
                                    }
                                } else if (page == "runs") {
                                    SplitMenu(state.range, listOf(null) + state.splits, R.string.change_range, R.drawable.menu_filter.takeIf { state.symbols }) { Runs.range = it }
                                }
                                if (inTab) IconButton({ setup = true }) {
                                    Icon(painterResource(R.drawable.tab_settings), stringResource(R.string.settings), IconSize)
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent
                            ),
                            scrollBehavior = scroll
                        )
                        // Eigener Streifen für die Messanzeige in der Farbe der Titelleiste
                        if (inTab || page == "look") {
                            Box(Modifier.fillMaxWidth().height(BAND)) {
                                if (signal != null) SignalBand(signal, state.main, preview)
                            }
                            // Drei Ansichten der Seite „Analyse“. Nur beim schnellen Rollen nach unten verschwinden sie.
                            if (page == "motor") AnimatedVisibility(!away) {
                                PrimaryTabRow(view, containerColor = Color.Transparent) {
                                    listOf(R.string.run_word, R.string.comparison, R.string.tools).forEachIndexed { i, name ->
                                        Tab(selected = view == i, onClick = { view = i }, unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant, text = {
                                            // Bei großer Schrift kleiner statt mitten im Wort umgebrochen
                                            Text(stringResource(name), maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(10.sp, MaterialTheme.typography.titleMedium.fontSize, 0.5.sp), style = MaterialTheme.typography.titleMedium)
                                        })
                                    }
                                }
                            }
                        }
                    }
                },
                bottomBar = {
                    if (inTab || page == "run" || page == "drive") ShortNavigationBar(
                        Modifier.glassOver(glass, bar, ground, bottom = true), containerColor = Color.Transparent
                    ) {
                        for (each in TABS) {
                            ShortNavigationBarItem(
                                selected = tab == each.key,
                                onClick = {
                                    tab = each.key
                                    openedTime = 0L
                                    openedDrive = 0L
                                },
                                icon = { Icon(painterResource(each.icon), null, IconSize) },
                                label = { Text(stringResource(each.title)) }
                            )
                        }
                    }
                }
            ) { padding ->
                AnimatedContent(page, Modifier.glassUnder(glass, ground), label = "Seite") { shown ->
                    Box(Modifier.fillMaxSize()) {
                        when (shown) {
                            "measure" -> {
                                MeasurePage(state, padding, { Runs.live?.current() ?: if (speedRuns) speed.current() else null }, { dialog = "learn" }, openObd, { openedDrive = it.time }) { openedTime = it.time }
                                ToggleMeasuring(
                                    state.phase == Phase.OFF,
                                    Modifier.align(Alignment.BottomCenter).padding(bottom = padding.calculateBottomPadding())
                                )
                            }
                            "speed" -> LivePage(state, padding, { dialog = "maxima" }, { dialog = "learn" }, openObd) { (Runs.live ?: speed).current() }
                            "motor" -> MotorPage(state, padding, engineRun, { openedTime = it.time }, ::shareText, { sub = "demo" }, { withPro { sub = "obd" } }, view, { shiftPreview = System.currentTimeMillis() }, { withPro { sub = it } }, { paywall = true }) {
                                val (a, b) = pair
                                fun pick(first: SavedRun?, second: SavedRun?) {
                                    firstRun = first?.time ?: 0L
                                    secondRun = second?.time ?: 0L
                                }
                                CompareView(state, a, b, { n, run ->
                                    // Wer die andere Fahrt wählt, tauscht beide
                                    if (n == 0) pick(run, if (run.time == b?.time) a else b) else pick(if (run.time == a?.time) b else a, run)
                                }, { pick(b, a) }, ::shareText) { sub = "demo" }
                            }
                            "runs" -> RunsPage(state, padding, { openedTime = it.time }, { openedDrive = it.time }, ::chooseFile)
                            "run" -> opened?.let { run ->
                                RunPage(
                                    state, run, padding,
                                    onLoad = { openLoad(run) },
                                    onCar = { dialog = "assign" },
                                    onMap = { withPro(run.info.demo) { mapOpen = true } },
                                    onEngine = if (!Motor.hasEngine(run) || run.owner != SavedRun.ownerOf(state.car, Runs.guest)) null else {
                                        {
                                            withPro(run.info.demo) {
                                                engineRun = run.time
                                                view = 0
                                                openedTime = 0L
                                                openedDrive = 0L
                                                tab = "motor"
                                            }
                                        }
                                    },
                                    onSpot = { keepSpot(run) }
                                )
                            }
                            "drive" -> drive?.let {
                                DrivePage(state, it, padding, { run -> openedTime = run.time }, { withPro(it.demo) { mapOpen = true } }, { dialog = "assign" })
                            }
                            "map" -> {
                                val whole = Modifier.fillMaxSize().padding(padding)
                                if (opened != null) {
                                    val run = opened.about(Runs.rangeFocus)
                                    val zero = run.span().first
                                    val data = remember(run.time, zero, state.obdValues) { Track.channels(run, zero, detail = true).only(state.obdValues) }
                                    if (run.info.track.size > 1) ReplayPage(data, remember(run.time) { Track.course(run.info.track, data.way, data.step) }, Track.finer(run, zero), Player.RUN, whole, run.span().let { (from, to) -> Track.placeAt(run.info.track, from * 0.1) to Track.placeAt(run.info.track, to * 0.1) })
                                } else if (drive != null) {
                                    val points = rememberPoints(drive)
                                    if (points != null && points.size > 1) {
                                        val data = remember(points) { DriveRecorder.channels(points, drive.obd).travel(CarData.taught(drive.owner)) }
                                        ReplayPage(data, remember(points) { points.track() }, 0f, Player.DRIVE, whole, points.first().let { Place(it.lat, it.lon) } to points.last().let { Place(it.lat, it.lon) })
                                    }
                                }
                            }
                            "pro" -> ProPage(padding)
                            "share" -> {
                                val (a, b) = pair
                                val hasTrack = if (opened == null && drive != null) true else (if (opened != null) listOf(opened) else listOfNotNull(a, b)).any { it.info.track.size > 1 }
                                SharePage(padding, hasTrack, opened == null && drive == null, preparing) { kind, place ->
                                    if (opened != null) share(opened, kind, place) else if (drive != null) share(drive, kind, place) else if (a != null && b != null) share(a, b, kind, place)
                                }
                            }
                            "car" -> form?.let { CarPage(it, padding, { next -> editing.car = next }, storedText(state, it), { dialog = "clearCar" }, ::choosePhoto) }
                            "picker" -> picker?.let {
                                PickerPage(it, padding, { next -> editing.picker = next }) { car ->
                                    // Jedes neue Auto bekommt die nächste Farbe
                                    editCar(car.copy(color = Garage.COLORS[state.cars.size % Garage.COLORS.size]))
                                }
                            }
                            "gps", "obd" -> SearchPage(state, shown == "gps", padding, { openAppSettings() }) {
                                connect(it)
                                sub = ""
                            }
                            "gpsDevice", "obdDevice" -> DevicePage(
                                state, shown == "gpsDevice", padding, { Runs.live?.current() ?: if (speedRuns) speed.current() else null }, { withPro { sub = "pedal" } }
                            ) {
                                sub = ""
                                Runs.removeDevice(it)
                            }
                            "pedal" -> PedalPage(state, padding) { sub = "obdDevice" }
                            "measured" -> MeasuredPage(state, padding)
                            "values" -> ValuesPage(state, padding)
                            "level" -> LevelPage(state, padding)
                            "power" -> PowerPage(state, padding, ::openLoad)
                            "codes" -> CodesPage(state, padding) { sub = "obd" }
                            "news" -> NewsPage(version, padding)
                            "guide", "guidePro" -> GuidePage(padding, shown == "guidePro") { sub = "" }
                            "tiles" -> TilesPage(state, padding)
                            "demo" -> DemoPage(padding) {
                                setup = false
                                target = ""
                                sub = ""
                                tab = if (Runs.demoKind == DemoKind.CURVES) "speed" else "measure"
                                start(Runs.demoKind)
                            }
                            "load" -> load?.let { LoadPage(it, padding) { next -> editing.load = next } }
                            else -> SettingsPage(
                                state, padding,
                                SettingsActions(
                                    voice = { on -> change { Runs.voice = on } },
                                    carLive = { on -> change { Runs.carLive = on } },
                                    stopOnDisconnect = { on -> change { Runs.stopOnDisconnect = on } },
                                    idleMinutes = { minutes -> change { Runs.idleMinutes = minutes } },
                                    wallpaper = { on -> change { Runs.wallpaper = on } },
                                    apple = { on -> change { Runs.apple = on } },
                                    swapped = { on -> change { Runs.swapped = on } },
                                    ground = { change { Runs.ground = it } },
                                    groundWhole = { on -> change { Runs.groundWhole = on } },
                                    clearTop = { on -> change { Runs.clearTop = on } },
                                    stay = { on -> change { Runs.stay = on } },
                                    symbols = { on -> change { Runs.symbols = on } },
                                    switcher = { change { Runs.switcher = it } },
                                    signal = { chosen ->
                                        change { Runs.signal = chosen }
                                        preview = System.currentTimeMillis()
                                    },
                                    language = ::chooseLanguage,
                                    mph = { on -> change { Runs.mph = on } },
                                    exactSpeed = { on -> change { Runs.exactSpeed = on } },
                                    kw = { on -> change { Runs.kw = on } },
                                    rollout = { on -> change { Runs.rollout = on } },
                                    launch = { change { Runs.launch = it } },
                                    design = ::chooseDesign,
                                    configure = { key ->
                                        when (key) {
                                            "pro" -> paywall = true
                                            "inCar" -> withPro { sub = key }
                                            else -> sub = key
                                        }
                                    },
                                    demo = { sub = "demo" },
                                    version = version,
                                    editCar = ::editCar,
                                    addCar = { editing.picker = Picker() },
                                    carStart = { dialog = "car" },
                                    addDevice = { gps -> withPro { sub = if (gps) "gps" else "obd" } },
                                    openDevice = { gps -> sub = if (gps) "gpsDevice" else "obdDevice" },
                                    obdSpeed = { on -> change { Runs.obdSpeed = on } },
                                    newSplit = { dialog = "split" }
                                ),
                                shown, target
                            )
                        }
                    }
                }
            }
            if (signal != null && !signal.inBand) SignalFrame(signal, state.main, preview)
            if (state.shiftOn && ((page == "measure" && state.phase != Phase.OFF) || page == "speed" || shiftPreview > 0)) {
                ShiftHint(state.shiftKind.beside(state.signal), shiftPreview)
            }
        }

        val close = { dialog = "" }
        when (dialog) {
            "split" -> NewSplitDialog(close)
            "deleteCar" -> if (form != null) {
                Question(
                    stringResource(R.string.car_delete_question, form.car.name), stringResource(R.string.car_delete_text),
                    R.string.delete_yes, close
                ) {
                    Runs.removeCar(form.car)
                    closeCar()
                }
            }
            "clearCar" -> if (form != null) {
                Question(
                    stringResource(R.string.clear_car_question), "${form.car.name}: ${storedText(state, form).orEmpty()}\n\n${stringResource(R.string.clear_car_text)}",
                    R.string.clear_car_yes, close
                ) {
                    openedTime = 0L
                    openedDrive = 0L
                    Runs.clearCar(form.car)
                }
            }
            "maxima" -> Question(
                stringResource(R.string.reset_question), stringResource(R.string.reset_text), R.string.reset, close, Runs::resetHighest
            )
            "learn" -> Question(stringResource(R.string.learn_title), (Runs.live ?: speed).onBox.let { stringResource(R.string.learn_source, stringResource(if (it) R.string.racebox else R.string.inner_sensor)) + "\n\n" + stringResource(if (it) R.string.learn_box else R.string.learn_text) }, R.string.learn_yes, close, ::calibrate)
            "assign" -> if (opened != null || drive != null) {
                Options(
                    stringResource(if (opened != null) R.string.assign_title else R.string.assign_drive_title),
                    if (opened != null) stringResource(R.string.assign_text) else "", R.string.cancel, close,
                    state.cars.map { car ->
                        car.name to { if (opened != null) Runs.assign(listOf(opened), car) else if (drive != null) Runs.assignDrive(drive, car) }
                    }
                )
            }
            "deleteDrive" -> if (drive != null) {
                Question(
                    stringResource(R.string.drive_delete_question), stringResource(R.string.reset_text), R.string.delete_yes, close
                ) {
                    openedDrive = 0L
                    Runs.removeDrive(drive)
                }
            }
            "delete" -> if (opened != null) {
                Question(
                    stringResource(R.string.delete_question), "${opened.about(Runs.rangeFocus).headlineText}, ${opened.date()}", R.string.delete_yes, close
                ) {
                    openedTime = 0L
                    Runs.remove(opened)
                }
            }
            "car" -> Question(
                stringResource(R.string.car_start_title), stringResource(R.string.car_start_explain), R.string.next, close
            ) {
                if (hasLocation) carPermission.launch(MeasureService.BACKGROUND_LOCATION) else carPermissionFirst.launch(LOCATION)
            }
        }
        editing.adopting?.let { car ->
            val adopt = { chosen: Car -> { Runs.assign(Runs.loose, chosen) } }
            Options(
                stringResource(R.string.adopt_title), stringResource(R.string.adopt_text, car.name), R.string.no,
                { editing.adopting = null },
                if (car.mod == null) listOf(stringResource(R.string.adopt_yes) to adopt(car)) else listOf(
                    stringResource(R.string.adopt_stock) to adopt(car.copy(mod = null)),
                    stringResource(R.string.adopt_modified) to adopt(car)
                )
            )
        }
    }

    @Composable
    private fun SaveButton(onClick: () -> Unit) =
        Button(onClick, Modifier.padding(horizontal = 8.dp)) { Text(stringResource(R.string.save)) }

    /** Rundes Profilbild. Erst nach dem Antippen stehen Namen da. */
    @Composable
    private fun ProfileMenu(state: UiState, onGarage: () -> Unit) {
        var open by remember { mutableStateOf(false) }
        val guest = stringResource(R.string.guest)
        val hint = "${stringResource(R.string.who_drives)} ${state.car?.name ?: guest}"
        Box(Modifier.padding(start = 4.dp)) {
            IconButton({ open = true }, Modifier.size(48.dp).semantics { contentDescription = hint }) { Avatar(state.car, 40.dp) }
            DropdownMenu(open, { open = false }) {
                for (car in state.cars + null) {
                    DropdownMenuItem(
                        text = { Text(car?.name ?: guest) },
                        onClick = {
                            open = false
                            if (car != null) Runs.chooseCar(car) else Runs.chooseGuest()
                        },
                        leadingIcon = { Avatar(car, 28.dp) },
                        trailingIcon = if (car?.id != state.car?.id) null else {
                            { Icon(painterResource(R.drawable.check), null) }
                        }
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(if (state.cars.isEmpty()) R.string.car_add else R.string.garage_open)) },
                    onClick = {
                        open = false
                        if (state.cars.isEmpty()) editing.picker = Picker() else onGarage()
                    }
                )
            }
        }
    }

    /** Frage mit mehreren Antworten untereinander. */
    @Composable
    private fun Options(title: String, text: String, no: Int, onClose: () -> Unit, options: List<Pair<String, () -> Unit>>) = AlertDialog(
        onDismissRequest = onClose,
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                for ((label, action) in options) {
                    TextButton({
                        onClose()
                        action()
                    }) { Text(label) }
                }
                TextButton(onClose) { Text(stringResource(no)) }
            }
        },
        title = { Text(title) },
        text = if (text.isEmpty()) null else { { Text(text) } }
    )

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun ToggleMeasuring(off: Boolean, modifier: Modifier) {
        val size = modifier.fillMaxWidth().padding(16.dp).heightIn(min = 54.dp)
        val label = @Composable {
            Text(stringResource(if (off) R.string.start else R.string.stop), style = MaterialTheme.typography.titleMedium)
        }
        if (off) {
            val colors = MaterialTheme.colorScheme
            Button(::toggle, ButtonDefaults.shapes(), size, colors = ButtonDefaults.buttonColors(colors.primaryContainer, colors.onPrimaryContainer)) { label() }
        } else {
            FilledTonalButton(::toggle, ButtonDefaults.shapes(), size) { label() }
        }
    }

    /** Knopf für eine Auswahl in der Titelleiste. Er zeigt, was gewählt ist, oder nur symbol. */
    @Composable
    private fun MenuButton(label: String, description: String, symbol: Int?, onClick: () -> Unit) {
        val spoken = Modifier.semantics { contentDescription = description }
        if (symbol != null) FilledTonalIconButton(onClick, spoken) { Icon(painterResource(symbol), null, Modifier.size(22.dp)) }
        else FilledTonalButton(onClick, spoken) {
            Text(label)
            Icon(painterResource(R.drawable.chevron_down), null)
        }
    }

    /** Auswahl eines Abschnitts in der Titelleiste, null steht für „Min–Max“. */
    @Composable
    private fun <T : Split?> SplitMenu(chosen: T, items: List<T>, hint: Int, symbol: Int?, onChoose: (T) -> Unit) {
        var open by remember { mutableStateOf(false) }
        val whole = stringResource(R.string.min_max, "-")
        val label = chosen?.label ?: whole
        val description = stringResource(hint, label)
        Box(Modifier.padding(end = 8.dp)) {
            MenuButton(label, description, symbol) { open = true }
            DropdownMenu(open, { open = false }) {
                for (split in items) {
                    DropdownMenuItem(
                        text = { Text(split?.title ?: whole) },
                        onClick = {
                            onChoose(split)
                            open = false
                        },
                        trailingIcon = if (split != chosen) null else {
                            { Icon(painterResource(R.drawable.check), null) }
                        }
                    )
                }
            }
        }
    }

    /** Welcher Lauf auf der Seite „Analyse“ steht. */
    @Composable
    private fun EngineMenu(state: UiState, chosen: Long, onChoose: (SavedRun) -> Unit) {
        val runs = engineRuns(state)
        if (runs.size < 2) return
        var open by remember { mutableStateOf(false) }
        val run = runs.find { it.time == chosen } ?: runs.first()
        val description = stringResource(R.string.change_engine, run.date())
        Box(Modifier.padding(end = 8.dp)) {
            MenuButton(format("HH:mm", run.time), description, R.drawable.menu_history.takeIf { state.symbols }) { open = true }
            DropdownMenu(open, { open = false }) {
                for (each in runs.take(20)) RunItem(each, each.time == run.time) {
                    open = false
                    onChoose(each)
                }
            }
        }
    }

    @Composable
    private fun Question(title: String, text: String, yes: Int, onClose: () -> Unit, onYes: () -> Unit) = AlertDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton({
                onClose()
                onYes()
            }) { Text(stringResource(yes)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
        title = { Text(title) },
        text = { Text(text) }
    )

    /** Wie viel zu einem Auto gespeichert ist, null ohne Daten oder während der Messung. */
    @Composable
    private fun storedText(state: UiState, form: CarForm): String? {
        if (form.isNew || state.phase != Phase.OFF) return null
        val runs = state.runs.count { it.info.car?.id == form.car.id }
        val drives = state.drives.count { it.car?.id == form.car.id }
        return if (runs + drives == 0 && !Runs.hasMaxima(form.car)) null else stringResource(R.string.stored_count, runs, drives)
    }

    @Composable
    private fun NewSplitDialog(onClose: () -> Unit) {
        var byWay by rememberSaveable { mutableStateOf(false) }
        var meters by rememberSaveable { mutableStateOf("") } // in unit
        var unit by rememberSaveable { mutableStateOf(WayUnit.METERS) }
        var from by rememberSaveable { mutableStateOf("") }
        var to by rememberSaveable { mutableStateOf("") }
        var error by rememberSaveable { mutableStateOf(false) }
        val maxSpeed = Units.toUnit(MAX_SPEED).toInt()
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text(stringResource(R.string.range_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Choice(listOf(false, true), byWay, {
                        byWay = it
                        error = false
                    }) { stringResource(if (it) R.string.way else R.string.speed) }
                    if (byWay) {
                        NumberField(meters, stringResource(R.string.way_from_stand, unit.sign), error, Modifier.fillMaxWidth(), decimal = true) { meters = it }
                        Choice(WayUnit.entries, unit, {
                            unit = it
                            error = false
                        }) { stringResource(it.title) }
                    } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SpeedField(from, R.string.range_from, error, Modifier.weight(1f)) { from = it }
                        SpeedField(to, R.string.range_to, error, Modifier.weight(1f)) { to = it }
                    }
                    if (error) {
                        Text(if (byWay) stringResource(R.string.way_error, Garage.decimal(unit.least, if (unit == WayUnit.MILES) 2 else 0), "${Garage.decimal(unit.most, if (unit == WayUnit.MILES) 1 else 0)} ${unit.sign}") else stringResource(R.string.range_error, MIN_SPAN, maxSpeed, Units.name), color = MaterialTheme.colorScheme.error)
                    }
                    Text(stringResource(if (byWay) R.string.way_hint else R.string.range_brake_hint))
                }
            },
            confirmButton = {
                TextButton({
                    val start = from.toIntOrNull()
                    val end = to.toIntOrNull()
                    val far = meters.replace(',', '.').toDoubleOrNull()?.let { Math.round(it * unit.meters * 1e6) / 1e6 }
                    if (byWay) {
                        if (far == null || far !in MIN_WAY..MAX_WAY) error = true else {
                            Runs.addSplit(Split.way(far))
                            onClose()
                        }
                    } else if (start == null || end == null || max(start, end) > maxSpeed || abs(end - start) < MIN_SPAN) {
                        error = true
                    } else {
                        val split = Split(Units.fromUnit(start.toDouble()), Units.fromUnit(end.toDouble()))
                        // Gleicher Name, etwa 0–100 km/h und 0–62 mph: den vorhandenen nehmen
                        val same = Runs.splits.find { it.label == split.label }
                        if (same != null) Runs.chooseMain(same) else Runs.addSplit(split)
                        onClose()
                    }
                }) { Text(stringResource(R.string.range_save)) }
            },
            dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } }
        )
    }

    @Composable
    private fun SpeedField(value: String, label: Int, error: Boolean, modifier: Modifier, onChange: (String) -> Unit) =
        NumberField(value, stringResource(label, Units.name), error, modifier, onChange = onChange)

    @Composable
    private fun NumberField(value: String, label: String, error: Boolean, modifier: Modifier, decimal: Boolean = false, onChange: (String) -> Unit) =
        OutlinedTextField(
            value = value,
            onValueChange = { text -> onChange(text.filter { it.isDigit() || decimal && it in ".," }.take(if (decimal) 6 else 4)) },
            modifier = modifier,
            label = { Text(label) },
            isError = error,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number)
        )

    private companion object {
        val SUB_TITLES = mapOf(
            "goal" to R.string.set_goal, "start" to R.string.set_start, "inCar" to R.string.in_car, "look" to R.string.set_look, "language" to R.string.set_language, "gps" to R.string.device_external, "obd" to R.string.device_obd, "gpsDevice" to R.string.device_external, "obdDevice" to R.string.device_obd, "pedal" to R.string.pedal_teach, "measured" to R.string.values_during, "values" to R.string.values_after, "tiles" to R.string.tiles, "demo" to R.string.demo,
            "level" to R.string.level_time, "power" to R.string.tool_power, "codes" to R.string.check_codes,
            "news" to R.string.news, "guide" to R.string.guide, "guidePro" to R.string.guide_pro
        )
        const val MAX_FILE = 60_000_000 // Bytes
        const val MIN_SPAN = 10 // in der gewählten Einheit
        const val MIN_WAY = 15.0 // m
        const val MAX_WAY = 3000.0
        const val MAX_SPEED = 350.0 // km/h
        val LOCATION = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    }
}

/** Einheiten für eigene Strecken, mit der kleinsten und größten Eingabe. */
private enum class WayUnit(val title: Int, val sign: String, val meters: Double, val least: Double, val most: Double) {
    METERS(R.string.meters, "m", 1.0, 15.0, 3000.0), MILES(R.string.miles, "mi", Split.MILE, 0.01, 1.8), FEET(R.string.feet, "ft", RunAnalyzer.ONE_FOOT, 50.0, 9800.0)
}
