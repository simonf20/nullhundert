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
)

/**
 * Berechnet laufend Tempo und G-Kräfte.
 *
 * Die Fahrtrichtung lernt die App beim Fahren: Sie vergleicht die GPS-Beschleunigung mit dem Sensor.
 * Neuere Werte zählen mehr, darum passt sie sich an, wenn das Handy umgelegt wird.
 */
class LiveTracker {

    private var last: Imu? = null
    private var lastFix: Fix? = null
    private var smooth = Vec(0.0, 0.0, 0.0)
    private var slow = Vec(0.0, 0.0, 0.0)
    private var speed = 0.0
    private var offSince = Double.NaN
    private var boxed = false
    private var seen = 0L // Uhrzeit des letzten GPS-Werts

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
    }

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

        val base = rest ?: return
        val ahead = forward ?: return
        val side = right ?: return
        val d = smooth - base
        speed = max(0.0, speed + (d dot ahead) * dt)
        peakForward = max(peakForward, (d dot ahead) / G)
        peakBrake = max(peakBrake, -(d dot ahead) / G)
        peakSide = max(peakSide, kotlin.math.abs(d dot side) / G)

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
        val before = lastFix
        lastFix = fix
        seen = System.currentTimeMillis()
        speed = when {
            fix.speed < 0.4 -> 0.0
            forward == null -> fix.speed
            else -> speed + (fix.speed - speed) * 0.5
        }
        if (kmh > peakSpeed) peakSpeed = min(speed, fix.speed + 1) * 3.6
        if (before != null && fix.t - before.t < 2.5 && count >= 5) {
            learn(sum * (1.0 / count), (fix.speed - before.speed) / (fix.t - before.t), fix.t - before.t)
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
        android.util.Log.i("Nullhundert", "DBG rate=$rate s=$seconds mean=$mean n=$count spread=$spread")
        if (spread < 8) return
        val slope = (wam - wm * (wa / w)) * (1 / spread)
        android.util.Log.i("Nullhundert", "DBG slope=${slope.length} $slope")
        if (slope.length < 0.4 || slope.length > 1.8) return
        val center = wm * (1 / w)
        val raw = slope * (1 / slope.length)
        val base = center - raw * (wa / w)
        // Fahrtrichtung waagerecht ausrichten
        val up = base * (1 / base.length)
        val flat = raw - up * (raw dot up)
        if (flat.length < 0.5) return
        val ahead = flat * (1 / flat.length)
        rest = base
        forward = ahead
        right = Vec(
            ahead.y * up.z - ahead.z * up.y,
            ahead.z * up.x - ahead.x * up.z,
            ahead.x * up.y - ahead.y * up.x
        )
    }

    /** Zeit des letzten Sensorwerts. */
    val time get() = last?.t ?: 0.0

    fun current(): Live {
        val fix = lastFix
        val gps = fix != null && (last?.t ?: fix.t) - fix.t < 4
        val base = rest
        val ahead = forward
        val side = right
        if (base == null || ahead == null || side == null) {
            return Live(speed * 3.6, false, 0.0, 0.0, 0.0, 0.0, 0.0, gps, peakSpeed, fix?.source, fix?.accuracy, boxed)
        }
        val d = smooth - base
        return Live(
            speed * 3.6, true, (d dot ahead) / G, (d dot side) / G, peakForward, peakBrake, peakSide, gps, peakSpeed, fix?.source, fix?.accuracy, boxed
        )
    }

    private companion object {
        const val G = 9.81
    }
}
