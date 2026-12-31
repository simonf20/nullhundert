package de.nullhundert.app

import android.graphics.Path
import org.json.JSONArray
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

/** Kräfte in g, right nach rechts und forward nach vorn positiv. */
class GPoint(val right: Double, val forward: Double) {
    val force get() = hypot(right, forward)
    val turn get() = atan2(forward, right)
}

/** Karte der G-Kräfte: der stärkste Wert in jeder Richtung, gleich wie gkarte.js in der iPhone-App. */
class GMap {
    private var spots = arrayOfNulls<GPoint>(SECTORS)
    private var marked = spots.copyOf()
    private val waiting = ArrayList<GPoint>()

    /** Nach Richtung sortiert */
    @Volatile
    var points: List<GPoint> = emptyList()
        private set

    @Synchronized
    fun load(all: List<GPoint>) {
        spots = arrayOfNulls(SECTORS)
        waiting.clear()
        all.forEach(::put)
        sort()
        mark()
    }

    fun reset() = load(emptyList())

    private fun put(p: GPoint): Boolean {
        if (p.force !in LEAST..MOST) return false
        // Die Achsen liegen in der Mitte ihres Abschnitts
        val i = ((p.turn / (2 * PI) * SECTORS).roundToInt() + SECTORS) % SECTORS
        if ((spots[i]?.force ?: 0.0) >= p.force) return false
        spots[i] = p
        return true
    }

    private fun sort() {
        points = spots.filterNotNull().sortedBy { it.turn }
    }

    /** Ein Wert vom Sensor. Ohne driving wartet er, bis das GPS die Fahrt bestätigt: Beim Anfahren weiß die App es erst kurz danach. */
    @Synchronized
    fun add(right: Double, forward: Double, driving: Boolean) {
        val p = GPoint(right, forward)
        if (!driving) {
            if (waiting.size < 400) waiting += p
        } else if (put(p)) sort()
    }

    /** Das GPS sagt, ob das Auto fährt. Im Stand bewegt nur jemand das Handy. */
    @Synchronized
    fun confirm(driving: Boolean) {
        if (driving && waiting.isNotEmpty()) {
            waiting.forEach(::put)
            sort()
        }
        waiting.clear()
    }

    /** Merkt sich den Stand für back. */
    @Synchronized
    fun mark() {
        marked = spots.copyOf()
    }

    /** Die Fahrtrichtung war falsch angenommen: zurück zum gemerkten Stand. */
    @Synchronized
    fun back() {
        spots = marked.copyOf()
        waiting.clear()
        sort()
    }

    fun toJson() = JSONArray().apply { points.forEach { put(JSONArray().put((it.right * 1000).roundToInt()).put((it.forward * 1000).roundToInt())) } }

    fun read(json: JSONArray?) = load(json?.let { all -> List(all.length()) { all.getJSONArray(it) }.map { GPoint(it.getInt(0) / 1000.0, it.getInt(1) / 1000.0) } }.orEmpty())

