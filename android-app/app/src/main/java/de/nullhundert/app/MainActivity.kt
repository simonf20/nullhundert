package de.nullhundert.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

class MainActivity : Activity() {

    private lateinit var phase: TextView
    private lateinit var phaseDetail: TextView
    private lateinit var liveBox: View
    private lateinit var peaks: TextView
    private lateinit var ranges: ViewGroup
    private lateinit var runs: ViewGroup
    private lateinit var toggle: Button

    private var page = R.id.pageMeasure

    /** Lauf, dessen Einzelheiten offen sind. */
    private var opened: Long? = null
    private var drawnList: List<SavedRun>? = null
    private var drawnSplits = ""
    private val onChange: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Runs.init(this)
        setContentView(R.layout.activity_main)
        keepClearOfSystemBars(findViewById(R.id.root))

        phase = findViewById(R.id.phase)
        phaseDetail = findViewById(R.id.phaseDetail)
        liveBox = findViewById(R.id.liveBox)
        peaks = findViewById(R.id.peaks)
        ranges = findViewById(R.id.ranges)
        runs = findViewById(R.id.runs)
        toggle = findViewById(R.id.toggle)

        findViewById<View>(R.id.tabMeasure).setOnClickListener { showPage(R.id.pageMeasure) }
        findViewById<View>(R.id.tabRuns).setOnClickListener { showPage(R.id.pageRuns) }
        findViewById<View>(R.id.tabSettings).setOnClickListener { showPage(R.id.pageSettings) }
        findViewById<View>(R.id.back).setOnClickListener { showPage(R.id.pageRuns) }

        findViewById<View>(R.id.mainPill).setOnClickListener { askForMain() }
        findViewById<View>(R.id.lastCard).setOnClickListener { Runs.all.firstOrNull()?.let { open(it) } }
        findViewById<View>(R.id.resetPeaks).setOnClickListener {
            Runs.live?.resetPeaks()
            renderPeaks()
        }
        findViewById<View>(R.id.export).setOnClickListener { openedRun()?.let { askWhereToSave(it) } }
        findViewById<View>(R.id.delete).setOnClickListener { openedRun()?.let { confirmDelete(it) } }
        findViewById<View>(R.id.addRange).setOnClickListener { askForRange() }
        toggle.setOnClickListener {
            if (Runs.phase == Phase.OFF) startWithPermission() else MeasureService.stop(this)
        }

        val voice = findViewById<Switch>(R.id.voice)
        voice.isChecked = Runs.voice
        voice.setOnCheckedChangeListener { _, checked -> Runs.voice = checked }

        val disconnect = findViewById<Switch>(R.id.stopOnDisconnect)
        disconnect.isChecked = Runs.stopOnDisconnect
        disconnect.setOnCheckedChangeListener { _, checked -> Runs.stopOnDisconnect = checked }
        findViewById<View>(R.id.carStart).setOnClickListener { askForCarStart() }

