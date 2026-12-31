package de.nullhundert.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import org.json.JSONObject

/**
 * Höchstwerte je Profil für die Seite „Tempo“, gleich wie hoechstwerte.js in der iPhone-App. speed in km/h, der Rest in g, dazu Fahrzeugdaten.
 * gross sind Drehmoment und Leistung samt der Reibung im Motor, in obd stehen sie ohne.
 * low sind die niedrigsten Fahrzeugdaten, siehe ObdValue.LOW.
 * side ist aufgeteilt in left und right: in der Links- und Rechtskurve.
 * Alles außer obd kommt vom GPS. Der Sensor würde auch zählen, wenn jemand das Handy bewegt.
 */
data class Maxima(
    val speed: Double = 0.0, val gas: Double = 0.0, val brake: Double = 0.0, val side: Double = 0.0, val obd: Map<ObdValue, Double> = emptyMap(),
    val left: Double = 0.0, val right: Double = 0.0, val low: Map<ObdValue, Double> = emptyMap(), val gross: Map<ObdValue, Double> = emptyMap()
) {

    fun with(other: Maxima) =
        Maxima(
            max(speed, other.speed), max(gas, other.gas), max(brake, other.brake), max(side, other.side), higher(other.obd),
            max(left, other.left), max(right, other.right), lower(other.low), more(other.gross)
        )

    fun withObd(values: Map<ObdValue, Double>, least: Map<ObdValue, Double> = emptyMap(), full: Map<ObdValue, Double> = emptyMap()) =
        copy(obd = higher(values), low = lower(least), gross = more(full))

    private fun more(values: Map<ObdValue, Double>) = gross + values.mapValues { (key, value) -> max(value, gross[key] ?: value) }

    private fun lower(values: Map<ObdValue, Double>) = low + values.mapValues { (key, value) -> min(value, low[key] ?: value) }

    private fun higher(values: Map<ObdValue, Double>) = obd + values.mapValues { (key, value) -> max(value, obd[key] ?: value) }

    /** Nimmt die Werte aus zwei aufeinanderfolgenden GPS-Meldungen auf. */
    fun with(before: Fix, fix: Fix): Maxima {
        val seconds = fix.t - before.t
        if (seconds < 0.5 || seconds > 1.6 || fix.sigma > MAX_SIGMA || before.sigma > MAX_SIGMA) return this
        val along = (fix.speed - before.speed) / seconds / G
        val mean = (fix.speed + before.speed) / 2
        var across = 0.0 // nach rechts positiv
        if (mean > 5 && fix.course != null && before.course != null) {
            val turn = (fix.course - before.course + 540) % 360 - 180
            across = mean * turn * PI / 180 / seconds / G
        }
        if (abs(along) > MAX_G || abs(across) > MAX_G) return this
        // Der kleinere von beiden, damit ein einzelner Ausreißer nicht zählt
        return with(Maxima(min(fix.speed, before.speed) * 3.6, along, -along, abs(across), left = -across, right = across))
    }

    /** Höchstwerte von vor 1.27 ohne eigene Angabe mit Reibung. Die Drehzahl am höchsten Punkt fehlt, darum zählt eine übliche. own = Die Werte sind schon ohne Reibung. */
    fun split(ccm: Int, own: Boolean): Maxima {
        if (gross.isNotEmpty() || ccm <= 0) return this
        val top = obd[ObdValue.RPM] ?: 6000.0
        val net = HashMap<ObdValue, Double>()
        val full = HashMap<ObdValue, Double>()
        for ((key, rpm) in listOf(ObdValue.TORQUE to 0.55 * top, ObdValue.POWER to 0.92 * top)) {
            val v = obd[key]?.takeIf { it > 0 } ?: continue
            val loss = Obd.friction(ccm, rpm) * if (key == ObdValue.POWER) rpm / 7023.5 else 1.0
            net[key] = if (own) v else max(0.0, v - loss)
            full[key] = if (own) v + loss else v
        }
        return if (full.isEmpty()) this else copy(obd = obd + net, gross = full)
    }

    fun toJson(): JSONObject = JSONObject().put("speed", speed).put("gas", gas).put("brake", brake).put("side", side)
        .put("left", left).put("right", right)
        .put("obd", if (obd.isEmpty()) null else JSONObject().also { for ((key, value) in obd) it.put(key.key, value) })
        .put("low", if (low.isEmpty()) null else JSONObject().also { for ((key, value) in low) it.put(key.key, value) })
        .put("gross", if (gross.isEmpty()) null else JSONObject().also { for ((key, value) in gross) it.put(key.key, value) })

    companion object {
        private const val G = 9.81
        private const val MAX_SIGMA = 0.8 // m/s, ungenauere Werte zählen nicht
        private const val MAX_G = 2.5 // mehr schafft kein Straßenauto, dann war es ein Messfehler

        fun parse(o: JSONObject) = Maxima(o.getDouble("speed"), o.getDouble("gas"), o.getDouble("brake"), o.getDouble("side"), obdOf(o), o.optDouble("left", 0.0), o.optDouble("right", 0.0), obdOf(o, "low"), obdOf(o, "gross"))

        fun obdOf(o: JSONObject, name: String = "obd"): Map<ObdValue, Double> {
            val values = o.optJSONObject(name) ?: return emptyMap()
            return ObdValue.entries.filter { values.has(it.key) }.associateWith { values.getDouble(it.key) }
        }

        /** Läufe von vor 1.11 kennen keine Querkraft. */
        fun of(runs: List<SavedRun>, drives: List<Drive> = emptyList()): Maxima {
            fun most(value: (RunInfo) -> Double) = runs.maxOfOrNull { value(it.info) } ?: 0.0
            val own = Peaks(runs).let { Maxima(it.speed, it.gas, it.brake, most { info -> info.side }, left = runs.maxOfOrNull { run -> run.sides.first } ?: 0.0, right = runs.maxOfOrNull { run -> run.sides.second } ?: 0.0) }
            val all = runs.fold(own) { max, run ->
                val (net, gross) = engine(run)
                max.withObd(run.info.obdPeaks + net, run.info.obdLows, gross)
            }
            return drives.fold(all) { max, drive -> max.with(drive.max.split(drive.vehicle?.ccm ?: 0, Runs.oldNet)) }
        }

        /** Höchstes Drehmoment und höchste Leistung eines Laufs ohne und mit Reibung */
        fun engine(run: SavedRun): Pair<Map<ObdValue, Double>, Map<ObdValue, Double>> {
            val ccm = run.car?.ccm ?: 0
            val rpm = run.info.obd[ObdValue.RPM].orEmpty()
            val net = HashMap<ObdValue, Double>()
            val gross = HashMap<ObdValue, Double>()
            for (key in listOf(ObdValue.TORQUE, ObdValue.POWER)) for (p in run.info.obd[key].orEmpty()) {
                val turns = if (ccm > 0 && rpm.isNotEmpty()) Motor.valueAt(rpm, p.t) else null
                val loss = if (turns == null) 0.0 else Obd.friction(ccm, turns) * if (key == ObdValue.POWER) turns / 7023.5 else 1.0
                net[key] = max(net[key] ?: 0.0, if (run.info.net) p.value else max(0.0, p.value - loss))
                if (loss > 0) gross[key] = max(gross[key] ?: 0.0, if (run.info.net) p.value + loss else p.value)
            }
            return net to gross
        }
    }
}
