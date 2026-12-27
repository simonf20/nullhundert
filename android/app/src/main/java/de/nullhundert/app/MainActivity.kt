package de.nullhundert.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

class MainActivity : ComponentActivity() {

    private var state by mutableStateOf<UiState?>(null)
    private val onChange: () -> Unit = { refresh() }
    private var exporting: SavedRun? = null

    private val saveFile = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { target ->
        val run = exporting
        if (target != null && run != null) export(run, target)
    }
    private val startPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasLocation) MeasureService.start(this) else toast(R.string.permission_needed)
    }

    // Android verlangt erst den normalen Standort und danach getrennt den im Hintergrund.
    private val carPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        refresh()
        if (!MeasureService.canStartInCar(this)) toast(R.string.car_start_denied)
    }
    private val carPermissionFirst = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasLocation) carPermission.launch(MeasureService.BACKGROUND_LOCATION) else toast(R.string.car_start_denied)
    }

    private val hasLocation
        get() = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    override fun attachBaseContext(base: Context) = super.attachBaseContext(Language.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Runs.init(this)
        enableEdgeToEdge()
        refresh()
        setContent {
            state?.let { NullhundertTheme(it.wallpaper) { App(it) } }
        }
    }

    override fun onStart() {
        super.onStart()
        Runs.addListener(onChange)
    }

    override fun onResume() {
        super.onResume()
        // Rechte können sich gerade in den Einstellungen geändert haben
        refresh()
    }

    override fun onStop() {
        Runs.removeListener(onChange)
        super.onStop()
    }

    private fun refresh() {
        state = UiState(
            Runs.phase, Runs.all, Runs.splits, Runs.main, Runs.voice, Runs.stopOnDisconnect, Runs.idleMinutes,
            Runs.wallpaper, Runs.language, MeasureService.canStartInCar(this)
        )
        if (Runs.phase == Phase.OFF) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun change(action: () -> Unit) {
        action()
        refresh()
    }

    private fun chooseLanguage(choice: String) {
        if (choice == Runs.language) return
        Runs.language = choice
        Language.wrap(applicationContext)
        Runs.languageChanged()
        recreate()
    }

    private fun toast(text: Int) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private fun toggle() {
        when {
            Runs.phase != Phase.OFF -> MeasureService.stop(this)
            hasLocation -> MeasureService.start(this)
            else -> startPermission.launch(
                if (Build.VERSION.SDK_INT >= 33) LOCATION + "android.permission.POST_NOTIFICATIONS" else LOCATION
            )
        }
    }

    /** Öffnet den Speichern-Dialog von Android, dafür braucht die App keine Dateirechte. */
    private fun askWhereToSave(run: SavedRun) {
        exporting = run
        try {
            saveFile.launch(
                "nullhundert_" + SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(Date(run.time)) + ".csv"
            )
        } catch (e: ActivityNotFoundException) {
            toast(R.string.export_failed)
        }
    }

    private fun export(run: SavedRun, target: Uri) {
        val saved = try {
            val text = Runs.rawFile(run)?.readText() ?: CsvExport.curve(run)
            val stream = contentResolver.openOutputStream(target)
            stream?.use { it.write(text.toByteArray()) }
            stream != null
        } catch (e: IOException) {
            false
        }
        toast(if (saved) R.string.export_done else R.string.export_failed)
    }

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun App(state: UiState) {
        var tab by rememberSaveable { mutableStateOf("measure") }
        var openedTime by rememberSaveable { mutableStateOf(0L) }
        var dialog by rememberSaveable { mutableStateOf("") }
        val opened = state.runs.find { it.time == openedTime }
        BackHandler(opened != null || tab != "measure") { if (opened != null) openedTime = 0L else tab = "measure" }

        val page = if (opened != null) "run" else tab
        val ground = MaterialTheme.colorScheme.surfaceContainer
        val scroll = key(page) { TopAppBarDefaults.exitUntilCollapsedScrollBehavior() }
        Scaffold(
            Modifier.nestedScroll(scroll.nestedScrollConnection),
            containerColor = ground,
            topBar = {
                LargeFlexibleTopAppBar(
                    title = {
                        Text(opened?.date() ?: stringResource(TABS.first { it.key == tab }.title))
                    },
                    navigationIcon = {
                        if (opened != null) {
                            IconButton({ openedTime = 0L }) {
                                Icon(painterResource(R.drawable.chevron_back), stringResource(R.string.back))
                            }
                        }
                    },
                    actions = {
                        if (opened != null) {
                            IconButton({ askWhereToSave(opened) }) {
                                Icon(painterResource(R.drawable.download), stringResource(R.string.export))
                            }
                            IconButton({ dialog = "delete" }) {
                                Icon(painterResource(R.drawable.delete), stringResource(R.string.delete))
                            }
                        } else if (tab == "measure") {
                            MainMenu(state)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = ground, scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    scrollBehavior = scroll
                )
            },
            bottomBar = {
                ShortNavigationBar {
                    for (each in TABS) {
                        ShortNavigationBarItem(
                            selected = tab == each.key,
                            onClick = {
                                tab = each.key
                                openedTime = 0L
                            },
                            icon = { Icon(painterResource(each.icon), null, IconSize) },
                            label = { Text(stringResource(each.title)) }
                        )
                    }
                }
            }
        ) { padding ->
            AnimatedContent(page, label = "Seite") { shown ->
                Box(Modifier.fillMaxSize()) {
                    when (shown) {
                        "measure" -> {
                            MeasurePage(state, padding) { openedTime = it.time }
                            ToggleMeasuring(
                                state.phase == Phase.OFF,
                                Modifier.align(Alignment.BottomCenter).padding(bottom = padding.calculateBottomPadding())
                            )
                        }
                        "runs" -> RunsPage(state, padding) { openedTime = it.time }
                        "run" -> opened?.let { RunPage(it, padding) }
                        else -> SettingsPage(
                            state, padding,
                            SettingsActions(
                                voice = { on -> change { Runs.voice = on } },
                                stopOnDisconnect = { on -> change { Runs.stopOnDisconnect = on } },
                                idleMinutes = { minutes -> change { Runs.idleMinutes = minutes } },
                                wallpaper = { on -> change { Runs.wallpaper = on } },
                                language = ::chooseLanguage,
                                carStart = { dialog = "car" },
                                newSplit = { dialog = "split" }
                            )
                        )
                    }
                }
            }
        }

        val close = { dialog = "" }
        when (dialog) {
            "split" -> NewSplitDialog(close)
            "delete" -> if (opened != null) {
                Question(
                    R.string.delete_question, "${opened.headlineText}, ${opened.date()}", R.string.delete_yes, close
                ) {
                    openedTime = 0L
                    Runs.remove(opened)
                }
            }
            "car" -> Question(R.string.car_start_title, stringResource(R.string.car_start_explain), R.string.next, close) {
                if (hasLocation) carPermission.launch(MeasureService.BACKGROUND_LOCATION) else carPermissionFirst.launch(LOCATION)
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun ToggleMeasuring(off: Boolean, modifier: Modifier) {
        val size = modifier.fillMaxWidth().padding(16.dp).heightIn(min = 64.dp)
        val label = @Composable {
            Text(stringResource(if (off) R.string.start else R.string.stop), style = MaterialTheme.typography.titleLarge)
        }
        if (off) {
            Button(::toggle, ButtonDefaults.shapes(), size) { label() }
        } else {
            FilledTonalButton(::toggle, ButtonDefaults.shapes(), size) { label() }
        }
    }

    @Composable
    private fun MainMenu(state: UiState) {
        var open by remember { mutableStateOf(false) }
        val hint = stringResource(R.string.change_main, state.main.label)
        Box(Modifier.padding(end = 8.dp)) {
            FilledTonalButton({ open = true }, Modifier.semantics { contentDescription = hint }) {
                Text(state.main.label)
                Icon(painterResource(R.drawable.chevron_down), null)
            }
            DropdownMenu(open, { open = false }) {
                for (split in state.splits) {
                    DropdownMenuItem(
                        text = { Text("${split.label} km/h") },
                        onClick = {
                            Runs.chooseMain(split)
                            open = false
                        },
                        trailingIcon = if (split != state.main) null else {
                            { Icon(painterResource(R.drawable.check), null) }
                        }
                    )
                }
            }
        }
    }

    @Composable
    private fun Question(title: Int, text: String, yes: Int, onClose: () -> Unit, onYes: () -> Unit) = AlertDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton({
                onClose()
                onYes()
            }) { Text(stringResource(yes)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(title)) },
        text = { Text(text) }
    )

    @Composable
    private fun NewSplitDialog(onClose: () -> Unit) {
        var from by rememberSaveable { mutableStateOf("") }
        var to by rememberSaveable { mutableStateOf("") }
        var error by rememberSaveable { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text(stringResource(R.string.range_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SpeedField(from, R.string.range_from, error, Modifier.weight(1f)) { from = it }
                        SpeedField(to, R.string.range_to, error, Modifier.weight(1f)) { to = it }
                    }
                    if (error) {
                        Text(stringResource(R.string.range_error, MIN_SPAN, MAX_SPEED), color = MaterialTheme.colorScheme.error)
                    }
                    Text(stringResource(R.string.range_brake_hint))
                }
            },
            confirmButton = {
                TextButton({
                    val start = from.toIntOrNull()
                    val end = to.toIntOrNull()
                    if (start == null || end == null || max(start, end) > MAX_SPEED || abs(end - start) < MIN_SPAN) {
                        error = true
                    } else {
                        Runs.addSplit(Split(start, end))
                        onClose()
                    }
                }) { Text(stringResource(R.string.range_save)) }
            },
            dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } }
        )
    }

    @Composable
    private fun SpeedField(value: String, label: Int, error: Boolean, modifier: Modifier, onChange: (String) -> Unit) =
        OutlinedTextField(
            value = value,
            onValueChange = { text -> onChange(text.filter { it.isDigit() }.take(3)) },
            modifier = modifier,
            label = { Text(stringResource(label)) },
            isError = error,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )

    private companion object {
        const val MIN_SPAN = 10
        const val MAX_SPEED = 350
        val LOCATION = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    }
}
