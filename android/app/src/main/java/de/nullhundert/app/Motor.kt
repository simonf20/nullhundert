package de.nullhundert.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Punkt einer Kurve über der Drehzahl. */
class RpmPoint(val rpm: Int, val value: Double)

/** Abschnitt mit festem Verhältnis von Drehzahl zu Tempo, Zeiten in s, Drehzahlen am Anfang und Ende. */
class GearPart(val ratio: Double, val from: Double, var to: Double, val first: Double, var last: Double) {
    var gear: Int? = null
}

/** Die Drehzahl, ab der der nächste Gang mehr Zug bringt. late heißt: Das tritt im gemessenen Bereich nicht ein. */
class BestShift(val rpm: Int, val kmh: Double, val late: Boolean)

class Shift(val from: Int?, val to: Int?, val ratios: Pair<Double, Double>, val kmh: Double, val rpm: Double, val load: Double?, val seconds: Double, val best: BestShift?)

/** build = Sekunden vom Gasgeben bis 90 % des höchsten Drucks, null, wenn sich das nicht messen ließ. */
class BoostInfo(val max: Double, val rpm: Double, val build: Double?, val buildRpm: Double?)

enum class CheckState { GOOD, WATCH, BAD }

enum class CheckKey { CODES, MIX, MIX_GOAL, TRIM, TRIM_FULL, RETARD, BOOST_GOAL, THROTTLE, TORQUE_GOAL, RAIL, COOLANT, OIL, INTAKE, CAT, EXHAUST, VOLT, TREND }

/** Hinweis zum Zustand. extra ist der zweite Wert, etwa die Drehzahl oder der Anfangswert, count wie oft oder aus wie vielen Fahrten. */
class Check(val key: CheckKey, val state: CheckState, val value: Double, val extra: Double = 0.0, val codes: List<String> = emptyList(), val count: Int = 0)

/** Schaltpunkt für die Empfehlung: Drehzahl und Tempo, ab denen der nächste Gang mehr Zug bringt. */
class ShiftPoint(val gear: Int, val rpm: Int, val kmh: Double)

class EngineInfo(
    val lag: Double, val parts: List<GearPart>, val torque: List<RpmPoint>, val power: List<RpmPoint>,
    /** Drehzahlbereich mit fast vollem Drehmoment */
    val plateau: Pair<Int, Int>?,
    /** false = Drehmoment aus Beschleunigung und Gewicht geschätzt */
    val measured: Boolean,
    val shifts: List<Shift>, val shiftTime: Double?, val boost: BoostInfo?, val checks: List<Check>,
) {
    val peakTorque get() = torque.maxByOrNull { it.value }
    val peakPower get() = power.maxByOrNull { it.value }
}

class HeatEffect(val per10: Double, val count: Int)

/** Zeit und Tempo nach einer Strecke. */
class DistanceTime(val seconds: Double, val kmh: Double)

/** Motoranalyse nach einem Lauf, gleich wie motor.js in der iPhone-App. Rechnet nur mit gespeicherten Werten, nie live. */
object Motor {

    private const val PS = 7023.5 // Nm · U/min je PS
    private const val FULL = 90 // % Gaspedal, ab hier gilt Vollgas
    private const val BIN = 250 // U/min
    private const val G = 9.81
    private const val STEP = 0.1
    private const val RETARD = 4.0 // °, so weit nimmt ein gesunder Motor bei Vollgas nichts zurück
    const val QUARTER_MILE = 402.336 // m

    /** So weit schwankt das Verhältnis innerhalb eines Gangs. Bei wenig Tempo wiegt der Messfehler mehr. */
    private fun within(kmh: Double) = 0.04 + 1.2 / kmh

    private fun median(list: List<Double>) = list.sorted()[list.size / 2]

    /** Wert einer Reihe zur Zeit t, null außerhalb. */
    private fun List<ObdPoint>?.at(t: Double): Double? {
        if (isNullOrEmpty() || t < first().t || t > last().t) return null
        if (size == 1) return first().value
        var i = 1
        while (i < size - 1 && this[i].t < t) i++
        val a = this[i - 1]
        val b = this[i]
        return if (b.t > a.t) a.value + (b.value - a.value) * (t - a.t) / (b.t - a.t) else b.value
    }

