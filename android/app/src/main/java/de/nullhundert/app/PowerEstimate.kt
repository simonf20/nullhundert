package de.nullhundert.app

import androidx.annotation.StringRes
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Was die Aufzeichnung über die Strecke verrät. Leere Werte sind null. */
data class Road(
    val grade: Double?, val gradeSigma: Double,
    /** hPa und Meter */
    val pressure: Double?, val altitude: Double?,
    /** Fahrtrichtung in Grad, null auf kurviger Strecke */
    val course: Double?,
    /** Auf etwa 10 km gerundet und nur gespeichert, bis das Wetter geladen ist. */
    val place: Place?,
    /** Schlechteste GPS-Genauigkeit in Metern, null vor Version 1.8. */
    val accuracy: Double? = null,
    /** Längste Lücke ohne GPS in Sekunden */
    val gap: Double = 0.0,
)

data class Place(val lat: Double, val lon: Double)

/** Ergebnis der Schätzung, oder missing mit dem Grund, warum es keine gibt. */
class Power(
    val kw: Double = Double.NaN, val low: Double = Double.NaN, val high: Double = Double.NaN,
    /** Die fehlende Angabe, die am meisten bringt. */
    @param:StringRes val hint: Int? = null,
    val paired: Boolean = false,
    @param:StringRes val missing: Int? = null,
)

/**
 * Schätzt die Motorleistung aus einem Beschleunigungslauf, gleich wie leistung.js in der iPhone-App.
 *
 *   P_Rad   = v · (m · λ · a + ½ · ρ · cwA · v² + m · g · f(v) + m · g · Steigung)
 *   P_Motor = P_Rad / η
 *
 * Alle Unsicherheiten sind Standardabweichungen. Fehlt eine Angabe, gilt ein üblicher Wert mit größerer Unsicherheit.
 */
object PowerEstimate {

    private const val G = 9.81
    private const val STEP = 0.1
    private const val MIN_KMH = 60 // darunter begrenzt oft der Grip, nicht der Motor
    private const val HALF = 5 // Fenster für die Beschleunigung: ±0,5 s
    private const val DRIVER = 75 // kg, im fahrbereiten Gewicht enthalten
    private const val FULL_TANK = 0.9 // Füllung, die im fahrbereiten Gewicht enthalten ist
    private const val TANK_KG = 40
    private const val RANGE = 1.5 // Der wahre Wert liegt in etwa neun von zehn Fällen in diesem Bereich
    private const val PAIR_MS = 45 * 60_000
    private const val ELECTRIC_BONUS = 0.05 // ohne Schaltgetriebe

    /** Eine Größe mit ihrer Unsicherheit. */
    private class Value(val value: Double, val sigma: Double)

    /** Mittlerer Wirkungsgrad bis zur Straße, für Tools. */
    fun efficiency(drive: String?, electric: Boolean) = (EFFICIENCY[drive] ?: ANY_DRIVE).value + if (electric) ELECTRIC_BONUS else 0.0

    /** Wirkungsgrad bis zur Straße, mit etwas Reifenschlupf. */
    private val EFFICIENCY = mapOf("F" to Value(0.9, 0.025), "R" to Value(0.89, 0.025), "A" to Value(0.86, 0.03))
    private val ANY_DRIVE = Value(0.885, 0.04)

    private enum class Part(@param:StringRes val hint: Int? = null) {
        DRIVE(R.string.hint_drive), ROTATING(R.string.hint_rotating), LOAD(R.string.hint_load), SHAPE(R.string.hint_shape),
        WEATHER, ROAD(R.string.hint_road), WIND, MEASURING
    }

    private class Solution(val watt: Double, val parts: Map<Part, Double>)

    /** Tempo und Beschleunigung an der Stelle mit der größten Leistung. */
    private class Strongest(val speed: Double, val a: Double)

    /** Geglättetes Tempo in m/s und Beschleunigung in m/s² entlang der Kurve. */
    private fun motion(curve: List<Float>): List<Pair<Double, Double>> = (HALF until curve.size - HALF).map { i ->
        var sum = 0.0
        var slope = 0.0
        for (k in -HALF..HALF) {
            sum += curve[i + k] / 3.6
            slope += k * curve[i + k] / 3.6
        }
        sum / (2 * HALF + 1) to slope / (110 * STEP) // 110 = Summe von k² für k = -5 bis 5
    }

