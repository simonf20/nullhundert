package de.nullhundert.app

import androidx.annotation.StringRes
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Punkt einer Kurve über der Drehzahl, bei Elektroautos über dem Tempo in km/h. */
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
    val details: List<DetailGroup> = emptyList(),
    /** Elektroauto ohne Drehzahl: Die Kurven stehen über dem Tempo, das Drehmoment ist das am Rad. */
    val electric: Boolean = false,
    /** false = nicht mit Vollgas gemessen, dann liegt die Kurve womöglich zu niedrig */
    val full: Boolean = true,
    /** Das Auto meldet kein Drehmoment, und das Gewicht fehlt */
    val weightless: Boolean = false,
    /** Höchster gemeldeter Wert des Gaspedals in %, null ohne Angabe */
    val pedal: Double? = null,
) {
    val peakTorque get() = torque.maxByOrNull { it.value }
    val peakPower get() = power.maxByOrNull { it.value }

    /** Höchste Leistung in PS, nur bei Vollgas. Sonst taugt sie nicht für den Vergleich mit anderen Fahrten. */
    val fullPower get() = peakPower?.value?.takeIf { full }
}

/** Ein Wert der Einzelheiten, etwa der höchste Ladedruck. */
class Detail(@param:StringRes val name: Int, val value: Double, val unit: String, val digits: Int)

/** partial = Die Fahrt kam nicht auf Volllast, die Werte stammen aus der ganzen Beschleunigung */
class DetailGroup(@param:StringRes val title: Int, val items: List<Detail>, val partial: Boolean = false)

class HeatEffect(val per10: Double, val count: Int)

/** Zeit und Tempo nach einer Strecke. */
class DistanceTime(val seconds: Double, val kmh: Double)

/** Motoranalyse nach einem Lauf, gleich wie motor.js in der iPhone-App. Rechnet nur mit gespeicherten Werten, nie live. */
object Motor {

    private const val PS = 7023.5 // Nm · U/min je PS
    private const val ENOUGH = 3 // so viele Werte braucht ein Mittel oder ein kleinster Wert
    private const val FULL = 85 // % vom Weg des Gaspedals, ab hier gilt Vollgas
    private const val BIN = 250 // U/min
    private const val G = 9.81
    private const val STEP = 0.1
    private const val RETARD = 4.0 // °, so weit nimmt ein gesunder Motor bei Vollgas nichts zurück
    const val QUARTER_MILE = 402.336 // m

    /** So weit schwankt das Verhältnis innerhalb eines Gangs. Bei wenig Tempo wiegt der Messfehler mehr. */
    private fun within(kmh: Double) = 0.04 + 1.2 / kmh

    private fun median(list: List<Double>) = list.sorted()[list.size / 2]

    /** Wert einer Reihe zur Zeit t, null außerhalb. */
    /** Wert einer Reihe zu einer Zeit, null ohne Werte */
    fun valueAt(rows: List<ObdPoint>, t: Double) = rows.at(t)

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
        val sure = GearBox.surely(gears, 3).map { it.ratio }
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

