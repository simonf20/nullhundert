package de.nullhundert.app

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** Momentaufnahme für die Live-Anzeige. G-Werte in g, lateral nach rechts positiv. */
class Live(
    val kmh: Double,
    /** Erst wenn die Fahrtrichtung bekannt ist, lassen sich Gas, Bremse und Kurven trennen. */
    val aligned: Boolean,
    val forward: Double,
    val right: Double,
    val peakForward: Double,
    val peakBrake: Double,
    val peakSide: Double,
    /** Ohne frisches GPS, etwa im Tunnel, ist das Tempo nicht verlässlich. */
    val gps: Boolean = true,
    /** km/h */
    val peakSpeed: Double = 0.0,
    /** Externes GPS, null = Handy */
    val source: GpsKind? = null,
    /** Genauigkeit des Orts in Metern */
    val accuracy: Double? = null,
    /** Die RaceBox misst die Beschleunigung */
    val boxed: Boolean = false,
    /** GPS für die Statusanzeige, entprellt */
    val status: GpsStatus = GpsStatus(),
    /** Karte der G-Kräfte, siehe GMap */
    val map: List<GPoint> = emptyList(),
    /** Höchste Querbeschleunigung in der Links- und Rechtskurve */
    val peakLeft: Double = 0.0,
    val peakRight: Double = 0.0,
)

/** good heißt genau genug zum Messen, source ist ein externes GPS. */
class GpsStatus(val on: Boolean = false, val good: Boolean = false, val source: GpsKind? = null, val accuracy: Double? = null)

private const val HOLD = 15_000L // ms, so lange gilt im Stand der letzte GPS-Wert

/** Beruhigt die Statusanzeige: Ein Wechsel von Genauigkeit oder Quelle zählt erst, wenn er ein paar Sekunden anhält. */
class GpsSignal {
    private var at = 0L
    private var still = false
    private var good = false
    private var source: GpsKind? = null
    private var accuracy: Double? = null
    private var goodSince = 0L
    private var sourceSince = 0L

    fun note(fix: Fix, now: Long = System.currentTimeMillis()) {
        val fine = fix.accuracy == null || fix.accuracy <= SavedRun.MAX_ACCURACY
        val from = fix.source.takeIf { it != GpsKind.OBD }
        val fresh = !status(now).on
        val old = accuracy
        accuracy = if (fresh || old == null || fix.accuracy == null || from != source) fix.accuracy else old * 0.7 + fix.accuracy * 0.3
        at = now
        still = fix.speed < 0.5
        if (fresh || fine == good) {
            good = fine
            goodSince = 0L
        } else {
            if (goodSince == 0L) goodSince = now
            if (now - goodSince >= if (good) 5000 else 2000) {
                good = fine
                goodSince = 0L
            }
        }
        if (fresh || from == source) {
            source = from
            sourceSince = 0L
        } else {
            if (sourceSince == 0L) sourceSince = now
            if (now - sourceSince >= 3000) {
                source = from
                sourceSince = 0L
            }
        }
    }

    /** Im Stand meldet sich das GPS seltener, dann gilt der letzte Wert länger. */
    fun status(now: Long = System.currentTimeMillis()) =
        if (at > 0 && now - at < if (still) HOLD else 6000) GpsStatus(true, good, source, accuracy) else GpsStatus()
}

/**
 * Berechnet laufend Tempo und G-Kräfte.
 *
 * Die Fahrtrichtung lernt die App beim Fahren: Sie vergleicht die GPS-Beschleunigung mit dem Sensor.
 * Neuere Werte zählen mehr, darum passt sie sich an, wenn das Handy umgelegt wird.
 * Das Gelernte bleibt gespeichert und gilt wieder, sobald das Gerät gleich geneigt liegt. Von Hand geht es im Stand, siehe calibrate.
 */
class LiveTracker {

    private var last: Imu? = null
    private var lastFix: Fix? = null
    private var smooth = Vec(0.0, 0.0, 0.0)
    private var slow = Vec(0.0, 0.0, 0.0)
    private var speed = 0.0
    private var offSince = Double.NaN
    private var boxed = false
    private var signal = GpsSignal()
    private var seen = 0L // Uhrzeit des letzten GPS-Werts
    private var wanted = false // Im Stand kalibrieren, sobald das Gerät ruhig liegt
    private var calmSince = Double.NaN

    /** false in der Demo: Ihre Werte gelten nicht für das Handy. */
    var keeps = true

    /** Zeichnet gerade in die Karte der G-Kräfte, wie bei den Höchstwerten beim Messen und auf „Live“ */
    var draws = false
    private val map get() = if (draws) Runs.gMap else null

    // Mittel des Sensors seit dem letzten GPS-Wert
    private var sum = Vec(0.0, 0.0, 0.0)
    private var count = 0

    // Gewichtete Summen der Ausgleichsgeraden
    private var w = 0.0
    private var wa = 0.0
    private var waa = 0.0
    private var wm = Vec(0.0, 0.0, 0.0)
    private var wam = Vec(0.0, 0.0, 0.0)