    private fun strongest(curve: List<Float>, force: (Double, Double) -> Double): Strongest? {
        var best: Strongest? = null
        var most = 0.0
        var span = 0.0
        for ((speed, a) in motion(curve)) {
            if (speed * 3.6 < MIN_KMH) continue
            span += STEP
            val power = speed * force(speed, a)
            if (best == null || power > most) {
                best = Strongest(speed, a)
                most = power
            }
        }
        return best?.takeIf { span >= 0.999 }
    }

    private fun rollRadius(tyre: String): Double? {
        val (width, side, rim) = Regex("""(\d{3})/(\d{2}) R(\d{2})""").matchEntire(tyre)?.destructured ?: return null
        return 0.97 * (rim.toInt() * 25.4 / 2 + width.toInt() * side.toInt() / 100.0) / 1000
    }

    /** Trägheit der drehenden Teile als Faktor auf die Masse: Räder und Motor, der Motor je nach Übersetzung. */
    private fun rotating(car: Car, specs: Specs, mass: Double, speed: Double): Value {
        val radius = rollRadius(specs.tyre) ?: 0.32
        val wheels = 5 / radius.pow(2) // vier Räder mit Bremsen, etwa 5 kg m²
        if (car.fuel == "E") return Value(1 + (wheels + 0.05 * (9 / radius).pow(2)) / mass, 0.02)
        val diesel = car.fuel == "D"
        val litres = if (car.ccm > 0) car.ccm / 1000.0 else 2.0
        val engine = (if (diesel) 0.08 + 0.11 * litres else 0.05 + 0.08 * litres) / radius.pow(2)
        val ratio = (specs.rpm ?: if (diesel) 4000.0 else 6000.0) * 2 * PI / 60 * (radius / speed)
        val factor = 1 + (wheels + engine * ratio.pow(2)) / mass
        val known = specs.rpm != null && rollRadius(specs.tyre) != null
        return Value(factor, (if (known) 0.25 else 0.4) * (factor - 1))
    }

    /** Gegenwind in m/s. Auf Höhe des Autos weht etwa halb so viel wie an der Wetterstation. */
    private fun headwind(weather: Weather?, course: Double?): Value {
        if (weather?.wind == null) return Value(0.0, 2.5)
        val wind = weather.wind / 3.6 * 0.55
        if (course == null || weather.direction == null) return Value(0.0, max(1.0, wind * 0.7))
        return Value(wind * cos((weather.direction - course) * PI / 180), 1 + 0.4 * wind)
    }

    /** Masse, Fahrwiderstand und Wirkungsgrad mit allem, was bekannt ist. */
    private class Forces(
        val mass: Double, val temperature: Double?, val drag: Double, val head: Value, val eta: Double, val etaSigma: Double, val resist: (Double) -> Double
    )

    /** Dichte trockener Luft in kg/m³, Druck in hPa, Temperatur in °C */
    private fun densityOf(pressure: Double, temperature: Double) = pressure * 100 / (287.05 * (273.15 + temperature))

    /** Luftdruck vor Ort aus dem auf Meereshöhe */
    private fun pressureAt(sea: Double, altitude: Double) = sea * exp(-altitude / 8400)

    /** Außentemperatur in °C, Luftdichte in kg/m³ und Dichtehöhe in m: So hoch läge ein Ort mit gleich dichter Luft bei Normalwetter. */
    class Air(val temperature: Double, val density: Double?) {
        val height get() = density?.let { 288.15 / 0.0065 * (1 - (it / 1.225).pow(0.235)) }
    }

    /** Die Temperatur kommt aus der Eingabe zur Fahrt, vom Wetterdienst oder vom Fahrzeug. Ohne sie null, ohne gemessenen Luftdruck nur die Temperatur. */
    fun airOf(info: RunInfo): Air? {
        val temperature = info.load?.temperature ?: info.weather?.temperature ?: info.obd[ObdValue.OUTSIDE]?.firstOrNull()?.value ?: return null
        val pressure = info.road?.pressure ?: info.weather?.pressure?.let { sea -> info.road?.altitude?.let { pressureAt(sea, it) } }
        return Air(temperature, pressure?.let { densityOf(it, temperature) })
    }

