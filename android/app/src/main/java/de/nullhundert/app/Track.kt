package de.nullhundert.app

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import org.json.JSONArray

/** Höhe in Metern gegenüber dem Start, t in Sekunden ab dem Anfang der Kurve. */
data class HeightPoint(val t: Double, val height: Double)

data class TrackPoint(val t: Double, val lat: Double, val lon: Double)

fun rounded(value: Double, digits: Int): Double = 10.0.pow(digits).let { Math.round(value * it) / it }

fun JSONArray.rows(): List<JSONArray> = List(length()) { getJSONArray(it) }
fun jsonRows(rows: List<List<Any?>>) = JSONArray(rows.map { JSONArray(it) })

/** Werte in gleichen Abständen für die Diagramme: speed in km/h, g, way und height in m. height ist null ohne Höhendaten. */
class Channels(
    val step: Double, val speed: List<Double>, val g: List<Double>, val height: List<Double>?, val way: List<Double>,
    val obd: Map<ObdValue, List<Double>> = emptyMap(),
)

/** Alles, was sich zu einem Lauf über die Zeit zeigen lässt, gleich wie verlauf.js in der iPhone-App. */
object Track {

    private const val STEP = 0.1
    private const val G = 9.81

    /** Je ein Wert vor und nach dem Lauf bleibt, damit sich die Ränder ausrechnen lassen. */
    private fun <T> List<T>.inside(end: Double, time: (T) -> Double) = filterIndexed { i, p ->
        time(getOrElse(i + 1) { p }) >= 0 && time(getOrElse(i - 1) { p }) <= end
    }

    /** Barometer liefern hier mehrere Werte pro Sekunde, einer reicht. */
    private fun perSecond(air: List<Air>) = air.groupBy { (it.t).toLong() }.values
        .map { list -> Air(list.map { it.t }.average(), list.map { it.pressure }.average(), list.map { it.altitude }.average()) }

    fun heightsOf(recording: Recording, begin: Double, count: Int): List<HeightPoint> {
        val air = perSecond(recording.air)
        val source = if (air.size >= 4) air.map { it.t to it.altitude } else {
            recording.fixes.whole().mapNotNull { f -> f.altitude?.takeIf { (f.altitudeSigma ?: 99.0) < 8 }?.let { f.t to it } }
        }
        return source.map { (t, h) -> HeightPoint(rounded(t - begin, 2), rounded(h, 2)) }
            .inside((count - 1) * STEP) { it.t }.takeIf { it.size > 1 }.orEmpty()
    }

    fun trackOf(recording: Recording, begin: Double, count: Int): List<TrackPoint> =
        recording.fixes.whole().mapNotNull { f ->
            f.position?.let { TrackPoint(rounded(f.t - begin, 2), rounded(it.lat, 6), rounded(it.lon, 6)) }
        }.inside((count - 1) * STEP) { it.t }.takeIf { it.size > 1 }.orEmpty()

    fun heightAt(points: List<HeightPoint>, t: Double) = valueAt(points, t, { it.t }, { it.height })

    /** Ort zur Zeit t in Sekunden. */
    fun placeAt(track: List<TrackPoint>, t: Double) =
        Place(valueAt(track, t, { it.t }, { it.lat }), valueAt(track, t, { it.t }, { it.lon }))

    private inline fun <T> valueAt(points: List<T>, t: Double, time: (T) -> Double, value: (T) -> Double): Double {
        val i = points.indexOfFirst { time(it) >= t }
        if (i < 0) return value(points.last())
        if (i == 0) return value(points[0])
        val a = points[i - 1]
        val b = points[i]
        return value(a) + (value(b) - value(a)) * (t - time(a)) / (time(b) - time(a))
    }

    /** Werte einer Reihe an count Stellen im Abstand step. */
    private inline fun <T> resample(points: List<T>, count: Int, step: Double, time: (T) -> Double, value: (T) -> Double): List<Double> {
        val list = ArrayList<Double>(count)
        var i = min(1, points.lastIndex)
        for (n in 0 until count) {
            val t = n * step
            while (i < points.lastIndex && time(points[i]) < t) i++
            val b = points[i]
            val a = points[max(0, i - 1)]
            list += if (t <= time(points[0])) value(points[0]) else if (t >= time(b)) value(b) else {
                value(a) + (value(b) - value(a)) * (t - time(a)) / (time(b) - time(a))
            }
        }
        return list
    }

    /** Wie oft pro Sekunde der OBD-Adapter Werte geliefert hat, gemessen an der Drehzahl. null ohne genügend Werte. */
    fun obdRate(run: SavedRun): Double? {
        val gaps = run.info.obd[ObdValue.RPM].orEmpty().zipWithNext { a, b -> b.t - a.t }.filter { it > 0 }.sorted()
        return if (gaps.size < 5) null else 1 / gaps[gaps.size / 2]
    }

