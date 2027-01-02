package de.nullhundert.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Beschleunigungswert im Handy-Koordinatensystem, Zeit in Sekunden. */
class Imu(val t: Double, val x: Double, val y: Double, val z: Double)

/** GPS-Geschwindigkeit in m/s mit ihrer Unsicherheit. Höhe in Metern und Fahrtrichtung in Grad, falls bekannt. */
class Fix(
    val t: Double, val speed: Double, val sigma: Double,
    val altitude: Double? = null, val altitudeSigma: Double? = null, val course: Double? = null, val place: Place? = null,
    /** Genauigkeit des Orts in Metern */
    val accuracy: Double? = null,
    /** Genauer Ort, bleibt auf dem Handy */
    val position: Place? = null,
    /** Externes Gerät, null = GPS vom Handy */
    val source: GpsKind? = null,
    /** Zwischenwert eines externen Geräts, siehe DeviceClock */
    val between: Boolean = false,
    /** Tempo unbekannt, speed ist dann 0 */
    val guess: Boolean = false,
)

/** Luftdruck in hPa und Höhe in Metern gegenüber dem Start der Messung. */
class Air(val t: Double, val pressure: Double, val altitude: Double)

class Vec(val x: Double, val y: Double, val z: Double) {
    val length get() = sqrt(x * x + y * y + z * z)
    operator fun times(f: Double) = Vec(x * f, y * f, z * f)
    operator fun plus(o: Vec) = Vec(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec) = Vec(x - o.x, y - o.y, z - o.z)
    infix fun dot(o: Vec) = x * o.x + y * o.y + z * o.z
}

/** Gemessener Abschnitt in km/h. from = 0 heißt: ab Stillstand. Ist to kleiner als from, geht es ums Bremsen. */
data class Split(val from: Double, val to: Double, val meters: Double = 0.0) {

    constructor(from: Int, to: Int) : this(from.toDouble(), to.toDouble())

    /** Name in der gewählten Einheit. */
    val label: String
        get() = when {
            !isWay -> "${Units.shown(from)}-${Units.shown(to)}"
            else -> wayName()
        }

    /** Strecken heißen so, wie sie eingegeben wurden: in Metern, Meilen oder Fuß. Woran man das erkennt: Nur dort ist die Zahl rund. */
    private fun wayName(): String {
        val german = Language.locale.language == "de"
        NAMES.find { abs(it.first - meters) < 0.5 }?.let { return "${it.second} ${if (german) "Meile" else "mile"}" }
        fun round(value: Double) = abs(value - value.roundToInt()) < 1e-4
        return when {
            round(meters) -> "${meters.roundToInt()} m"
            round(meters / MILE * 100) -> "${Garage.decimal(meters / MILE, 2).removeSuffix("0")} ${if (german) "Meilen" else "miles"}"
            round(meters / RunAnalyzer.ONE_FOOT) -> "${(meters / RunAnalyzer.ONE_FOOT).roundToInt()} ft"
            else -> "${meters.roundToInt()} m"
        }
    }

    /** Name mit Einheit */
    val title get() = if (isWay) label else "$label ${Units.name}"

    /** Strecke aus dem Stand statt einer Geschwindigkeit. Gemessen wird sie nicht eigens, Zeit und Tempo ergeben sich aus der Kurve des Laufs. */
    val isWay get() = meters > 0

    val brakes get() = to < from

    /** Schreibweise beim Speichern, zum Beispiel S80_120 oder W402.336. */
    val key get() = if (isWay) "W$meters" else "S${plain(from)}_${plain(to)}"