    private fun forcesOf(run: SavedRun, car: Car) = forcesOf(car, run.info.load ?: Load(), run.info.road, run.info.weather)

    private fun forcesOf(car: Car, load: Load, road: Road?, weather: Weather?): Forces {
        val specs = car.current
        val mass = specs.kg!! + DRIVER * (load.people - 1) + load.extra +
            (if (load.tank == null || car.fuel == "E") 0.0 else TANK_KG * (load.tank - FULL_TANK))
        val temperature = load.temperature ?: weather?.temperature
        val pressure = road?.pressure ?: pressureAt(weather?.pressure ?: 1013.0, road?.altitude ?: 200.0)
        val density = densityOf(pressure, temperature ?: 12.0)
        val drag = 0.5 * density * (specs.area ?: 2.2) * (specs.cw ?: 0.32)
        val grade = road?.grade ?: 0.0
        val head = headwind(weather, road?.course)
        fun resist(v: Double) = drag * (v + head.value) * abs(v + head.value) +
            mass * G * (0.009 + 0.0015 * (v / 27.8) + 0.0003 * (v / 27.8).pow(4) + grade)
        val drive = EFFICIENCY[car.drive] ?: ANY_DRIVE
        return Forces(mass, temperature, drag, head, drive.value + if (car.fuel == "E") ELECTRIC_BONUS else 0.0, drive.sigma, ::resist)
    }

    private const val BIN = 5 // km/h

    /** Drehmoment am Rad in Nm und Leistung in PS über dem Tempo in km/h, für Autos ohne Schaltgetriebe. Zählt vom Losfahren bis zum höchsten Tempo. */
    fun overSpeed(run: SavedRun, car: Car): Pair<List<RpmPoint>, List<RpmPoint>> {
        val f = forcesOf(run, car)
        val radius = rollRadius(car.current.tyre) ?: 0.33
        val points = motion(run.result.curve)
        val peak = points.indices.maxByOrNull { points[it].first } ?: return emptyList<RpmPoint>() to emptyList()
        val bins = sortedMapOf<Int, MutableList<Pair<Double, Double>>>()
        for ((speed, a) in points.take(peak + 1)) {
            if (speed * 3.6 < 10) continue
            val force = f.mass * rotating(car, car.current, f.mass, speed).value * a + f.resist(speed)
            if (force > 0) bins.getOrPut((speed * 3.6 / BIN).roundToInt() * BIN) { ArrayList() } += force * radius to force * speed / f.eta / 735.5
        }
        if (bins.size < 4) return emptyList<RpmPoint>() to emptyList()
        fun curve(pick: (Pair<Double, Double>) -> Double): List<RpmPoint> {
            val means = bins.map { (kmh, list) -> RpmPoint(kmh, list.map(pick).average()) }
            return means.mapIndexed { i, p -> if (i > 0 && i < means.lastIndex) RpmPoint(p.rpm, (means[i - 1].value + 2 * p.value + means[i + 1].value) / 4) else p }
        }
        return curve { it.first } to curve { it.second }
    }

    private fun solve(run: SavedRun, car: Car): Solution? {
        val road = run.info.road
        val specs = car.current
        val f = forcesOf(run, car)
        val mass = f.mass
        val drag = f.drag
        val head = f.head
        val temperature = f.temperature
        val eta = f.eta
        val resist = f.resist

        val top = strongest(run.result.curve) { v, a -> mass * 1.1 * a + resist(v) } ?: return null
        val factor = rotating(car, specs, mass, top.speed)
        val wheel = top.speed * (mass * factor.value * top.a + resist(top.speed))

        fun share(force: Double) = force * top.speed / wheel
        val inertia = share(mass * factor.value * top.a)
        val air = share(drag * (top.speed + head.value).pow(2))
        return Solution(
            wheel / eta,
            mapOf(
                Part.DRIVE to f.etaSigma / eta,
                Part.ROTATING to inertia * factor.sigma / factor.value,
                Part.LOAD to (inertia + share(mass * G * 0.01)) * (if (run.info.load != null) 0.015 else 0.04),
                Part.SHAPE to air * hypot(if (specs.area != null) 0.04 else 0.1, if (specs.cw != null) 0.04 else 0.1),
                Part.WEATHER to air * (if (temperature == null) 0.035 else 0.01),
                Part.ROAD to share(mass * G * (road?.gradeSigma ?: 0.015)),
                Part.WIND to share(2 * drag * top.speed * head.sigma),
                Part.MEASURING to 0.042 // aus simulierten Läufen
            )
        )
    }

