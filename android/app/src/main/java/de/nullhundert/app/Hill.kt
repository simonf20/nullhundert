package de.nullhundert.app

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

// Steigung und geschätzte Motorleistung während der Fahrt, gleich wie fahrwerte.js in der iPhone-App.
// Nur für die Anzeige. Nach dem Lauf rechnet PowerEstimate beides genauer aus der ganzen Aufzeichnung.

/** Steigung im Messbereich oder, außerhalb, auf den letzten Metern. */
class Hill {
    /** grade als Anteil, null solange sie zu ungenau ist. range = sie gilt für den Messbereich. */
    class View(val grade: Double?, val range: Boolean)

    private class Point(val way: Double, val height: Double, val speed: Double)

    private var way = 0.0
    private var before: Fix? = null
    private val air = ArrayList<Point>()
    private val gps = ArrayList<Point>()
    private var heard = Double.NEGATIVE_INFINITY

    /** m, hier begann der Messbereich */
    private var from: Double? = null

    /** s, bis dahin zählen nach dem Ziel noch Werte */
    private var until: Double? = null

    /** Steigung des fertigen Laufs */
    private var kept: View? = null

    @Synchronized
    fun reset() {
        way = 0.0
        before = null
        air.clear()
        gps.clear()
        heard = Double.NEGATIVE_INFINITY
        from = null
        until = null
        kept = null
    }

    /** Der Messbereich beginnt. */
    @Synchronized
    fun enter() {
        from = way - LATE
        until = null
        kept = null
    }

    /** Der Messbereich ist zu Ende. done = Ziel erreicht, dann bleibt seine Steigung stehen, bis der nächste beginnt. */
    @Synchronized
    fun leave(done: Boolean) {
        val last = before
        if (done && last != null) until = last.t + AFTER else from = null
    }

    @Synchronized
    fun onAir(value: Air) {
        val last = before ?: return
        if (value.t - heard < PAUSE) return
        heard = value.t
        // Im Stand ändert sich der Weg nicht, dort bleiben nur die letzten Werte
        if (air.size >= REST && air[air.size - REST].way == way) air.removeAt(air.size - REST)
        val more = if (last.speed < STANDS) 0.0 else last.speed * (value.t - last.t).coerceIn(0.0, 1.5)
        air += Point(way + more, value.altitude, last.speed)
    }

    @Synchronized
    fun onFix(fix: Fix) {
        val last = before
        before = fix
        val seconds = if (last == null) 0.0 else fix.t - last.t
        if (last == null || seconds <= 0 || seconds >= 5 || max(fix.speed, last.speed) < STANDS) return
        way += (fix.speed + last.speed) / 2 * seconds
        if (fix.altitude != null && (fix.altitudeSigma ?: 0.0) <= 8) gps += Point(way, fix.altitude, fix.speed)
        val begun = from
        if (begun != null && until?.let { fix.t >= it } == true) {
            kept = View(since(begun, begun), true)
            from = null
        }
        fun trim(list: ArrayList<Point>, far: Double) {
            val begin = min(from ?: Double.MAX_VALUE, way - far)
            val old = list.indexOfFirst { it.way >= begin }
            if (old > 0) list.subList(0, old).clear()
        }
        trim(air, LAST_AIR)
        trim(gps, LAST_GPS)
    }

    private fun since(beginAir: Double, beginGps: Double): Double? {
        val pressure = air.filter { it.way >= beginAir }
        // Der Fahrtwind verändert den Druck im Innenraum mit dem Quadrat des Tempos
        val cabin = if (pressure.isEmpty()) 0.0 else 0.7 * (pressure.maxOf { it.speed }.pow(2) - pressure.minOf { it.speed }.pow(2)) / 900
        return PowerEstimate.slopeOf(pressure.map { it.way to it.height }, cabin, gps.filter { it.way >= beginGps }.map { it.way to it.height })
    }

    @Synchronized
    fun view(): View = kept ?: from?.let { View(since(it, it), true) } ?: View(since(way - LAST_AIR, way - LAST_GPS), false)

    private companion object {
        const val STANDS = 0.7 // m/s, langsamer ist Rauschen im Stand
        const val LAST_AIR = 120.0 // m, so weit zurück zählt die aktuelle Steigung mit dem Barometer
        const val LAST_GPS = 300.0 // m, und mit der Höhe vom GPS
        const val LATE = 3.0 // m, so spät erkennt die App den Beginn höchstens
        const val AFTER = 2.0 // s, so lange hinken GPS und Luftdruck dem Ziel hinterher
        const val REST = 4 // Werte aus dem Stand, mehr braucht es dort nicht
        const val PAUSE = 0.15 // s, öfter braucht es den Luftdruck nicht
    }
}

/** Leistung in kW aus Tempo, Beschleunigung und Gewicht. Der Sensor spürt auch die Steigung, sie ist damit enthalten. */
class Effort {
    private var at: Double? = null
    private var pull = 0.0

    var now: Double? = null
        private set
    var peak = 0.0
        private set

    fun reset() {
        at = null
        pull = 0.0
        now = null
        peak = 0.0
    }

    fun resetPeak() {
        peak = 0.0
    }

    /** rpm vom OBD-Adapter, sonst null */
    fun update(t: Double, live: Live, car: Car?, load: Load?, rpm: Double?) {
        val dt = at?.let { (t - it).coerceIn(0.0, 0.5) } ?: 0.0
        at = t
        pull += (live.forward * 9.81 - pull) * (1 - exp(-dt / CALM))
        now = if (live.aligned && car != null) PowerEstimate.now(car, load, live.kmh / 3.6, pull, rpm) else null
        now?.let { if (live.kmh >= FAST) peak = max(peak, it) }
    }

    private companion object {
        const val CALM = 0.4 // s, so träge ist die Leistung, sonst zählten Schaltrucke
        const val FAST = 40 // km/h, erst ab hier zählt der Höchstwert. Darunter ist unbekannt, wie schnell der Motor dreht.
    }
}
