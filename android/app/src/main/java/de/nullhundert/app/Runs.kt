package de.nullhundert.app

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Umstände eines Laufs. car ist eine Kopie, falls das Auto später umgebaut oder gelöscht wird. */
data class RunInfo(
    val car: Car? = null,
    /** Seit wann der Gast fährt, 0 = Läufe ohne Profil. */
    val guest: Long = 0,
    val road: Road? = null,
    val load: Load? = null,
    val weather: Weather? = null,
    val demo: Boolean = false,
    val heights: List<HeightPoint> = emptyList(),
    val track: List<TrackPoint> = emptyList(),
    /** Externes GPS, null = Handy */
    val gps: GpsKind? = null,
    val obd: Map<ObdValue, List<ObdPoint>> = emptyMap(),
    /** Höchste Querkraft in g, 0 bei Läufen von vor 1.11 */
    val side: Double = 0.0,
    /** Die RaceBox hat auch die Beschleunigung gemessen. */
    val boxed: Boolean = false,
    /** Drehmoment schon ohne die Reibung im Motor */
    val net: Boolean = false,
    /** Höchste Querkraft in der Links- und Rechtskurve in g, 0 bei Läufen von vor 1.27 */
    val left: Double = 0.0,
    val right: Double = 0.0,
    /** Karte der G-Kräfte vom Sensor, leer bei Läufen von vor 1.27 */
    val forces: List<GPoint> = emptyList(),
    /** Name als Favorit, leer ohne Namen, null = kein Favorit */
    val favorite: String? = null,
    /** Gemessene Abtastrate des GPS in Hz, null bei Läufen von vor 1.28.4 */
    val gpsRate: Double? = null,
    /** Eigene Bezeichnung. Bis 1.28.3 gab es sie nur bei Favoriten, siehe given */
    val name: String? = null,
    /** Satelliten beim Ergebnis */
    val sats: Int? = null,
) {
    /** Eigene Bezeichnung, null ohne */
    val given get() = (name ?: favorite)?.ifEmpty { null }

    /** Höchste Fahrzeugdaten des Laufs. */
    val obdPeaks get() = obd.mapValues { (_, points) -> points.maxOf { it.value } }
    val obdLows get() = obd.filterKeys { it in ObdValue.LOW }.mapValues { (_, points) -> points.minOf { it.value } }

    fun obdJson(): JSONObject? = if (obd.isEmpty()) null else JSONObject().also {
        for ((key, points) in obd) it.put(key.key, jsonRows(points.map { p -> listOf(p.t, p.value) }))
    }

    fun toJson(): JSONObject = JSONObject().put("car", car?.toJson()).put("guest", guest).put("demo", demo)
        .put("load", load?.toJson()).put("weather", weather?.toJson())
        .put("road", road?.run {
            JSONObject().put("grade", grade).put("gradeSigma", gradeSigma).put("pressure", pressure).put("altitude", altitude)
                .put("course", course).put("lat", place?.lat).put("lon", place?.lon)
                .put("accuracy", accuracy).put("gap", gap)
        })
        .put("heights", jsonRows(heights.map { listOf(it.t, it.height) }))
        .put("track", jsonRows(track.map { listOf(it.t, it.lat, it.lon) })).put("gps", gps?.key).put("obd", obdJson()).put("side", side).put("boxed", boxed).put("net", net)
        .put("left", left).put("right", right).put("forces", jsonRows(forces.map { listOf(rounded(it.right, 3), rounded(it.forward, 3)) })).put("fav", favorite).put("gpsRate", gpsRate).put("name", name).put("sats", sats)

    companion object {
        fun parse(o: JSONObject) = RunInfo(
            o.optJSONObject("car")?.let(Car::parse), o.optLong("guest"),
            o.optJSONObject("road")?.run {
                val lat = number("lat")
                val lon = number("lon")
                Road(
                    number("grade"), getDouble("gradeSigma"), number("pressure"), number("altitude"), number("course"),
                    if (lat != null && lon != null) Place(lat, lon) else null, number("accuracy"), number("gap") ?: 0.0
                )
            },
            o.optJSONObject("load")?.let(Load::parse), o.optJSONObject("weather")?.let(Weather::parse),
            o.optBoolean("demo"),
            o.optJSONArray("heights")?.rows().orEmpty().map { HeightPoint(it.getDouble(0), it.getDouble(1)) },
            o.optJSONArray("track")?.rows().orEmpty().map { TrackPoint(it.getDouble(0), it.getDouble(1), it.getDouble(2)) },
            GpsKind.byKey(o.text("gps")),
            o.optJSONObject("obd")?.let { obd ->
                ObdValue.entries.filter { obd.has(it.key) }.associateWith { key -> obd.getJSONArray(key.key).rows().map { ObdPoint(it.getDouble(0), it.getDouble(1)) } }
            }.orEmpty(),
            o.number("side") ?: 0.0, o.optBoolean("boxed"), o.optBoolean("net"),
            o.number("left") ?: 0.0, o.number("right") ?: 0.0, o.optJSONArray("forces")?.rows().orEmpty().map { GPoint(it.getDouble(0), it.getDouble(1)) },
            if (o.has("fav")) o.getString("fav") else null, o.number("gpsRate"), o.text("name"), o.number("sats")?.toInt()
        )
    }
}

/** Höchste Werte über mehrere Läufe: Tempo in km/h, Beschleunigung und Verzögerung in g. */
class Peaks(runs: List<SavedRun>) {
    val speed = runs.maxOfOrNull { it.result.topSpeed } ?: 0.0
    var gas = 0.0
        private set
    var brake = 0.0
        private set

    init {
        for (run in runs) {
            val curve = run.result.curve
            // Über 0,6 s gemittelt, damit einzelne Ausreißer nicht zählen
            for (i in 6 until curve.size) {
                val g = (curve[i] - curve[i - 6]) / 3.6 / 0.6 / 9.81
                gas = max(gas, g)
                brake = max(brake, -g)
            }
        }
    }
}

enum class Problem { GAP, ACCURACY, SLOPE }

class SavedRun(val time: Long, val result: RunResult, val info: RunInfo = RunInfo(), private val asked: Split? = null) {

    val id get() = "run_$time"

    /** Berichtigte Serienwerte gelten auch für alte Läufe, der Umbau bleibt der von damals. */
    val car: Car?
        get() = Runs.latest(info.car)

    /** Zu wem der Lauf gehört. Jeder Gast zählt für sich, ab dem Moment, in dem „Gast“ gewählt wurde. */
    val owner: String get() = ownerOf(info.car, info.guest)

    /** Der gefragte Abschnitt, wenn der Lauf ihn enthält, sonst 0–100, sonst der größte gemessene. */
    val headline: Split
        get() = focus.let { wanted ->
            wanted.takeIf { timing(it) != null }
                ?: Split(0, 100).takeIf { it in result.timings }
                ?: result.timings.keys.maxByOrNull { abs(it.to - it.from) }
                ?: wanted
        }

    private val focus get() = asked ?: Runs.main

    /** Karte der G-Kräfte, bei älteren Läufen geschätzt aus dem GPS. Leer ohne Strecke. */
    val forces: List<GPoint> by lazy {
        info.forces.ifEmpty { GMap.of(info.track, info.track.map { result.curve[(it.t * 10).roundToInt().coerceIn(0, result.curve.size - 1)].toDouble() }) }
    }

    /** Höchste Querbeschleunigung nach links und rechts. Vor 1.27 fehlt die Richtung, dann kommt sie aus dem GPS, der höhere Wert bleibt der gemessene. */
    val sides: Pair<Double, Double> by lazy {
        if (info.left > 0 || info.right > 0 || info.side <= 0 || forces.isEmpty()) info.left to info.right else {
            val left = forces.maxOf { -it.right }.coerceIn(0.0, info.side)
            val right = forces.maxOf { it.right }.coerceIn(0.0, info.side)
            if (left > right) info.side to right else left to info.side
        }
    }