    companion object {
        const val MILE = 1609.344 // m
        private val NAMES = listOf(MILE / 8 to "⅛", MILE / 4 to "¼", MILE / 2 to "½", MILE to "1")
        val WAYS = listOf(way(MILE / 8), way(MILE / 4))
        val DEFAULTS = listOf(Split(0, 50), Split(0, 100), Split(0, 200), Split(60, 100), Split(80, 120), Split(100, 200)) + WAYS + Split(100, 0)

        fun way(meters: Double) = Split(0.0, 0.0, meters)

        /** Was die Messung selbst auswertet: nur Tempo. Daran erkennt sie einen Lauf, darum gehört immer eine Zeit ab 0 dazu. */
        fun measured(splits: List<Split>): List<Split> {
            val speeds = splits.filter { !it.isWay }
            return if (speeds.any { it.from == 0.0 && !it.brakes }) speeds else speeds + DEFAULTS.take(2)
        }

        fun parse(key: String): Split {
            if (key.startsWith("W")) return way(key.drop(1).toDouble())
            val (from, to) = key.removePrefix("S").split("_")
            return Split(from.toDouble(), to.toDouble())
        }

        /** Ganze Zahlen ohne Nachkommastelle, wie in den Versionen vor 1.6. */
        fun plain(kmh: Double) = if (kmh % 1 == 0.0) kmh.toInt().toString() else kmh.toString()
    }
}

/** meters ist nur bei Bremsungen und Strecken gesetzt, kmh ist das Tempo am Ende einer Strecke. */
class Timing(val seconds: Double, val sigma: Double, val meters: Double = Double.NaN, val kmh: Double = Double.NaN)

class RunResult(
    val timings: Map<Split, Timing>,
    /** Geschwindigkeit in km/h, alle 0,1 s ab dem Start. */
    val curve: List<Float>,
    val topSpeed: Double,
    /** Sekunden für den ersten Fuß Weg, NaN bei Läufen aus der Fahrt und vor Version 1.6. */
    val rollout: Double = Double.NaN,
    /** Beginn der Kurve auf der Uhr der Sensoren, wird nicht gespeichert. */
    val begin: Double = 0.0,
    /** Dieselbe Kurve alle 0,02 s, nur für die Diagramme. Leer bei Läufen von vor 1.18. */
    val fine: List<Float> = emptyList(),
)

/**
 * Rechnet einen Lauf aus Beschleunigungssensor und GPS.
 *
 * Der Sensor liefert den genauen zeitlichen Verlauf, das GPS die richtige Höhe. Ausgeglichen werden:
 *  - k: Maßstabsfehler, zum Beispiel weil sich das Auto beim Beschleunigen neigt
 *  - b: konstanter Fehler, zum Beispiel durch Steigung
 *  - d: Verzögerung der GPS-Werte
 *  - v: Anfangsgeschwindigkeit, nur bei Läufen aus der Fahrt
 * Bei langen Läufen ändert sich die Steigung unterwegs. Dann darf sich b in Abständen etwas ändern.
 */
object RunAnalyzer {

    private val PRIOR = doubleArrayOf(1.0, 0.0, 0.25, 0.0)
    private val STANDING_SIGMA = doubleArrayOf(0.08, 0.12, 0.3, 0.001)
    private val ROLLING_SIGMA = doubleArrayOf(0.12, 0.5, 0.3, 1000.0)
    /** So viele Sekunden nach dem Höchsttempo zählen die GPS-Werte vom Handy noch mit. Dort zieht das Auto nicht mehr, darum zeigt sich, wie weit sie hinterherhinken. Ein externes GPS braucht das nicht. */
    private const val AFTER = 4.0
    /** Alle wie viele Sekunden sich b ändern darf, und ab welcher Dauer. Externes GPS ist dicht genug für engere Abstände. */
    private val BENDS_PHONE = 10.0 to 20.0
    private val BENDS_EXTERNAL = 3.0 to 6.0
    private const val BEND_SIGMA = 0.15 // m/s², etwa 1,5 % Steigung
    private const val MIN_GPS_SIGMA = 0.2

    /** Externe Geräte melden bis zu 25 Werte pro Sekunde. Nachbarwerte haben fast den gleichen Fehler, darum zählt jeder einzelne weniger. */
    private const val EXTERNAL_FACTOR = 10
    private const val START_SIGMA = 0.03
    private const val CURVE_STEP = 0.1
    const val FINER = 5 // so viele Werte der feinen Kurve kommen auf einen der groben
    const val FINE = 0.02 // s
    const val ONE_FOOT = 0.3048

    /** So viel vom Vorlauf bleibt aus der gezeichneten Kurve draußen. */
    private const val CURVE_LEAD = 3.5

