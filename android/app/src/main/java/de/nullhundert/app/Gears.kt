package de.nullhundert.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Ein Verhältnis von Drehzahl zu Tempo (U/min je km/h) und wie oft es vorkam. */
class GearRatio(val ratio: Double, val seen: Int)

/**
 * Gang aus Drehzahl und Tempo, gleich wie gaenge.js in der iPhone-App. In jedem Gang gehört zu 1 km/h eine feste Drehzahl.
 * Diese Verhältnisse lernt die App beim Fahren und merkt sie sich je Auto.
 */
class GearBox(known: List<GearRatio> = emptyList()) {

    private class Known(var ratio: Double, var seen: Int)
    private class Sample(val t: Double, val ratio: Double, val kmh: Double)

    private var known = known.map { Known(it.ratio, it.seen) }
    private var last = emptyList<Sample>()
    var gear: Int? = null
        private set
    private var at = -9.0

    val table get() = known.map { GearRatio(rounded(it.ratio, 2), min(it.seen, 200)) }

    /** Nimmt einen Messwert auf und liefert den Gang, null solange er nicht feststeht. */
    fun add(t: Double, rpm: Double, kmh: Double): Int? {
        if (kmh < 6 || rpm < 900) {
            last = emptyList()
            gear = null
            return null
        }
        // Beim Beschleunigen ist das Auto schon schneller, als es meldet
        val now = kmh + (last.findLast { t - it.t > 0.25 }?.let { ((kmh - it.kmh) / (t - it.t) * DELAY).coerceIn(-6.0, 6.0) } ?: 0.0)
        val ratio = rpm / now
        last = (last.filter { t - it.t < 1.2 } + Sample(t, ratio, kmh)).takeLast(24)
        // Die letzten Werte über mindestens STEADY Sekunden. Ein schneller Adapter hätte drei Werte sonst schon beim Anfahren mit schleifender Kupplung beisammen.
        var from = last.lastIndex
        while (from > 0 && (last.size - from < 3 || t - last[from].t < STEADY)) from--
        val some = last.drop(from)
        val mean = some.sumOf { it.ratio } / some.size
        // Beim Schalten, Anfahren und Rollen ändert sich das Verhältnis
        val steady = some.size >= 3 && t - some[0].t >= STEADY && kmh >= 12 && some.all { abs(it.ratio / mean - 1) < if (kmh < 40) 0.04 else 0.025 }
        if (steady) {
            val own = known.find { abs(mean / it.ratio - 1) < SAME }
            if (own != null) {
                val share = min(own.seen, 60)
                own.ratio = (own.ratio * share + mean) / (share + 1)
                own.seen++
            } else {
                known = (known + Known(mean, 1)).sortedByDescending { it.ratio }
                // Selten Gesehenes war meist nur ein Schaltvorgang
                if (known.size > 14) known = known - known.minBy { it.seen }
            }
        }
        val sure = surely(known.map { GearRatio(it.ratio, it.seen) }, SEEN)
        val names = numbers(sure.map { it.ratio })
        val near = sure.indexOfFirst { abs(ratio / it.ratio - 1) < 0.08 }
        if (near >= 0 && names[near] != null) {
            gear = names[near]
            at = t
        } else if (t - at > 0.6) {
            gear = null
        }
        return gear
    }

    companion object {
        private const val SAME = 0.05 // so weit dürfen Werte desselben Gangs auseinanderliegen
        private const val SEEN = 4 // so oft muss ein Verhältnis vorkommen, bis es zählt
        private const val DELAY = 0.15 // s, so weit hinkt das Tempo aus dem Auto der Drehzahl hinterher

        /** Ein erster Gang dreht mindestens so hoch: 1000 U/min bei höchstens 11 km/h. */
        const val FIRST = 92.0

        /** Fehlt der erste Gang noch, ist es bis hierher der zweite: 1000 U/min bei höchstens 17 km/h. */
        private const val SECOND = 60.0

        /** Mehr geht nur mit schleifender Kupplung: 1000 U/min bei 6 km/h. */
        private const val MOST = 165.0
        private const val STEADY = 0.45 // s, so lange muss das Verhältnis gleich bleiben

        /** Ein größerer Sprung heißt: Dazwischen fehlt ein Gang. */
        const val JUMP = 2.0

        /** Wie weit benachbarte Gänge mindestens auseinanderliegen, vom ersten zum zweiten weiter als oben. */
        private fun apart(a: Double, b: Double) = max(a, b) / min(a, b) >= if (max(a, b) > 75) 1.3 else 1.12

        /** Gelernte Verhältnisse, die sicher sind. Liegen zwei dichter beieinander als zwei Gänge, zählt nur das häufigere. */
        fun surely(known: List<GearRatio>, seen: Int): List<GearRatio> {
            val list = ArrayList<GearRatio>()
            for (g in known.sortedByDescending { it.seen }) if (g.seen >= seen && g.ratio <= MOST && list.all { apart(it.ratio, g.ratio) }) list += g
            return list.sortedByDescending { it.ratio }
        }

        /** Nummern zu Verhältnissen, vom ersten oder zweiten Gang abwärts. null, wenn beide noch fehlen. */
        fun numbers(ratios: List<Double>): List<Int?> {
            if (ratios.isEmpty() || ratios[0] < SECOND) return ratios.map { null }
            val first = if (ratios[0] < FIRST) 2 else 1
            var lost = false
            return ratios.mapIndexed { i, ratio ->
                if (i > 0 && ratios[i - 1] / ratio > JUMP) lost = true
                if (lost) null else i + first
            }
        }
    }
}