    /** Stern eines Favoriten und eigene Bezeichnung für Auswahllisten, sonst leer */
    val starred get() = (if (info.favorite != null) "★ " else "") + info.given?.let { "$it: " }.orEmpty()

    /** Derselbe Lauf, aber mit diesem Abschnitt als Hauptzahl. Ohne Angabe zählt das Ziel von „Messen“. */
    fun about(split: Split) = SavedRun(time, result, info, split)

    fun has(split: Split) = timing(split) != null

    /** Gefahrener Tempobereich, etwa „0–127“. */
    val reach: String
        get() {
            val curve = result.curve
            val top = curve.max()
            val low = if (brakes) curve.min() else curve.subList(0, curve.indexOf(top) + 1).min()
            return listOf(low, top).map { Units.shown(it.toDouble()) }.let { if (brakes) it.reversed() else it }.joinToString("-")
        }

    /** Ob der Lauf in irgendeinem Abschnitt der beste ist. */
    val isBestAnywhere: Boolean get() = Runs.splits.any { has(it) && about(it).isBest }

    /** Zahl dieses Abschnitts: Sekunden, beim Bremsen Meter. */
    val headlineValue: String
        get() = timing(headline)?.let { value(headline, it) }.orEmpty()

    val headlineUnit: String get() = if (headline.brakes) "m" else "s"

    /** Der zweite wichtige Wert mit Einheit: der Weg zu einer Zeit, das erreichte Tempo zu einer Strecke, die Dauer zu einem Bremsweg. */
    val headlineSide: Pair<String, String>?
        get() {
            val split = headline
            val timing = timing(split) ?: return null
            if (split.isWay) return Units.fine(timing.kmh) to Units.name
            if (split.brakes) return seconds(timing.seconds) to "s"
            return way(split)?.let { Garage.decimal(it, if (it < 100) 1 else 0) to "m" }
        }

    val headlineText: String get() = "${headline.label} in $headlineValue $headlineUnit"

    val brakes get() = result.timings.keys.any { it.brakes }

    /** Unterschied zum besten anderen Lauf im selben Abschnitt. Negativ heißt besser, null heißt kein Vergleich. */
    fun gap(): Double? {
        val own = timing(headline) ?: return null
        val best = best()?.timing(headline) ?: return null
        return measure(headline, own) - measure(headline, best)
    }

    /** Der beste andere Lauf mit demselben Auto im selben Abschnitt. */
    fun best(): SavedRun? = Runs.bestRun(headline, Runs.all.filter { it.time != time && it.info.demo == info.demo && it.owner == owner })

    val isBest: Boolean get() = valid && (gap() ?: -1.0) < 0

    /** Läufe von vor Version 1.8 haben keine Angaben dazu und gelten. */
    val valid: Boolean get() = problem == null

    /** Ob die Angaben für eine Wertung da sind. */
    val rated: Boolean get() = info.road?.accuracy != null

    /**
     * Warum der Lauf nicht als Bestwert zählt. Beim Beschleunigen hilft Gefälle, beim Bremsen Steigung.
     * Es zählt nur, was auch mit der Messunsicherheit über der Grenze liegt.
     */
    val problem: Problem?
        get() {
            val road = info.road ?: return null
            val accuracy = road.accuracy ?: return null
            val help = road.grade?.let { if (brakes) it else -it }
            return when {
                road.gap > MAX_GAP -> Problem.GAP
                accuracy > gpsLimits(info.gps).second -> Problem.ACCURACY
                help != null && help - road.gradeSigma > MAX_SLOPE -> Problem.SLOPE
                else -> null
            }
        }

    /** Kleinster Wert ist der beste, null ohne diesen Abschnitt. */
    fun measure(split: Split): Double? = timing(split)?.let { measure(split, it) }

    /** Wert mit Einheit, etwa „4,47 s“ oder „38,2 m“. */
    fun text(split: Split): String =
        timing(split)?.let { "${value(split, it)} ${if (split.brakes) "m" else "s"}" }.orEmpty()

    private fun measure(split: Split, timing: Timing) = if (split.brakes) timing.meters else timing.seconds

    /** Stelle in der Kurve, an der der Abschnitt beginnt. */
    fun startIndex(): Float = crossingOf(headline)

    /** Anfang und Ende dieses Abschnitts in der Kurve. Der Stillstand selbst bekommt keine Marke. */
    fun headlineMarks(): List<Float> =
        if (headline.isWay) listOf(span().second) else listOf(headline.from, headline.to).filter { it > 0 }.mapNotNull { crossing(it) }

    /** Strecke für einen Abschnitt in m, null, wenn der Lauf ihn nicht enthält. */
    fun way(split: Split): Double? {
        val timing = timing(split) ?: return null
        if (split.isWay) return split.meters
        if (split.brakes) return timing.meters.takeIf { !it.isNaN() }
        val a = (if (split.from == 0.0) 0f else crossing(split.from) ?: return null).toDouble()
        val b = (crossing(split.to) ?: return null).toDouble()
        val curve = result.curve
        fun speedAt(i: Int, x: Double) = curve[i] + ((curve.getOrNull(i + 1) ?: curve[i]) - curve[i]) * (x - i)
        // Trapeze über die Kurve, mit angebrochenen Schritten am Rand
        return (a.toInt() until ceil(b).toInt()).sumOf { i ->
            val from = max(a, i.toDouble())
            val to = min(b, i + 1.0)
            (speedAt(i, from) + speedAt(i, to)) / 7.2 * (to - from) * 0.1
        }
    }

    fun crossingOf(split: Split): Float = if (split.from == 0.0) 0f else crossing(split.from) ?: 0f

    /** Anfang und Ende dieses Abschnitts als Stellen in der Kurve. */
    fun span(): Pair<Float, Float> {
        val curve = result.curve
        if (headline.isWay) return 0f to ((after(headline.meters)?.seconds ?: 0.0) / 0.1).toFloat()
        val stop = if (headline.brakes && headline.to == 0.0) curve.indexOfFirst { it < 1f }.takeIf { it >= 0 }?.toFloat() else crossing(headline.to)
        return startIndex() to (stop ?: (curve.size - 1f))
    }

    /** Zeiten und Wege in 10er-Schritten ab 0 als (Name, Sekunden, Meter), leer bei Läufen aus der Fahrt. Ohne 1-ft-Rollout. */
    fun steps(): List<Triple<String, Double, Double>> {
        if (brakes || result.curve[0] >= 3) return emptyList()
        return generateSequence(10) { it + 10 }.map { Split(0.0, Units.fromUnit(it.toDouble())) }.takeWhile { it.to <= result.topSpeed }
            .mapNotNull { split -> plain(split)?.let { Triple(split.label, it.seconds, way(split) ?: return@let null) } }.toList()
    }

    private fun plain(split: Split) =
        if (split.isWay) after(split.meters)?.let { Timing(it.seconds, Double.NaN, split.meters, it.kmh) } else result.timings[split] ?: fromCurve(split)

    /** Zeiten aller aktuellen Abschnitte, die dieser Lauf enthält. */
    fun timings(): Map<Split, Timing> {
        val current = Runs.splits.mapNotNull { split -> timing(split)?.let { split to it } }.toMap()
        return current.ifEmpty { result.timings.keys.associateWith { timing(it)!! } }
    }

    private fun timing(split: Split): Timing? {
        val timing = plain(split) ?: return null
        return if (Runs.usesRollout(split)) Timing(timing.seconds - rollout, timing.sigma, timing.meters, timing.kmh) else timing
    }