    /** Lauf aus dem Stand. Die Ruhelage ist bekannt. */
    fun standing(start: Double, gravity: Vec, samples: List<Imu>, fixes: List<Fix>, splits: List<Split>): RunResult? {
        val used = fixes.filter { it.t > start }
        if (used.size < 2) return null
        val end = used.maxByOrNull { it.speed }!!.t
        return analyze(start, end, start, used, samples, splits.filter { !it.brakes }, rolling = false) { run -> forward(run, gravity, end + 0.3) }
    }

    /** Lauf aus der Fahrt. Ruhelage und Fahrtrichtung ergeben sich aus dem Vergleich von Sensor und GPS. */
    fun rolling(from: Double, samples: List<Imu>, fixes: List<Fix>, splits: List<Split>): RunResult? {
        val used = fixes.filter { it.t >= from }
        if (used.size < 4) return null
        val top = used.maxByOrNull { it.speed }!!.t
        return analyze(
            used.first().t, top, from + CURVE_LEAD, used, samples, splits.filter { !it.brakes }, rolling = true
        ) { run -> forwardFromGps(run, used.filter { it.t <= top + AFTER }.whole()) }
    }

    /** Bremsung. high ist der Zeitpunkt, an dem das Tempo zu fallen beginnt. */
    fun braking(from: Double, high: Double, samples: List<Imu>, fixes: List<Fix>, splits: List<Split>): RunResult? {
        val used = fixes.filter { it.t >= from }
        if (used.size < 4) return null
        return analyze(
            used.first().t, used.last().t, high - 1, used, samples, splits.filter { it.brakes }, rolling = true
        ) { run -> forwardFromGps(run, used.whole()) }
    }

    private val Fix.weightSigma get() = if (source != null) max(sigma, 0.03) * EXTERNAL_FACTOR else max(sigma, MIN_GPS_SIGMA)

