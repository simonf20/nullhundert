package de.nullhundert.app

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Simulierte Fahrten durch dieselbe Messlogik, um alles im Stand zu prüfen. Gleich wie demo.js in der iPhone-App. */
enum class DemoKind { LAUNCH, BACK, ROLLING, BRAKE, CURVES, POOR_GPS, RACEBOX, DRAGY }

/**
 * Neue Funktionen der App sollen auch hier zu sehen sein: Die Demo liefert alles, was Sensor, GPS und Barometer liefern.
 * Kennt kein Android. advance() mit der vergangenen Zeit aufrufen, bis es false liefert.
 */
class Demo(
    private val kind: DemoKind, main: Split, private val car: Car?, load: Load?,
    private val onImu: (Imu) -> Unit, private val onFix: (Fix) -> Unit, private val onAir: (Air) -> Unit,
    private val wanted: List<ObdValue> = emptyList(), private val onObd: (Double, Map<ObdValue, Double>) -> Unit = { _, _ -> },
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

    /** RaceBox und dragy: Die Demo packt ihre Werte wie das Gerät in Bluetooth-Stücke und liest sie wieder aus. */
    private val device = GpsKind.entries.find { it.name == kind.name }
    private val stream = device?.let { GpsStream(it, onFix) }

    init {
        when (kind) {
            DemoKind.LAUNCH, DemoKind.BACK, DemoKind.POOR_GPS, DemoKind.RACEBOX, DemoKind.DRAGY -> {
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

    /** Fahrzeugdaten wie von einem OBD-Adapter, passend zu Tempo und Gas. */
    private fun engine(a: Double): Map<ObdValue, Double> {
        val kmh = speed * 3.6
        val gear = GEARS.find { kmh < it * 0.97 } ?: GEARS.last()
        val rpm = max(850.0, kmh / gear * REV_LIMIT)
        val pedal = if (a > 2) 100.0 else if (a > 0.3) 35.0 else 0.0
        val full = pedal == 100.0
        val most = (specs.kw ?: 294.0) * 1.35962 * min(1.0, rpm / 5600)
        val power = if (full) most * min(1.0, a / 2) else if (pedal > 0) most * 0.25 else 5.0
        return mapOf(
            ObdValue.RPM to rpm, ObdValue.TORQUE to power * 7023.5 / rpm, ObdValue.POWER to power,
            ObdValue.BOOST to if (full) 1.45 * min(1.0, rpm / 2600) else if (pedal > 0) 0.2 else -0.5,
            ObdValue.PEDAL to pedal, ObdValue.THROTTLE to pedal, ObdValue.LOAD to if (pedal > 0) pedal else 18.0, ObdValue.CAR to kmh,
            ObdValue.MAF to power * 0.75, ObdValue.TIMING to if (full) 8.0 else 25.0, ObdValue.LAMBDA to if (full) 0.86 else 1.0,
            ObdValue.OIL to 92.0, ObdValue.COOLANT to 88.0, ObdValue.INTAKE to 24.0, ObdValue.OUTSIDE to 8.0, ObdValue.VOLT to 14.2
        )
    }

    /** m/s², null heißt fertig. */
    private fun acceleration(t: Double): Double? = when (kind) {
        DemoKind.LAUNCH, DemoKind.BACK, DemoKind.POOR_GPS, DemoKind.RACEBOX, DemoKind.DRAGY -> drive(t, STAND, 55.0, 0.15) ?: if (speed > 0) -3.0 else null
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
            if (step % 12 == 0 && wanted.isNotEmpty()) onObd(t, engine(a).filterKeys { it in wanted })
            if (device != null && step % (100 / device.rate) == 0) {
                val fix = Fix(
                    t, max(0.0, speed + if (speed > 0) noise(0.03) else 0.0), 0.05, 370 + height, 0.7, course, accuracy = 0.4, position = Place(lat, lon)
                )
                val arrived = t + Random.nextDouble(0.03, 0.06)
                for (part in GpsStream.pack(device, 200_000 + t, fix).toList().chunked(20)) stream?.add(part.toByteArray(), arrived)
            }
            if (step % 100 == 0) {
                val accuracy = if (kind == DemoKind.POOR_GPS && t > STAND + 1) 23.0 else 5.0
                onAir(Air(t, 970 - height / 8.3, height))
                if (device == null) onFix(Fix(t, max(0.0, speed + if (speed > 0) noise(0.05) else 0.0), 0.4, 370 + height, 3.0, course, PLACE, accuracy + noise(1.0), Place(lat, lon)))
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
        val GEARS = listOf(58.0, 98.0, 145.0, 190.0, 240.0, 330.0) // km/h bei Höchstdrehzahl
        const val REV_LIMIT = 6900
        const val STAND = 5.0 // s im Stand vor dem Start
        const val CRUISE = 8.0 // s gleichmäßige Fahrt vor Gas oder Bremse
        const val TAIL = 6.0 // s nach dem Ende, bis die Messung ausgeht
        val PLACE = Place(48.7, 11.5)
        val AIRFIELD = Place(48.7118, 11.5165) // Flugplatz Manching, dort steht der Demo niemand im Weg
    }
}
