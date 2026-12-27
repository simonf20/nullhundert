package de.nullhundert.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

class MainActivity : Activity() {

    private lateinit var phase: TextView
    private lateinit var phaseDetail: TextView
    private lateinit var hero: TextView
    private lateinit var heroUnit: TextView
    private lateinit var curve: CurveView
    private lateinit var liveBox: View
    private lateinit var peaks: TextView
    private lateinit var comparison: TextView
    private lateinit var export: Button
    private lateinit var empty: View
    private lateinit var splits: ViewGroup
    private lateinit var delete: Button
    private lateinit var ranges: ViewGroup
    private lateinit var runsTitle: View
    private lateinit var runs: ViewGroup
    private lateinit var toggle: Button

    /** Angezeigter Lauf. null heißt: der neueste. */
    private var selected: Long? = null
    private var drawnList: List<SavedRun>? = null
    private var drawnRun: Long? = null
    private var drawnSplits = ""
    private val onChange: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Runs.init(this)
        setContentView(R.layout.activity_main)
        keepClearOfSystemBars(findViewById(R.id.root))

        phase = findViewById(R.id.phase)
        phaseDetail = findViewById(R.id.phaseDetail)
        hero = findViewById(R.id.hero)
        heroUnit = findViewById(R.id.heroUnit)
        curve = findViewById(R.id.curve)
        liveBox = findViewById(R.id.liveBox)
        peaks = findViewById(R.id.peaks)
        comparison = findViewById(R.id.comparison)
        export = findViewById(R.id.export)
        export.setOnClickListener { currentRun()?.let { askWhereToSave(it) } }
        findViewById<Button>(R.id.resetPeaks).setOnClickListener {
            Runs.live?.resetPeaks()
            renderPeaks()
        }
        empty = findViewById(R.id.empty)
        splits = findViewById(R.id.splits)
        delete = findViewById(R.id.delete)
        ranges = findViewById(R.id.ranges)
        findViewById<Button>(R.id.addRange).setOnClickListener { askForRange() }
        runsTitle = findViewById(R.id.runsTitle)
        runs = findViewById(R.id.runs)
        toggle = findViewById(R.id.toggle)

        toggle.setOnClickListener {
            if (Runs.phase == Phase.OFF) startWithPermission() else MeasureService.stop(this)
        }
        delete.setOnClickListener { currentRun()?.let { confirmDelete(it) } }

        val voice = findViewById<Switch>(R.id.voice)
        voice.isChecked = Runs.voice
        voice.setOnCheckedChangeListener { _, checked -> Runs.voice = checked }

