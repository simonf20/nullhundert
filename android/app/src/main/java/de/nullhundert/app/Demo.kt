package de.nullhundert.app

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Simulierte Fahrten durch dieselbe Messlogik, um alles im Stand zu prüfen. Gleich wie demo.js in der iPhone-App. */
enum class DemoKind { LAUNCH, BACK, ROLLING, BRAKE, CURVES, POOR_GPS }

/**
 * Neue Funktionen der App sollen auch hier zu sehen sein: Die Demo liefert alles, was Sensor, GPS und Barometer liefern.
 * Kennt kein Android. advance() mit der vergangenen Zeit aufrufen, bis es false liefert.
 */
class Demo(
    private val kind: DemoKind, main: Split, private val car: Car?, load: Load?,
    private val onImu: (Imu) -> Unit, private val onFix: (Fix) -> Unit, private val onAir: (Air) -> Unit,
) {
    private val grade = if (kind == DemoKind.BACK) -0.025 else 0.005 // bergab zählt der Lauf nicht
    private val specs = car?.current ?: Specs()
    private val mass = (specs.kg ?: 1640.0) + 75 * ((load?.people ?: 1) - 1) + (load?.extra ?: 0.0)
    private val rises = !main.brakes

    /** Anfang und Ziel in km/h */
    private val from: Double
    private val to: Double
    private var speed: Double

    private var course = if (kind == DemoKind.BACK) 249.0 else 69.0
    private var lat = AIRFIELD.lat
    private var lon = AIRFIELD.lon
    private var height = 0.0
    private var lifted = false
    private var ended = Double.NaN
    private var clock = 0.0
    private var step = 0

    init {
        when (kind) {
            DemoKind.LAUNCH, DemoKind.BACK, DemoKind.POOR_GPS -> {
                from = 0.0
                to = min(215.0, max(if (rises) main.to else 0.0, 100.0) * 1.06)
                speed = 0.0
            }
            DemoKind.ROLLING -> {
                val own = rises && main.from > 0
                from = if (own) main.from else 80.0
                to = min(215.0, (if (own) main.to else 120.0) * 1.05)
                speed = max(5.0, from - 8) / 3.6
            }
            DemoKind.BRAKE -> {
                from = if (rises) 100.0 else main.from
                to = max(0.0, (if (rises) 0.0 else main.to) - 4)
                speed = (from + 12) / 3.6
            }
            DemoKind.CURVES -> {
                from = 70.0
                to = 70.0
                speed = from / 3.6
            }
        }
    }

    /** Beschleunigung mit Vollgas, aus Leistung, Gewicht und Luftwiderstand des Autos. */
    private fun fullThrottle(): Double {
        val watt = (specs.kw ?: 294.0) * 1000 * (mapOf("F" to 0.9, "R" to 0.89, "A" to 0.86)[car?.drive] ?: 0.885)
        val grip = (mapOf("F" to 0.55, "R" to 0.75, "A" to 1.0)[car?.drive] ?: 0.9) * G
        val drag = 0.6 * (specs.area ?: 2.2) * (specs.cw ?: 0.32)
        return min(watt / max(speed, 1.0) / mass, grip) * 0.9 - drag * speed * speed / mass - 0.012 * G - G * grade
    }

    /** m/s², null heißt fertig. */
    private fun acceleration(t: Double): Double? = when (kind) {
        DemoKind.LAUNCH, DemoKind.BACK, DemoKind.POOR_GPS -> drive(t, STAND, 55.0, 0.15) ?: if (speed > 0) -3.0 else null
        DemoKind.ROLLING -> drive(t, CRUISE, 50.0, 0.3) ?: if (speed > from / 3.6) -1.5 else null
        DemoKind.BRAKE -> if (t < CRUISE) 0.0 else if (speed > to / 3.6) -min(1.0, (t - CRUISE) / 0.2) * 1.02 * G else null
        DemoKind.CURVES -> if (t < 3) 0.0 else if (t < 36) 3 * sin(t / 2) else null
    }

    /** Erst warten, dann Vollgas bis zum Ziel. null, sobald der Fuß vom Gas geht. */
    private fun drive(t: Double, wait: Double, longest: Double, ramp: Double): Double? {
        if (t < wait) return 0.0
        if (speed >= to / 3.6 || t > wait + longest) lifted = true
        return if (lifted) null else min(1.0, (t - wait) / ramp) * fullThrottle()
    }

    /** false heißt: Die Fahrt ist seit ein paar Sekunden vorbei. */
    fun advance(seconds: Double): Boolean {
        clock += min(0.2, seconds)
        while (step * STEP <= clock) {
            val t = step * STEP
            var a = 0.0
            var side = 0.0
            if (ended.isNaN()) {
                val next = acceleration(t)
                if (next == null) ended = t else a = next
                if (kind == DemoKind.CURVES && t >= 3 && ended.isNaN()) side = 6.5 * sin(t / 3.2)
            }
            speed = max(0.0, speed + a * STEP)
            height += speed * grade * STEP
            if (speed > 1) course = (course + side / speed * STEP * 180 / PI + 360) % 360
            lat += speed * STEP * cos(course * PI / 180) / 111_320
            lon += speed * STEP * sin(course * PI / 180) / (111_320 * cos(lat * PI / 180))
            onImu(Imu(t, side + noise(0.1), a + G * grade + noise(0.1), G + noise(0.1)))
            if (step % 100 == 0) {
                val accuracy = if (kind == DemoKind.POOR_GPS && t > STAND + 1) 23.0 else 5.0
                onAir(Air(t, 970 - height / 8.3, height))
                onFix(Fix(t, max(0.0, speed + if (speed > 0) noise(0.05) else 0.0), 0.4, 370 + height, 3.0, course, PLACE, accuracy + noise(1.0), Place(lat, lon)))
            }
            step++
            if (!ended.isNaN() && t > ended + TAIL) return false
        }
        return true
    }

    private fun noise(size: Double) = Random.nextDouble(-size, size)

    private companion object {
        const val G = 9.81
        const val STEP = 0.01
        const val STAND = 5.0 // s im Stand vor dem Start
        const val CRUISE = 8.0 // s gleichmäßige Fahrt vor Gas oder Bremse
        const val TAIL = 6.0 // s nach dem Ende, bis die Messung ausgeht
        val PLACE = Place(48.7, 11.5)
        val AIRFIELD = Place(48.7118, 11.5165) // Flugplatz Manching, dort steht der Demo niemand im Weg
    }
}