    private var rest: Vec? = null
    private var forward: Vec? = null
    private var right: Vec? = null

    private var peakSpeed = 0.0
    private var peakForward = 0.0
    private var peakBrake = 0.0
    private var peakSide = 0.0
    private var peakLeft = 0.0
    private var peakRight = 0.0

    fun reset() {
        last = null
        lastFix = null
        speed = 0.0
        sum = Vec(0.0, 0.0, 0.0)
        count = 0
        boxed = false
        seen = 0L
        forget()
        resetPeaks()
    }

    /**
     * Von vorn, etwa beim Start der Messung. War in other gerade noch GPS da, liegt das Handy noch gleich und die gelernte Fahrtrichtung gilt weiter.
     * other ist, wer zuletzt gemessen hat: der Messdienst oder die Seite in der App.
     */
    fun restart(other: LiveTracker) {
        val same = System.currentTimeMillis() - other.seen < 60_000
        signal = other.signal
        val sums = listOf(other.w, other.wa, other.waa)
        val means = listOf(other.wm, other.wam)
        val axes = listOf(other.rest, other.forward, other.right)
        val box = other.boxed
        reset()
        if (!same) return
        w = sums[0]
        wa = sums[1]
        waa = sums[2]
        wm = means[0]
        wam = means[1]
        rest = axes[0]
        forward = axes[1]
        right = axes[2]
        boxed = box
    }

    /** Die RaceBox misst die Beschleunigung. */
    val onBox get() = boxed

    /** Aktuelles Tempo in km/h. */
    val kmh get() = speed * 3.6

    fun resetPeaks() {
        peakSpeed = kmh
        peakForward = 0.0
        peakBrake = 0.0
        peakSide = 0.0
        peakLeft = 0.0
        peakRight = 0.0
    }

    /** Ab jetzt misst ein anderer Sensor. Die Fahrtrichtung wird neu gelernt, die Höchstwerte bleiben. */
    fun moved(toBox: Boolean) {
        boxed = toBox
        last = null
        sum = Vec(0.0, 0.0, 0.0)
        count = 0
        forget()
    }

    private fun forget() {
        w = 0.0
        wa = 0.0
        waa = 0.0
        wm = Vec(0.0, 0.0, 0.0)
        wam = Vec(0.0, 0.0, 0.0)
        rest = null
        forward = null
        right = null
        offSince = Double.NaN
        wanted = false
        calmSince = Double.NaN
    }

    /** Von Hand kalibrieren: vergisst das Gelernte und richtet sich im Stand neu aus. In Fahrt lernt die App beim nächsten Beschleunigen. */
    fun calibrate() {
        moved(boxed)
        if (keeps) Runs.saveAxes(boxed, null)
        wanted = true
    }

    /** Achsen des Autos aus der Lage im Stand und einer ungefähren Richtung nach vorn. false, wenn die nach oben zeigt. */
    private fun align(base: Vec, front: Vec): Boolean {
        val up = base * (1 / base.length)
        val flat = front - up * (front dot up)
        if (flat.length < 0.5) return false
        val ahead = flat * (1 / flat.length)
        val old = forward
        if (old == null) map?.mark() else if (angle(old, ahead) > 25) map?.back() // Bis hierher war die Richtung nur angenommen
        rest = base
        forward = ahead
        right = Vec(
            ahead.y * up.z - ahead.z * up.y,
            ahead.z * up.x - ahead.x * up.z,
            ahead.x * up.y - ahead.y * up.x
        )
        wanted = false
        return true
    }

    /** Liegt das Gerät ruhig, gilt die gespeicherte Richtung wieder, wenn die Neigung passt, oder auf Wunsch die übliche Lage. */
    private fun settle(s: Imu) {
        val calm = (smooth - slow).length < 0.3 && kotlin.math.abs(slow.length - G) < 0.6
        if (!calm) calmSince = Double.NaN else if (calmSince.isNaN()) calmSince = s.t
        if (!calm || s.t - calmSince < 1.5) return
        val known = if (keeps) Runs.savedAxes(boxed) else null
        if (known != null && angle(known.first, slow) < 10) align(slow, known.second)
        else if (wanted && speed == 0.0) {
            // RaceBox: x zeigt nach vorn. Handy in der Halterung: Der Rücken zeigt nach vorn, flach liegend die Oberkante.
            val front = if (boxed) Vec(1.0, 0.0, 0.0) else if (kotlin.math.abs(slow.z) < 0.8 * slow.length) Vec(0.0, 0.0, -1.0) else Vec(0.0, 1.0, 0.0)
            if (align(slow, front)) keep()
        }
    }

    /** Speichert die Achsen, wenn sie sich spürbar geändert haben. */
    private fun keep() {
        val base = rest ?: return
        val ahead = forward ?: return
        if (!keeps) return
        val old = Runs.savedAxes(boxed)
        if (old == null || angle(old.first, base) > 4 || angle(old.second, ahead) > 4) Runs.saveAxes(boxed, base to ahead)
    }