    /** Sekunden für den ersten Fuß. Läufe vor Version 1.6 haben den Wert nicht, dort hilft die Kurve. */
    val rollout: Double by lazy {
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

    /** Stelle in der Kurve, an der das Tempo erreicht wird. */
    fun crossing(kmh: Double): Float? {
        val curve = result.curve
        val i = (1 until curve.size).find {
            if (brakes) curve[it] < kmh && curve[it - 1] >= kmh else curve[it] >= kmh && curve[it - 1] < kmh
        } ?: return null
        return (i - 1 + (kmh - curve[i - 1]) / (curve[i] - curve[i - 1])).toFloat()
    }

    /** Zeit und Tempo nach einer Strecke aus dem Stand, ohne 1-ft-Rollout. */
    fun after(meters: Double): DistanceTime? = if (brakes) null else Motor.distanceTime(result.curve, meters)

    /** Viertelmeile aus dem Stand, null, wenn der Lauf kürzer ist. */
    fun quarter(): DistanceTime? = after(Motor.QUARTER_MILE)
        ?.let { if (Runs.rollout) DistanceTime(it.seconds - rollout, it.kmh) else it }

    /** Zeit und Tempo an den üblichen Marken eines Dragstrips und an eigenen Strecken. Nur, was der Lauf erreicht. Ohne 1-ft-Rollout. */
    /** Der Schritt am Ende des gewählten Abschnitts, etwa 0-100, sonst der letzte. */
    fun topStep(list: List<Triple<String, Double, Double>>): Triple<String, Double, Double> {
        val label = Split(0.0, headline.to).label
        return list.find { it.first == label && !headline.isWay } ?: list.last()
    }

    /** Die gewählte Strecke aus marks, sonst die längste */
    fun topMark(marks: List<Pair<String, DistanceTime>>) =
        (if (headline.isWay) after(headline.meters)?.let { own -> marks.find { abs(it.second.seconds - own.seconds) < 0.005 } } else null) ?: marks.last()

    fun marks(): List<Pair<String, DistanceTime>> {
        val own = Runs.splits.filter { it.isWay }.map { it to it.label }
        val usual = listOf(60, 330, 660, 1000, 1320).map { feet -> Split.way(feet * RunAnalyzer.ONE_FOOT).let { it to if (feet == 660 || feet == 1320) it.label else "$feet ft" } }
        val all = (own + usual).sortedBy { it.first.meters }
        return all.filterIndexed { i, (it) -> i == 0 || it.meters - all[i - 1].first.meters > 0.5 }.mapNotNull { (split, name) ->
            after(split.meters)?.let { (if (name.endsWith(" m")) name else "$name (${split.meters.roundToInt()} m)") to it }
        }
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
        const val MAX_SLOPE = 0.01

        /** Abweichung des GPS in m, je nach Quelle: bis zum ersten Wert ist sie gut, bis zum zweiten wird noch gewertet. Handys erreichen unter freiem Himmel etwa 5 m, externe Geräte etwa 1 m. */
        fun gpsLimits(source: GpsKind?) = if (source != null && source != GpsKind.OBD) 3 to 8 else 10 to 15
        const val MAX_GAP = 2.5 // s ohne GPS

        fun ownerOf(car: Car?, guest: Long) = car?.id ?: "guest$guest"

        fun seconds(value: Double): String = String.format(Language.locale, "%.2f", value)
    }
}

/** Zustand für Handy-Oberfläche und Auto. Wird nur vom Main-Thread benutzt. */
object Runs {

    const val SHOW_RESULT = 20_000L // ms, so lange steht ein Ergebnis groß da
    private const val MAX = 50
    private const val MAX_DEMOS = 10
    private const val LOAD_FRESH = 3 * 3_600_000L // so lange gilt die letzte Beladung für neue Läufe
    private lateinit var prefs: SharedPreferences
    private val listeners = mutableSetOf<() -> Unit>()

    var all: List<SavedRun> = emptyList()
        private set

    var phase = Phase.OFF
        private set

    /** Aktuelle GPS-Geschwindigkeit in km/h, null ohne Messung. */
    var speed: Int? = null
        private set

    /** Uhr für das Ziel, für die Zeit neben dem Tempo. */
    val watch = Stopwatch()

    /** Strecke im Messbereich. Nach dem Ziel gilt die genaue aus dem fertigen Lauf. */
    val covered: Double?
        get() {
            val way = watch.meters ?: return null
            val run = finished?.takeIf { !watch.active && it.headline == main } ?: return way
            return if (main.isWay) main.meters else run.way(main) ?: way
        }

    /** Steigung und geschätzte Leistung während der Fahrt */
    val hill = Hill()
    val effort = Effort()

    /** Bei jedem fünften Wert des Sensors. Die Demo fährt ohne Fahrzeug mit einem üblichen Gewicht. */
    fun watchEffort(live: LiveTracker) {
        val own = car?.takeIf { it.current.kg != null || !demo } ?: if (demo) Car("demo", fuel = "B", stock = Specs(kg = 1640.0)) else null
        effort.update(live.time, live.current(), own, freshLoad, log.fresh(ObdValue.RPM, live.time))
    }

    /** Die Uhr läuft, auch bei Zeiten aus der Fahrt. Die Messung selbst erkennt solche Läufe erst danach. */
    var timing = false
        set(value) {
            if (value == field) return
            field = value
            notifyListeners()
        }

    /** Zustand für die Anzeigen. */
    val shownPhase: Phase get() = if (timing) Phase.RUNNING else phase

    private var finishedTime = 0L

    /** Lauf, der gerade fertig wurde und groß in der Hauptkarte steht. */
    val finished: SavedRun? get() = if (finishedTime == 0L) null else all.find { it.time == finishedTime }

    fun clearFinished() {
        if (finishedTime == 0L) return
        finishedTime = 0L
        notifyListeners()
    }

    /** Anzeige auf jeder Seite, solange gemessen wird. */
    var signal: Signal
        get() = Signal.entries.find { it.name == prefs.getString("signal", null) } ?: Signal.GLOW
        set(value) = prefs.edit().putString("signal", value.name).apply()

    /** Die Auswahl unter den Diagrammen ist eingeklappt. */
    var chartsClosed: Boolean
        get() = prefs.getBoolean("chartsClosed", false)
        set(value) = prefs.edit().putBoolean("chartsClosed", value).apply()

    /** Gemerkter Startpunkt für die nächste Messung. */
    var spot: StartPoint?
        get() = prefs.getString("spot", null)?.let { StartPoint.parse(JSONObject(it)) }
        set(value) {
            prefs.edit().putString("spot", value?.toJson()?.toString()).apply()
            near = null
            notifyListeners()
        }

    /** Wo das Auto vom Startpunkt aus gerade ist, nur beim Messen. */
    var near: Approach? = null
        set(value) {
            val old = field
            field = value
            // Eine neue Anzeige braucht es nur, wenn sich der Text ändert
            if (old?.state != value?.state || (value != null && old != null && Spots.distance(old.meters) != Spots.distance(value.meters))) notifyListeners()
        }

    /** Lernt die Fahrtrichtung neu, solange kein Lauf gemessen wird. */
    var relearn: (() -> Unit)? = null

    /** Fahrwerte, die nach der Fahrt zu sehen sind. Bis 1.17 gab es nur eine Auswahl für beides. */
    var seenForces: List<Force>
        get() = merged(forcesOf("seenForces") ?: forcesOf("forces") ?: Force.SEEN)
        set(value) {
            prefs.edit().putString("seenForcesOrder", value.joinToString(",") { it.name }).apply()
            notifyListeners()
        }

    /** Gezeigte Fahrwerte beim Messen. */
    var forces: List<Force>
        get() = prefs.getString("liveForces", null)?.split(",")?.mapNotNull { name -> Force.LIVE.find { it.name == name } }
            ?: forcesOf("forces")?.takeIf { old -> merged(old).size < Force.SEEN.size }?.let { merged(it) + Force.WAY + Force.SLOPE } ?: Force.USUAL
        set(value) {
            prefs.edit().putString("liveForces", value.joinToString(",") { it.name }).apply()
            notifyListeners()
        }