    companion object {
        private const val SECTORS = 24 // alle 15 Grad ein Punkt
        private const val LEAST = 0.05 // g, darunter ist es nur Zittern
        private const val MOST = 1.8 // g, darüber war es ein Stoß oder jemand hat das Handy bewegt

        private const val CORE = 0.07 // g, so weit reicht die Fläche rundum mindestens. Sonst wäre sie nach reinem Gasgeben nur ein Strich.

        private const val G = 9.81

        /** Karte eines Laufs aus den Rohdaten des Sensors. rest, ahead und side sind die Achsen aus LiveTracker. */
        fun of(samples: List<Imu>, rest: Vec, ahead: Vec, side: Vec, from: Double, to: Double): List<GPoint> {
            val map = GMap()
            var mean: Vec? = null
            var before = 0.0
            for (s in samples) {
                if (s.t < from - 0.5 || s.t > to) continue
                val v = Vec(s.x, s.y, s.z)
                val old = mean
                val now = if (old == null) v else old + (v - old) * (1 - kotlin.math.exp(-(s.t - before).coerceIn(0.0, 0.1) / 0.15))
                mean = now
                before = s.t
                if (s.t < from) continue
                val d = now - rest
                if (abs(d dot rest) / rest.length < 0.4 * G) map.put(GPoint((d dot side) / G, (d dot ahead) / G))
            }
            map.sort()
            return map.points
        }

        /** Dasselbe geschätzt aus dem GPS, für ältere Läufe und ganze Aufzeichnungen. kmh = Tempo an jedem Punkt */
        fun of(way: List<TrackPoint>, kmh: List<Double>): List<GPoint> {
            val map = GMap()
            fun course(a: TrackPoint, b: TrackPoint) = atan2((b.lon - a.lon) * cos(Math.toRadians(a.lat)), b.lat - a.lat)
            for (i in 2 until way.size - 2) {
                val (a, b, c) = Triple(way[i - 2], way[i], way[i + 2])
                val seconds = c.t - a.t
                if (seconds <= 0 || seconds > 6 || minOf(kmh[i - 2], kmh[i], kmh[i + 2]) < 20) continue
                val turn = (course(b, c) - course(a, b) + 3 * PI) % (2 * PI) - PI
                map.put(GPoint(kmh[i] / 3.6 * (turn / (seconds / 2)) / G, (kmh[i + 2] - kmh[i - 2]) / 3.6 / seconds / G))
            }
            map.sort()
            return map.points
        }

        /** Umriss um alle Punkte und die Mitte, ohne Dellen und gegen den Uhrzeigersinn */
        private fun hull(points: List<GPoint>): List<GPoint> {
            val ring = List(16) { GPoint(CORE * cos(it * PI / 8), CORE * sin(it * PI / 8)) }
            val all = (points + ring).sortedWith(compareBy({ it.right }, { it.forward }))
            fun half(list: List<GPoint>): List<GPoint> {
                val out = ArrayList<GPoint>()
                for (p in list) {
                    while (out.size > 1) {
                        val a = out[out.size - 2]
                        val b = out[out.size - 1]
                        if ((b.right - a.right) * (p.forward - a.forward) - (b.forward - a.forward) * (p.right - a.right) > 0) break
                        out.removeAt(out.size - 1)
                    }
                    out += p
                }
                return out.dropLast(1)
            }
            return half(all) + half(all.reversed())
        }

        /** Weiche geschlossene Linie um die Punkte. place macht aus einem Punkt x und y im Bild. */
        fun outline(points: List<GPoint>, place: (GPoint) -> Pair<Float, Float>): Path {
            val path = Path()
            if (points.isEmpty()) return path
            val all = hull(points).map(place)
            val n = all.size
            // Griff der Kurve am Punkt p in Richtung seiner Nachbarn, höchstens ein Drittel so lang wie das Stück bis zum nächsten Punkt
            fun grip(before: Pair<Float, Float>, p: Pair<Float, Float>, after: Pair<Float, Float>, part: Float): Pair<Float, Float> {
                val dx = after.first - before.first
                val dy = after.second - before.second
                val long = hypot(dx, dy).coerceAtLeast(0.001f)
                val reach = min(long / 8, abs(part) / 3) / long * sign(part)
                return p.first + dx * reach to p.second + dy * reach
            }
            path.moveTo(all[0].first, all[0].second)
            for (i in 0 until n) {
                val (a, b, c, d) = listOf(all[(i + n - 1) % n], all[i], all[(i + 1) % n], all[(i + 2) % n])
                val part = hypot(c.first - b.first, c.second - b.second)
                val out = grip(a, b, c, part)
                val into = grip(b, c, d, -part)
                path.cubicTo(out.first, out.second, into.first, into.second, c.first, c.second)
            }
            path.close()
            return path
        }
    }
}

/** Höchster Wert der Karte in einer Richtung in g, side liefert den Anteil eines Punkts. */
fun List<GPoint>.reach(side: (GPoint) -> Double) = fold(0.0) { most, p -> max(most, side(p)) }