    private fun angle(a: Vec, b: Vec) = Math.toDegrees(kotlin.math.acos(((a dot b) / a.length / b.length).coerceIn(-1.0, 1.0)))

    fun onImu(s: Imu) {
        val v = Vec(s.x, s.y, s.z)
        val before = last
        last = s
        if (before == null) {
            smooth = v
            slow = v
            return
        }
        val dt = (s.t - before.t).coerceIn(0.0, 0.1)
        smooth += (v - smooth) * (1 - exp(-dt / 0.15))
        slow += (v - slow) * (1 - exp(-dt / 2.0))
        sum += v
        count++

        if (rest == null) settle(s)
        val base = rest ?: return
        val ahead = forward ?: return
        val side = right ?: return
        val d = smooth - base
        speed = max(0.0, speed + (d dot ahead) * dt)
        peakForward = max(peakForward, (d dot ahead) / G)
        peakBrake = max(peakBrake, -(d dot ahead) / G)
        val across = (d dot side) / G
        peakSide = max(peakSide, kotlin.math.abs(across))
        peakLeft = max(peakLeft, -across)
        peakRight = max(peakRight, across)
        // Starke Kräfte nach oben oder unten kommen nicht vom Fahren, dann bewegt jemand das Handy
        if (offSince.isNaN() && kotlin.math.abs(d dot base) / base.length < 0.4 * G) map?.add((d dot side) / G, (d dot ahead) / G, (lastFix?.speed ?: 0.0) > DRIVING)

        // Handy umgelegt: neu lernen. Beim Beschleunigen wirkt mehr als nur die Schwerkraft, dann liegt es noch richtig.
        if ((slow - base).length > 5 && kotlin.math.abs(slow.length - base.length) < 1) {
            if (offSince.isNaN()) offSince = s.t
            if (s.t - offSince > 2) {
                forget()
                resetPeaks()
            }
        } else {
            offSince = Double.NaN
        }
    }

    /** Zwischenwert eines externen GPS: Das Tempo ist damit immer frisch, gelernt wird weiter nur einmal pro Sekunde. */
    fun quick(fix: Fix) {
        if (fix.source == GpsKind.OBD) return
        seen = System.currentTimeMillis()
        speed = if (fix.speed < 0.4) 0.0 else fix.speed
        peakSpeed = max(peakSpeed, kmh)
    }

    fun onFix(fix: Fix) {
        signal.note(fix)
        map?.confirm(!fix.guess && fix.speed > DRIVING)
        val before = lastFix
        lastFix = fix
        seen = System.currentTimeMillis()
        speed = when {
            fix.speed < 0.4 -> 0.0
            forward == null -> fix.speed
            else -> speed + (fix.speed - speed) * 0.5
        }
        if (kmh > peakSpeed) peakSpeed = min(speed, fix.speed + 1) * 3.6
        // Ohne gültiges Tempo oder mit einem Sprung im GPS stimmt der Vergleich nicht
        if (before != null && !before.guess && !fix.guess && fix.t > before.t && fix.t - before.t < 2.5 && count >= 5) {
            val rate = (fix.speed - before.speed) / (fix.t - before.t)
            if (kotlin.math.abs(rate) < 15) learn(sum * (1.0 / count), rate, fix.t - before.t)
        }
        sum = Vec(0.0, 0.0, 0.0)
        count = 0
    }

    private fun learn(mean: Vec, rate: Double, seconds: Double) {
        val keep = exp(-seconds / 120)
        w = w * keep + seconds
        wa = wa * keep + rate * seconds
        waa = waa * keep + rate * rate * seconds
        wm = wm * keep + mean * seconds
        wam = wam * keep + mean * (rate * seconds)

        val spread = waa - wa * wa / w
        if (spread < 8) return
        val slope = (wam - wm * (wa / w)) * (1 / spread)
        if (slope.length < 0.4 || slope.length > 1.8) return
        val center = wm * (1 / w)
        val raw = slope * (1 / slope.length)
        if (align(center - raw * (wa / w), raw)) keep()
    }

    /** Zeit des letzten Sensorwerts. */
    val time get() = last?.t ?: 0.0

    fun current(): Live {
        val fix = lastFix
        val gps = fix != null && (last?.t ?: fix.t) - fix.t < if (speed < 0.5) HOLD / 1000 else 4
        val base = rest
        val ahead = forward
        val side = right
        if (base == null || ahead == null || side == null) {
            return Live(speed * 3.6, false, 0.0, 0.0, 0.0, 0.0, 0.0, gps, peakSpeed, fix?.source, fix?.accuracy, boxed, signal.status())
        }
        val d = smooth - base
        return Live(
            speed * 3.6, true, (d dot ahead) / G, (d dot side) / G, peakForward, peakBrake, peakSide, gps, peakSpeed, fix?.source, fix?.accuracy, boxed, signal.status(), Runs.gMap.points, peakLeft, peakRight
        )
    }

    private companion object {
        const val G = 9.81
        const val DRIVING = 1.4 // m/s, ab dann zählen die G-Kräfte für die Karte
    }
}