    /** Seit dem 2.1.2027 teilen sich Beschleunigung und Verzögerung eine Kachel. Strecke und Steigung kamen dazu, quer ist ab Werk aus. Wer alles gewählt hatte, also nichts geändert, bekommt die neue Auswahl. */
    private fun merged(list: List<Force>) = list.map { if (it == Force.BRAKE) Force.GAS else it }.distinct().filter { it in Force.SEEN }

    /** Auf „Messen“ bestimmt das Ziel, welche Fahrwerte zu sehen sind, siehe liveChoice. */
    var smart: Boolean
        get() = prefs.getBoolean("smart", false)
        set(value) {
            prefs.edit().putBoolean("smart", value).apply()
            notifyListeners()
        }

    /** Auswahl in ihrer Reihenfolge. Bis 1.28.3 stand sie ohne Reihenfolge da. null = nie gewählt */
    private fun forcesOf(key: String) = prefs.getString(key + "Order", null)?.split(",")?.mapNotNull { name -> Force.entries.find { it.name == name } }
        ?: prefs.getStringSet(key, null)?.let { names -> Force.entries.filter { it.name in names } }

    /** Ausgeblendete Kacheln. */
    var hidden: Set<Tile>
        get() {
            val names = prefs.getStringSet("tiles", null) ?: prefs.getStringSet("hidden", null).orEmpty()
            val both = if (Tile.SOURCES.name in names && !prefs.getBoolean("statusSplit", false)) names + Tile.SOURCES_LIVE.name else names // bis 1.21 eine Kachel für beide Seiten
            return Tile.entries.filter { it.name in both }.toSet()
        }
        set(value) {
            prefs.edit().putStringSet("tiles", value.map { it.name }.toSet()).putBoolean("statusSplit", true).apply()
            notifyListeners()
        }

    private const val OLD_TILES = "MAIN,SOURCES,LIVE,LAST,BEST,DIAL,SOURCES_LIVE,VALUES,CIRCLE" // bis 1.28 ab Werk

    /** Alle Kacheln in der gewählten Reihenfolge. */
    var tiles: List<Tile>
        get() = (prefs.getString("tileOrder", null)?.takeIf { it != OLD_TILES }?.split(',')?.mapNotNull { name -> Tile.entries.find { it.name == name } }.orEmpty() + Tile.entries).distinct()
        set(value) {
            prefs.edit().putString("tileOrder", value.joinToString(",") { it.name }).apply()
            notifyListeners()
        }

    /** Status zeigt nacheinander Quelle, Abweichung und Satelliten */
    var statusTurns: Boolean
        get() = prefs.getBoolean("statusTurns", true)
        set(value) {
            prefs.edit().putBoolean("statusTurns", value).apply()
            notifyListeners()
        }

    var statusLook: StatusLook
        get() = StatusLook.entries.find { it.name == prefs.getString("statusLook", null) } ?: StatusLook.ONE
        set(value) {
            prefs.edit().putString("statusLook", value.name).apply()
            notifyListeners()
        }

    /** Hell, dunkel oder wie das Handy, siehe Design. */
    var design: Design
        get() = Design.of(prefs)
        set(value) = prefs.edit().putString("design", value.name).apply()

    /** GPS-Genauigkeit in ganzen Metern, null ohne frisches GPS. */
    var accuracy: Int? = null
        set(value) {
            if (value == field) return
            field = value
            notifyListeners()
        }

    /** Die RaceBox misst gerade auch die Beschleunigung. */
    var boxed = false

    /** Dann muss sie still liegen und nicht das Handy. Ohne Messung zählt, was verbunden ist. */
    fun onBox(measuring: Boolean) = if (measuring) boxed else gps?.let { Radio.status(it).force } == true

    /** Externes GPS, das gerade misst, null = Handy. */
    var gpsSource: GpsKind? = null
        set(value) {
            if (value == field) return
            field = value
            notifyListeners()
        }

    /** So zählt ein Lauf nicht. */
    val poorGps: Boolean get() = (accuracy ?: 0) > SavedRun.gpsLimits(gpsSource).second

    /** Laufende Messung für die Live-Anzeige, null ohne Messung. */
    var live: LiveTracker? = null

    /** Im Auto Geschwindigkeit und die gewählten Werte zeigen. */
    var carLive: Boolean
        get() = prefs.getBoolean("carSpeed", true)
        set(value) = prefs.edit().putBoolean("carSpeed", value).apply()

    /** Was im Auto unter der großen Zahl steht */
    var carValues: List<CarValue>
        get() = prefs.getString("carValues", null)?.split(",")?.mapNotNull { name -> CarValue.entries.find { it.name == name } } ?: CarValue.USUAL
        set(value) {
            prefs.edit().putString("carValues", value.joinToString(",") { it.name }).apply()
            notifyListeners()
        }

    /** Aktuelle Fahrzeugdaten für die Anzeige im Auto */
    fun carObdNow() = if (log.active) log.view(carValues.mapNotNull { it.obd }, live?.time ?: 0.0, null).now else emptyMap()

    // --- Geräte und Fahrzeugdaten ---

    private var ownGps: Device? = null
    private var ownObd: Device? = null

    /** Gemerktes GPS-Gerät und gemerkter OBD-Adapter. Ohne Pro ruhen sie. */
    val gps: Device? get() = ownGps.takeIf { Pro.on }
    val obd: Device? get() = ownObd.takeIf { Pro.on }

    /** Laufende Fahrzeugdaten. */
    val log = ObdLog()

    /** Angehakte Fahrzeugdaten beim Messen: Sie werden abgefragt und stehen als Kacheln da. */
    var measured: List<ObdValue>
        get() = (prefs.getString("measured", null) ?: prefs.getString("obdValues", null))?.split(",")?.mapNotNull(ObdValue::of) ?: ObdValue.DEFAULTS
        set(value) {
            prefs.edit().putString("measured", value.joinToString(",") { it.key }).apply()
            notifyListeners()
        }

    /** Beim Messen auch die übrigen Werte für die Analyse mitschreiben. */
    var recordAll: Boolean
        get() = prefs.getBoolean("recordAll", true)
        set(value) {
            prefs.edit().putBoolean("recordAll", value).apply()
            notifyListeners()
        }

    /** Dauer in ms und Größe einer Abfrage, zuletzt am Adapter gemessen, null ohne */
    var obdLap: Pair<Double, Int>?
        get() = prefs.getFloat("obdLap", 0f).takeIf { it > 0 }?.let { it.toDouble() to prefs.getInt("obdBatch", 1) }
        set(value) = prefs.edit().putFloat("obdLap", value?.first?.toFloat() ?: 0f).putInt("obdBatch", value?.second ?: 1).apply()

    /** Fahrzeugdaten, die nach der Fahrt zu sehen sind, in der Reihenfolge der Auswahl. */
    var obdValues: List<ObdValue>
        get() = prefs.getString("obdValues", null)?.split(",")?.mapNotNull(ObdValue::of) ?: ObdValue.SEEN
        set(value) {
            // Hier stand bis 1.17 auch die Auswahl für das Messen
            if (!prefs.contains("measured")) measured = measured
            prefs.edit().putString("obdValues", value.joinToString(",") { it.key }).apply()
            notifyListeners()
        }

    /** Was gerade zu sehen ist. Die Demo zeigt die Werte auch ohne Adapter. */
    fun shownValues(isDemo: Boolean = demo): List<ObdValue> {
        if (isDemo) return measured
        val known = ObdValue.fitting(obd ?: return emptyList(), car)
        return measured.filter { it in known }
    }