    /** Abstand der Werte in den Diagrammen. Fahrten seit 1.18 haben dafür eine feinere Kurve. */
    fun stepOf(run: SavedRun) = if (run.result.fine.isEmpty()) STEP else RunAnalyzer.FINE

    /** Rechnet eine Stelle der Kurve in eine der Diagramme um. */
    fun finer(run: SavedRun, at: Float) = if (run.result.fine.isEmpty()) at else at * RunAnalyzer.FINER

    /** zero ist die Stelle der Kurve, an der der Abschnitt beginnt. Dort sind Höhe und Strecke 0. Mit detail kommen die Werte im feineren Raster der Diagramme. */
    fun channels(run: SavedRun, zero: Float, detail: Boolean = false): Channels {
        val step = if (detail) stepOf(run) else STEP
        val curve = if (step < STEP) run.result.fine else run.result.curve
        val last = curve.size - 1
        val half = ((if (step < STEP) 0.12 else 0.3) / step).roundToInt() // Fenster für die Beschleunigung
        val g = curve.indices.map { i ->
            val a = max(0, i - half)
            val b = min(last, i + half)
            if (b > a) (curve[b] - curve[a]) / 3.6 / ((b - a) * step) / G else 0.0
        }
        val way = DoubleArray(curve.size)
        for (i in 1..last) way[i] = way[i - 1] + (curve[i] + curve[i - 1]) / 7.2 * step
        val from = min(last, (zero * STEP / step).roundToInt())
        val heights = run.info.heights
        val height = if (heights.isEmpty()) null else {
            val level = heightAt(heights, from * step)
            resample(heights, curve.size, step, { it.t }, { it.height }).map { it - level }
        }
        // Fahrzeugdaten kommen mehrmals pro Sekunde und werden aufs Raster gebracht
        val obd = Motor.withGears(run, CarData.gears(run)).filterValues { it.isNotEmpty() }.mapValues { (_, points) -> resample(points, curve.size, step, { it.t }, { it.value }) }
        return Channels(step, curve.map { it.toDouble() }, g, height, way.map { it - way[from] }, obd)
    }

    /** Nur der Weg von 0 bis end Sekunden. Gespeichert ist davor und danach noch je ein Ort. */
    fun between(track: List<TrackPoint>, end: Double): List<TrackPoint> {
        fun edge(t: Double) = placeAt(track, t).let { TrackPoint(t, it.lat, it.lon) }
        return listOf(edge(0.0)) + track.filter { it.t > 0.05 && it.t < end - 0.05 } + edge(end)
    }

    /**
     * Ort zu jedem Wert der Kurve, für das Abspielen eines Laufs. Das GPS meldet Orte nur einmal pro Sekunde und etwas verspätet,
     * darum fährt das Auto auf dem gemeldeten Weg so weit, wie die gemessene Strecke way in m sagt. step ist der Abstand der Werte.
     */
    fun course(track: List<TrackPoint>, way: List<Double>, step: Double = STEP): List<TrackPoint> {
        val points = between(track, track.last().t)
        var i = 1
        var done = 0.0 // m bis zum Punkt i - 1
        return way.mapIndexed { n, m ->
            val goal = m - way[0]
            while (i < points.size - 1 && done + distance(points[i - 1], points[i]) < goal) done += distance(points[i - 1], points[i++])
            val a = points[i - 1]
            val b = points[i]
            // Reicht der gemeldete Weg nicht ganz, geht es geradeaus weiter, aber nicht weit
            val part = min((goal - done) / max(0.01, distance(a, b)), if (i == points.size - 1) 1.5 else 1.0)
            TrackPoint(n * step, a.lat + (b.lat - a.lat) * part, a.lon + (b.lon - a.lon) * part)
        }
    }

    /** Mitte und Maßstab, mit denen die ganze Strecke mit etwas Rand auf die Karte passt. Unten sind hidden Punkte verdeckt, sie liegt dann mittig darüber. */
    class Camera(val lat: Double, val lon: Double, val zoom: Double)

    fun camera(track: List<TrackPoint>, width: Float, height: Float, hidden: Float = 0f): Camera {
        val south = track.minOf { it.lat }
        val north = track.maxOf { it.lat }
        val west = track.minOf { it.lon }
        val east = track.maxOf { it.lon }
        val lat = (south + north) / 2
        val shrink = cos(Math.toRadians(lat))
        val metersPerPoint = max(max((east - west) * 111_320 * shrink / width, (north - south) * 111_320 / (height - hidden)), 0.15) * 1.5
        // Die Kacheln der Karte sind 512 Punkte breit
        val zoom = min(18.0, log2(78_271 * shrink / metersPerPoint))
        return Camera(lat - hidden / 2 * 78_271 * shrink / 2.0.pow(zoom) / 111_320, (west + east) / 2, zoom)
    }

    fun distance(a: TrackPoint, b: TrackPoint) =
        hypot((b.lat - a.lat) * 111_320, (b.lon - a.lon) * 111_320 * cos(Math.toRadians(b.lat)))
}