    private fun analyze(
        start: Double,
        end: Double,
        curveFrom: Double,
        used: List<Fix>,
        samples: List<Imu>,
        splits: List<Split>,
        rolling: Boolean,
        accelerationOf: (List<Imu>) -> DoubleArray?,
    ): RunResult? {
        val external = used.any { it.source != null }
        val seen = used.filter { it.t <= if (external) end else end + AFTER }
        val run = samples.filter { it.t >= start && it.t <= max(end, seen.last().t) + 0.3 }
        if (run.size < 20) return null

        val accel = accelerationOf(run) ?: return null
        val times = DoubleArray(run.size) { run[it].t - start }
        val integral = DoubleArray(run.size)
        for (i in 1 until run.size) {
            integral[i] = integral[i - 1] + (accel[i] + accel[i - 1]) / 2 * (times[i] - times[i - 1])
        }

        val (gap, least) = if (external) BENDS_EXTERNAL else BENDS_PHONE
        val bends = if (end - start <= least) emptyList() else {
            generateSequence(gap) { it + gap }.takeWhile { it <= end - start - gap / 2 }.toList()
        }
        val params = PRIOR.size + bends.size
        val prior = PRIOR + DoubleArray(bends.size)
        val priorSigma = (if (rolling) ROLLING_SIGMA else STANDING_SIGMA) + DoubleArray(bends.size) { BEND_SIGMA }

        /** Wie stark jeder Wert das Tempo an der Stelle i beeinflusst. */
        fun rowAt(i: Int, delay: Double = 0.0) =
            doubleArrayOf(integral[i], times[i], delay, 1.0) + DoubleArray(bends.size) { max(0.0, times[i] - bends[it]) }

        // Beim Bremsen bis zum Stand zeigt der Sensor genau, wann das Auto steht. Dort ist das Tempo sicher 0.
        val stop = if (used.last().speed < 0.8 && splits.any { it.brakes }) stopIndex(times, accel, integral) else null
        val all = 0 until params

        /** Kleinste Quadrate mit Vorwissen für [k, b, d, v] und die Änderungen von b. delay ist die angenommene Verzögerung, gerechnet wird mit der Abweichung davon. */
        fun fit(delay: Double): Triple<List<Triple<DoubleArray, Double, Double>>, Array<DoubleArray>, DoubleArray> {
            val n = Array(params) { DoubleArray(params) }
            val rhs = DoubleArray(params)
            for (p in all) {
                val w = 1 / (priorSigma[p] * priorSigma[p])
                n[p][p] = w
                rhs[p] = w * prior[p]
            }
            val rows = seen.filter { !rolling || it.t - start >= delay }.map { fix ->
                val at = fix.t - start - delay
                val i = indexAt(times, at)
                val pull = if (at < 0) 0.0 else slope(times, integral, i)
                Triple(rowAt(i, -pull), fix.speed - pull * delay, fix.weightSigma)
            } + if (stop != null) listOf(Triple(rowAt(stop), 0.0, 0.1)) else emptyList()
            for ((row, speed, sigma) in rows) {
                val w = 1 / (sigma * sigma)
                for (p in all) {
                    rhs[p] += w * row[p] * speed
                    for (q in all) n[p][q] += w * row[p] * row[q]
                }
            }
            val cov = invert(n)
            return Triple(rows, cov, DoubleArray(params) { p -> all.sumOf { cov[p][it] * rhs[it] } })
        }
        // Die Verzögerung wirkt nicht linear, weil sich die Beschleunigung ändert. Darum mehrmals rechnen, jeweils um den letzten Wert.
        var delay = prior[2]
        var found = fit(delay)
        var round = 0
        while (round++ < 4 && abs(found.third[2] - delay) > 0.003) {
            delay = found.third[2].coerceIn(-0.5, 1.5)
            found = fit(delay)
        }
        val (rows, cov, x) = found
        val chi2 = rows.sumOf { (row, speed, sigma) ->
            val r = (speed - all.sumOf { row[it] * x[it] }) / sigma
            r * r
        }
        val inflate = max(1.0, chi2 / rows.size)

        val speed = DoubleArray(run.size) { i ->
            x[0] * integral[i] + x[1] * times[i] + x[3] + bends.indices.sumOf { x[PRIOR.size + it] * max(0.0, times[i] - bends[it]) }
        }
        val limit = end - start + 0.3

        class Crossing(val t: Double, val row: DoubleArray)

        fun crossing(kmh: Double): Crossing? {
            if (kmh == 0.0) return if (rolling) null else Crossing(0.0, DoubleArray(params))
            val target = kmh / 3.6
            for (i in 1 until speed.size) {
                if (speed[i] >= target && speed[i - 1] < target) {
                    val f = (target - speed[i - 1]) / (speed[i] - speed[i - 1])
                    val t = times[i - 1] + f * (times[i] - times[i - 1])
                    if (t > limit) return null
                    val a = max(0.3, slope(times, speed, i))
                    return Crossing(t, rowAt(i).let { r -> DoubleArray(params) { r[it] / a } })
                }
            }
            return null
        }

        fun braked(split: Split): Timing? {
            val fromSpeed = split.from / 3.6
            // Ganz am Ende rauscht der Wert, darum die letzten 0,5 m/s verlängern
            val toSpeed = if (split.to == 0.0) 0.5 else split.to / 3.6
            val stands = split.to == 0.0 && stop != null
            var i = if (stands) stop!! else indexAt(times, curveFrom - start).coerceAtLeast(1)
            while (!stands && i < speed.size && !(speed[i] < toSpeed && speed[i - 1] >= toSpeed)) i++
            if (i >= speed.size) return null
            var j = i
            while (j > 0 && !(speed[j] < fromSpeed && speed[j - 1] >= fromSpeed)) j--
            if (j == 0) return null
            fun at(n: Int, v: Double): Double {
                val f = (speed[n - 1] - v) / (speed[n - 1] - speed[n])
                return times[n - 1] + f * (times[n] - times[n - 1])
            }
            val t1 = at(j, fromSpeed)
            var t2 = if (stands) times[i] else at(i, toSpeed)
            var meters = (j until i).sumOf { (speed[it] + speed[it + 1]) / 2 * (times[it + 1] - times[it]) }
            val a1 = min(-0.5, slope(times, speed, j))
            val a2 = min(-0.5, slope(times, speed, indexAt(times, t2 - 0.3)))
            if (split.to == 0.0 && !stands) {
                t2 += toSpeed / -a2
                meters += toSpeed * toSpeed / 2 / -a2
            }
            // Der Stillstand hat eine feste Zeit, dort wirkt sich ein Tempofehler nicht aus.
            val e2 = if (stands) 0.0 else 1 / a2
            val first = rowAt(j)
            val row = rowAt(i).let { r -> DoubleArray(params) { r[it] * e2 - first[it] / a1 } }
            var variance = 0.0
            for (p in all) for (q in all) variance += row[p] * cov[p][q] * row[q]
            return Timing(t2 - t1, sqrt(variance * inflate + START_SIGMA * START_SIGMA), meters)
        }

        val timings = LinkedHashMap<Split, Timing>()
        for (split in splits) {
            if (split.brakes) {
                braked(split)?.let { timings[split] = it }
                continue
            }
            val from = crossing(split.from) ?: continue
            val to = crossing(split.to) ?: continue
            val row = DoubleArray(params) { to.row[it] - from.row[it] }
            var variance = 0.0
            for (p in all) for (q in all) variance += row[p] * cov[p][q] * row[q]
            val startError = if (split.from == 0.0) START_SIGMA else 0.0
            timings[split] = Timing(to.t - from.t, sqrt(variance * inflate + startError * startError))
        }

        val curve = ArrayList<Float>()
        var t = max(0.0, curveFrom - start)
        while (t <= min(times.last(), limit)) {
            // Auf 0,1 km/h, wie beim Speichern
            curve += (max(0.0, valueAt(times, speed, t)) * 36).roundToInt() / 10f
            t += CURVE_STEP
        }

        var rollout = Double.NaN
        var way = 0.0
        for (i in 1 until speed.size) {
            if (rolling || !rollout.isNaN()) break
            val step = max(0.0, (speed[i] + speed[i - 1]) / 2) * (times[i] - times[i - 1])
            if (way + step >= ONE_FOOT) rollout = times[i - 1] + (ONE_FOOT - way) / step * (times[i] - times[i - 1])
            way += step
        }
        // Der Sensor liefert 100 Werte pro Sekunde
        val first = max(0.0, curveFrom - start)
        val fine = List((curve.size - 1) * FINER + 1) { (max(0.0, valueAt(times, speed, first + it * FINE)) * 360).roundToInt() / 100f }
        return RunResult(timings, curve, (speed.indices.filter { times[it] <= limit }.maxOfOrNull { speed[it] } ?: 0.0) * 3.6, rollout, start + first, fine)
    }