    /** Wert der Kurve an einer Drehzahl, null außerhalb. */
    fun curveAt(curve: List<RpmPoint>, rpm: Double) = curve.torqueAt(rpm)

    private fun List<RpmPoint>.torqueAt(rpm: Double): Double? {
        if (isEmpty() || rpm < first().rpm || rpm > last().rpm) return null
        if (size == 1) return first().value
        var i = 1
        while (i < size - 1 && this[i].rpm < rpm) i++
        val a = this[i - 1]
        val b = this[i]
        return if (b.rpm > a.rpm) a.value + (b.value - a.value) * (rpm - a.rpm) / (b.rpm - a.rpm) else b.value
    }

    /** Der zuletzt gemeldete Wert, für seltene Messwerte. */
    private fun List<ObdPoint>.before(t: Double): Double? = (lastOrNull { it.t <= t } ?: firstOrNull())?.value

    private fun speedAt(curve: List<Float>, t: Double): Double? {
        val i = t / STEP
        val low = floor(i).toInt()
        if (i < 0 || low >= curve.size - 1) return null
        return curve[low] + (curve[low + 1] - curve[low]) * (i - low)
    }

    private class Data(val curve: List<Float>, val obd: Map<ObdValue, List<ObdPoint>>) {
        val rpm = obd.getValue(ObdValue.RPM)
        operator fun get(key: ObdValue) = obd[key]

        /** Gleichbleibende Werte sind nur mit Anfang und Ende gespeichert. Hier stehen sie wieder zu jeder gemeldeten Drehzahl. */
        fun dense(key: ObdValue) = rpm.mapNotNull { p -> obd[key].at(p.t)?.let { ObdPoint(p.t, it) } }
        fun full(t: Double) = obd[ObdValue.PEDAL]?.let { (it.at(t) ?: 0.0) >= FULL } ?: true
    }

    /** Um wie viele Sekunden die Fahrzeugdaten nachgehen. Das Autotempo muss zur gemessenen Kurve passen. */
    private fun lagOf(data: Data): Double {
        val rows = data[ObdValue.CAR].orEmpty().filter { it.value > 10 }
        var best = 0.1
        var least = Double.MAX_VALUE
        var span = 0.0
        for (step in 0..25) {
            val lag = step * 0.02
            val pairs = rows.mapNotNull { p -> speedAt(data.curve, p.t - lag)?.takeIf { it > 10 }?.let { p.value to it } }
            if (pairs.size < 8) continue
            // Ausgleichsgerade, denn Autos runden das Tempo ab und zählen den Reifenumfang anders
            val mc = pairs.sumOf { it.first } / pairs.size
            val mv = pairs.sumOf { it.second } / pairs.size
            val factor = pairs.sumOf { (c, v) -> (c - mc) * (v - mv) } / max(1e-6, pairs.sumOf { (_, v) -> (v - mv) * (v - mv) })
            val error = pairs.sumOf { (c, v) -> (c - mc - factor * (v - mv)).let { it * it } } / pairs.size
            if (error < least) {
                least = error
                best = lag
                span = pairs.maxOf { it.second } - pairs.minOf { it.second }
            }
        }
        return if (span > 20) best else 0.1
    }

    /** gears = gelernte Verhältnisse des Autos. */
    private fun gearParts(data: Data, lag: Double, gears: List<GearRatio>): List<GearPart> {
        class P(val t: Double, val rpm: Double, val kmh: Double)

        val points = data.rpm.mapNotNull { p -> speedAt(data.curve, p.t - lag)?.let { P(p.t, p.value, it) } }.filter { it.kmh > 8 && it.rpm > 1000 }
        val parts = ArrayList<GearPart>()
        val open = ArrayList<P>()
        fun close() {
            if (open.size >= 3) {
                val ratio = open.sumOf { it.rpm } / open.sumOf { it.kmh }
                val before = parts.lastOrNull()
                if (before != null && abs(ratio / before.ratio - 1) < 0.08) {
                    before.to = open.last().t
                    before.last = open.last().rpm
                } else {
                    parts += GearPart(ratio, open.first().t, open.last().t, open.first().rpm, open.last().rpm)
                }
            }
            open.clear()
        }
        for (p in points) {
            if (open.isNotEmpty() && abs(p.rpm / p.kmh / open.sumOf { it.rpm } * open.sumOf { it.kmh } - 1) > within(p.kmh)) close()
            open += p
        }
        close()
        // Nummern aus den gelernten Verhältnissen, ersatzweise beginnt ein Lauf aus dem Stand im ersten Gang
        val sure = gears.filter { it.seen >= 3 }.map { it.ratio }
        val names = GearBox.numbers(sure)
        var before: GearPart? = null
        for (part in parts) {
            val near = sure.indexOfFirst { abs(part.ratio / it - 1) < 0.07 }
            part.gear = if (near >= 0) names[near] else null
            val old = before
            if (part.gear == null && old != null) {
                val step = old.ratio / part.ratio
                val was = old.gear
                if (was != null && step < GearBox.JUMP && step > 1 / GearBox.JUMP) part.gear = was + if (step > 1) 1 else -1
            } else if (part.gear == null && data.curve[0] < 3 && part.ratio >= GearBox.FIRST) {
                part.gear = 1
            }
            before = part
        }
        return parts
    }

