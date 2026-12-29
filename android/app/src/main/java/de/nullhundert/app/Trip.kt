package de.nullhundert.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

/** Zurückgelegte Strecke und Höhenprofil seit dem letzten Zurücksetzen, für die Seite „Live“. Gleich wie strecke.js in der iPhone-App. */
class Trip {
    class Point(val way: Double, val height: Double)

    var meters = 0.0
        private set
    var up = 0.0
        private set
    var down = 0.0
        private set
    var points: List<Point> = emptyList()
        private set
    var height: Double? = null
        private set
    private var spacing = 10.0 // m
    private var turn: Double? = null // Höhe beim letzten gezählten Wechsel
    private var before: Fix? = null
    private var air: Double? = null
    private var base: Double? = null // Meereshöhe, bei der das Barometer null zeigt

    fun reset() {
        meters = 0.0
        up = 0.0
        down = 0.0
        points = emptyList()
        height = null
        spacing = 10.0
        turn = null
        begin()
    }

    /** Die Sensoren starten neu: Barometer und Zeit fangen von vorn an. */
    fun begin() {
        before = null
        air = null
        base = null
    }

    fun onAir(value: Air) {
        air = value.altitude
    }

    fun onFix(fix: Fix) {
        val last = before
        before = fix
        val altitude = fix.altitude?.takeIf { (fix.altitudeSigma ?: 0.0) <= 8 }
        val pressure = air
        if (pressure != null) {
            if (base == null && altitude != null) base = altitude - pressure
            base?.let { height = it + pressure }
        } else if (altitude != null) {
            height = height?.takeIf { last != null }?.let { it + (altitude - it) * 0.3 } ?: altitude
        }
        val seconds = if (last == null) 0.0 else fix.t - last.t
        if (last == null || seconds <= 0 || seconds >= 5 || max(fix.speed, last.speed) < STANDS) return
        meters += (fix.speed + last.speed) / 2 * seconds
        val now = height ?: return
        val change = now - (turn ?: now.also { turn = it })
        if (abs(change) > HILL) {
            if (change > 0) up += change else down -= change
            turn = now
        }
        if (points.isNotEmpty() && meters - points.last().way < spacing) return
        points = points + Point(meters, now)
        if (points.size > MOST) {
            points = points.filterIndexed { i, _ -> i % 2 == 0 }
            spacing *= 2
        }
    }

    fun toJson(): String = JSONObject().put("meters", meters).put("up", up).put("down", down).put("spacing", spacing)
        .put("points", JSONArray(points.map { JSONArray(listOf(it.way.roundToInt(), rounded(it.height, 1))) })).toString()

    fun read(json: String) {
        val saved = JSONObject(json)
        meters = saved.getDouble("meters")
        up = saved.getDouble("up")
        down = saved.getDouble("down")
        spacing = saved.getDouble("spacing")
        points = saved.getJSONArray("points").rows().map { Point(it.getDouble(0), it.getDouble(1)) }
    }

    private companion object {
        const val STANDS = 0.7 // m/s, langsamer ist Rauschen im Stand
        const val HILL = 2.0 // m, kleinere Höhenwechsel sind Rauschen
        const val MOST = 300 // Punkte, danach fällt jeder zweite weg
    }
}
