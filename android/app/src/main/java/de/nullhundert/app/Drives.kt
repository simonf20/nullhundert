package de.nullhundert.app

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

/**
 * Ein Punkt einer Fahrt, t in Sekunden seit dem Start. height gegenüber dem Start in m, along ist die Längsbeschleunigung in g.
 * obd sind Fahrzeugdaten in der Reihenfolge von Drive.obd.
 */
data class DrivePoint(
    val t: Double, val lat: Double, val lon: Double, val kmh: Double, val height: Double?, val along: Double, val obd: List<Double> = emptyList(),
)

/** Eckdaten einer aufgezeichneten Fahrt. Die Punkte liegen in einer eigenen Datei. altitude ist die Höhe des Starts über dem Meer. */
data class Drive(
    val time: Long, val seconds: Double, val meters: Double, val max: Maxima, val climb: Double, val altitude: Double?,
    val car: Car? = null, val guest: Long = 0, val demo: Boolean = false, val obd: List<ObdValue> = emptyList(),
    /** Name als Favorit, leer ohne Namen, null = kein Favorit */
    val favorite: String? = null,
    /** Eigene Bezeichnung, siehe given */
    val name: String? = null,
) {
    /** Eigene Bezeichnung, null ohne. Bis 1.28.3 gab es sie nur bei Favoriten. */
    val given get() = (name ?: favorite)?.ifEmpty { null }
    val end get() = time + (seconds * 1000).toLong()
    /** Mit dem Foto und den Werten von heute, der Umbau bleibt der von damals. */
    val vehicle get() = Runs.latest(car)
    val owner get() = SavedRun.ownerOf(car, guest)

    /** Gleiches Format wie auf dem iPhone, auch für den Export. */
    fun toJson(): JSONObject = JSONObject().put("time", time).put("seconds", seconds).put("meters", meters).put("max", max.toJson())
        .put("climb", climb).put("altitude", altitude).put("car", car?.let(Exchange::carJson)).put("guest", guest).put("demo", demo).put("fav", favorite).put("name", name)
        .put("obd", if (obd.isEmpty()) null else JSONArray(obd.map { it.key }))
}

/** Zeichnet die ganze Fahrt auf, solange die Messung an ist. Gleich wie fahrt.js in der iPhone-App. clock liefert die Uhrzeit in ms. */
class DriveRecorder(private val clock: () -> Long) {

    val points = ArrayList<DrivePoint>()
    private var time = 0L
    private var meters = 0.0
    private var max = Maxima()
    private var climb = 0.0

    /** Tiefste Höhe seit dem letzten Anstieg. */
    private var low: Double? = null
    private var air: Double? = null

    /** GPS-Höhe am Anfang, über dem Meer. */
    private var ground: Double? = null
    private var before: Fix? = null
    private var begin = Double.NaN

    /** Letzte Fahrzeugdaten in der Reihenfolge, in der sie zuerst kamen. */
    private val obd = LinkedHashMap<ObdValue, Double>()

    /** keys = Werte, die angezeigt werden. Nur sie kommen in die Fahrt. */
    fun onObd(all: Map<ObdValue, Double>, keys: List<ObdValue>, gross: Map<ObdValue, Double> = emptyMap()) {
        val values = all.filterKeys { it in keys }
        obd += values
        max = max.withObd(values, values.filterKeys { it in ObdValue.LOW }, gross.filterKeys { it in keys })
    }

    fun onAir(value: Air) {
        air = value.altitude
    }

    fun onFix(fix: Fix) {
        val last = before
        before = fix
        if (begin.isNaN()) {
            begin = fix.t
            time = clock() // Die Fahrt zählt ab dem ersten GPS-Wert
        }
        if (last != null) max = max.with(last, fix)
        val seconds = if (last != null) fix.t - last.t else 0.0
        if (last != null && seconds > 0 && seconds < 5) meters += (fix.speed + last.speed) / 2 * seconds
        var height = air
        if (fix.altitude != null && (fix.altitudeSigma ?: 99.0) < 8) {
            val base = ground ?: fix.altitude.also { ground = it }
            if (height == null) height = fix.altitude - base
        }
        if (height != null) {
            val lowest = min(low ?: height, height)
            low = lowest
            if (height > lowest + HILL) {
                climb += height - lowest
                low = height
            }
        }
        val at = fix.position ?: return
        val along = if (last != null && seconds > 0.5 && seconds < 1.6) (fix.speed - last.speed) / seconds / 9.81 else 0.0
        val point = DrivePoint(
            rounded(fix.t - begin, 1), rounded(at.lat, 6), rounded(at.lon, 6), rounded(fix.speed * 3.6, 1),
            height?.let { rounded(it, 1) }, rounded(along, 2), obd.values.map { rounded(it, 2) }
        )
        // Im Stau und an der Ampel reichen Anfang und Ende des Halts
        val n = points.size
        fun stood(i: Int) = (points.getOrNull(i)?.kmh ?: 99.0) < STANDS * 3.6
        if (fix.speed < STANDS && stood(n - 1) && stood(n - 2)) points[n - 1] = point else points += point
    }

    /** null, solange die Fahrt kürzer als least Meter ist. */
    fun summary(least: Double = MIN_METERS): Drive? {
        if (meters < least || points.size < 5) return null
        return Drive(
            time, points.last().t, meters.roundToInt().toDouble(), max, climb.roundToInt().toDouble(), ground?.roundToInt()?.toDouble(),
            obd = obd.keys.toList()
        )
    }

    companion object {
        private const val MIN_METERS = 100.0 // kürzer ist keine Fahrt
        private const val STANDS = 0.7 // m/s
        private const val HILL = 2 // m, kleinere Höhenwechsel sind Rauschen

        /** Werte in gleichen Abständen für die Diagramme. keys = Namen der Fahrzeugdaten in den Punkten. */
        fun channels(points: List<DrivePoint>, keys: List<ObdValue> = emptyList(), most: Int = 400): Channels {
            val end = points.last().t
            val count = min(most, ceil(end).toInt() + 1)
            val step = end / (count - 1)
            val ways = DoubleArray(points.size)
            for (i in 1 until points.size) {
                ways[i] = ways[i - 1] + (points[i].kmh + points[i - 1].kmh) / 7.2 * min(5.0, points[i].t - points[i - 1].t)
            }
            val speed = ArrayList<Double>()
            val g = ArrayList<Double>()
            val height = ArrayList<Double>()
            val way = ArrayList<Double>()
            val obd = keys.associateWith { ArrayList<Double>() }
            var i = 0
            for (n in 0 until count) {
                val t = n * step
                while (i < points.size - 2 && points[i + 1].t < t) i++
                val a = points[i]
                val b = points[i + 1]
                val share = ((t - a.t) / max(0.1, b.t - a.t)).coerceIn(0.0, 1.0)
                fun mix(x: Double, y: Double) = x + (y - x) * share
                speed += mix(a.kmh, b.kmh)
                g += mix(a.along, b.along)
                if (a.height != null && b.height != null) height += mix(a.height, b.height)
                way += mix(ways[i], ways[i + 1])
                keys.forEachIndexed { k, key ->
                    val x = a.obd.getOrNull(k)
                    val y = b.obd.getOrNull(k)
                    obd.getValue(key) += mix(x ?: y ?: 0.0, y ?: x ?: 0.0)
                }
            }
            return Channels(step, speed, g, if (height.size == count) height.map { it - height[0] } else null, way, obd)
        }
    }
}