    /** Drehmoment ohne Angabe des Autos: aus Beschleunigung und Gewicht, grob. */
    private fun torqueFromDriving(curve: List<Float>, kg: Double?, rpm: Double, t: Double): Double? {
        val a = speedAt(curve, t - 0.3) ?: return null
        val b = speedAt(curve, t + 0.3) ?: return null
        val kmh = speedAt(curve, t) ?: return null
        if (kg == null || kg <= 0 || kmh < 20) return null
        val v = kmh / 3.6
        val force = kg * 1.08 * ((b - a) / 3.6 / 0.6) + 0.42 * v * v + 0.012 * kg * G
        return force * v / 0.88 / (rpm * PI / 30)
    }

    private fun torqueCurve(data: Data, parts: List<GearPart>, lag: Double, kg: Double?): List<RpmPoint> {
        fun wanted(t: Double) = if (data[ObdValue.PEDAL] != null) data.full(t) else data[ObdValue.LOAD]?.let { (it.before(t) ?: 0.0) >= 80 } ?: true
        val torque = data[ObdValue.TORQUE]
        val bins = sortedMapOf<Int, MutableList<Double>>()
        for (p in data.rpm) {
            if (parts.none { p.t >= it.from && p.t <= it.to } || !wanted(p.t)) continue
            val nm = (if (torque != null) torque.at(p.t) else torqueFromDriving(data.curve, kg, p.value, p.t - lag)) ?: continue
            if (nm > 0) bins.getOrPut(floor(p.value / BIN + 0.5).toInt() * BIN) { ArrayList() } += nm
        }
        val rows = bins.map { (rpm, list) -> RpmPoint(rpm, list.average()) }
        if (rows.size < 4) return emptyList()
        return rows.mapIndexed { i, p ->
            if (i > 0 && i < rows.size - 1) RpmPoint(p.rpm, (rows[i - 1].value + 2 * p.value + rows[i + 1].value) / 4) else p
        }
    }

    private fun bestShift(curve: List<RpmPoint>, from: Double, to: Double): BestShift {
        val top = curve.last().rpm
        var rpm = max(2000, curve.maxBy { it.value }.rpm)
        while (rpm <= top) {
            val after = curve.torqueAt(rpm * to / from)
            if (after != null && after * to >= curve.torqueAt(rpm.toDouble())!! * from) return BestShift(rpm, rpm / from, false)
            rpm += 50
        }
        return BestShift(top, top / from, true)
    }

    private fun shiftsOf(data: Data, parts: List<GearPart>, lag: Double, torque: List<RpmPoint>): List<Shift> {
        val spacing = median(data.rpm.zipWithNext { a, b -> b.t - a.t })
        return parts.zipWithNext().filter { (a, b) -> b.ratio <= a.ratio }.map { (a, b) ->
            val load = data[ObdValue.LOAD]
            val pedal = data[ObdValue.PEDAL]
            Shift(
                a.gear, b.gear, a.ratio to b.ratio, speedAt(data.curve, a.to - lag) ?: 0.0, a.last, if (load != null) load.before(a.to) else pedal.at(a.to),
                max(0.0, b.from - a.to - spacing), if (torque.isEmpty()) null else bestShift(torque, a.ratio, b.ratio)
            )
        }
    }