    /** Fahrt in Gegenrichtung mit demselben Auto kurz davor oder danach. */
    private fun returnTrip(run: SavedRun, runs: List<SavedRun>): SavedRun? {
        val course = run.info.road?.course ?: return null
        return runs.filter {
            val other = it.info.road?.course
            other != null && it.time != run.time && it.info.demo == run.info.demo && !it.brakes && abs(it.time - run.time) < PAIR_MS &&
                abs((other - course + 540) % 360 - 180) > 155 &&
                it.info.car?.id == run.info.car?.id && it.info.car?.mod == run.info.car?.mod
        }.minByOrNull { abs(it.time - run.time) }
    }

    /** null beim Bremsen. */
    fun of(run: SavedRun, runs: List<SavedRun>): Power? {
        if (run.brakes) return null
        val car = run.car ?: return Power(missing = R.string.power_no_car)
        if (car.current.kg == null) return Power(missing = R.string.power_no_weight)
        val own = solve(run, car) ?: return Power(missing = R.string.power_too_slow)

        var watt = own.watt
        val parts = own.parts.toMutableMap()
        val other = returnTrip(run, runs)?.let { back -> back.car?.takeIf { it.current.kg != null }?.let { solve(back, it) } }
        if (other != null) {
            // Steigung und Wind heben sich auf, zufällige Messfehler werden kleiner
            watt = (watt + other.watt) / 2
            parts[Part.ROAD] = parts.getValue(Part.ROAD) * 0.3
            parts[Part.WIND] = parts.getValue(Part.WIND) * 0.3
            parts[Part.MEASURING] = parts.getValue(Part.MEASURING) / sqrt(2.0)
        }
        val specs = car.current
        val open = listOfNotNull(
            Part.DRIVE.takeIf { car.drive == null },
            Part.ROTATING.takeIf { car.fuel != "E" && (specs.rpm == null || specs.tyre.isEmpty()) },
            Part.LOAD.takeIf { run.info.load == null },
            Part.SHAPE.takeIf { specs.area == null || specs.cw == null },
            Part.ROAD.takeIf { other == null }
        )
        val spread = RANGE * sqrt(parts.values.sumOf { it * it })
        val kw = watt / 1000
        return Power(kw, kw * (1 - spread), kw * (1 + spread), open.maxByOrNull { parts.getValue(it) }?.hint, other != null)
    }

    private const val FIRST_GEAR = 14.0 // Übersetzung im ersten Gang, kürzer geht es nicht

    /** Motorleistung in kW in diesem Augenblick. speed in m/s, pull = Beschleunigung in m/s² laut Sensor, samt Steigung. rpm = gemessene Drehzahl. null ohne Gewicht des Autos. */
    fun now(car: Car, load: Load?, speed: Double, pull: Double, rpm: Double?): Double? {
        val specs = car.current
        if (specs.kg == null) return null
        val f = forcesOf(car, load ?: Load(), null, null)
        val most = FIRST_GEAR * max(1.0, speed) / (rollRadius(specs.tyre) ?: 0.32) * 30 / PI
        val turning = minOf(most, rpm ?: specs.rpm ?: if (car.fuel == "D") 4000.0 else 6000.0)
        val factor = rotating(car, specs.copy(rpm = turning), f.mass, max(1.0, speed)).value
        return max(0.0, speed * (f.mass * factor * pull + f.resist(speed))) / f.eta / 1000
    }

    // --- Strecke ---

    /** Steigung mit ihrer Unsicherheit. noise ist der Fehler einer Höhe, drift ein Fehler über die ganze Strecke, in m. */
    private fun gradeOf(points: List<Pair<Double, Double>>, noise: Double, drift: Double): Value? {
        if (points.size < 4) return null
        val length = points.last().first - points.first().first
        if (length < 40) return null
        val mx = points.map { it.first }.average()
        val my = points.map { it.second }.average()
        val sxx = points.sumOf { (it.first - mx).pow(2) }
        val slope = points.sumOf { (it.first - mx) * (it.second - my) } / sxx
        return if (abs(slope) < 0.15) Value(slope, hypot(noise / sqrt(sxx), drift / length)) else null
    }