    /** Kacheln gibt es nur, solange der Adapter wirklich Werte liefert. */
    fun obdView() = log.view(if (log.active) shownValues() else emptyList(), (live?.time ?: viewer?.time) ?: 0.0, CarData.taughtNow)

    /** Misst nur für die Seite „Live“, ohne Messung. */
    var viewer: LiveTracker? = null

    /** Wer zuletzt mit dem Sensor im Handy gelernt hat, wo vorn ist. */
    var lastTracker: LiveTracker? = null

    /** Tempo vom OBD-Adapter statt vom Handy-GPS. */
    var obdSpeed: Boolean
        get() = Pro.on && prefs.getBoolean("obdSpeed", false)
        set(value) = prefs.edit().putBoolean("obdSpeed", value).apply()

    /** Vor 1.27 ließ sich die Reibung schon beim Aufzeichnen abziehen. Zählt nur noch für alte Höchstwerte. */
    val oldNet get() = prefs.getBoolean("netTorque", false) || obd?.net == true

    /** Leistungskurve samt der Reibung im Motor */
    var grossCurve: Boolean
        get() = prefs.getBoolean("grossCurve", false)
        set(value) {
            prefs.edit().putBoolean("grossCurve", value).apply()
            notifyListeners()
        }

    /** Schaltempfehlung beim Fahren und ihre Anzeige. Die Schaltpunkte stehen in CarData. */
    var shiftOn: Boolean
        get() = Pro.on && prefs.getBoolean("shiftOn", false)
        set(value) {
            prefs.edit().putBoolean("shiftOn", value).apply()
            notifyListeners()
        }
    var shiftTone: Boolean
        get() = prefs.getBoolean("shiftTone", true)
        set(value) {
            prefs.edit().putBoolean("shiftTone", value).apply()
            notifyListeners()
        }
    var shiftKind: ShiftKind
        get() = ShiftKind.entries.find { it.name == prefs.getString("shiftKind", null) } ?: ShiftKind.ARROW
        set(value) {
            prefs.edit().putString("shiftKind", value.name).apply()
            notifyListeners()
        }

    /** Gelerntes je Auto, siehe CarData. */
    var learned: String?
        get() = prefs.getString("learned", null)
        set(value) = prefs.edit().putString("learned", value).apply()

    /** Kalibrierung je Sensor: Lage im Stand und Richtung nach vorn, siehe LiveTracker. */
    private val axes = HashMap<Boolean, Pair<Vec, Vec>?>()

    fun savedAxes(box: Boolean): Pair<Vec, Vec>? = axes.getOrPut(box) {
        val v = prefs.getString(if (box) "axesBox" else "axesPhone", null)?.split(';')?.mapNotNull { it.toDoubleOrNull() }
        if (v?.size == 6) Vec(v[0], v[1], v[2]) to Vec(v[3], v[4], v[5]) else null
    }

    fun saveAxes(box: Boolean, value: Pair<Vec, Vec>?) {
        axes[box] = value
        val text = value?.let { (a, b) -> listOf(a.x, a.y, a.z, b.x, b.y, b.z).joinToString(";") }
        prefs.edit().putString(if (box) "axesBox" else "axesPhone", text).apply()
    }

    /** Gelernter Nachlauf des GPS in s je Quelle, siehe LiveTracker */
    private val lags = HashMap<GpsKind?, Double?>()

    fun savedLag(source: GpsKind?): Double? = lags.getOrPut(source) { prefs.getFloat("lag_${source?.key ?: "phone"}", -1f).takeIf { it >= 0 }?.toDouble() }

    fun saveLag(source: GpsKind?, value: Double) {
        lags[source] = value
        prefs.edit().putFloat("lag_${source?.key ?: "phone"}", value.toFloat()).apply()
    }

    /** Merkt sich ein Gerät, je Platz eines. */
    fun saveDevice(device: Device) {
        if (device.kind != null) ownGps = device else {
            if (device.address != ownObd?.address) obdLap = null
            ownObd = device
        }
        storeDevices()
    }

    fun removeDevice(device: Device) {
        if (device.address == ownGps?.address) ownGps = null
        if (device.address == ownObd?.address) ownObd = null
        storeDevices()
    }

    /** Ab jetzt stehen nur noch Werte zur Wahl, die das Auto kennt. */
    fun saveOffers(offers: List<ObdValue>, codes: List<String>?, net: Boolean) {
        val now = ownObd ?: return
        ownObd = now.copy(
            offers = offers, codes = codes, pending = emptyList(), permanent = emptyList(), codesAt = if (codes != null) System.currentTimeMillis() else null, net = net
        )
        storeDevices()
    }

    /** Merkt sich die ausgelesenen Fehler, nach dem Löschen auch, welche es waren. */
    fun saveCodes(codes: Codes, cleared: Cleared? = null) {
        val now = ownObd ?: return
        ownObd = now.copy(
            codes = codes.stored, pending = codes.pending, permanent = codes.permanent, codesAt = System.currentTimeMillis(), cleared = cleared ?: now.cleared
        )
        storeDevices()
    }

    private fun storeDevices() {
        prefs.edit().putString("gpsDevice", ownGps?.toJson()?.toString()).putString("obdDevice", ownObd?.toJson()?.toString()).apply()
        Radio.update()
    }

    fun devicesChanged() = notifyListeners()

    /** Pro wurde gekauft oder ist abgelaufen. */
    fun proChanged() {
        Radio.update()
        notifyListeners()
    }

    private val handler = Handler(Looper.getMainLooper())
    fun onMain(action: () -> Unit) = if (Looper.myLooper() == Looper.getMainLooper()) action() else {
        handler.post(action)
        Unit
    }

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
    var exactSpeed: Boolean
        get() = Units.exact
        set(value) {
            Units.exact = value
            prefs.edit().putBoolean("exactSpeed", value).apply()
            notifyListeners()
        }

    var mph: Boolean
        get() = Units.mph
        set(value) {
            Units.mph = value
            prefs.edit().putBoolean("mph", value).apply()
            notifyListeners()
        }

    /** Leistung zuerst in kW statt PS. */
    var kw: Boolean
        get() = Units.mainKw
        set(value) {
            Units.mainKw = value
            prefs.edit().putBoolean("kw", value).apply()
            notifyListeners()
        }

    /** Zeiten ab 0 beginnen erst nach dem ersten Fuß Weg. */
    var launch: Launch
        get() = Launch.entries.find { it.name == prefs.getString("launch", null) } ?: Launch.NORMAL
        set(value) {
            prefs.edit().putString("launch", value.name).apply()
            notifyListeners()
        }

    var rollout: Boolean
        get() = prefs.getBoolean("rollout", false)
        set(value) {
            prefs.edit().putBoolean("rollout", value).apply()
            notifyListeners()
        }

    fun usesRollout(split: Split) = rollout && split.from == 0.0 && !split.brakes

    var cars: List<Car> = emptyList()
        private set

    fun latest(then: Car?): Car? = then?.let { old -> cars.find { it.id == old.id }?.copy(mod = old.mod) ?: old }

    /** Das gewählte Auto, null = Gast. */
    var car: Car? = null
        private set

    /** Seit wann der aktuelle Gast fährt. */
    var guest = 0L
        private set

    /** Läufe des gewählten Profils. */
    val own: List<SavedRun> get() = SavedRun.ownerOf(car, guest).let { owner -> all.filter { it.owner == owner } }

    private var maxima: Map<String, Maxima> = emptyMap()
    private var lastFix: Fix? = null

    /** Höchstwerte des gewählten Profils. Solange es keine gibt, gelten die aus seinen Läufen. */
    val highest: Maxima
        get() = demoMaxima ?: maxima[SavedRun.ownerOf(car, guest)]?.split(car?.ccm ?: 0, oldNet) ?: Maxima.of(own.filter { !it.info.demo })

    /** Höchstwerte der laufenden Demo, die echten bleiben unberührt. null ohne Demo. */
    private var demoMaxima: Maxima? = null