    /** Beschleunigung in Fahrtrichtung. Die Richtung ergibt sich aus dem Lauf selbst, die Handylage ist egal. Nach until zählt dafür nichts mehr, ein kräftiges Bremsen danach würde sie aufheben. */
    private fun forward(run: List<Imu>, gravity: Vec, until: Double): DoubleArray? {
        val up = gravity * (1 / gravity.length)
        val flat = run.map { s ->
            val d = Vec(s.x, s.y, s.z) - gravity
            d - up * (d dot up)
        }
        val sum = flat.filterIndexed { i, _ -> run[i].t <= until }.fold(Vec(0.0, 0.0, 0.0)) { acc, v -> acc + v }
        if (sum.length < 1e-6) return null
        val direction = sum * (1 / sum.length)
        return DoubleArray(run.size) { flat[it] dot direction }
    }

    /**
     * Zwischen zwei GPS-Werten gilt: mittlerer Sensorwert = Ruhelage + Richtung * Beschleunigung.
     * Eine Ausgleichsgerade über alle Intervalle liefert beides.
     */
    private fun forwardFromGps(run: List<Imu>, fixes: List<Fix>): DoubleArray? {
        val means = ArrayList<Vec>()
        val rates = ArrayList<Double>()
        var i = 0
        for ((a, b) in fixes.zipWithNext()) {
            while (i < run.size && run[i].t < a.t) i++
            var sum = Vec(0.0, 0.0, 0.0)
            var count = 0
            while (i < run.size && run[i].t < b.t) {
                sum += Vec(run[i].x, run[i].y, run[i].z)
                count++
                i++
            }
            if (count < 5) continue
            means += sum * (1.0 / count)
            rates += (b.speed - a.speed) / (b.t - a.t)
        }
        if (means.size < 3) return null
        val meanRate = rates.average()
        val center = means.fold(Vec(0.0, 0.0, 0.0)) { acc, v -> acc + v } * (1.0 / means.size)
        val spread = rates.sumOf { (it - meanRate) * (it - meanRate) }
        if (spread < 0.5) return null
        var slope = Vec(0.0, 0.0, 0.0)
        for (k in means.indices) slope += (means[k] - center) * ((rates[k] - meanRate) / spread)
        // Ist die Richtung unplausibel, saß das Handy nicht fest
        if (slope.length < 0.4 || slope.length > 1.8) return null
        val direction = slope * (1 / slope.length)
        val rest = center - direction * meanRate
        return DoubleArray(run.size) { (Vec(run[it].x, run[it].y, run[it].z) - rest) dot direction }
    }

