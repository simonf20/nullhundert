package de.nullhundert.app

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs

class SavedRun(val time: Long, val result: RunResult) {

    val id get() = "run_$time"

    /** Der Hauptwert, wenn der Lauf ihn enthält, sonst der größte gemessene Abschnitt. */
    val headline: Split
        get() = Runs.main.takeIf { timing(it) != null }
            ?: Split(0, 100).takeIf { it in result.timings }
            ?: result.timings.keys.maxByOrNull { abs(it.to - it.from) }
            ?: Runs.main

    /** Zahl des Hauptwerts: Sekunden, beim Bremsen Meter. */
    val headlineValue: String
        get() = timing(headline)?.let { value(headline, it) }.orEmpty()

    val headlineUnit: String get() = if (headline.brakes) "m" else "s"

    val headlineText: String get() = "${headline.label} in $headlineValue $headlineUnit"

    private val brakes get() = result.timings.keys.any { it.brakes }

    /** Unterschied zum besten anderen Lauf im selben Abschnitt. Negativ heißt besser, null heißt kein Vergleich. */
    fun gap(): Double? {
        val own = timing(headline) ?: return null
        val best = best()?.timing(headline) ?: return null
        return measure(headline, own) - measure(headline, best)
    }

    /** Der beste andere Lauf im selben Abschnitt. */
    fun best(): SavedRun? = Runs.bestRun(headline, Runs.all.filter { it.time != time })

    val isBest: Boolean get() = (gap() ?: -1.0) < 0

    /** Kleinster Wert ist der beste, null ohne diesen Abschnitt. */
    fun measure(split: Split): Double? = timing(split)?.let { measure(split, it) }

    /** Wert mit Einheit, etwa „4,47 s“ oder „38,2 m“. */
    fun text(split: Split): String =
        timing(split)?.let { "${value(split, it)} ${if (split.brakes) "m" else "s"}" }.orEmpty()

    private fun measure(split: Split, timing: Timing) = if (split.brakes) timing.meters else timing.seconds

    /** Stelle in der Kurve, an der der Hauptwert beginnt. */
    fun startIndex(): Float = crossingOf(headline)

    /** Anfang und Ende des Hauptwerts in der Kurve. Der Stillstand selbst bekommt keine Marke. */
    fun headlineMarks(): List<Float> =
        listOf(headline.from, headline.to).filter { it > 0 }.mapNotNull { crossing(it) }

    fun crossingOf(split: Split): Float = if (split.from == 0.0) 0f else crossing(split.from) ?: 0f

    /** Zeiten aller aktuellen Abschnitte, die dieser Lauf enthält. */
    fun timings(): Map<Split, Timing> {
        val current = Runs.splits.mapNotNull { split -> timing(split)?.let { split to it } }.toMap()
        return current.ifEmpty { result.timings.keys.associateWith { timing(it)!! } }
    }

    private fun timing(split: Split): Timing? {
        val timing = result.timings[split] ?: fromCurve(split) ?: return null
        return if (Runs.usesRollout(split)) Timing(timing.seconds - rollout, timing.sigma, timing.meters) else timing
    }

    /** Sekunden für den ersten Fuß. Läufe vor Version 1.6 haben den Wert nicht, dort hilft die Kurve. */
    private val rollout: Double by lazy {
        if (!result.rollout.isNaN()) return@lazy result.rollout
        val curve = result.curve
        var way = 0.0
        for (i in 1 until curve.size) {
            val step = (curve[i] + curve[i - 1]) / 7.2 * 0.1
            if (way + step >= RunAnalyzer.ONE_FOOT) return@lazy (i - 1 + (RunAnalyzer.ONE_FOOT - way) / step) * 0.1
            way += step
        }
        0.0
    }

    /** Für Abschnitte, die erst nach dem Lauf angelegt wurden. Ohne Angabe der Abweichung. */
    private fun fromCurve(split: Split): Timing? {
        if (split.brakes != brakes) return null
        val curve = result.curve
        val from = if (split.from == 0.0) 0f.takeIf { curve[0] < 3f } else crossing(split.from)
        // Unter 1 km/h ist die Kurve zu ungenau für den Stillstand
        val to = if (split.to == 0.0) curve.indexOfFirst { it < 1f }.takeIf { it > 0 }?.toFloat() else crossing(split.to)
        if (from == null || to == null || to <= from) return null
        val meters = if (split.brakes) {
            (from.toInt() + 1..to.toInt()).sumOf { curve[it] / 3.6 * 0.1 }
        } else {
            Double.NaN
        }
        return Timing((to - from) * 0.1, Double.NaN, meters)
    }