    /** Gerade läuft eine Demo. */
    /** Zuletzt gewählte Demo: Fahrt, externes GPS (null = Sensor im Handy) und ob ein OBD-Adapter dabei ist */
    var demoKind: DemoKind
        get() = DemoKind.entries.find { it.name == prefs.getString("demoKind", null) } ?: DemoKind.LAUNCH
        set(value) = prefs.edit().putString("demoKind", value.name).apply()
    var demoGps: GpsKind?
        get() = GpsKind.entries.find { it.name == prefs.getString("demoGps", null) }
        set(value) = prefs.edit().putString("demoGps", value?.name).apply()
    var demoObd: Boolean
        get() = prefs.getBoolean("demoObd", true)
        set(value) = prefs.edit().putBoolean("demoObd", value).apply()

    var demo: Boolean
        get() = demoMaxima != null
        set(on) {
            demoMaxima = if (on) Maxima() else null
            lastFix = null
            notifyListeners()
        }

    /** Demos zählen nie gegen echte Läufe. Solange es nur Demos gibt, stehen deren Werte da. */
    fun counted(runs: List<SavedRun>) = runs.filter { !it.info.demo }.ifEmpty { runs }

    private val ownTrip = Trip()
    private val demoTrip = Trip()

    /** Strecke und Höhenprofil seit dem Zurücksetzen. Die Demo hat eine eigene. */
    val trip: Trip get() = if (demo) demoTrip else ownTrip

    /** Die Sensoren starten neu. Eine Demo fängt immer bei null an. */
    fun beginTrip() {
        hill.reset()
        effort.reset()
        if (demo) {
            demoTrip.reset()
            demoMap.reset()
        } else ownTrip.begin()
    }

    fun saveTrip() {
        prefs.edit().putString("trip", ownTrip.toJson()).apply()
        saveMap()
    }

    private val ownMap = GMap()
    private val demoMap = GMap()
    private var mapOwner: String? = null

    /** Karte der G-Kräfte des gewählten Profils, die Demo hat eine eigene. Beim Wechsel wird die alte gesichert. */
    val gMap: GMap
        get() {
            if (demo) return demoMap
            val owner = SavedRun.ownerOf(car, guest)
            if (owner != mapOwner) synchronized(ownMap) {
                saveMap()
                mapOwner = owner
                ownMap.read(savedMaps().optJSONArray(owner))
            }
            return ownMap
        }

    private fun savedMaps() = JSONObject(prefs.getString("gMaps", null) ?: "{}")

    /** Karten gelöschter Autos und früherer Gäste fallen weg. */
    private fun saveMap() {
        val owner = mapOwner ?: return
        val all = savedMaps().put(owner, ownMap.toJson())
        all.keys().asSequence().toList().filter { key -> key != owner && cars.none { it.id == key } }.forEach(all::remove)
        prefs.edit().putString("gMaps", all.toString()).apply()
    }

    fun watchMaxima(fix: Fix) {
        val before = lastFix
        lastFix = fix
        // Fahrzeugdaten kommen viel öfter, einmal pro GPS-Wert reicht zum Speichern
        saveHighest((if (before != null) highest.with(before, fix) else highest).withObd(log.max, log.min, log.gross))
        if (!demo && !fix.guess && fix.speed > 2.5 && System.currentTimeMillis() - drove > 30_000) drove = System.currentTimeMillis()
    }

    /** Wann das Auto zuletzt fuhr, für „Live“. 0 = schon zurückgesetzt */
    private var drove: Long
        get() = prefs.getLong("drove", 1)
        set(value) = prefs.edit().putLong("drove", value).apply()

    /** Nach einer Pause gehören die Werte auf „Live“ zur vorigen Fahrt und fallen weg. Fahrten und Bestwerte bleiben. */
    fun freshLive() {
        if (demo || drove == 0L || System.currentTimeMillis() - drove < PAUSE) return
        drove = 0
        resetHighest()
    }

    fun resetHighest() {
        log.resetPeaks()
        effort.resetPeak()
        trip.reset()
        gMap.reset()
        saveTrip()
        saveHighest(Maxima())
    }

    private fun saveHighest(value: Maxima) {
        if (demo) {
            if (value != demoMaxima) {
                demoMaxima = value
                notifyListeners()
            }
        } else if (value != highest) saveMaxima(maxima + (SavedRun.ownerOf(car, guest) to value))
    }

    private fun saveMaxima(all: Map<String, Maxima>) {
        maxima = all
        val json = JSONObject()
        for ((owner, value) in all) json.put(owner, value.toJson())
        prefs.edit().putString("maxima", json.toString()).apply()
        notifyListeners()
    }

    fun hasMaxima(owner: Car) = owner.id in maxima

    fun chooseCar(chosen: Car) = saveGarage(cars, chosen)

    /** Ein neuer Gast fängt ohne Bestwerte an. */
    fun chooseGuest() {
        if (car == null) return
        guest = System.currentTimeMillis()
        // Höchstwerte früherer Gäste zeigt keine Seite mehr
        saveMaxima(maxima.filterKeys { !it.startsWith("guest") })
        CarData.forget { it.startsWith("guest") }
        saveGarage(cars, null)
    }

    /** Ein neues Auto ist gleich ausgewählt. */
    fun saveCar(changed: Car) =
        if (cars.any { it.id == changed.id }) {
            saveGarage(cars.map { if (it.id == changed.id) changed else it }, if (car?.id == changed.id) changed else car)
        } else {
            saveGarage(cars + changed, changed)
        }

    fun removeCar(old: Car) = (cars.filter { it.id != old.id }).let { rest ->
        saveMaxima(maxima - old.id)
        CarData.forget { it == old.id }
        saveGarage(rest, if (car?.id == old.id) rest.firstOrNull() else car)
    }

    /** Löscht Fahrten, Aufzeichnungen, Best- und Höchstwerte eines Autos. Das Auto bleibt samt Gelerntem, etwa dem Gaspedal. */
    fun clearCar(owner: Car) {
        val (gone, kept) = all.partition { it.info.car?.id == owner.id }
        gone.forEach { rawFile(it)?.delete() }
        val (old, rest) = drives.partition { it.car?.id == owner.id }
        old.forEach { driveFile(it.time).delete() }
        store(kept)
        storeDrives(rest)
        saveMaxima(maxima - owner.id)
    }

    private fun saveGarage(list: List<Car>, chosen: Car?) {
        cars = list
        car = chosen
        prefs.edit().putString("cars", JSONArray(list.map { it.toJson() }).toString())
            .putString("car", chosen?.id).putLong("guest", guest).apply()
        notifyListeners()
    }

    /** Läufe ohne Auto, etwa von vor Version 1.7. */
    val loose: List<SavedRun> get() = all.filter { it.info.car == null && !it.info.demo }

    fun assign(runs: List<SavedRun>, to: Car) {
        val times = runs.map { it.time }
        store(all.map { if (it.time in times) SavedRun(it.time, it.result, it.info.copy(car = to)) else it })
    }

    fun update(time: Long, change: (RunInfo) -> RunInfo) {
        if (all.any { it.time == time }) store(all.map { if (it.time == time) SavedRun(time, it.result, change(it.info)) else it })
    }

    /** Zuletzt eingetragene Beladung. */
    var lastLoad: Load? = null
        private set

    /** Gilt auch für neue Läufe, wenn sie nicht zu alt ist. */
    val freshLoad: Load? get() = lastLoad.takeIf { System.currentTimeMillis() - prefs.getLong("loadTime", 0) < LOAD_FRESH }

    fun saveLoad(time: Long, load: Load) {
        lastLoad = load
        prefs.edit().putString("load", load.toJson().toString()).putLong("loadTime", System.currentTimeMillis()).apply()
        update(time) { it.copy(load = load) }
    }