        val disconnect = findViewById<Switch>(R.id.stopOnDisconnect)
        disconnect.isChecked = Runs.stopOnDisconnect
        disconnect.setOnCheckedChangeListener { _, checked -> Runs.stopOnDisconnect = checked }
        findViewById<View>(R.id.idleRow).setOnClickListener { askIdleTime() }
        findViewById<View>(R.id.carStart).setOnClickListener { askForCarStart() }
    }

    override fun onStart() {
        super.onStart()
        Runs.addListener(onChange)
        render()
    }

    override fun onResume() {
        super.onResume()
        // Kann sich gerade in den Einstellungen geändert haben
        renderAutomation()
    }

    private fun renderAutomation() {
        findViewById<TextView>(R.id.idleValue).text = idleLabel(Runs.idleMinutes)
        val allowed = MeasureService.canStartInCar(this)
        findViewById<TextView>(R.id.carStartState)
            .setText(if (allowed) R.string.car_start_on else R.string.car_start_off)
        findViewById<View>(R.id.carStart).visibility = if (allowed) View.GONE else View.VISIBLE
    }

    private fun idleLabel(minutes: Int): String =
        if (minutes == 0) getString(R.string.idle_never) else getString(R.string.idle_minutes, minutes)

    private fun askIdleTime() {
        val labels = Array<CharSequence>(IDLE_CHOICES.size) { idleLabel(IDLE_CHOICES[it]) }
        AlertDialog.Builder(this)
            .setTitle(R.string.idle_title)
            .setSingleChoiceItems(labels, IDLE_CHOICES.indexOf(Runs.idleMinutes)) { dialog, which ->
                Runs.idleMinutes = IDLE_CHOICES[which]
                renderAutomation()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** Android verlangt erst den normalen Standort und danach getrennt den im Hintergrund. */
    private fun askForCarStart() {
        AlertDialog.Builder(this)
            .setTitle(R.string.car_start_title)
            .setMessage(getString(R.string.car_start_explain))
            .setPositiveButton(R.string.next) { _, _ ->
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(MeasureService.BACKGROUND_LOCATION), CAR_START)
                } else {
                    requestPermissions(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION
                        ),
                        CAR_START_FIRST
                    )
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onStop() {
        Runs.removeListener(onChange)
        super.onStop()
    }

    private fun currentRun(): SavedRun? =
        Runs.all.find { it.time == selected } ?: Runs.all.firstOrNull()

    private fun render() {
        val now = Runs.phase
        phase.text = now.title(this)
        phaseDetail.text = now.detail(this)
        phase.setTextColor(getColor(if (now.canGo) R.color.coral else R.color.ink))

        toggle.setText(if (now == Phase.OFF) R.string.start else R.string.stop)
        toggle.setBackgroundResource(if (now == Phase.OFF) R.drawable.button_start else R.drawable.button_stop)
        toggle.setTextColor(getColor(if (now == Phase.OFF) R.color.ground else R.color.ink))
        if (now == Phase.OFF) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        liveBox.visibility = if (now == Phase.OFF) View.GONE else View.VISIBLE
        renderPeaks()

        // Ein neuer Lauf rückt sofort nach vorn
        val before = drawnList
        if (before != null && Runs.all.size > before.size) selected = null

        val run = currentRun()
        when {
            run != null -> showHero(run.headlineValue, "${run.headlineUnit}  ${run.headline.label}")
            else -> showHero("–", "${if (Runs.main.brakes) "m" else "s"}  ${Runs.main.label}")
        }

        val splitsKey = "${Runs.main.key} ${Runs.splits}"
        if (drawnSplits != splitsKey) renderRanges()
        if (before !== Runs.all || drawnRun != run?.time || drawnSplits != splitsKey) {
            drawnSplits = splitsKey
            drawnList = Runs.all
            drawnRun = run?.time
            renderRun(run)
            renderList(run)
        }
    }

    private fun renderPeaks() {
        val live = Runs.live?.current() ?: return
        peaks.text = if (live.aligned) {
            getString(
                R.string.live_peaks, LivePainter.g(live.peakForward), LivePainter.g(live.peakBrake),
                LivePainter.g(live.peakSide)
            )
        } else {
            getString(R.string.live_learning)
        }
    }

    private fun showHero(value: String, unit: String) {
        hero.text = value
        heroUnit.text = unit
    }

    private fun renderRun(run: SavedRun?) {
        curve.show(run)
        val visible = if (run == null) View.GONE else View.VISIBLE
        empty.visibility = if (run == null) View.VISIBLE else View.GONE
        delete.visibility = visible
        export.visibility = visible
        val text = run?.comparison(this)
        comparison.text = text.orEmpty()
        comparison.visibility = if (text == null) View.GONE else View.VISIBLE
        comparison.setTextColor(getColor(if ((run?.gap() ?: 0.0) < 0) R.color.coral else R.color.ink_soft))
        runsTitle.visibility = visible

        splits.removeAllViews()
        run?.timings()?.forEach { (split, timing) ->
            // Zwei Standardabweichungen: Der wahre Wert liegt meist in diesem Bereich.
            addRow(
                splits, "${split.label} km/h", (if (split.brakes) "${String.format(Locale.GERMANY, "%.1f", timing.meters)} m  " else "") +
                    "${SavedRun.seconds(timing.seconds)} s",
                if (timing.sigma.isNaN()) "" else String.format(Locale.GERMANY, "±%.2f", timing.sigma * 2)
            )
        }
    }

    private fun renderRanges() {
        ranges.removeAllViews()
        for (split in Runs.splits) {
            val row = layoutInflater.inflate(R.layout.row_range, ranges, false)
            val isMain = split == Runs.main
            row.findViewById<TextView>(R.id.label).text = "${split.label} km/h"
            row.findViewById<TextView>(R.id.main).visibility = if (isMain) View.VISIBLE else View.INVISIBLE
            if (isMain) row.setBackgroundResource(R.drawable.row_selected)
            row.setOnClickListener { Runs.chooseMain(split) }
            val remove = row.findViewById<Button>(R.id.remove)
            remove.contentDescription = getString(R.string.range_remove, split.label)
            remove.visibility = if (Runs.splits.size > 1) View.VISIBLE else View.GONE
            remove.setOnClickListener { Runs.removeSplit(split) }
            ranges.addView(row)
        }
    }

    private fun askForRange() {
        val content = layoutInflater.inflate(R.layout.dialog_range, null, false)
        val from = content.findViewById<EditText>(R.id.from)
        val to = content.findViewById<EditText>(R.id.to)
        val error = content.findViewById<TextView>(R.id.error)
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.range_title)
            .setView(content)
            .setPositiveButton(R.string.range_save, null)
            .setNegativeButton(R.string.cancel, null)
            .show()
        from.requestFocus()
        // Eigener Klick, damit der Dialog bei falscher Eingabe offen bleibt
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val start = from.text.toString().toIntOrNull()
            val end = to.text.toString().toIntOrNull()
            if (start == null || end == null || max(start, end) > MAX_SPEED || abs(end - start) < MIN_SPAN) {
                error.text = getString(R.string.range_error, MIN_SPAN, MAX_SPEED)
                error.visibility = View.VISIBLE
            } else {
                Runs.addSplit(Split(start, end))
                dialog.dismiss()
            }
        }
    }

    private fun renderList(current: SavedRun?) {
        runs.removeAllViews()
        for (run in Runs.all) {
            val row = addRow(runs, run.date(), "${run.headlineValue} ${run.headlineUnit}", run.headline.label)
            if (run.time == current?.time) row.setBackgroundResource(R.drawable.row_selected)
            row.minimumHeight = (52 * resources.displayMetrics.density).toInt()
            row.setOnClickListener {
                selected = run.time
                render()
            }
        }
    }

    private fun addRow(parent: ViewGroup, label: String, time: String, extra: String): View {
        val row = layoutInflater.inflate(R.layout.row_split, parent, false)
        row.findViewById<TextView>(R.id.label).text = label
        row.findViewById<TextView>(R.id.time).text = time
        row.findViewById<TextView>(R.id.sigma).text = extra
        parent.addView(row)
        return row
    }

    private fun confirmDelete(run: SavedRun) {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_question)
            .setMessage("${run.headlineText}, ${run.date()}")
            .setPositiveButton(R.string.delete_yes) { _, _ ->
                selected = null
                Runs.remove(run)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private var exporting: SavedRun? = null

    /** Öffnet den Speichern-Dialog von Android, dafür braucht die App keine Dateirechte. */
    private fun askWhereToSave(run: SavedRun) {
        exporting = run
        val name = "nullhundert_" + SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(Date(run.time)) + ".csv"
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("text/csv")
            .putExtra(Intent.EXTRA_TITLE, name)
        try {
            startActivityForResult(intent, EXPORT)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.export_failed, Toast.LENGTH_LONG).show()
        }
    }

    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        super.onActivityResult(code, result, data)
        val target = data?.data
        val run = exporting
        if (code != EXPORT || result != RESULT_OK || target == null || run == null) return
        val saved = try {
            val text = Runs.rawFile(run)?.readText() ?: CsvExport.curve(run)
            val stream = contentResolver.openOutputStream(target)
            stream?.use { it.write(text.toByteArray()) }
            stream != null
        } catch (e: IOException) {
            false
        }
        Toast.makeText(this, if (saved) R.string.export_done else R.string.export_failed, Toast.LENGTH_LONG).show()
    }

    private fun startWithPermission() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            MeasureService.start(this)
            return
        }
        val wanted = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= 33) wanted += "android.permission.POST_NOTIFICATIONS"
        requestPermissions(wanted.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<String>, results: IntArray) {
        if (code == CAR_START_FIRST &&
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(MeasureService.BACKGROUND_LOCATION), CAR_START)
            return
        }
        if (code == CAR_START) {
            renderAutomation()
            if (!MeasureService.canStartInCar(this)) {
                Toast.makeText(this, R.string.car_start_denied, Toast.LENGTH_LONG).show()
            }
            return
        }
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            MeasureService.start(this)
        } else {
            Toast.makeText(this, R.string.permission_needed, Toast.LENGTH_LONG).show()
        }
    }

    /** Zeichnet die App hinter die Systemleisten, darum hier der Abstand. */
    private fun keepClearOfSystemBars(root: View) {
        if (Build.VERSION.SDK_INT < 35) return
        root.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
    }

    private companion object {
        const val MIN_SPAN = 10
        const val MAX_SPEED = 350
        const val EXPORT = 2
        const val CAR_START_FIRST = 3
        const val CAR_START = 4
        val IDLE_CHOICES = listOf(2, 5, 10, 20, 30, 0)
    }
}