        // Nach Drehen oder Wechsel von Hell zu Dunkel auf derselben Seite weitermachen
        opened = savedInstanceState?.getLong(OPENED)?.takeIf { it != 0L }
        showPage(TABS.getOrNull(savedInstanceState?.getInt(PAGE) ?: 0) ?: R.id.pageMeasure)
    }

    override fun onSaveInstanceState(state: Bundle) {
        super.onSaveInstanceState(state)
        state.putInt(PAGE, TABS.indexOf(page))
        state.putLong(OPENED, opened ?: 0L)
    }

    private fun showPage(id: Int) {
        page = if (id == R.id.pageRun && openedRun() == null) R.id.pageRuns else id
        for (each in TABS) findViewById<View>(each).visibility = if (each == page) View.VISIBLE else View.GONE
        findViewById<View>(R.id.tabMeasure).isSelected = page == R.id.pageMeasure
        findViewById<View>(R.id.tabRuns).isSelected = page == R.id.pageRuns || page == R.id.pageRun
        findViewById<View>(R.id.tabSettings).isSelected = page == R.id.pageSettings
        toggle.visibility = if (page == R.id.pageMeasure) View.VISIBLE else View.GONE
    }

    private fun open(run: SavedRun) {
        opened = run.time
        renderOpened()
        findViewById<View>(R.id.pageRun).scrollTo(0, 0)
        showPage(R.id.pageRun)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when (page) {
            R.id.pageRun -> showPage(R.id.pageRuns)
            R.id.pageMeasure -> {
                @Suppress("DEPRECATION")
                super.onBackPressed()
            }
            else -> showPage(R.id.pageMeasure)
        }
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
        renderIdle()
        val allowed = MeasureService.canStartInCar(this)
        findViewById<TextView>(R.id.carStartState)
            .setText(if (allowed) R.string.car_start_on else R.string.car_start_off)
        findViewById<View>(R.id.carStart).visibility = if (allowed) View.GONE else View.VISIBLE
    }

    private fun renderIdle() {
        val row = findViewById<LinearLayout>(R.id.idle)
        row.removeAllViews()
        for (minutes in IDLE_CHOICES) {
            val chosen = minutes == Runs.idleMinutes
            val chip = TextView(this)
            chip.text = if (minutes == 0) getString(R.string.idle_never) else minutes.toString()
            chip.gravity = Gravity.CENTER
            chip.textSize = 16f
            chip.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            chip.setTextColor(getColor(if (chosen) R.color.on_button else R.color.ink))
            chip.background = GradientDrawable().apply {
                cornerRadius = 24 * density
                setColor(getColor(if (chosen) R.color.button else R.color.ground))
            }
            chip.isSelected = chosen
            chip.setOnClickListener {
                Runs.idleMinutes = minutes
                renderIdle()
            }
            val size = LinearLayout.LayoutParams(0, (48 * density).toInt(), 1f)
            size.marginStart = (3 * density).toInt()
            size.marginEnd = size.marginStart
            row.addView(chip, size)
        }
    }

    private val density get() = resources.displayMetrics.density

    private fun askForMain() {
        val labels = Array<CharSequence>(Runs.splits.size) { "${Runs.splits[it].label} km/h" }
        AlertDialog.Builder(this)
            .setTitle(R.string.main_split)
            .setSingleChoiceItems(labels, Runs.splits.indexOf(Runs.main)) { dialog, which ->
                Runs.splits.getOrNull(which)?.let { Runs.chooseMain(it) }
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

    private fun openedRun(): SavedRun? = Runs.all.find { it.time == opened }

    private fun render() {
        val now = Runs.phase
        phase.text = now.title(this)
        phaseDetail.text = now.detail(this)
        phase.setTextColor(getColor(if (now.canGo) R.color.good else R.color.ink))
        phase.compoundDrawableTintList =
            ColorStateList.valueOf(getColor(if (now.canGo) R.color.good else R.color.off))

        val off = now == Phase.OFF
        toggle.setText(if (off) R.string.start else R.string.stop)
        toggle.setBackgroundResource(if (off) R.drawable.button_start else R.drawable.button_stop)
        toggle.setTextColor(getColor(if (off) R.color.on_button else R.color.ink))
        if (off) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        // Während des Laufs zählt nur das Tempo in der Live-Anzeige
        findViewById<View>(R.id.heroRow).visibility = visibleIf(now != Phase.RUNNING)
        liveBox.visibility = visibleIf(!off)
        renderPeaks()

        val splitsKey = "${Runs.main.key} ${Runs.splits}"
        if (drawnList === Runs.all && drawnSplits == splitsKey) return
        if (drawnSplits != splitsKey) renderRanges()
        drawnSplits = splitsKey
        drawnList = Runs.all
        renderLast()
        renderBest()
        renderList()
        if (openedRun() != null) renderOpened() else if (page == R.id.pageRun) showPage(R.id.pageRuns)
    }

    private fun visibleIf(shown: Boolean) = if (shown) View.VISIBLE else View.GONE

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

    /** Seite „Messen“: letzter Lauf mit Kurve und den übrigen Zeiten. */
    private fun renderLast() {
        val pill = findViewById<TextView>(R.id.mainPill)
        pill.text = Runs.main.label
        pill.contentDescription = getString(R.string.change_main, Runs.main.label)

        val run = Runs.all.firstOrNull()
        findViewById<TextView>(R.id.hero).text = run?.headlineValue ?: "–"
        findViewById<TextView>(R.id.heroUnit).text = run?.headlineUnit ?: if (Runs.main.brakes) "m" else "s"
        findViewById<View>(R.id.empty).visibility = visibleIf(run == null)
        findViewById<View>(R.id.lastCard).visibility = visibleIf(run != null)
        val tiles = findViewById<ViewGroup>(R.id.tiles)
        tiles.removeAllViews()
        if (run == null) return

        findViewById<TextView>(R.id.lastTitle).text = getString(R.string.last_run, run.headline.label)
        showComparison(findViewById(R.id.comparison), run)
        findViewById<CurveView>(R.id.curve).show(run)
        val others = run.timings().keys.filter { it != run.headline }.take(4)
        fillGrid(tiles, others, 2, 12) { split ->
            column(split.label, run.text(split), 24f).apply {
                setBackgroundResource(R.drawable.tile)
                setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
            }
        }
    }

    private fun renderBest() {
        val best = Runs.splits.mapNotNull { split -> Runs.bestRun(split)?.let { split to it.text(split) } }.toMap()
        findViewById<View>(R.id.bestCard).visibility = visibleIf(best.isNotEmpty())
        val bests = findViewById<ViewGroup>(R.id.bests)
        bests.removeAllViews()
        fillGrid(bests, best.keys.toList(), 3, 0) { column(it.label, best.getValue(it), 21f) }
    }

    /** Gleich breite Spalten. Bei Kacheln füllt eine einzelne die ganze Breite, sonst bleibt der Platz frei. */
    private fun <T> fillGrid(parent: ViewGroup, items: List<T>, columns: Int, gap: Int, view: (T) -> View) {
        for (part in items.chunked(columns)) {
            val row = LinearLayout(this)
            part.forEachIndexed { i, item ->
                val size = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                if (i > 0) size.marginStart = (gap * density).toInt()
                row.addView(view(item), size)
            }
            if (gap == 0) row.weightSum = columns.toFloat()
            val size = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            size.topMargin = (12 * density).toInt()
            parent.addView(row, size)
        }
    }

    private fun column(label: String, value: String, size: Float): LinearLayout {
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        val top = TextView(this)
        top.text = label
        top.textSize = 15f
        top.setTextColor(getColor(R.color.ink_soft))
        val bottom = TextView(this)
        bottom.text = value
        bottom.textSize = size
        bottom.maxLines = 1
        bottom.fontFeatureSettings = "tnum"
        bottom.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        bottom.setTextColor(getColor(R.color.ink))
        column.addView(top)
        column.addView(bottom)
        return column
    }

    private fun showComparison(view: TextView, run: SavedRun) {
        val text = run.comparison(this)
        view.text = text.orEmpty()
        view.visibility = visibleIf(text != null)
        view.setTextColor(getColor(if ((run.gap() ?: 0.0) < 0) R.color.good else R.color.ink_soft))
    }

    /** Seite mit den Einzelheiten eines Laufs. */
    private fun renderOpened() {
        val run = openedRun() ?: return
        findViewById<TextView>(R.id.runDate).text = getString(R.string.clock, run.date())
        findViewById<TextView>(R.id.runSplit).text = "${run.headline.label} km/h"
        findViewById<TextView>(R.id.runHero).text = run.headlineValue
        findViewById<TextView>(R.id.runHeroUnit).text = run.headlineUnit
        showComparison(findViewById(R.id.runComparison), run)
        findViewById<CurveView>(R.id.runCurve).show(run)
        val splits = findViewById<ViewGroup>(R.id.splits)
        splits.removeAllViews()
        for ((split, timing) in run.timings()) {
            // Zwei Standardabweichungen: Der wahre Wert liegt meist in diesem Bereich.
            val row = layoutInflater.inflate(R.layout.row_split, splits, false)
            row.findViewById<TextView>(R.id.label).text = "${split.label} km/h"
            row.findViewById<TextView>(R.id.time).text =
                (if (split.brakes) "${run.text(split)}  " else "") + "${SavedRun.seconds(timing.seconds)} s"
            row.findViewById<TextView>(R.id.sigma).text =
                if (timing.sigma.isNaN()) "" else String.format(Locale.GERMANY, "±%.2f", timing.sigma * 2)
            splits.addView(row)
        }
    }

    private fun renderRanges() {
        ranges.removeAllViews()
        for (split in Runs.splits) {
            val row = layoutInflater.inflate(R.layout.row_range, ranges, false)
            val isMain = split == Runs.main
            row.findViewById<TextView>(R.id.label).text = "${split.label} km/h"
            row.findViewById<TextView>(R.id.main).visibility = if (isMain) View.VISIBLE else View.INVISIBLE
            row.setOnClickListener { Runs.chooseMain(split) }
            val remove = row.findViewById<Button>(R.id.remove)
            remove.contentDescription = getString(R.string.range_remove, split.label)
            remove.visibility = visibleIf(Runs.splits.size > 1)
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

    /** Läufe nach Tagen, neueste zuerst. */
    private fun renderList() {
        findViewById<View>(R.id.runsEmpty).visibility = visibleIf(Runs.all.isEmpty())
        runs.removeAllViews()
        for ((day, list) in Runs.all.groupBy { dayName(it.time) }) {
            val heading = TextView(this, null, 0, R.style.Heading)
            heading.text = day
            heading.isAccessibilityHeading = true
            val above = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            above.topMargin = (22 * density).toInt()
            runs.addView(heading, above)

            val card = LinearLayout(this, null, 0, R.style.ListCard)
            val below = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            below.topMargin = (8 * density).toInt()
            runs.addView(card, below)
            for (run in list) {
                val row = layoutInflater.inflate(R.layout.row_run, card, false)
                row.findViewById<TextView>(R.id.label).text = run.headline.label
                row.findViewById<TextView>(R.id.clock).text = getString(R.string.clock, format("HH:mm", run.time))
                row.findViewById<View>(R.id.best).visibility = visibleIf(run.isBest)
                row.findViewById<TextView>(R.id.time).text = "${run.headlineValue} ${run.headlineUnit}"
                row.setOnClickListener { open(run) }
                card.addView(row)
            }
        }
    }

    private fun format(pattern: String, time: Long) = SimpleDateFormat(pattern, Locale.GERMANY).format(Date(time))

    private fun dayName(time: Long): String {
        val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -1) }.timeInMillis
        return when (format("yyyyMMdd", time)) {
            format("yyyyMMdd", System.currentTimeMillis()) -> getString(R.string.today)
            format("yyyyMMdd", yesterday) -> getString(R.string.yesterday)
            else -> format("EE, dd.MM.yyyy", time)
        }
    }

    private fun confirmDelete(run: SavedRun) {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_question)
            .setMessage("${run.headlineText}, ${run.date()}")
            .setPositiveButton(R.string.delete_yes) { _, _ ->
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
        const val PAGE = "page"
        const val OPENED = "opened"
        val TABS = listOf(R.id.pageMeasure, R.id.pageRuns, R.id.pageRun, R.id.pageSettings)
        const val MIN_SPAN = 10
        const val MAX_SPEED = 350
        const val EXPORT = 2
        const val CAR_START_FIRST = 3
        const val CAR_START = 4
        val IDLE_CHOICES = listOf(2, 5, 10, 20, 30, 0)
    }
}