    private fun crossing(kmh: Double): Float? {
        val curve = result.curve
        val i = (1 until curve.size).find {
            if (brakes) curve[it] < kmh && curve[it - 1] >= kmh else curve[it] >= kmh && curve[it - 1] < kmh
        } ?: return null
        return (i - 1 + (kmh - curve[i - 1]) / (curve[i] - curve[i - 1])).toFloat()
    }

    fun date(): String =
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Language.locale).format(Date(time))

    fun summary(): String {
        val time = timing(headline)?.takeIf { headline.brakes }?.let { "${seconds(it.seconds)} s" }
        val others = timings().entries.filter { it.key != headline }.map { (split, timing) ->
            "${split.label}: ${value(split, timing)} ${if (split.brakes) "m" else "s"}"
        }
        return (listOfNotNull(time) + others).joinToString("  ")
    }

    private fun value(split: Split, timing: Timing) =
        if (split.brakes) String.format(Language.locale, "%.1f", timing.meters) else seconds(timing.seconds)

    companion object {
        fun seconds(value: Double): String = String.format(Language.locale, "%.2f", value)
    }
}

/** Zustand für Handy-Oberfläche und Auto. Wird nur vom Main-Thread benutzt. */
object Runs {

    private const val MAX = 50
    private lateinit var prefs: SharedPreferences
    private val listeners = mutableSetOf<() -> Unit>()

    var all: List<SavedRun> = emptyList()
        private set

    var phase = Phase.OFF
        private set

    /** Aktuelle GPS-Geschwindigkeit in km/h, null ohne Messung. */
    var speed: Int? = null
        private set

    /** Laufende Messung für die Live-Anzeige, null ohne Messung. */
    var live: LiveTracker? = null

    /** Im Auto Tempo und G-Kräfte statt des Zustands zeigen. */
    var carLive: Boolean
        get() = prefs.getBoolean("carLive", false)
        set(value) = prefs.edit().putBoolean("carLive", value).apply()

    var stopOnDisconnect: Boolean
        get() = prefs.getBoolean("stopOnDisconnect", true)
        set(value) = prefs.edit().putBoolean("stopOnDisconnect", value).apply()

    /** "auto", "de" oder "en", siehe Language. */
    var language: String
        get() = prefs.getString("language", null) ?: Language.AUTO
        set(value) = prefs.edit().putString("language", value).apply()

    /** Nach Language.wrap aufrufen, damit auch das Auto die neue Sprache zeigt. */
    fun languageChanged() = notifyListeners()

    /** Tempo in mph statt km/h. */
    var mph: Boolean
        get() = Units.mph
        set(value) {
            Units.mph = value
            prefs.edit().putBoolean("mph", value).apply()
            notifyListeners()
        }

    /** Zeiten ab 0 beginnen erst nach dem ersten Fuß Weg. */
    var rollout: Boolean
        get() = prefs.getBoolean("rollout", false)
        set(value) {
            prefs.edit().putBoolean("rollout", value).apply()
            notifyListeners()
        }

    fun usesRollout(split: Split) = rollout && split.from == 0.0 && !split.brakes

    /** Farben des Hintergrundbilds statt unseres Blaus. */
    var wallpaper: Boolean
        get() = prefs.getBoolean("wallpaper", false)
        set(value) = prefs.edit().putBoolean("wallpaper", value).apply()

    /** Minuten im Stand bis zum automatischen Ende, 0 = nie. */
    var idleMinutes: Int
        get() = prefs.getInt("idleMinutes", 10)
        set(value) = prefs.edit().putInt("idleMinutes", value).apply()

    var voice: Boolean
        get() = prefs.getBoolean("voice", true)
        set(value) = prefs.edit().putBoolean("voice", value).apply()

    /** Gewünschte Abschnitte, aufsteigend sortiert. */
    var splits: List<Split> = Split.DEFAULTS
        private set

    /** Dieser Abschnitt steht groß auf beiden Displays und wird angesagt. */
    var main: Split = Split(0, 100)
        private set

    fun addSplit(split: Split) = saveSplits(splits + split, split)

    fun chooseMain(split: Split) = saveSplits(splits, split)