    private fun boostOf(data: Data): BoostInfo? {
        val boost = data[ObdValue.BOOST] ?: return null
        val top = boost.maxBy { it.value }
        if (top.value < 0.2) return null
        val rpm = data.rpm.at(top.t) ?: data.rpm.last().value
        val go = data[ObdValue.PEDAL]?.find { it.value >= FULL }?.t ?: return BoostInfo(top.value, rpm, null, null)
        val before = boost.at(go) ?: boost.first().value
        val there = boost.find { it.t >= go && it.value >= 0.9 * top.value }
        if (before >= 0.5 * top.value || there == null) return BoostInfo(top.value, rpm, null, null)
        return BoostInfo(top.value, rpm, there.t - go, data.rpm.at(there.t))
    }

    /** Stelle bei Vollgas, an der der Zündwinkel kurz einbricht, als Grad, Drehzahl und Anzahl. Beim Schalten ist das normal. */
    private fun retardOf(data: Data, parts: List<GearPart>): Triple<Double, Double, Int>? {
        if (data[ObdValue.TIMING] == null) return null
        val all = data.dense(ObdValue.TIMING)
        var worst = 0.0 to 0.0
        var count = 0
        var last = -9.0
        for (part in parts) {
            val rows = all.filter { it.t > part.from + 0.4 && it.t < part.to - 0.15 && data.full(it.t) }
            fun high(from: Double, to: Double) = rows.filter { it.t in from..to }.maxOfOrNull { it.value } ?: -99.0
            for (p in rows) {
                val drop = min(high(p.t - 1, p.t), high(p.t, p.t + 1)) - p.value
                if (drop > worst.first) worst = drop to (data.rpm.at(p.t) ?: 0.0)
                // Einbrüche kurz hintereinander zählen als einer
                if (drop >= RETARD) {
                    if (p.t - last > 0.5) count++
                    last = p.t
                }
            }
        }
        return Triple(worst.first, worst.second, count)
    }

    private class Span(rows: List<Double>) {
        val first = rows.first()
        val min = rows.min()
        val max = rows.max()
        val mean = rows.average()
    }

    private fun span(rows: List<ObdPoint>?) = rows?.takeIf { it.isNotEmpty() }?.let { list -> Span(list.map { it.value }) }

    /** Nur bei Vollgas und nicht beim Schalten. */
    private fun fullRows(data: Data, key: ObdValue, parts: List<GearPart>) =
        if (data[key] == null) emptyList() else data.dense(key).filter { p -> data.full(p.t) && parts.any { p.t > it.from + 0.5 && p.t < it.to } }

    private fun fullSpan(data: Data, key: ObdValue, parts: List<GearPart>) = span(fullRows(data, key, parts))

    /** Wie weit der Istwert bei Vollgas im Mittel unter der Vorgabe bleibt, als Abstand und Vorgabe. Der Aufbau am Anfang zählt nicht. */
    private fun shortfall(data: Data, goal: ObdValue, real: ObdValue, parts: List<GearPart>): Pair<Double, Double>? {
        val go = data[ObdValue.PEDAL]?.find { it.value >= FULL }?.t ?: 0.0
        val pairs = fullRows(data, goal, parts).filter { it.t > go + 1.5 }.mapNotNull { p -> data[real].at(p.t)?.let { p.value to it } }
        return if (pairs.size < 3) null else pairs.sumOf { it.first - it.second } / pairs.size to pairs.sumOf { it.first } / pairs.size
    }

    private fun grade(v: Double, watch: Double, bad: Double) = if (v >= bad) CheckState.BAD else if (v >= watch) CheckState.WATCH else CheckState.GOOD