/** Wie das Tempo aus dem Auto vom GPS abweicht: Faktor und Verspätung in Sekunden. */
class SpeedFit(val factor: Double = 1.0, val delay: Double = 0.15)

/**
 * Tempo aus dem Auto statt vom Handy-GPS, gleich wie autotempo.js in der iPhone-App. Es kommt öfter, ist aber auf ganze km/h gerundet,
 * etwas verspätet und hängt vom Reifenumfang ab. Das GPS des Handys gleicht Faktor und Verspätung ab:
 *   Tempo = Faktor · Autotempo + Verspätung · Beschleunigung
 */
class CarSpeed(private val base: SpeedFit = SpeedFit()) {

    private class Row(val t: Double, val v: Double)
    private class Motion(val v: Double, val a: Double)

    private var factor = base.factor
    private var delay = base.delay

    /** Autotempo der letzten Sekunden in m/s */
    private var rows = emptyList<Row>()

    /** GPS-Werte, für die noch spätere Autotempi fehlen */
    private var waiting = emptyList<Row>()

    // Ausgleichsrechnung
    private var vv = 0.0
    private var va = 0.0
    private var aa = 0.0
    private var yv = 0.0
    private var ya = 0.0
    private var external = -9.0
    private var sent = -9.0

    val fit get() = SpeedFit(rounded(factor, 4), rounded(delay, 3))

    /** Autotempo zur Zeit t mit der Beschleunigung, null ohne frische Werte. */
    private fun at(t: Double): Motion? {
        val last = rows.lastOrNull() ?: return null
        if (rows.size < 3 || t - last.t > FRESH || t < rows[0].t) return null
        val near = rows.filter { abs(it.t - t) <= 0.45 }
        if (near.size < 2) return Motion(last.v, 0.0)
        // Gerade durch die Nachbarn, das glättet die Rundung auf ganze km/h
        val mt = near.sumOf { it.t } / near.size
        val mv = near.sumOf { it.v } / near.size
        val spread = near.sumOf { (it.t - mt) * (it.t - mt) }
        val a = if (spread > 1e-6) near.sumOf { (it.t - mt) * (it.v - mv) } / spread else 0.0
        return Motion(max(0.0, mv + a * (t - mt)), a)
    }

    private fun corrected(m: Motion) = if (m.v < 0.3) 0.0 else max(0.0, factor * m.v + delay * m.a)

    /** Neuer Wert vom Adapter. Liefert einen Messwert wie vom GPS, null solange ein externes GPS misst. */
    fun onObd(t: Double, kmh: Double): Fix? {
        rows = rows.filter { t - it.t < 5 } + Row(t, kmh / 3.6)
        val (ripe, rest) = waiting.partition { it.t < t - 0.5 }
        waiting = rest
        for (gps in ripe) at(gps.t)?.let { learn(gps.v, it) }
        // Der Wert gilt für den Moment, in dem ihn das Auto gemessen hat
        val then = t - delay
        if (t - external < 2 || rows.size < 3 || then <= sent) return null
        sent = then
        return Fix(then, factor * (kmh / 3.6), SIGMA, source = GpsKind.OBD, between = true)
    }

    /** Messwert vom GPS. Mit frischem Autotempo bekommt er dessen Tempo, Ort und Höhe bleiben. */
    fun onFix(fix: Fix): Fix {
        if (fix.source != null) {
            external = fix.t
            return fix
        }
        val car = at(fix.t) ?: return fix
        if (fix.speed > 8 && fix.sigma <= 0.5) waiting = waiting + Row(fix.t, fix.speed)
        sent = fix.t
        return Fix(fix.t, corrected(car), SIGMA, fix.altitude, fix.altitudeSigma, fix.course, fix.place, fix.accuracy, fix.position, GpsKind.OBD)
    }

    private fun learn(speed: Double, m: Motion) {
        val keep = 0.995
        vv = vv * keep + m.v * m.v
        va = va * keep + m.v * m.a
        aa = aa * keep + m.a * m.a
        yv = yv * keep + speed * m.v
        ya = ya * keep + speed * m.a
        // Vorwissen zählt wie Messwerte mit dem Fehler des GPS
        val pf = NOISE / (0.02 * 0.02)
        val pd = NOISE / (0.08 * 0.08)
        val a = vv + pf
        val d = aa + pd
        val e = yv + pf * base.factor
        val f = ya + pd * base.delay
        val det = a * d - va * va
        factor = ((e * d - va * f) / det).coerceIn(0.9, 1.1)
        delay = ((a * f - va * e) / det).coerceIn(0.0, 0.6)
    }

    private companion object {
        const val FRESH = 1.5 // s
        const val SIGMA = 0.2 // m/s
        const val NOISE = 0.4 * 0.4
    }
}