    /** Letzter Moment mit deutlicher Verzögerung, also der Augenblick, in dem das Auto zum Stehen kommt. */
    private fun stopIndex(times: DoubleArray, accel: DoubleArray, integral: DoubleArray): Int? {
        val floor = integral.last()
        for (i in accel.size - 6 downTo 6) {
            val mean = (i - 5..i).sumOf { accel[it] } / 6
            // Das Nachwippen danach ändert das Tempo kaum, das Bremsen davor schon.
            if (mean < -1.5 && integral[max(0, i - 40)] - floor > 0.4) {
                // i ist das Ende des Fensters. Das Auto steht dort, wo die Verzögerung auf die Hälfte gefallen ist.
                val level = (i - 15 until i - 5).sumOf { accel[max(0, it)] } / 10
                var k = i
                while (k > i - 6 && (accel[k] + accel[k - 1]) / 2 > level / 2) k--
                return k
            }
        }
        return null
    }

    /** Mittlere Steigung über etwa ±0,2 s, glättet Vibrationen. */
    private fun slope(times: DoubleArray, values: DoubleArray, i: Int): Double {
        val a = indexAt(times, times[i] - 0.2)
        val b = indexAt(times, times[i] + 0.2)
        return if (b > a) (values[b] - values[a]) / (times[b] - times[a]) else 0.0
    }

    private fun indexAt(times: DoubleArray, t: Double): Int {
        val i = times.binarySearch(t)
        if (i >= 0) return i
        val next = -i - 1
        return when {
            next <= 0 -> 0
            next >= times.size -> times.size - 1
            abs(times[next] - t) < abs(times[next - 1] - t) -> next
            else -> next - 1
        }
    }

    private fun valueAt(times: DoubleArray, values: DoubleArray, t: Double): Double {
        val i = times.binarySearch(t)
        if (i >= 0) return values[i]
        val next = -i - 1
        if (next <= 0) return values.first()
        if (next >= times.size) return values.last()
        val f = (t - times[next - 1]) / (times[next] - times[next - 1])
        return values[next - 1] + f * (values[next] - values[next - 1])
    }

    /** Gauß-Jordan mit Zeilentausch. */
    private fun invert(source: Array<DoubleArray>): Array<DoubleArray> {
        val size = source.size
        val m = Array(size) { r -> DoubleArray(2 * size) { c -> if (c < size) source[r][c] else if (c - size == r) 1.0 else 0.0 } }
        for (col in 0 until size) {
            val pivot = (col until size).maxByOrNull { abs(m[it][col]) } ?: col
            val swap = m[col]
            m[col] = m[pivot]
            m[pivot] = swap
            val f = m[col][col]
            for (c in 0 until 2 * size) m[col][c] /= f
            for (r in 0 until size) {
                if (r == col) continue
                val g = m[r][col]
                for (c in 0 until 2 * size) m[r][c] -= g * m[col][c]
            }
        }
        return Array(size) { r -> m[r].copyOfRange(size, 2 * size) }
    }
}