    private fun checksOf(data: Data, parts: List<GearPart>, fuel: String?, codes: List<String>?): List<Check> {
        val list = ArrayList<Check>()
        fun add(key: CheckKey, state: CheckState, value: Double, extra: Double = 0.0) = list.add(Check(key, state, value, extra))
        fun pick(bad: Boolean, watch: Boolean) = if (bad) CheckState.BAD else if (watch) CheckState.WATCH else CheckState.GOOD
        if (codes != null) list += Check(CheckKey.CODES, if (codes.isEmpty()) CheckState.GOOD else CheckState.BAD, codes.size.toDouble(), codes = codes)
        val petrol = fuel != "D"
        val mix = fullSpan(data, ObdValue.MIX, parts)
        if (mix != null && petrol) add(CheckKey.MIX, grade(mix.max, 1.03, 1.1), mix.max)
        val goal = fullSpan(data, ObdValue.LAMBDA, parts)
        if (mix != null && goal != null) add(CheckKey.MIX_GOAL, grade(abs(mix.mean - goal.mean), 0.05, 0.1), mix.mean, goal.mean)
        val trim = span(data[ObdValue.TRIM_LONG])
        if (trim != null) add(CheckKey.TRIM, grade(abs(trim.mean), 10.0, 18.0), trim.mean)
        if (petrol) fullSpan(data, ObdValue.TRIM_SHORT, parts)?.let {
            val both = it.mean + (trim?.mean ?: 0.0)
            add(CheckKey.TRIM_FULL, grade(abs(both), 10.0, 18.0), both)
        }
        if (petrol) retardOf(data, parts)?.let { (drop, rpm, count) -> list += Check(CheckKey.RETARD, grade(drop, RETARD, 9.0), drop, rpm, count = count) }
        shortfall(data, ObdValue.BOOST_GOAL, ObdValue.BOOST, parts)?.let { (gap, goal) -> if (goal > 0.2) add(CheckKey.BOOST_GOAL, grade(gap, 0.12, 0.3), goal - gap, goal) }
        if (petrol) fullSpan(data, ObdValue.THROTTLE, parts)?.let { add(CheckKey.THROTTLE, grade(it.max - it.min, 20.0, 45.0), it.min, it.max) }
        shortfall(data, ObdValue.TORQUE_GOAL, ObdValue.TORQUE, parts)?.let { (gap, goal) -> if (goal > 0) add(CheckKey.TORQUE_GOAL, grade(gap / goal, 0.12, 9.0), goal - gap, goal) }
        fullSpan(data, ObdValue.RAIL, parts)?.let { add(CheckKey.RAIL, grade(1 - it.min / max(1.0, it.max), 0.35, 0.6), it.min, it.max) }
        span(data[ObdValue.COOLANT])?.let { add(CheckKey.COOLANT, pick(it.max >= 118, it.max >= 108 || it.min < 70), it.max, it.min) }
        span(data[ObdValue.OIL])?.let { add(CheckKey.OIL, pick(it.max >= 145, it.max >= 130 || it.min < 70), it.max, it.min) }
        span(data[ObdValue.INTAKE])?.let { add(CheckKey.INTAKE, grade(it.max, 55.0, 75.0), it.max, it.first) }
        val cat = max(span(data[ObdValue.CAT_FRONT])?.max ?: 0.0, span(data[ObdValue.CAT_REAR])?.max ?: 0.0)
        if (cat > 0) add(CheckKey.CAT, grade(cat, 930.0, 1000.0), cat)
        span(data[ObdValue.EXHAUST])?.let { add(CheckKey.EXHAUST, grade(it.max, 950.0, 1050.0), it.max) }
        span(data[ObdValue.VOLT])?.let { add(CheckKey.VOLT, pick(it.min < 11.5 || it.max > 15.5, it.min < 12.2 || it.max > 15.1), it.min, it.max) }
        return list
    }

    /** Ob sich der Lauf auswerten lässt. */
    fun hasEngine(run: SavedRun) = (run.info.obd[ObdValue.RPM]?.size ?: 0) > 5 && !run.brakes

