package de.nullhundert.app

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Simulierte Fahrten durch dieselbe Messlogik, um alles im Stand zu prüfen. Gleich wie demo.js in der iPhone-App. */
enum class DemoKind { LAUNCH, QUARTER, BACK, ROLLING, BRAKE, CURVES, POOR_GPS }

/**
 * Neue Funktionen der App sollen auch hier zu sehen sein: Die Demo liefert alles, was Sensor, GPS und Barometer liefern.
 * Kennt kein Android. advance() mit der vergangenen Zeit aufrufen, bis es false liefert.
 */
class Demo(
    private val kind: DemoKind, private val main: Split, private val car: Car?, load: Load?,
    /** Externes GPS, null = Sensor im Handy */
    private val device: GpsKind? = null, private val withObd: Boolean = true,
    private val onImu: (Imu) -> Unit, private val onFix: (Fix) -> Unit, private val onAir: (Air) -> Unit,
    private val onObd: (Double, Map<ObdValue, Double>) -> Unit = { _, _ -> }, private val onSensor: (Boolean) -> Unit = {},
) {
    private val grade = if (kind == DemoKind.BACK) -0.025 else 0.005 // bergab zählt der Lauf nicht
    private val specs = car?.current ?: Specs()
    private val mass = (specs.kg ?: 1640.0) + 75 * ((load?.people ?: 1) - 1) + (load?.extra ?: 0.0)
    private val rises = !main.brakes
    private val engine = Engine(specs, car?.fuel == "E")

    /** Anfang und Ziel in km/h */
    private val from: Double
    private val to: Double
    private var speed: Double

    private var course = if (kind == DemoKind.BACK) 249.0 else 69.0
    private var lat = AIRFIELD.lat
    private var lon = AIRFIELD.lon
    private var height = 0.0
    private var way = 0.0 // m
    private var lifted = false
    private var ended = Double.NaN
    private var clock = 0.0
    private var step = 0

    /** RaceBox und dragy: Die Demo packt ihre Werte wie das Gerät in Bluetooth-Stücke und liest sie wieder aus. */
    private val stream = device?.let { GpsStream(it, onFix, onImu) }

    /** Bei der RaceBox kommt auch die Beschleunigung vom Gerät. */
    private val boxed = device == GpsKind.RACEBOX
    private var sum = Vec(0.0, 0.0, 0.0)

    init {
        when (kind) {
            DemoKind.LAUNCH, DemoKind.BACK, DemoKind.POOR_GPS -> {
                from = 0.0
                to = min(215.0, max(if (rises) main.to else 0.0, 100.0) * 1.06)
                speed = 0.0
            }
            DemoKind.QUARTER -> {
                from = 0.0
                to = 0.0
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
        DemoKind.LAUNCH -> if (main.isWay) stretch(t, main.meters) else launch(t)
        DemoKind.BACK, DemoKind.POOR_GPS -> launch(t)
        DemoKind.QUARTER -> stretch(t, Motor.QUARTER_MILE)
        DemoKind.ROLLING -> drive(t, CRUISE, 50.0, 0.3) ?: if (speed > from / 3.6) -1.5 else null
        DemoKind.BRAKE -> if (t < CRUISE) 0.0 else if (speed > to / 3.6) -min(1.0, (t - CRUISE) / 0.2) * 1.02 * G else null
        DemoKind.CURVES -> if (t < 3) 0.0 else if (t < 36) 3 * sin(t / 2) else null
    }

    private fun launch(t: Double) = drive(t, STAND, 55.0, 0.15) ?: if (speed > 0) -3.0 else null

    /** Vollgas aus dem Stand bis kurz hinter diese Strecke. */
    private fun stretch(t: Double, meters: Double): Double? = when {
        t < STAND -> 0.0
        way < meters + 43 && t < STAND + 55 -> min(1.0, (t - STAND) / 0.15) * fullThrottle()
        speed > 0 -> -4.0
        else -> null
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
            way += speed * STEP
            if (speed > 1) course = (course + side / speed * STEP * 180 / PI + 360) % 360
            lat += speed * STEP * cos(course * PI / 180) / 111_320
            lon += speed * STEP * sin(course * PI / 180) / (111_320 * cos(lat * PI / 180))
            if (step == 0 && boxed) onSensor(true)
            val force = Vec(side + noise(0.1), a + G * grade + noise(0.1), G + noise(0.1))
            // Bei der RaceBox zeigt x nach vorn und y nach links, beim flach liegenden Handy y nach vorn und x nach rechts
            if (boxed) sum += Vec(force.y, -force.x, force.z) else onImu(Imu(t, force.x, force.y, force.z))
            if (withObd && step % 10 == 0) onObd(t, engine.next(t, speed, a))
            if (device != null && step % (100 / device.rate) == 0) {
                val fix = Fix(
                    t, max(0.0, speed + if (speed > 0) noise(0.03) else 0.0), 0.05, 370 + height, 0.7, course, accuracy = if (kind == DemoKind.POOR_GPS && t > STAND + 1) 23.0 else 0.4, position = Place(lat, lon)
                )
                val arrived = t + Random.nextDouble(0.03, 0.06)
                val mean = sum * (if (step == 0) 1.0 else device.rate / 100.0)
                sum = Vec(0.0, 0.0, 0.0)
                for (part in GpsStream.pack(device, 200_000 + t, fix, mean).toList().chunked(20)) stream?.add(part.toByteArray(), arrived)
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
        const val STAND = 5.0 // s im Stand vor dem Start
        const val CRUISE = 8.0 // s gleichmäßige Fahrt vor Gas oder Bremse
        const val TAIL = 6.0 // s nach dem Ende, bis die Messung ausgeht
        val PLACE = Place(48.7, 11.5)
        val AIRFIELD = Place(48.7118, 11.5165) // Flugplatz Manching, dort steht der Demo niemand im Weg
    }
}

/** Motor mit Turbo und Doppelkupplungsgetriebe. next liefert Fahrzeugdaten wie ein OBD-Adapter, passend zu Tempo und Gas. */
private class Engine(specs: Specs, private val electric: Boolean) {
    private val ps = (specs.kw ?: 294.0) * 1.35962
    private val nm = specs.nm ?: (ps * 1.25)
    private var gear = -1
    private var shiftedAt = -9.0
    private var shiftedRpm = 0.0

    /** Seit wann Vollgas */
    private var pushed: Double? = null
    private var heat = 0.0
    private var last = 0.0

    /** Volllast-Drehmoment */
    private fun most(rpm: Double): Double {
        val rise = min(1.0, 0.4 + 0.6 * max(0.0, rpm - 1500) / 1400)
        return min(nm * rise, ps * 7023.5 / rpm * if (rpm > 6400) 1 - (rpm - 6400) / 4500 else 1.0)
    }

    fun next(t: Double, v: Double, a: Double): Map<ObdValue, Double> {
        val kmh = v * 3.6
        val full = a > 2 || (a > 0.5 && kmh > 120)
        val pedal = if (full) 100.0 else if (a > 0.3) 35.0 else 0.0
        // Elektroautos melden meist weder Drehzahl noch Drehmoment
        if (electric) return mapOf(
            ObdValue.CAR to Math.round(kmh).toDouble(), ObdValue.PEDAL to pedal, ObdValue.VOLT to 14.1, ObdValue.BATTERY to 78 - t / 60, ObdValue.OUTSIDE to 8.0,
            ObdValue.LOAD to pedal
        )
        if (gear < 0) gear = max(0, RATIOS.indexOfFirst { kmh * it < 4500 })
        if (kmh * RATIOS[gear] > 6750 && a > 0 && gear < RATIOS.lastIndex) {
            shiftedAt = t
            shiftedRpm = kmh * RATIOS[gear]
            gear++
        } else if (gear > 0 && kmh * RATIOS[gear] < 1500) {
            gear--
        }
        val sync = kmh * RATIOS[gear]
        val part = (t - shiftedAt) / SHIFT
        val rpm = if (part < 1) shiftedRpm + (sync - shiftedRpm) * part else max(if (full && gear == 0) 2600.0 else 850.0, sync)
        if (!full) pushed = null else if (pushed == null) pushed = t
        val spool = pushed?.let { min(1.0, (t - it) / 0.9) * min(1.0, rpm / 2500) } ?: 0.0
        val torque = if (full) most(rpm) * (0.4 + 0.6 * spool) * (if (part < 1) 0.75 else 1.0) else if (pedal > 0) most(rpm) * 0.3 else 12.0
        val power = torque * rpm / 7023.5
        heat = max(0.0, heat + (t - last) * if (full) 0.7 else -0.1)
        last = t
        // Im dritten Gang nimmt der Motor kurz Zündung zurück, damit die Analyse etwas zu melden hat
        val knock = full && gear == 2 && rpm > 5600 && rpm < 6000
        fun pick(a: Double, b: Double) = if (full) a else b
        return mapOf(
            ObdValue.RPM to rpm, ObdValue.TORQUE to torque, ObdValue.POWER to power,
            ObdValue.BOOST to if (full) -0.5 + 1.95 * spool else if (pedal > 0) 0.2 else -0.5,
            ObdValue.PEDAL to pedal, ObdValue.THROTTLE to if (full) 98.0 else pedal, ObdValue.LOAD to if (pedal > 0) pedal else 18.0, ObdValue.CAR to Math.round(kmh).toDouble(),
            ObdValue.TIMING to if (full) 5 + rpm / 1400 - (if (knock) 5.5 else 0.0) else 25.0, ObdValue.INJECT to pick(292.0, 280.0),
            ObdValue.RAIL to pick(245.0, 90.0), ObdValue.RAIL_GOAL to pick(250.0, 90.0), ObdValue.FUEL to power * 0.24 + 1, ObdValue.MAF to power * 0.75, ObdValue.MIX to pick(0.86, 1.0),
            ObdValue.LAMBDA to pick(0.85, 1.0), ObdValue.TRIM_SHORT to 1.6, ObdValue.TRIM_LONG to 2.3, ObdValue.INTAKE to 24 + heat, ObdValue.COOLANT to 88.0,
            ObdValue.OIL to 94 + heat / 2, ObdValue.CAT_FRONT to 640 + heat * 12, ObdValue.CAT_REAR to 590 + heat * 8, ObdValue.OUTSIDE to 8.0, ObdValue.VOLT to 14.2,
            ObdValue.TORQUE_GOAL to if (full) most(rpm) * 1.02 else torque, ObdValue.BOOST_GOAL to pick(1.5, 0.0), ObdValue.FILL to if (pedal > 0) 40 + 130 * spool else 20.0,
            ObdValue.TURBO to if (full) 45_000 + 105_000 * spool else 30_000.0, ObdValue.WASTEGATE to pick(35.0, 90.0), ObdValue.TURBINE to 760 + heat * 15, ObdValue.COOLER to 28 + heat,
            ObdValue.EXHAUST to 700 + heat * 14, ObdValue.TANK to 62.0, ObdValue.ETHANOL to 5.0, ObdValue.BATTERY to 80.0
        )
    }

    private companion object {
        val RATIOS = listOf(119.0, 81.0, 55.0, 41.0, 32.5, 27.0, 22.5) // U/min je km/h
        const val SHIFT = 0.15 // s
    }
}