    var ground: Ground
        get() = Ground.entries.find { it.name == prefs.getString("ground", null) } ?: Ground.PLAIN
        set(value) = prefs.edit().putString("ground", value.name).apply()

    /** Beim Rollen scheint der Inhalt hinter Titel und Knöpfen durch. */
    var clearTop: Boolean
        get() = prefs.getBoolean("clearTop", true)
        set(value) = prefs.edit().putBoolean("clearTop", value).apply()

    /** Mit Android Auto bleibt die App nach dem Verlassen startklar. */
    var stay: Boolean
        get() = Pro.on && prefs.getBoolean("stayReady", prefs.getInt("stay", 30) > 0) // früher Minuten
        set(value) = prefs.edit().putBoolean("stayReady", value).apply()

    /** Der Hintergrund färbt die ganze Seite statt nur den Kopf. */
    var groundWhole: Boolean
        get() = prefs.getBoolean("groundWhole", false)
        set(value) = prefs.edit().putBoolean("groundWhole", value).apply()

    var symbols: Boolean
        get() = prefs.getBoolean("symbols", true)
        set(value) = prefs.edit().putBoolean("symbols", value).apply()

    /** Farbe der Umschalter */
    var switcher: Switcher
        get() = Switcher.entries.find { it.name == prefs.getString("switcher", null) } ?: Switcher.BLUE
        set(value) = prefs.edit().putString("switcher", value.name).apply()

    /** Variante 2: Hintergrund und Kacheln getauscht */
    var swapped: Boolean
        get() = prefs.getBoolean("swapped", false)
        set(value) = prefs.edit().putBoolean("swapped", value).apply()

    /** Farben des Hintergrundbilds statt unseres Blaus. */
    var wallpaper: Boolean
        get() = prefs.getBoolean("wallpaper", false)
        set(value) = prefs.edit().putBoolean("wallpaper", value).apply { if (value) putBoolean("apple", false) }.apply()

    /** Farben der iPhone-App, schließt die Farben vom Hintergrundbild aus */
    var apple: Boolean
        get() = prefs.getBoolean("apple", false)
        set(value) = prefs.edit().putBoolean("apple", value).apply { if (value) putBoolean("wallpaper", false) }.apply()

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

    /** Eigene Auswahl für die Seite „Läufe“, null = Min–Max. */
    var range: Split? = null
        set(value) {
            field = value
            prefs.edit().putString("range", value?.key).apply()
            notifyListeners()
        }

    /** Worum es bei einem Lauf geht, der von der Seite „Läufe“ aus offen ist. */
    val rangeFocus: Split get() = range ?: Split(0, 100)

    fun addSplit(split: Split) = saveSplits(splits + split, split)

    fun chooseMain(split: Split) = saveSplits(splits, split)

    /** Der letzte Abschnitt bleibt immer erhalten. */
    fun removeSplit(split: Split) {
        val rest = splits - split
        if (rest.isEmpty()) return
        if (range == split) range = null
        saveSplits(rest, if (main == split) rest.find { it == Split(0, 100) } ?: rest.first() else main)
    }

    private fun saveSplits(list: List<Split>, newMain: Split) {
        splits = list.distinct().sortedBy { (if (it.brakes) 2_000_000.0 else if (it.isWay) 1_000_000 + it.meters else 0.0) + it.from * 1000 + it.to }
        main = newMain
        prefs.edit().putString("splits", splits.joinToString(",") { it.key }).putString("main", main.key).apply()
        notifyListeners()
    }

    /** Das erste Öffnen nach dem Laden der App, dann kommt das Tutorial von selbst. */
    var firstStart = false
        private set

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        Pro.init(context)
        Faces.init(context)
        folder = File(context.filesDir, "raw")
        prefs = context.applicationContext.getSharedPreferences("runs", Context.MODE_PRIVATE)
        firstStart = prefs.all.isEmpty()
        Units.mph = prefs.getBoolean("mph", false)
        Units.exact = prefs.getBoolean("exactSpeed", false)
        Units.mainKw = prefs.getBoolean("kw", false)
        prefs.getString("splits", null)?.let { saved -> splits = saved.split(",").map { Split.parse(it) } }
        if (!prefs.getBoolean("hasBraking", false)) {
            // Einmalig beim Update auf 1.2 ergänzen
            splits = (splits + Split(100, 0)).distinct()
            prefs.edit().putBoolean("hasBraking", true).putString("splits", splits.joinToString(",") { it.key }).apply()
        }
        if (!prefs.getBoolean("hasWays", false)) {
            // Seit 1.16 gibt es Strecken als Ziel. Wer vorher eigene Abschnitte hatte, bekommt sie einmal dazu.
            val bends = splits.filter { it.brakes }
            splits = (splits - bends.toSet() + Split.WAYS + bends).distinct()
            prefs.edit().putBoolean("hasWays", true).putString("splits", splits.joinToString(",") { it.key }).apply()
        }
        if (!prefs.getBoolean("carAllOn", false)) {
            // Einmalig beim Update auf 1.28.3: alles für Android Auto an
            prefs.edit().putBoolean("carAllOn", true).putBoolean("carSpeed", true).putBoolean("stayReady", true).putBoolean("stopOnDisconnect", true).apply()
            // Mit schnellen Adaptern zählte die App Gänge doppelt, darum lernt sie sie einmal neu
            prefs.edit().remove("learned").apply()
        }
        if (!prefs.getBoolean("ordered", false)) {
            // Seit 1.28.4 lassen sich die Messwerte ordnen, vorher galt die Reihenfolge ab Werk
            fun sorted(key: String) = prefs.getString(key, null)?.split(",")?.let { names -> ObdValue.entries.filter { it.key in names }.joinToString(",") { it.key } }
            prefs.edit().putBoolean("ordered", true).putString("measured", sorted("measured")).putString("obdValues", sorted("obdValues")).apply()
        }
        if (!prefs.getBoolean("has60", false)) {
            // Einmalig beim Update auf 1.28.2 ergänzen
            saveSplits(splits + Split(0, 200) + Split(60, 100), prefs.getString("main", null)?.let { Split.parse(it) } ?: main)
            prefs.edit().putBoolean("has60", true).apply()
        }
        prefs.getString("main", null)?.let { main = Split.parse(it) }
        range = prefs.getString("range", null)?.let { Split.parse(it) }
        try {
            val saved = JSONArray(prefs.getString("cars", null) ?: "[]")
            cars = List(saved.length()) { Car.parse(saved.getJSONObject(it)) }
            lastLoad = prefs.getString("load", null)?.let { Load.parse(JSONObject(it)) }
            prefs.getString("trip", null)?.let(ownTrip::read)
            val highs = JSONObject(prefs.getString("maxima", null) ?: "{}")
            maxima = highs.keys().asSequence().associateWith { Maxima.parse(highs.getJSONObject(it)) }
            ownGps = prefs.getString("gpsDevice", null)?.let { Device.parse(JSONObject(it)) }
            ownObd = prefs.getString("obdDevice", null)?.let { Device.parse(JSONObject(it)) }
        } catch (e: JSONException) {
            Log.w("Nullhundert", "Garage unlesbar", e)
        }
        car = prefs.getString("car", null)?.let { id -> cars.find { it.id == id } }
        guest = prefs.getLong("guest", 0)
        driveFolder = File(context.filesDir, "drives")
        try {
            val saved = JSONArray(prefs.getString("drives", null) ?: "[]")
            drives = List(saved.length()) { Exchange.drive(saved.getJSONObject(it)) }
        } catch (e: Exception) {
            Log.w("Nullhundert", "Fahrten unlesbar", e)
        }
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

    /** Satelliten des GPS, das gerade misst, null = unbekannt */
    fun satellitesNow(demo: Boolean, source: GpsKind?) = when {
        demo -> 17
        source != null && source != GpsKind.OBD -> gps?.let { Radio.status(it).satellites }
        else -> MotionSensors.used
    }?.takeIf { it > 0 }