    /** kg = Gewicht mit Fahrer, codes = gespeicherte Fehler, null = unbekannt, gears = gelernte Verhältnisse des Autos. Mit ccm zieht die App die eigene Reibung des Motors vom gemeldeten Drehmoment ab. */
    fun analyse(
        curve: List<Float>, obd: Map<ObdValue, List<ObdPoint>>, kg: Double? = null, fuel: String? = null, codes: List<String>? = null,
        gears: List<GearRatio> = emptyList(), ccm: Int = 0
    ): EngineInfo {
        val rpms = obd[ObdValue.RPM]
        val torques = obd[ObdValue.TORQUE]
        val data = Data(curve, if (ccm <= 0 || torques == null) obd else obd + (ObdValue.TORQUE to torques.map { p ->
            ObdPoint(p.t, Obd.withoutFriction(mapOf(ObdValue.TORQUE to p.value), ccm, rpms.at(p.t)).getValue(ObdValue.TORQUE))
        }))
        val lag = lagOf(data)
        val parts = gearParts(data, lag, gears)
        val torque = torqueCurve(data, parts, lag, kg)
        val most = torque.maxOfOrNull { it.value } ?: 0.0
        val wide = torque.filter { it.value >= 0.97 * most }.map { it.rpm }
        val shifts = shiftsOf(data, parts, lag, torque)
        return EngineInfo(
            lag, parts, torque, torque.map { RpmPoint(it.rpm, it.value * it.rpm / PS) }, if (wide.isEmpty()) null else wide.min() to wide.max(),
            data[ObdValue.TORQUE] != null, shifts, if (shifts.isEmpty()) null else shifts.map { it.seconds }.average(), boostOf(data),
            checksOf(data, parts, fuel, codes)
        )
    }

    /** Leistung gegenüber den Fahrten davor mit demselben Umbau. earlier = ihre PS. null bei weniger als drei. */
    fun trendCheck(ps: Double?, earlier: List<Double>): Check? {
        if (ps == null || earlier.size < 3) return null
        val change = ps / median(earlier) - 1
        return Check(CheckKey.TREND, grade(-change, 0.06, 0.12), change * 100, count = earlier.size)
    }

    /** Schaltpunkte für die Empfehlung während der Fahrt, aus den gelernten Gängen, ergänzt um die Schaltvorgänge der Fahrt. */
    fun shiftPoints(info: EngineInfo, gears: List<GearRatio>): List<ShiftPoint> {
        if (info.torque.isEmpty()) return emptyList()
        val found = sortedMapOf<Int, Pair<Double, Double>>()
        for (shift in info.shifts) if (shift.from != null && shift.to == shift.from + 1) found[shift.from] = shift.ratios
        val sure = gears.filter { it.seen >= 3 }.map { it.ratio }
        val names = GearBox.numbers(sure)
        for (i in 1 until sure.size) {
            val gear = names[i - 1]
            if (gear != null && names[i] != null) found[gear] = sure[i - 1] to sure[i]
        }
        return found.map { (gear, ratios) -> bestShift(info.torque, ratios.first, ratios.second).let { ShiftPoint(gear, it.rpm, rounded(it.kmh, 1)) } }
    }

    /** Zeit und Tempo nach einer Strecke aus dem Stand, null, wenn der Lauf kürzer ist oder rollend begann. */
    fun distanceTime(curve: List<Float>, meters: Double = QUARTER_MILE): DistanceTime? {
        if (curve[0] >= 3) return null
        var way = 0.0
        for (i in 1 until curve.size) {
            val step = (curve[i] + curve[i - 1]) / 7.2 * STEP
            if (way + step >= meters) {
                val share = (meters - way) / step
                return DistanceTime((i - 1 + share) * STEP, curve[i - 1] + (curve[i] - curve[i - 1]) * share)
            }
            way += step
        }
        return null
    }

    /** Wie die Leistung mit wärmerer Ansaugluft nachlässt, aus Paaren von Lufttemperatur und PS. null bei zu wenig Auswahl. */
    fun heatEffect(entries: List<Pair<Double, Double>>): HeatEffect? {
        if (entries.size < 3 || entries.maxOf { it.first } - entries.minOf { it.first } < 6) return null
        val mx = entries.sumOf { it.first } / entries.size
        val my = entries.sumOf { it.second } / entries.size
        val slope = entries.sumOf { (x, y) -> (x - mx) * (y - my) } / entries.sumOf { (x) -> (x - mx) * (x - mx) }
        return HeatEffect(slope * 10, entries.size)
    }

    /** Vorschlag für den Vergleich: der beste Lauf mit anderem Umbau, sonst der beste andere. value ist kleiner bei besseren Läufen. */
    fun partnerFor(run: SavedRun, runs: List<SavedRun>, value: (SavedRun) -> Double?): SavedRun? {
        val others = runs.filter { it.time != run.time && hasEngine(it) && it.info.demo == run.info.demo && value(it) != null }
        return others.filter { it.info.car?.mod != run.info.car?.mod }.ifEmpty { others }.minByOrNull { value(it)!! }
    }
}
