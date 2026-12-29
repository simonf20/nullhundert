package de.nullhundert.app

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Auf 0 % Steigung umgerechnete Zeit mit ihrer Unsicherheit. */
class LevelTime(val seconds: Double, val sigma: Double)

/** Rechnungen für die Werkzeuge unter „Analyse“, gleich wie werkzeuge.js in der iPhone-App. */
object Tools {

    private const val G = 9.81
    private const val ROTATING = 1.1 // Räder und Motor drehen mit, das wirkt wie etwa 10 % mehr Masse
    private const val BIN = 10 // km/h

    /** Ein Stück der Beschleunigung: Tempozuwachs in m/s und Dauer in s. */
    private class Bin(val dv: Double, val dt: Double)

    /**
     * Steigung g·s bremst jede Stelle um denselben Betrag. Wo das Auto langsamer beschleunigt, macht das mehr aus,
     * darum rechnet die App in Schritten von etwa 10 km/h. Liefert den Faktor auf die Zeit.
     */
    private fun levelFactor(bins: List<Bin>, grade: Double): Double? {
        var before = 0.0
        var after = 0.0
        for (bin in bins) {
            val a = bin.dv / bin.dt + G * grade / ROTATING
            if (a < 0.05) return null // auf ebener Strecke käme das Auto nicht mehr voran
            before += bin.dt
            after += bin.dv / a
        }
        return if (before > 0) after / before else null
    }

    private fun edges(from: Double, to: Double): List<Double> {
        val n = max(1, ceil((to - from) / BIN).toInt())
        return List(n + 1) { from + (to - from) * it / n }
    }

    /** Korrigierte Zeit eines Laufs, null ohne bekannte Steigung oder beim Bremsen. */
    fun level(run: SavedRun): LevelTime? {
        val road = run.info.road ?: return null
        val grade = road.grade ?: return null
        val split = run.headline
        if (split.brakes || split.isWay) return null
        val speeds = edges(split.from, split.to)
        val at = speeds.map { (if (it == 0.0) 0f else run.crossing(it) ?: return null).toDouble() }
        val bins = List(speeds.size - 1) { Bin((speeds[it + 1] - speeds[it]) / 3.6, max(0.001, at[it + 1] - at[it]) * 0.1) }
        val factor = levelFactor(bins, grade) ?: return null
        val low = levelFactor(bins, grade - road.gradeSigma) ?: return null
        val high = levelFactor(bins, grade + road.gradeSigma) ?: return null
        val seconds = run.measure(split) ?: return null
        return LevelTime(seconds * factor, seconds * abs(high - low) / 2)
    }

    /** Dasselbe für eine eingetippte Zeit. Ohne Kurve gilt ein üblicher Verlauf: gleich starker Zug bis 50 km/h, darüber gleiche Leistung. */
    fun level(split: Split, seconds: Double, grade: Double): Double? {
        val speeds = edges(split.from, split.to)
        val parts = speeds.zipWithNext { a, b -> (b - a) / 3.6 to (b - a) * max(50.0, (a + b) / 2) }
        val all = parts.sumOf { it.second }
        return levelFactor(parts.map { Bin(it.first, seconds * it.second / all) }, grade)?.times(seconds)
    }

    // --- Leistung aus einer Zeit ---

    // An 27 Autos mit bekannten Zeiten geeicht: Aus 100–200 stimmt die Leistung auf etwa 4 %, aus 0–100 auf etwa 12 %.
    private const val USABLE = 0.94 // so viel der Spitzenleistung ist im Mittel über die Gänge da
    private val GRIP = mapOf("F" to 0.6, "R" to 0.94, "A" to 1.18)
    private const val ANY_GRIP = 0.9
    private const val LAUNCH = 0.6 // s für Anfahren und Schalten
    private const val RANGE = 1.5 // wie in PowerEstimate
    private const val LOW = 5.0 // kW
    private const val HIGH = 2000.0

    /** Zeit für den Abschnitt in s mit dieser Leistung. kg = fahrbereit mit Fahrer. */
    private fun timeWith(kw: Double, split: Split, kg: Double, drive: String?, electric: Boolean): Double {
        val pull = kw * 1000 * PowerEstimate.efficiency(drive, electric) * USABLE
        val grip = (GRIP[drive] ?: ANY_GRIP) * G
        var v = split.from / 3.6
        var t = if (split.from == 0.0) LAUNCH else 0.0
        while (v < split.to / 3.6) {
            val drag = 0.5 * 1.225 * 0.704 * v * v + kg * G * (0.009 + 0.0015 * v / 27.8)
            val a = min(grip, (pull / max(v, 1.0) - drag) / (kg * (1.04 + 0.1 * exp(-v / 9))))
            if (a < 0.02 || t > 300) return Double.POSITIVE_INFINITY
            v += a * 0.01
            t += 0.01
        }
        return t
    }

    /** Leistung mit Bereich, null, wenn die Zeit für kein Auto passt. */
    fun power(split: Split, seconds: Double, kg: Double, drive: String?, electric: Boolean): Power? {
        fun time(kw: Double) = timeWith(kw, split, kg, drive, electric)
        if (time(HIGH) > seconds || time(LOW) < seconds) return null
        var low = LOW
        var high = HIGH
        repeat(24) {
            val middle = (low + high) / 2
            if (time(middle) > seconds) low = middle else high = middle
        }
        val kw = (low + high) / 2
        val method = if (split.from >= 80) 0.05 else if (split.from > 0) 0.08 else 0.13
        val spread = RANGE * hypot(method, if (drive != null) 0.0 else if (split.from > 0) 0.03 else 0.08)
        return Power(kw, kw * (1 - spread), kw * (1 + spread))
    }
}