    /** Der letzte Abschnitt bleibt immer erhalten. */
    fun removeSplit(split: Split) {
        val rest = splits - split
        if (rest.isEmpty()) return
        saveSplits(rest, if (main == split) rest.find { it == Split(0, 100) } ?: rest.first() else main)
    }

    private fun saveSplits(list: List<Split>, newMain: Split) {
        splits = list.distinct().sortedBy { (if (it.brakes) 1_000_000 else 0) + it.from * 1000 + it.to }
        main = newMain
        prefs.edit().putString("splits", splits.joinToString(",") { it.key }).putString("main", main.key).apply()
        notifyListeners()
    }

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        folder = File(context.filesDir, "raw")
        prefs = context.applicationContext.getSharedPreferences("runs", Context.MODE_PRIVATE)
        Units.mph = prefs.getBoolean("mph", false)
        prefs.getString("splits", null)?.let { saved -> splits = saved.split(",").map { Split.parse(it) } }
        if (!prefs.getBoolean("hasBraking", false)) {
            // Einmalig beim Update auf 1.2 ergänzen
            splits = (splits + Split(100, 0)).distinct()
            prefs.edit().putBoolean("hasBraking", true).putString("splits", splits.joinToString(",") { it.key }).apply()
        }
        prefs.getString("main", null)?.let { main = Split.parse(it) }
        all = prefs.getString("list", null).orEmpty().lines().mapNotNull(::decode)
    }

    private lateinit var folder: File

    /** Rohdaten als CSV, null bei Läufen vor 1.2. */
    fun rawFile(run: SavedRun): File? = File(folder, "${run.id}.csv").takeIf { it.exists() }

    private fun writeRaw(run: SavedRun, recording: Recording) {
        try {
            folder.mkdirs()
            File(folder, "${run.id}.csv").writeText(CsvExport.raw(run, recording))
        } catch (e: IOException) {
            // Der Lauf selbst ist gespeichert, nur der Export fehlt dann.
        }
    }

    fun add(result: RunResult, recording: Recording): SavedRun {
        val run = SavedRun(System.currentTimeMillis(), result)
        writeRaw(run, recording)
        val list = listOf(run) + all
        list.drop(MAX).forEach { rawFile(it)?.delete() }
        store(list.take(MAX))
        return run
    }

    fun remove(run: SavedRun) {
        rawFile(run)?.delete()
        store(all.filter { it.time != run.time })
    }

    /** Der beste Lauf in einem Abschnitt. */
    fun bestRun(split: Split, runs: List<SavedRun> = all): SavedRun? =
        runs.filter { it.measure(split) != null }.minByOrNull { it.measure(split)!! }

    fun find(id: String): SavedRun? = all.find { it.id == id }

    fun publish(newPhase: Phase, newSpeed: Int?) {
        if (newPhase == phase && newSpeed == speed) return
        phase = newPhase
        speed = newSpeed
        notifyListeners()
    }

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    private fun store(runs: List<SavedRun>) {
        all = runs
        prefs.edit().putString("list", runs.joinToString("\n", transform = ::encode)).apply()
        notifyListeners()
    }

    private fun notifyListeners() = listeners.toList().forEach { it() }

    // Eine Zeile pro Lauf: Zeit | Spitze | Abschnitte | Kurve | Rollout
    internal fun encode(run: SavedRun): String {
        val timings = run.result.timings.entries.joinToString(",") { (split, timing) ->
            "${split.key}:${timing.seconds}:${timing.sigma}:${timing.meters}"
        }
        val curve = run.result.curve.joinToString(",") { ((it * 10).toInt() / 10f).toString() }
        return "${run.time}|${run.result.topSpeed}|$timings|$curve|${run.result.rollout}"
    }

    internal fun decode(line: String): SavedRun? = try {
        val fields = line.split("|")
        val (time, top, timings, curve) = fields
        SavedRun(
            time.toLong(),
            RunResult(
                timings.split(",").associate {
                    // Vor 1.2 fehlte der vierte Wert
                    val parts = it.split(":")
                    Split.parse(parts[0]) to Timing(
                        parts[1].toDouble(), parts[2].toDouble(), parts.getOrNull(3)?.toDouble() ?: Double.NaN
                    )
                },
                curve.split(",").map { it.toFloat() },
                top.toDouble(),
                // Vor 1.6 fehlte der fünfte Wert
                fields.getOrNull(4)?.toDouble() ?: Double.NaN
            )
        )
    } catch (e: RuntimeException) {
        null
    }
}
