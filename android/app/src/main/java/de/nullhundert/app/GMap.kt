package de.nullhundert.app

import android.graphics.Path
import org.json.JSONArray
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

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

        /**
         * Weiche geschlossene Linie durch die Punkte. place macht aus einem Punkt x und y im Bild.
         * Fehlt mehr als ein Drittel der Richtungen am Stück, geht sie dort durch die Mitte.
         */
        fun outline(points: List<GPoint>, place: (GPoint) -> Pair<Float, Float>): Path {
            val path = Path()
            if (points.isEmpty()) return path
            val all = ArrayList<Pair<Float, Float>>()
            points.forEachIndexed { i, p ->
                all += place(p)
                val gap = (points[(i + 1) % points.size].turn - p.turn + 4 * PI) % (2 * PI)
                if (points.size < 2 || gap > 2 * PI / 3) all += place(GPoint(0.0, 0.0))
            }
            val n = all.size
            path.moveTo(all[0].first, all[0].second)
            for (i in 0 until n) {
                val (a, b, c, d) = listOf(all[(i + n - 1) % n], all[i], all[(i + 1) % n], all[(i + 2) % n])
                path.cubicTo(
                    b.first + (c.first - a.first) / 8, b.second + (c.second - a.second) / 8,
                    c.first - (d.first - b.first) / 8, c.second - (d.second - b.second) / 8, c.first, c.second
                )
            }
            path.close()
            return path
        }
    }
}

/** Höchster Wert der Karte in einer Richtung in g, side liefert den Anteil eines Punkts. */
fun List<GPoint>.reach(side: (GPoint) -> Double) = fold(0.0) { most, p -> max(most, side(p)) }