    /** forces = Karte der G-Kräfte vom Sensor */
    fun add(result: RunResult, recording: Recording, forces: List<GPoint> = emptyList()): SavedRun {
        val now = System.currentTimeMillis()
        val count = result.curve.size
        val sides = recording.fixes.whole().zipWithNext().fold(Maxima()) { max, (a, b) -> max.with(a, b) }
        val info = RunInfo(
            car, guest, PowerEstimate.roadOf(recording, result.timings.keys.any { it.brakes }), freshLoad, demo = demo,
            heights = Track.heightsOf(recording, result.begin, count), track = Track.trackOf(recording, result.begin, count),
            gps = recording.fixes.lastOrNull()?.source, obd = log.during(result.begin, (count - 1) * 0.1),
            side = sides.side, boxed = boxed, net = (car?.ccm ?: 0) > 0 || (!demo && obd?.net == true), left = sides.left, right = sides.right, forces = forces,
            gpsRate = live?.current()?.status?.rate?.let { rounded(it, 1) }, sats = satellitesNow(demo, recording.fixes.lastOrNull()?.source)
        )
        val run = SavedRun(now, result, info)
        writeRaw(run, recording)
        saveHighest(highest.with(Maxima.of(listOf(run))))
        // Eine Bremsung direkt danach verdrängt die Zeit für das Ziel nicht
        val before = finished?.takeIf { now - it.time < SHOW_RESULT && it.headline == main }
        if (before == null || run.headline == main) finishedTime = now
        val list = listOf(run) + all
        // Demos verdrängen keine echten Läufe, Favoriten und benannte Fahrten bleiben immer
        val rest = list.filter { it.info.favorite == null && it.info.given == null }
        val kept = (list - rest.toSet() + rest.filter { !it.info.demo }.take(MAX) + rest.filter { it.info.demo }.take(MAX_DEMOS)).toSet()
        (list - kept.toSet()).forEach { rawFile(it)?.delete() }
        store(list.filter { it in kept })
        return run
    }

    private fun change(run: SavedRun, how: (RunInfo) -> RunInfo) = store(all.map { if (it.time == run.time) SavedRun(it.time, it.result, how(it.info)) else it })
    private fun change(drive: Drive, how: (Drive) -> Drive) = storeDrives(drives.map { if (it.time == drive.time) how(it) else it })

    // Der Stern trug bis 1.28.3 auch den Namen, darum wandert der hier mit
    fun favor(run: SavedRun, on: Boolean) = change(run) { it.copy(favorite = if (on) "" else null, name = it.given) }
    fun favor(drive: Drive, on: Boolean) = change(drive) { it.copy(favorite = if (on) "" else null, name = it.given) }

    /** Eigene Bezeichnung, leer = keine */
    fun rename(run: SavedRun, name: String) = change(run) { it.copy(favorite = it.favorite?.let { "" }, name = name.ifEmpty { null }) }
    fun rename(drive: Drive, name: String) = change(drive) { it.copy(favorite = it.favorite?.let { "" }, name = name.ifEmpty { null }) }

    fun remove(run: SavedRun) {
        rawFile(run)?.delete()
        store(all.filter { it.time != run.time })
    }

    /** Der beste Lauf in einem Abschnitt. */
    fun bestRun(split: Split, runs: List<SavedRun> = all): SavedRun? =
        runs.filter { it.valid && it.measure(split) != null }.minByOrNull { it.measure(split)!! }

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

    // --- Fahrten ---

    private const val PAUSE = 10 * 60_000L // ms ohne Fahrt, dann beginnt „Live“ von vorn
    private const val MAX_DRIVES = 40
    private const val MAX_DEMO_DRIVES = 3
    private lateinit var driveFolder: File

    /** Beginn der Fahrt, die gerade aufgezeichnet wird. In den Listen steht sie erst danach. */
    private var openDrive = 0L

    val shownDrives: List<Drive> get() = drives.filter { it.time != openDrive }

    fun closeDrive() {
        openDrive = 0L
        notifyListeners()
    }

    /** Eckdaten der Fahrten, neueste zuerst. */
    var drives: List<Drive> = emptyList()
        private set

    private fun driveFile(time: Long) = File(driveFolder, "$time.csv")

    /** Kann bei langen Fahrten dauern, darum nicht auf dem Main-Thread. */
    fun drivePoints(time: Long): List<DrivePoint> =
        driveFile(time).takeIf { it.exists() }?.readLines()?.filter { it.isNotEmpty() }?.let(Exchange::drivePoints).orEmpty()

    /** Sichert die laufende Fahrt mit Auto und Gast von jetzt. */
    fun saveDrive(recorder: DriveRecorder) {
        val drive = recorder.summary() ?: return
        openDrive = drive.time
        addDrive(drive.copy(car = car, guest = guest, demo = demo), recorder.points.toList())
    }

    fun addDrive(drive: Drive, points: List<DrivePoint>) {
        try {
            driveFolder.mkdirs()
            driveFile(drive.time).writeText(Exchange.driveRows(points))
        } catch (e: IOException) {
            Log.w("Nullhundert", "Fahrt nicht gespeichert", e)
            return
        }
        val list = (listOf(drive) + drives.filter { it.time != drive.time }).sortedByDescending { it.time }
        val rest = list.filter { it.favorite == null && it.given == null }
        val kept = list - rest.toSet() + rest.filter { !it.demo }.take(MAX_DRIVES) + rest.filter { it.demo }.take(MAX_DEMO_DRIVES)
        (list - kept.toSet()).forEach { driveFile(it.time).delete() }
        storeDrives(list.filter { it in kept })
    }

    fun removeDrive(drive: Drive) {
        driveFile(drive.time).delete()
        storeDrives(drives.filter { it.time != drive.time })
    }

    fun assignDrive(drive: Drive, to: Car) = storeDrives(drives.map { if (it.time == drive.time) it.copy(car = to) else it })

    private fun storeDrives(list: List<Drive>) {
        drives = list
        prefs.edit().putString("drives", JSONArray(list.map { it.toJson() }).toString()).apply()
        notifyListeners()
    }

    /** Eingelesener Lauf, zum Beispiel vom iPhone. */
    fun addRun(run: SavedRun) = store((all + run).sortedByDescending { it.time })

    // Eine Zeile pro Lauf: Zeit | Spitze | Abschnitte | Kurve | Rollout | Umstände als JSON
    internal fun encode(run: SavedRun): String {
        val timings = run.result.timings.entries.joinToString(",") { (split, timing) ->
            "${split.key}:${timing.seconds}:${timing.sigma}:${timing.meters}"
        }
        val curve = run.result.curve.joinToString(",") { ((it * 10).roundToInt() / 10f).toString() }
        val info = run.info.toJson()
        if (run.result.fine.isNotEmpty()) info.put("fine", run.result.fine.joinToString(" ") { "${(it * 100).roundToInt()}" })
        return "${run.time}|${run.result.topSpeed}|$timings|$curve|${run.result.rollout}|$info"
    }

    internal fun decode(line: String): SavedRun? = try {
        val fields = line.split("|", limit = 6)
        val (time, top, timings, curve) = fields
        val info = fields.getOrNull(5)?.let(::JSONObject) // Vor 1.7 fehlte der sechste Wert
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
                fields.getOrNull(4)?.toDouble() ?: Double.NaN,
                fine = info?.optString("fine").orEmpty().let { if (it.isEmpty()) emptyList() else it.split(" ").map { v -> v.toInt() / 100f } }
            ),
            info?.let(RunInfo::parse) ?: RunInfo()
        )
    } catch (e: RuntimeException) {
        null
    } catch (e: JSONException) {
        null
    }
}
