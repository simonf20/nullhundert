package de.nullhundert.app

import kotlin.math.max
import kotlin.math.sqrt

/** Rohdaten eines Laufs, für den Export. */
class Recording(val samples: List<Imu>, val fixes: List<Fix>, val air: List<Air> = emptyList())

/** Empfindlichkeit beim Anfahren: ab dieser Beschleunigung in m/s² startet die Messung. Die Zeit zählt davon unabhängig ab dem ersten Anrollen. */
enum class Launch(val limit: Double) { LOW(3.0), NORMAL(2.0), HIGH(1.2) }

enum class Phase { OFF, NO_GPS, WAIT_STOP, SETTLING, READY, RUNNING }

/** Erkennt Stillstand, Start und Ende eines Laufs. Kennt kein Android und lässt sich am Rechner testen. */
class Measurer(
    private val splits: () -> List<Split>,
    private val onPhase: (Phase) -> Unit,
    private val onRun: (RunResult, Recording) -> Unit,
    private val launch: () -> Launch = { Launch.NORMAL },
) {

    var phase = Phase.OFF
        private set

    private val samples = ArrayDeque<Imu>()
    private val fixes = ArrayDeque<Fix>()

    /** Luftdruck und Höhe, nur für die Aufzeichnung */
    private val air = ArrayDeque<Air>()
    private var gravity: Vec? = null

    /** Seit wann das Auto sicher steht. */
    private var stillSince = 0.0
    /** Beginn des laufenden Laufs aus dem Stand. */
    var start = 0.0
        private set
    private var sampleCount = 0
    private var overThresholdSince = Double.NaN

    private val rise = Trend(1) { from, peak -> evaluateRise(from, peak) }
    private val fall = Trend(-1) { from, bottom -> evaluateFall(from, bottom) }

    fun begin() {
        clear()
        change(Phase.NO_GPS)
    }

    fun stop() {
        clear()
        change(Phase.OFF)
    }

    fun onImu(sample: Imu) {
        if (phase == Phase.OFF) return
        samples.addLast(sample)
        if (phase != Phase.RUNNING) {
            val keep = if (phase == Phase.READY) STANDING_HISTORY else DRIVING_HISTORY
            while (samples.first().t < sample.t - keep) samples.removeFirst()
        }
        when (phase) {
            Phase.READY -> watchForStart(sample)
            Phase.RUNNING -> checkSilence(sample.t)
            else -> if (++sampleCount % 10 == 0) checkStanding(sample.t)
        }
    }

    fun onAir(value: Air) {
        if (phase == Phase.OFF) return
        air.addLast(value)
        while (air.first().t < value.t - AIR_HISTORY) air.removeFirst()
    }

    fun onFix(fix: Fix) {
        if (phase == Phase.OFF) return
        fixes.addLast(fix)
        if (fix.between) return // zählt nur bei der Auswertung
        when (phase) {
            Phase.RUNNING -> {
                fall.add(fix)
                checkEnd(fix)
            }
            Phase.READY -> {
                trimFixes(fix.t)
                // Weggerollt, ohne dass ein Start erkannt wurde
                if (fix.speed > 2.0 && fix.speed > 3 * fix.sigma) {
                    gravity = null
                    change(Phase.WAIT_STOP)
                }
            }
            else -> {
                trimFixes(fix.t)
                rise.add(fix)
                fall.add(fix)
            }
        }
    }

    private fun trimFixes(now: Double) {
        while (fixes.first().t < now - DRIVING_HISTORY) fixes.removeFirst()
    }

    /** Verfolgt, wie das Tempo steigt (sign = 1) oder fällt (sign = -1), und meldet das Ende. */
    private inner class Trend(private val sign: Int, private val onDone: (Fix, Fix) -> Unit) {

        private var from: Fix? = null
        private var peak: Fix? = null
        private var stillCount = 0

        val active: Boolean get() = change() > MIN_CHANGE

        fun reset(fix: Fix? = null) {
            from = fix
            peak = fix
            stillCount = 0
        }

        private fun change(): Double {
            val a = from ?: return 0.0
            val b = peak ?: return 0.0
            return sign * (b.speed - a.speed)
        }

        fun add(fix: Fix) {
            val first = from ?: return reset(fix)
            val last = peak ?: return reset(fix)
            val sinceStart = sign * (fix.speed - first.speed)
            // Gleichmäßige Fahrt: Beginn mitschieben
            if (!active && sinceStart < 0.5) return reset(fix)
            if (sign * (fix.speed - last.speed) > 0) peak = fix
            stillCount = if (sign < 0 && fix.speed < STILL) stillCount + 1 else 0

            val turned = sign * (last.speed - fix.speed) > max(1.0, 2 * fix.sigma)
            if (turned || stillCount >= 2 || fix.t - first.t > DRIVING_HISTORY - LEAD - 2) {
                val end = peak ?: last
                val done = active
                reset(fix)
                if (done) onDone(first, end)
            }
        }
    }

    private fun evaluateRise(from: Fix, peak: Fix) {
        val covered = splits().any {
            !it.brakes && it.from > 0 && from.speed * 3.6 < it.from + 1 && peak.speed * 3.6 > it.to - 2
        }
        if (!covered) return
        val begin = from.t - LEAD
        val result = RunAnalyzer.rolling(begin, samples.toList(), fixes.toList(), splits()) ?: return
        val strong = result.timings.any { (split, timing) ->
            split.mean(timing) > if (split.from >= 200) 0.3 else if (split.from >= 100) 0.7 else 1.0
        }
        if (strong) onRun(result, record(begin))
    }

    /** Nur kräftige Bremsungen zählen, normales Anhalten nicht. */
    private fun evaluateFall(from: Fix, bottom: Fix) {
        val covered = splits().any { it.brakes && from.speed * 3.6 > it.from - 10 && bottom.speed * 3.6 < it.to + 2 }
        if (!covered) return
        val begin = from.t - LEAD
        val result = RunAnalyzer.braking(begin, from.t, samples.toList(), fixes.toList(), splits()) ?: return
        if (result.timings.any { (split, timing) -> split.mean(timing) < -4.0 }) onRun(result, record(begin))
    }

    private fun record(begin: Double) =
        Recording(samples.filter { it.t >= begin }, fixes.filter { it.t >= begin }, air.filter { it.t >= begin })

    /** Mittlere Beschleunigung in m/s². */
    private fun Split.mean(timing: Timing) = (to - from) / 3.6 / timing.seconds

    private fun checkStanding(now: Double) {
        val fix = fixes.lastOrNull()
        if (fix == null || now - fix.t > (if (fix.speed < STILL) 20 else 4) || fix.sigma > 2.0) return change(Phase.NO_GPS)
        // Zwei Werte, sonst gilt gleichmäßiges Ausrollen kurz vor dem Halt schon als Stillstand
        val last = fixes.getOrNull(fixes.size - 2) ?: fix
        if (max(fix.speed, last.speed) > STILL || fall.active) return change(Phase.WAIT_STOP)
        val recent = tail(now, 1.5).toList()
        if (samples.first().t > now - 1.5) return change(Phase.SETTLING)
        val blocks = smooth(recent)
        val mean = mean(recent)
        val spread = sqrt(blocks.sumOf { (it - mean).let { d -> d dot d } } / blocks.size)
        if (spread < 0.2) {
            gravity = mean
            stillSince = now - 1.5
            overThresholdSince = Double.NaN
            rise.reset()
            fall.reset()
            change(Phase.READY)
        } else {
            change(Phase.SETTLING)
        }
    }

    private fun watchForStart(sample: Imu) {
        val rest = gravity ?: return
        val now = sample.t
        val flat = flatten(mean(tail(now, 0.06)), rest)
        if (flat.length > launch().limit) {
            if (overThresholdSince.isNaN()) overThresholdSince = now
            if (now - overThresholdSince > 0.25) launch(now, rest)
            return
        }
        overThresholdSince = Double.NaN

        // Im Stand die Ruhelage langsam nachführen, etwa wenn sich das Auto setzt. Das Bremsen davor darf nicht einfließen.
        if (++sampleCount % 50 == 0 && flat.length < 0.15) {
            gravity = mean(samples.filter { it.t < now - 0.5 && it.t >= stillSince }.ifEmpty { return })
        }
    }

    private fun launch(now: Double, rest: Vec) {
        // Vom Auslösen zurückgehen bis dorthin, wo die Beschleunigung begann
        val direction = flatten(mean(tail(now, 0.2)), rest).let { it * (1 / it.length) }
        val list = samples.toList()
        var i = list.size - 1
        while (i > 3) {
            val window = list.subList(max(0, i - 5), i + 1)
            if ((flatten(mean(window), rest) dot direction) < ONSET) break
            i--
        }
        start = list[max(0, i - 1)].t
        overThresholdSince = Double.NaN
        change(Phase.RUNNING)
    }

    /** Ohne GPS-Werte war es kein Lauf, etwa wenn jemand das Handy nur in der Hand bewegt. */
    private fun checkSilence(now: Double) {
        if (++sampleCount % 50 != 0) return
        val last = fixes.lastOrNull()?.t ?: 0.0
        if (now - max(start, last) > SILENT) finish(save = last > start)
    }

    private fun checkEnd(fix: Fix) {
        val since = fixes.filter { it.t > start }
        val top = since.maxOfOrNull { it.speed } ?: return
        val elapsed = fix.t - start
        val lifted = fix.speed < top - max(1.0, 2 * fix.sigma)
        when {
            elapsed > 3.5 && top < 3 -> finish(save = false)
            lifted || elapsed > LONGEST -> finish(save = true)
        }
    }

    private fun finish(save: Boolean) {
        val rest = gravity
        val result = if (save && rest != null) {
            RunAnalyzer.standing(start, rest, samples.toList(), fixes.toList(), splits())
        } else {
            null
        }
        val recording = record(start - LEAD)
        // Die Daten bleiben, denn direkt danach kann eine Bremsung folgen.
        gravity = null
        rise.reset()
        change(Phase.WAIT_STOP)
        if (result != null && isRealRun(result)) onRun(result, recording)
    }

    /** Normales Anfahren im Verkehr soll nicht in der Liste landen. */
    private fun isRealRun(result: RunResult): Boolean = result.timings.any { (split, timing) ->
        split.mean(timing) > if (split.to >= 100) 1.2 else 2.3
    }

    private fun flatten(v: Vec, rest: Vec): Vec {
        val d = v - rest
        val up = rest * (1 / rest.length)
        return d - up * (d dot up)
    }

    private fun tail(now: Double, seconds: Double): List<Imu> {
        var i = samples.size
        while (i > 0 && samples[i - 1].t > now - seconds) i--
        return samples.subList(i, samples.size)
    }

    private fun smooth(list: List<Imu>) = list.chunked(10).map { mean(it) }

    private fun mean(list: List<Imu>): Vec {
        var x = 0.0
        var y = 0.0
        var z = 0.0
        for (s in list) {
            x += s.x
            y += s.y
            z += s.z
        }
        return Vec(x / list.size, y / list.size, z / list.size)
    }

    private fun clear() {
        samples.clear()
        fixes.clear()
        air.clear()
        gravity = null
        overThresholdSince = Double.NaN
        rise.reset()
        fall.reset()
    }

    private fun change(next: Phase) {
        if (next == phase) return
        phase = next
        onPhase(next)
    }

    private companion object {
        const val STANDING_HISTORY = 4.0
        const val DRIVING_HISTORY = 180.0
        const val LONGEST = 240 // s, Notbremse, falls das Ende eines Laufs nicht erkannt wird
        const val AIR_HISTORY = 300.0

        /** So viele Sekunden vor dem Gasgeben fließen mit ein. */
        const val LEAD = 5.0
        const val MIN_CHANGE = 1.5
        const val STILL = 0.8
        const val SILENT = 6 // s, so lange darf das GPS nach dem Start oder im Lauf schweigen
        const val ONSET = 0.3
    }
}