    /**
     * Fahrzeugdaten eines Laufs mit nachgerechnetem Gang. Während der Fahrt kennt die App die Übersetzungen womöglich noch nicht.
     * Hinterher zeigt jeder Sprung von Drehzahl zu Tempo einen Gangwechsel, gezählt wird ab dem Anfahren oder nach den gelernten Verhältnissen.
     */
    fun withGears(run: SavedRun, gears: List<GearRatio>): Map<ObdValue, List<ObdPoint>> {
        val obd = run.info.obd
        if (!hasRpm(run) || run.car?.fuel == "E") return obd
        val data = Data(run.result.curve, obd)
        val rows = gearParts(data, lagOf(data), gears).flatMap { p -> p.gear?.let { listOf(ObdPoint(p.from, it.toDouble()), ObdPoint(p.to, it.toDouble())) }.orEmpty() }
        return if (rows.isEmpty()) obd else obd + (ObdValue.GEAR to rows)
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

    /**
     * Viele Autos melden am Gaspedal die Spannung des Fühlers, etwa 15 % ohne und 80 % mit Vollgas. Dann rechnet die App auf 0 bis 100 % um.
     * Wer nie richtig Gas gab, soll dabei nicht auf Vollgas kommen. Sind die Stellungen angelernt (taught), gelten nur sie, siehe PedalTeacher.
     */
    private fun pedalOf(rows: List<ObdPoint>, range: List<Double>, taught: Pair<Double, Double>?): List<ObdPoint> {
        if (rows.isEmpty()) return rows
        if (taught != null) return taught(rows, taught)
        // range = kleinster und größter Wert, den das Auto je gemeldet hat. Daran zeigt sich, wo bei ihm der Anschlag liegt.
        val all = rows.map { it.value } + range
        val low = all.min()
        val high = all.max()
        val offset = low >= 5 && low < 30
        if (high >= 92 || high < if (offset) 65 else 75) return rows
        val zero = if (offset) low else 0.0
        return rows.map { ObdPoint(it.t, max(0.0, (it.value - zero) / (high - zero) * 100)) }
    }

    /** Pedalweg nach dem Anlernen */
    fun taught(rows: List<ObdPoint>, range: Pair<Double, Double>) = rows.map { ObdPoint(it.t, PedalTeacher.share(range, it.value)) }

    /** Ob sich an den Werten der Anschlag des Pedals erkennen lässt, siehe pedalOf. */
    fun pedalKnown(range: List<Double>) = range.isNotEmpty() && range.max() >= if (range.min() >= 5 && range.min() < 30) 65 else 75

    /** Zusammenhängende Anstiege der Drehzahl. Fällt sie, hat das Getriebe geschaltet oder der Fuß ist vom Gas. Den Gang braucht es dafür nicht. */
    private fun risesOf(rows: List<ObdPoint>): List<GearPart> {
        val list = ArrayList<GearPart>()
        val open = ArrayList<ObdPoint>()
        fun close() {
            if (open.size >= 3 && open.last().value - open.first().value >= 700) list += GearPart(0.0, open.first().t, open.last().t, open.first().value, open.last().value)
            open.clear()
        }
        for (row in rows) {
            val before = open.lastOrNull()
            if (row.value < 1200 || (before != null && (row.value < before.value - max(80.0, before.value * 0.03) || row.t - before.t > 2))) close()
            if (row.value >= 1200) open += row
        }
        close()
        return list
    }

    /**
     * Drehmoment über der Drehzahl aus allen Anstiegen der Drehzahl, dazu, ob es Vollgas war.
     * Zuerst zählt nur Vollgas. Reicht das nicht, nimmt die App alle Anstiege, dann ist die Kurve womöglich zu niedrig.
     * Ohne brauchbaren Anstieg zählt jeder Messwert, denn eine Kurve soll es immer geben.
     */
    private fun torqueCurve(data: Data, lag: Double, kg: Double?): Pair<List<RpmPoint>, Boolean> {
        fun wide(t: Double) = if (data[ObdValue.PEDAL] != null) data.full(t) else data[ObdValue.LOAD]?.let { (it.before(t) ?: 0.0) >= 80 } ?: true
        val torque = data[ObdValue.TORQUE]
        val rises = risesOf(data.rpm)
        fun collect(all: Boolean, spans: List<GearPart> = rises, fewest: Int = 4): List<RpmPoint> {
            val pulling = torque != null || all // die Schätzung schwankt, bei Vollgas zählt darum ihr Mittel
            val bins = sortedMapOf<Int, MutableList<Double>>()
            for (rise in spans) {
                var last: Double? = null
                for (p in data.rpm) {
                    if (p.t < rise.from || p.t > rise.to || (!all && !wide(p.t))) continue
                    val nm = (if (torque != null) torque.at(p.t) else torqueFromDriving(data.curve, kg, p.value, p.t - lag)) ?: continue
                    // Kurz vor dem Schalten nimmt das Getriebe Drehmoment weg
                    if (nm <= 0 || (p.t == rise.to && nm < 0.8 * (last ?: 0.0))) continue
                    last = nm
                    bins.getOrPut(floor(p.value / BIN + 0.5).toInt() * BIN) { ArrayList() } += nm
                }
            }
            // Mehrere Gänge kommen an derselben Drehzahl vorbei. Es zählen die, in denen der Motor zieht. Ganz wenig Drehmoment gehört noch zum Gasgeben oder Schalten.
            val top = bins.values.maxOfOrNull { it.max() } ?: 0.0
            val rows = bins.map { (rpm, list) -> RpmPoint(rpm, if (!pulling) list.average() else list.filter { it >= 0.85 * list.max() }.average()) }
                .filter { !pulling || it.value > 0.3 * top }
            if (rows.size < fewest) return emptyList()
            return rows.mapIndexed { i, p ->
                val a = rows.getOrNull(i - 1)?.takeIf { p.rpm - it.rpm <= 2 * BIN }
                val b = rows.getOrNull(i + 1)?.takeIf { it.rpm - p.rpm <= 2 * BIN }
                if (a != null && b != null) RpmPoint(p.rpm, (a.value + 2 * p.value + b.value) / 4) else p
            }
        }
        val best = collect(false)
        if (best.isNotEmpty()) return best to true
        return collect(true).ifEmpty { collect(true, listOf(GearPart(0.0, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, 0.0, 0.0)), 2) } to false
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
        var seen = 0
        for (part in parts) {
            val rows = all.filter { it.t > part.from + 0.4 && it.t < part.to - 0.15 && data.full(it.t) }
            seen += rows.size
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
        return if (seen < ENOUGH) null else Triple(worst.first, worst.second, count)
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

    private fun fullSpan(data: Data, key: ObdValue, parts: List<GearPart>) = span(fullRows(data, key, parts).takeIf { it.size >= ENOUGH })

    /** Dasselbe ohne Vollgas, für Fahrten bei Teillast. */
    private fun partSpan(data: Data, key: ObdValue, parts: List<GearPart>) =
        if (data[key] == null) null else span(data.dense(key).filter { p -> parts.any { p.t > it.from + 0.3 && p.t < it.to } }.takeIf { it.size >= ENOUGH })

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
        span(data[ObdValue.VOLT])?.let { list += voltCheck(it) }
        return list
    }

    private fun voltCheck(v: Span) = Check(
        CheckKey.VOLT, if (v.min < 11.5 || v.max > 15.5) CheckState.BAD else if (v.min < 12.2 || v.max > 15.1) CheckState.WATCH else CheckState.GOOD, v.min, v.max
    )

    /**
     * Einzelheiten neben Leistung und Ladedruck. Nur was das Auto gemeldet hat.
     * Einen Klopfsensor gibt keine OBD-Norm aus. Kurze Einbrüche im Zündwinkel bei Vollgas sind das, was davon zu sehen ist.
     */
    private fun detailsOf(data: Data, parts: List<GearPart>, fuel: String?, size: Int, outer: Double?, nm: Double?): List<DetailGroup> {
        // Kam die Fahrt nicht auf Volllast, zählt die ganze Beschleunigung. Die Seite nennt das dann.
        val some = HashSet<ObdValue>()
        fun full(key: ObdValue) = fullSpan(data, key, parts) ?: partSpan(data, key, parts)?.also { some += key }
        fun partly(vararg keys: ObdValue) = keys.any { it in some }
        fun turn(rpm: Double) = (rpm / 50).roundToInt() * 50.0
        val rpm = ObdValue.RPM.unit
        val boost = boostOf(data)
        val push = shortfall(data, ObdValue.BOOST_GOAL, ObdValue.BOOST, parts)?.takeIf { boost != null && it.second > 0.2 }
        val retard = if (fuel != "D") retardOf(data, parts) else null
        val timing = full(ObdValue.TIMING)
        val mix = full(ObdValue.MIX)
        val rail = full(ObdValue.RAIL)
        val short = full(ObdValue.TRIM_SHORT)
        val long = span(data[ObdValue.TRIM_LONG])
        val intake = span(data[ObdValue.INTAKE])
        val wish = shortfall(data, ObdValue.TORQUE_GOAL, ObdValue.TORQUE, parts)?.takeIf { it.second > 0 }
        val aim = shortfall(data, ObdValue.RAIL_GOAL, ObdValue.RAIL, parts)
        // Kennwerte wie auf dem Prüfstand. Rechnen mit den Rohwerten zur selben Zeit, bei Volllast oder sonst in der ganzen Beschleunigung.
        fun during(key: ObdValue): List<ObdPoint> {
            val rows = fullRows(data, key, parts)
            if (rows.size >= ENOUGH || data[key] == null) return rows
            some += key
            return data.dense(key).filter { p -> parts.any { p.t > it.from + 0.3 && p.t < it.to } }
        }
        fun ratioOf(rows: List<ObdPoint>, by: (ObdPoint) -> Double?) = rows.mapNotNull(by).filter { it.isFinite() && it > 0 }.takeIf { it.size >= ENOUGH }?.average()
        val litres = size / 1000.0
        // g/kWh aus l/h und kW, Dichte von Benzin oder Diesel
        val thirst = ratioOf(during(ObdValue.FUEL)) { p ->
            val torque = data[ObdValue.TORQUE].at(p.t)
            val turns = data.rpm.at(p.t)
            if (torque == null || turns == null) null else p.value * (if (fuel == "D") 835 else 745) / (torque * turns / 9549)
        }
        // Angesaugte Luft gegenüber der, die bei Ladedruck und Ladelufttemperatur in den Hubraum passt
        val warm = data[ObdValue.INTAKE]
        val breath = if (size <= 0 || warm == null) null else ratioOf(during(ObdValue.MAF)) { p ->
            val pressure = data[ObdValue.BOOST].at(p.t)
            val turns = data.rpm.at(p.t)
            val heat = warm.before(p.t)
            if (pressure == null || turns == null || heat == null) null else {
                val density = ((outer ?: 1000.0) / 1000 + pressure) * 1e5 / (287 * (273 + heat)) // kg/m³
                100 * p.value / (density * litres * turns / 120)
            }
        }
        val mixture = listOfNotNull(
            mix?.let { Detail(R.string.detail_lambda, it.mean, "", 2) }, mix?.let { Detail(R.string.detail_lambda_max, it.max, "", 2) },
            full(ObdValue.LAMBDA)?.let { Detail(R.string.obd_lambda, it.mean, "", 2) },
            if (short == null && long == null) null else Detail(R.string.detail_trim, (short?.mean ?: 0.0) + (long?.mean ?: 0.0), "%", 1)
        )
        val supply = listOfNotNull(
            rail?.let { Detail(R.string.detail_rail_min, it.min, "bar", 0) }, rail?.let { Detail(R.string.detail_rail_max, it.max, "bar", 0) },
            aim?.let { Detail(R.string.detail_goal, it.second, "bar", 0) }, aim?.let { Detail(R.string.detail_gap, -it.first, "bar", 0) },
            full(ObdValue.FUEL)?.let { Detail(R.string.detail_fuel, it.max, "l/h", 0) },
            data[ObdValue.FUEL]?.takeIf { it.size > 1 }?.let { rows -> Detail(R.string.detail_used, rows.zipWithNext { a, b -> (a.value + b.value) / 2 * (b.t - a.t) / 3.6 }.sum(), "ml", 0) },
            full(ObdValue.INJECT)?.let { Detail(R.string.obd_inject, it.mean, "°", 0) }
        )
        val apart = mixture.size > 1 && supply.size > 1 // Allein lohnt ein einzelner Wert keine Seite
        // Fällt der Druck bei hoher Drehzahl deutlich ab, ist der Lader an seiner Grenze
        val end = if (boost == null) null else data[ObdValue.BOOST].at(data.rpm.maxBy { it.value }.t - 0.2)?.takeIf { it > 0.2 }
        val outside = span(data[ObdValue.OUTSIDE])
        val gate = full(ObdValue.WASTEGATE)
        val air = listOfNotNull(
            full(ObdValue.MAF)?.let { Detail(R.string.detail_maf, it.max, "g/s", 0) }, full(ObdValue.FILL)?.let { Detail(R.string.detail_fill, it.max, "%", 0) },
            full(ObdValue.LOAD)?.let { Detail(R.string.detail_load, it.max, "%", 0) }, fullSpan(data, ObdValue.THROTTLE, parts)?.let { Detail(R.string.detail_throttle, it.min, "%", 0) }
        )
        val mixed = partly(ObdValue.MIX, ObdValue.LAMBDA, ObdValue.TRIM_SHORT)
        val supplied = partly(ObdValue.RAIL, ObdValue.FUEL, ObdValue.INJECT)
        val fumes = listOfNotNull(
            span(data[ObdValue.TURBINE])?.let { Detail(R.string.detail_turbine, it.max, "°C", 0) },
            span(data[ObdValue.EXHAUST])?.let { Detail(R.string.detail_exhaust, it.max, "°C", 0) },
            span(data[ObdValue.CAT_FRONT])?.let { Detail(R.string.detail_cat_front, it.max, "°C", 0) }, span(data[ObdValue.CAT_REAR])?.let { Detail(R.string.detail_cat_rear, it.max, "°C", 0) }
        )
        return listOf(
            DetailGroup(R.string.obd_boost, listOfNotNull(
                boost?.let { Detail(R.string.boost_max, it.max, "bar", 2) }, boost?.let { Detail(R.string.boost_at, turn(it.rpm), rpm, 0) },
                boost?.build?.let { Detail(R.string.boost_build, it, "s", 1) }, boost?.buildRpm?.let { Detail(R.string.boost_there, turn(it), rpm, 0) },
                push?.let { Detail(R.string.detail_goal, it.second, "bar", 2) }, push?.let { Detail(R.string.detail_gap, -it.first, "bar", 2) },
                end?.let { Detail(R.string.detail_end, it, "bar", 2) }, span(data[ObdValue.TURBO])?.let { Detail(R.string.detail_turbo, it.max, rpm, 0) },
                gate?.let { Detail(R.string.detail_wastegate, it.mean, "%", 0) }
            ), partly(ObdValue.WASTEGATE)),
            DetailGroup(R.string.check_torque_goal, wish?.let { (gap, goal) ->
                listOf(Detail(R.string.detail_actual, goal - gap, "Nm", 0), Detail(R.string.detail_goal, goal, "Nm", 0), Detail(R.string.detail_gap, -gap, "Nm", 0), Detail(R.string.detail_gap, -100 * gap / goal, "%", 1))
            }.orEmpty()),
            DetailGroup(R.string.detail_knock, listOfNotNull(
                retard?.let { Detail(R.string.detail_retard, it.first, "°", 1) }, retard?.takeIf { it.first >= RETARD }?.let { Detail(R.string.boost_at, turn(it.second), rpm, 0) },
                retard?.let { Detail(R.string.detail_retards, it.third.toDouble(), "", 0) },
                timing?.let { Detail(R.string.detail_timing, it.mean, "°", 1) }, timing?.let { Detail(R.string.detail_timing_min, it.min, "°", 1) }
            ), partly(ObdValue.TIMING)),
            DetailGroup(R.string.detail_mixture, if (apart) mixture else emptyList(), mixed), DetailGroup(R.string.detail_supply, if (apart) supply else emptyList(), supplied),
            DetailGroup(R.string.detail_mix, if (apart) emptyList() else mixture + supply, mixed || supplied),
            DetailGroup(R.string.detail_air, air, partly(ObdValue.MAF, ObdValue.FILL, ObdValue.LOAD)),
            DetailGroup(R.string.detail_heat, listOfNotNull(
                intake?.let { Detail(R.string.detail_intake, it.first, "°C", 0) }, intake?.let { Detail(R.string.detail_intake_rise, it.max - it.first, "°C", 0) },
                if (intake == null || outside == null) null else Detail(R.string.detail_above, intake.max - outside.mean, "°C", 0),
                span(data[ObdValue.COOLER])?.let { Detail(R.string.detail_cooler, it.max, "°C", 0) },
                span(data[ObdValue.COOLANT])?.let { Detail(R.string.detail_coolant, it.max, "°C", 0) }, span(data[ObdValue.OIL])?.let { Detail(R.string.detail_oil, it.max, "°C", 0) }
            ) + if (fumes.size > 1) emptyList() else fumes),
            DetailGroup(R.string.check_exhaust, fumes),
            DetailGroup(R.string.detail_figures, listOfNotNull(
                if (size > 0 && nm != null) Detail(R.string.detail_pressure, 0.12566 * nm / litres, "bar", 1) else null,
                breath?.let { Detail(R.string.detail_breath, it, "%", 0) }, thirst?.let { Detail(R.string.detail_thirst, it, "g/kWh", 0) }
            ), partly(ObdValue.MAF, ObdValue.FUEL)),
            DetailGroup(R.string.obd_volt, span(data[ObdValue.VOLT])?.let { listOf(Detail(R.string.detail_volt_min, it.min, "V", 1), Detail(R.string.detail_volt_max, it.max, "V", 1)) }.orEmpty())
        ).filter { it.items.size > 1 }
    }

    private fun hasRpm(run: SavedRun) = (run.info.obd[ObdValue.RPM]?.size ?: 0) > 5

    /** Elektroauto, das keine Drehzahl meldet. Dort zeigt die Analyse Leistung und Drehmoment über dem Tempo. */
    fun isElectric(run: SavedRun) = run.car?.let { it.fuel == "E" && it.current.kg != null } == true && !hasRpm(run) && run.result.topSpeed > 40

    /** Ob sich der Lauf auswerten lässt. */
    fun hasEngine(run: SavedRun) = (hasRpm(run) || isElectric(run)) && !run.brakes

    /** Wie analyse, für Elektroautos ohne Drehzahl. */
    fun analyseElectric(run: SavedRun, car: Car, codes: List<String>?): EngineInfo {
        val (torque, power) = PowerEstimate.overSpeed(run, car)
        val most = torque.maxOfOrNull { it.value } ?: 0.0
        val wide = torque.filter { it.value >= 0.95 * most }.map { it.rpm }
        val checks = listOfNotNull(
            codes?.let { Check(CheckKey.CODES, if (it.isEmpty()) CheckState.GOOD else CheckState.BAD, it.size.toDouble(), codes = it) },
            span(run.info.obd[ObdValue.VOLT])?.let(::voltCheck)
        )
        return EngineInfo(0.0, emptyList(), torque, power, if (wide.isEmpty()) null else wide.min() to wide.max(), false, emptyList(), null, null, checks, electric = true)
    }

    /** kg = Gewicht mit Fahrer, codes = gespeicherte Fehler, null = unbekannt, gears = gelernte Verhältnisse des Autos. Mit ccm zieht die App die eigene Reibung des Motors vom gemeldeten Drehmoment ab, negativ rechnet sie sie dazu. goalCcm = dasselbe für das vorgegebene Drehmoment, null = nicht vergleichbar. */
    fun analyse(
        curve: List<Float>, obd: Map<ObdValue, List<ObdPoint>>, kg: Double? = null, fuel: String? = null, codes: List<String>? = null,
        gears: List<GearRatio> = emptyList(), ccm: Int = 0, goalCcm: Int? = 0, pedal: List<Double> = emptyList(), size: Int = 0, air: Double? = null, taught: Pair<Double, Double>? = null
    ): EngineInfo {
        val rpms = obd[ObdValue.RPM]
        val torques = obd[ObdValue.TORQUE]
        var values = obd
        fun less(rows: List<ObdPoint>, size: Int) = rows.map { p -> ObdPoint(p.t, Obd.withoutFriction(mapOf(ObdValue.TORQUE to p.value), size, rpms.at(p.t)).getValue(ObdValue.TORQUE)) }
        if (ccm != 0 && torques != null) values = values + (ObdValue.TORQUE to less(torques, ccm))
        // Die Vorgabe meldet das Auto immer mit der Reibung. Zum Vergleich braucht sie dieselbe Grundlage wie der Istwert, sonst fehlt sie.
        if (goalCcm == null) values = values - ObdValue.TORQUE_GOAL
        else obd[ObdValue.TORQUE_GOAL]?.takeIf { goalCcm != 0 }?.let { values = values + (ObdValue.TORQUE_GOAL to less(it, goalCcm)) }
        obd[ObdValue.PEDAL]?.let { values = values + (ObdValue.PEDAL to pedalOf(it, pedal, taught)) }
        val data = Data(curve, values)
        val lag = lagOf(data)
        val parts = gearParts(data, lag, gears)
        val (torque, full) = torqueCurve(data, lag, kg)
        val pulls = parts.ifEmpty { risesOf(data.rpm) } // ohne brauchbares Tempo zählen die Anstiege der Drehzahl
        val most = torque.maxOfOrNull { it.value } ?: 0.0
        val wide = torque.filter { it.value >= 0.97 * most }.map { it.rpm }
        val shifts = shiftsOf(data, parts, lag, torque)
        return EngineInfo(
            lag, parts, torque, torque.map { RpmPoint(it.rpm, it.value * it.rpm / PS) }, if (wide.isEmpty()) null else wide.min() to wide.max(),
            data[ObdValue.TORQUE] != null, shifts, if (shifts.isEmpty()) null else shifts.map { it.seconds }.average(), boostOf(data),
            checksOf(data, pulls, fuel, codes), detailsOf(data, pulls, fuel, size, air, if (torques == null) null else torque.maxOfOrNull { it.value }), full = full, weightless = torques == null && (kg == null || kg <= 0), pedal = (if (taught != null) values else obd)[ObdValue.PEDAL]?.maxOfOrNull { it.value }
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
        if (info.torque.isEmpty() || !info.full) return emptyList()
        val found = sortedMapOf<Int, Pair<Double, Double>>()
        for (shift in info.shifts) if (shift.from != null && shift.to == shift.from + 1) found[shift.from] = shift.ratios
        val sure = GearBox.surely(gears, 3).map { it.ratio }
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
        val others = runs.filter { it.time != run.time && it.info.demo == run.info.demo && value(it) != null }
        return others.filter { it.info.car?.mod != run.info.car?.mod }.ifEmpty { others }.minByOrNull { value(it)!! }
    }
}