    private const val UNKNOWN_SLOPE = 0.015
    private const val ROUGH = 0.022 // So ungenau darf die Steigung für die Anzeige während der Fahrt sein

    /** Mittel aus Barometer und GPS, das genauere zählt mehr. null, wenn es zu ungenau ist. */
    private fun combine(slopes: List<Value>, limit: Double = UNKNOWN_SLOPE): Value? {
        if (slopes.isEmpty()) return null
        val weight = slopes.sumOf { 1 / it.sigma.pow(2) }
        val sigma = max(0.003, 1 / sqrt(weight))
        return if (sigma < limit) Value(slopes.sumOf { it.value / it.sigma.pow(2) } / weight, sigma) else null
    }

    /** Steigung aus [Weg, Höhe], mit dem Barometer und mit dem GPS gemessen. cabin = Fehler durch den Fahrtwind in m */
    fun slopeOf(air: List<Pair<Double, Double>>, cabin: Double, gps: List<Pair<Double, Double>>): Double? =
        combine(listOfNotNull(gradeOf(air, 0.2, cabin), gradeOf(gps, 1.0, 0.0)), ROUGH)?.value

    /**
     * Steigung, Luftdruck, Höhe, Fahrtrichtung und wie gut das GPS war.
     * Beim Beschleunigen zählt alles bis zum höchsten Tempo, beim Bremsen die ganze Aufzeichnung.
     */
    fun roadOf(recording: Recording, brakes: Boolean = false): Road {
        val fixes = recording.fixes.whole()
        val peak = fixes.indices.maxByOrNull { fixes[it].speed }
        val drive = if (brakes) fixes else fixes.take(peak?.plus(1) ?: 0)
        val way = DoubleArray(drive.size)
        var gap = 0.0
        for (i in 1 until drive.size) {
            way[i] = way[i - 1] + (drive[i].speed + drive[i - 1].speed) / 2 * (drive[i].t - drive[i - 1].t)
            gap = max(gap, drive[i].t - drive[i - 1].t)
        }
        fun wayAt(time: Double): Double? {
            val i = drive.indexOfFirst { it.t >= time }
            if (i < 0) return null
            if (i == 0) return if (drive[0].t - time < 1) 0.0 else null
            return way[i - 1] + (way[i] - way[i - 1]) * (time - drive[i - 1].t) / (drive[i].t - drive[i - 1].t)
        }
        // Der Fahrtwind verändert den Druck im Innenraum mit dem Quadrat des Tempos
        val cabin = 0.7 * ((peak?.let { fixes[it].speed } ?: 0.0) / 30).pow(2)
        val slope = combine(listOfNotNull(
            gradeOf(recording.air.mapNotNull { a -> wayAt(a.t)?.let { it to a.altitude } }, 0.2, cabin),
            gradeOf(drive.mapIndexedNotNull { i, f -> if (f.altitude != null && (f.altitudeSigma ?: 99.0) < 8) way[i] to f.altitude else null }, 1.0, 0.0)
        ))

        val headings = drive.filter { it.speed > 8 }.mapNotNull { it.course }.map { it * PI / 180 }
        val east = headings.sumOf { sin(it) }
        val north = headings.sumOf { cos(it) }
        // Mal links, mal rechts: Auf kurvigen Strecken gibt es keine klare Richtung
        val straight = headings.size > 1 && hypot(east, north) > 0.95 * headings.size
        fun List<Double>.mean() = if (isEmpty()) null else average()
        return Road(
            slope?.value, slope?.sigma ?: UNKNOWN_SLOPE,
            recording.air.map { it.pressure }.mean(), drive.mapNotNull { it.altitude }.mean(),
            if (straight) ((atan2(east, north) * 180 / PI + 360) % 360).roundToInt().toDouble() else null,
            peak?.let { fixes[it].place }, drive.mapNotNull { it.accuracy }.maxOrNull(), gap
        )
    }
}
