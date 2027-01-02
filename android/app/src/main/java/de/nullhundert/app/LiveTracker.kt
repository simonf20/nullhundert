package de.nullhundert.app

import kotlin.math.exp
import kotlin.math.ln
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
    /** Im Stand bestimmt die App gerade Lage und Fahrtrichtung */
    val settling: Boolean = false,
)

/** good heißt genau genug zum Messen, source ist ein externes GPS oder OBD, wenn das Tempo vom Adapter kommt, rate seine gemessene Abtastrate in Hz. */
class GpsStatus(val on: Boolean = false, val good: Boolean = false, val fair: Boolean = false, val source: GpsKind? = null, val accuracy: Double? = null, val rate: Double? = null)

private const val HOLD = 30_000L // ms, so lange gilt im Stand der letzte GPS-Wert

/** Beruhigt die Statusanzeige: Ein Wechsel von Genauigkeit oder Quelle zählt erst, wenn er ein paar Sekunden anhält. */
class GpsSignal {
    private var at = 0L
    private var still = false
    private var level = 0 // 0 = gut, 1 = ungenau, 2 = zählt nicht
    private var source: GpsKind? = null
    private var accuracy: Double? = null
    private var levelSince = 0L
    private var sourceSince = 0L

    fun note(fix: Fix, now: Long = System.currentTimeMillis()) {
        val from = fix.source
        val next = SavedRun.gpsLimits(from).toList().count { (fix.accuracy ?: 0.0) > it }
        val fresh = !status(now).on
        val old = accuracy
        accuracy = if (fresh || old == null || fix.accuracy == null || from != source) fix.accuracy else old * 0.7 + fix.accuracy * 0.3
        at = now
        still = fix.speed < 0.5
        if (fresh || next == level) {
            level = next
            levelSince = 0L
        } else {
            if (levelSince == 0L) levelSince = now
            if (now - levelSince >= if (next > level) 5000 else 2000) {
                level = next
                levelSince = 0L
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
    fun status(now: Long = System.currentTimeMillis(), rate: Double? = null) =
        if (at > 0 && now - at < if (still) HOLD else 6000) GpsStatus(true, level == 0, level == 1, source, accuracy, rate) else GpsStatus()
}

/**
 * Berechnet laufend Tempo und G-Kräfte.
 *
 * Das Tempo kommt vom GPS. Der Sensor füllt nur in Fahrt die Zeit bis zum nächsten Wert und darf sich nie weit davon entfernen.
 * Die Fahrtrichtung lernt die App beim Fahren: Sie vergleicht die GPS-Beschleunigung mit dem Sensor.
 * Neuere Werte zählen mehr, darum passt sie sich an, wenn das Handy umgelegt wird.
 * Vorher nimmt sie die übliche Lage an, sobald das Gerät ruhig liegt, in Fahrt erst bei gleichmäßigem Tempo geradeaus. Das Gelernte bleibt gespeichert und gilt wieder, sobald es gleich geneigt liegt.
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
    private var beat = Beat() // wie oft das GPS Werte liefert
    private var seen = 0L // Uhrzeit des letzten GPS-Werts
    private var wanted = false // Von Hand gewünscht, dann bleibt auch die angenommene Richtung gespeichert
    private var missed = 0 // So oft passte der Sensor zuletzt nicht zum GPS
    private var base: Base? = null
    private var waiting: Waiting? = null
    private var calmSince = Double.NaN

    /** Die Richtung ist in Fahrt nur angenommen. refuted = Sie war falsch, dann hilft nur Lernen */
    private var guessed = false
    private var refuted = false
    private var straight = true // zuletzt keine Kurve

    /** Tempogewinn laut Sensor in m/s und sein Verlauf in den letzten Sekunden */
    private var gain = 0.0
    private val gains = ArrayList<Pair<Double, Double>>()

    /** Aufsummierte Sensorwerte der letzten Sekunden, je Eintrag Zeit und Summe */
    private val trail = ArrayList<Pair<Double, Vec>>()

    /** Wie schlecht jeder Nachlauf zum Sensor passt, gesammelt für die Quelle lagSource. energy = wie viel Gas und Bremse darin steckt */
    private val misfit = DoubleArray(LAGS.size)
    private var energy = 0.0
    private var useful = 0 // So viele Sekunden halfen schon dabei
    private var lagSource: GpsKind? = null

    /** Bremsen: wann zuletzt spürbar, wie stark in m/s² und bis wann */
    private var braked = Double.NEGATIVE_INFINITY
    private var brake = 0.0
    private var pressed = Double.NEGATIVE_INFINITY
    /** m/s², wie stark es zuletzt beschleunigte oder bremste */
    private var pull = 0.0
    /** Das Gerät neigt sich stärker als beim Fahren, also nimmt es jemand in die Hand */
    private var lifted = false

    /** Wann das Auto laut Sensor zum Stehen kam und wie stark es davor bremste */
    private var halted = Double.NEGATIVE_INFINITY
    private var held = 0.0

    /** Start aus dem Stand, solange das GPS hinterherhinkt */
    private var started: Double? = null

    /** Letzter Zwischenwert eines externen GPS, das braucht keine Nachhilfe */
    private var dense = Double.NEGATIVE_INFINITY

    /** Letztes gültiges GPS-Tempo. rate in m/s² */
    private class Base(val t: Double, val speed: Double, val rate: Double)

    /** Höchste G-Kräfte, seit das GPS zuletzt Fahrt gemeldet hat */
    private class Waiting(val t: Double, var gas: Double = 0.0, var brake: Double = 0.0, var left: Double = 0.0, var right: Double = 0.0)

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
        base = null
        speed = 0.0
        gain = 0.0
        gains.clear()
        trail.clear()
        misfit.fill(0.0)
        energy = 0.0
        useful = 0
        braked = Double.NEGATIVE_INFINITY
        brake = 0.0
        pressed = Double.NEGATIVE_INFINITY
        pull = 0.0
        lifted = false
        halted = Double.NEGATIVE_INFINITY
        held = 0.0
        started = null
        dense = Double.NEGATIVE_INFINITY
        refuted = false
        straight = true
        sum = Vec(0.0, 0.0, 0.0)
        count = 0
        boxed = false
        seen = 0L
        forget()
        resetPeaks()
    }

    /**
     * Von vorn. War in other gerade noch GPS da, liegt das Handy noch gleich und die gelernte Fahrtrichtung gilt weiter.
     * Mit renew, also beim Start der Messung, bestimmt die App im Stand die Ruhelage immer neu. In Fahrt ginge das nicht, dort bleibt sie.
     * other ist, wer zuletzt gemessen hat: der Messdienst oder die Seite in der App.
     */
    fun restart(other: LiveTracker, renew: Boolean = false) {
        val same = System.currentTimeMillis() - other.seen < 60_000
        signal = other.signal
        val sums = listOf(other.w, other.wa, other.waa)
        val means = listOf(other.wm, other.wam)
        val axes = listOf(other.rest, other.forward, other.right)
        val box = other.boxed
        val guess = other.guessed to other.refuted
        val stands = other.speed < MOVING
        beat = other.beat
        reset()
        if (!same) return
        boxed = box
        // Auch die alte Ausgleichsgerade zählt dann nicht mehr, sonst gälte die alte Richtung gleich wieder
        if (renew && stands) return
        w = sums[0]
        wa = sums[1]
        waa = sums[2]
        wm = means[0]
        wam = means[1]
        rest = axes[0]
        forward = axes[1]
        right = axes[2]
        guessed = guess.first
        refuted = guess.second
    }

    /** Die RaceBox misst die Beschleunigung. */
    val onBox get() = boxed

    /** Aktuelles Tempo in km/h. */
    val kmh get() = speed * 3.6

    fun resetPeaks() {
        dropForces()
        peakSpeed = kmh
    }

    private fun dropForces() {
        waiting = null
        peakForward = 0.0
        peakBrake = 0.0
        peakSide = 0.0
        peakLeft = 0.0
        peakRight = 0.0
    }

    /** Ab jetzt misst ein anderer Sensor. Die Fahrtrichtung wird neu gelernt, die Höchstwerte bleiben. */
    fun moved(toBox: Boolean) {
        boxed = toBox
        refuted = false
        last = null
        trail.clear() // Seine Achsen liegen anders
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
        missed = 0
        calmSince = Double.NaN
        guessed = false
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
        if (old == null) map?.mark() else if (angle(old, ahead) > 25) {
            // Bis hierher war die Richtung nur angenommen, auch die Höchstwerte stimmen nicht
            map?.back()
            dropForces()
        }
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

    /** Gleichmäßige Fahrt geradeaus: Dann wirkt nur die Schwerkraft, und die Ruhelage lässt sich auch ohne Stillstand bestimmen. */
    private fun steady(s: Imu): Boolean {
        val from = base ?: return false
        return !refuted && straight && s.t - from.t < 2 && kotlin.math.abs(from.rate) < 0.6 && s.t - calmSince >= STEADY
    }

    /** Liegt das Gerät ruhig, gilt die gespeicherte Richtung wieder, wenn die Neigung passt, sonst die übliche Lage. */
    private fun settle(s: Imu) {
        if (!calm(s)) return
        val known = if (keeps) Runs.savedAxes(boxed) else null
        if (known != null && angle(known.first, slow) < 10) align(slow, known.second)
        else if (speed < MOVING || !keeps || steady(s)) { // Manche Demo beginnt in Fahrt
            val asked = wanted
            val moving = keeps && speed >= MOVING
            // RaceBox: x zeigt nach vorn. Handy in der Halterung: Der Rücken zeigt nach vorn, flach liegend die Oberkante.
            val front = if (boxed) Vec(1.0, 0.0, 0.0) else if (kotlin.math.abs(slow.z) < 0.8 * slow.length) Vec(0.0, 0.0, -1.0) else Vec(0.0, 1.0, 0.0)
            // Aus einer anderen Lage gelernt
            w = 0.0
            wa = 0.0
            waa = 0.0
            wm = Vec(0.0, 0.0, 0.0)
            wam = Vec(0.0, 0.0, 0.0)
            if (align(slow, front)) {
                guessed = moving
                if (asked && !moving) keep()
            }
        }
    }

    /** Ob das Gerät seit 1,5 s ruhig liegt. Etwas Zittern in der Hand ist erlaubt, in Fahrt auch Erschütterungen. Gleichmäßiges Bremsen oder Beschleunigen sieht für den Sensor auch ruhig aus, das verrät das GPS. */
    private fun calm(s: Imu): Boolean {
        val pulls = base?.let { s.t - it.t < 3 && kotlin.math.abs(it.rate) > 1 } == true
        val calm = !pulls && (smooth - slow).length < (if (speed < MOVING) 0.5 else 1.0) && kotlin.math.abs(slow.length - G) < 0.6
        if (!calm) calmSince = Double.NaN else if (calmSince.isNaN()) calmSince = s.t
        return calm && s.t - calmSince >= 1.5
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
        trail += s.t to (trail.lastOrNull()?.second ?: Vec(0.0, 0.0, 0.0)) + v * dt
        if (trail[0].first < s.t - 8) trail.subList(0, trail.indexOfFirst { it.first >= s.t - 6 }).clear()

        if (rest == null) settle(s)
        val base = rest ?: return
        val ahead = forward ?: return
        val side = right ?: return
        // Im Stand anders hingelegt oder in die Hand genommen: Die alte Ruhelage stimmt nicht mehr
        if (calm(s) && speed < MOVING && angle(base, slow) > 10) return forget()
        val d = smooth - base
        lifted = kotlin.math.abs(d dot base) / base.length > TILTED
        predict(s.t, d dot ahead, dt, (v - base) dot ahead) // zum Aufsummieren ungeglättet, sonst käme das Tempo zu spät
        val across = (d dot side) / G
        val high = waiting ?: Waiting(s.t).also { waiting = it }
        high.gas = max(high.gas, (d dot ahead) / G)
        high.brake = max(high.brake, -(d dot ahead) / G)
        high.left = max(high.left, -across)
        high.right = max(high.right, across)
        if (this.base?.let { it.speed > MOVING && s.t - it.t < 4 } == true) countPeaks()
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

    /** Höchstwerte zählen erst, wenn das GPS bestätigt, dass das Auto fährt. */
    private fun countPeaks() {
        val high = waiting ?: return
        waiting = null
        peakForward = max(peakForward, high.gas)
        peakBrake = max(peakBrake, high.brake)
        peakLeft = max(peakLeft, high.left)
        peakRight = max(peakRight, high.right)
        peakSide = max(peakSide, max(high.left, high.right))
    }

    /** Die Messung hat einen Start aus dem Stand erkannt. Der Sensor merkt ihn rund eine Sekunde vor dem GPS. */
    fun launch(t: Double) {
        if (rest == null || speed > MOVING) return
        started = t
        speed = max(0.0, since(t))
    }

    /** Tempogewinn in m/s laut Sensor seit t */
    private fun since(t: Double) = if (gains.isEmpty()) 0.0 else gain - gains.at(t).second

    /** Erster Eintrag ab der Zeit t, sonst der letzte */
    private fun <T> List<Pair<Double, T>>.at(t: Double): Pair<Double, T> {
        var low = 0
        var high = size - 1
        while (low < high) {
            val mid = (low + high) / 2
            if (this[mid].first >= t) high = mid else low = mid + 1
        }
        return this[low]
    }

    /** Mittlerer Sensorwert zwischen zwei Zeiten, null, wenn sie zu weit zurückliegen */
    private fun meanOf(from: Double, to: Double): Vec? {
        if (trail.isEmpty() || trail[0].first > from || to - from < 0.05) return null
        val a = trail.at(from)
        val b = trail.at(to)
        val span = b.first - a.first
        return if (span > 0.05) (b.second - a.second) * (1 / span) else null
    }

    /** Mittlere Beschleunigung nach vorn laut Sensor zwischen zwei Zeiten in m/s² */
    private fun pullOf(from: Double, to: Double): Double {
        val base = rest ?: return 0.0
        val ahead = forward ?: return 0.0
        return meanOf(from, to)?.let { (it - base) dot ahead } ?: 0.0
    }

    /** Nachlauf des GPS in s, gelernt oder üblich. Die Demo meldet ohne Verzögerung. */
    private fun lagOf(source: GpsKind?) = if (!keeps) 0.0 else Runs.savedLag(source) ?: if (source == null) USUAL_LAG else USUAL_LAG_EXTERNAL

    /** Ob der Sensor weit genug zurückreicht, um jeden Nachlauf zu prüfen */
    private fun reaches(before: Fix) = trail.firstOrNull()?.let { it.first <= before.t - LAGS.last() } == true

    /** Vergleicht den Tempogewinn zwischen zwei GPS-Werten mit dem des Sensors, um verschiedene Zeiten versetzt. Der passendste Versatz ist der Nachlauf. */
    private fun learnLag(before: Fix, fix: Fix) {
        if (lagSource != fix.source) {
            lagSource = fix.source
            misfit.fill(0.0)
            energy = 0.0
            useful = 0
        }
        if (forward == null || guessed || !reaches(before)) return
        val seconds = fix.t - before.t
        val gained = LAGS.map { pullOf(before.t - it, fix.t - it) * seconds }
        // Nur wo sich der Versatz auswirkt, lässt er sich ablesen
        val spread = gained.max() - gained.min()
        if (spread < 0.5) return
        val keep = 0.97
        val change = fix.speed - before.speed
        gained.forEachIndexed { i, g -> misfit[i] = misfit[i] * keep + (change - g) * (change - g) }
        energy = energy * keep + spread * spread
        val own = fix.source == null
        if (++useful < (if (own) LAG_COUNT else LAG_COUNT_EXTERNAL) || energy < LAG_ENERGY) return
        // Ungewöhnliche Werte müssen deutlich besser passen
        val usual = if (own) USUAL_LAG else USUAL_LAG_EXTERNAL
        val cost = misfit.mapIndexed { i, m -> m + 0.1 * ((LAGS[i] - usual) / (if (own) LAG_SPREAD else LAG_SPREAD_EXTERNAL)).let { it * it } }
        val i = cost.indices.minByOrNull { cost[it] } ?: return
        // Passt kein Versatz gut, stimmt etwas anderes nicht
        if (cost[i] > 0.15 * energy) return
        val bend = if (i == 0 || i == LAGS.size - 1) 0.0 else cost[i - 1] + cost[i + 1] - 2 * cost[i]
        val lag = LAGS[i] + if (bend > 0) 0.05 * (cost[i - 1] - cost[i + 1]) / 2 / bend else 0.0
        val old = Runs.savedLag(fix.source)
        if (keeps && (old == null || kotlin.math.abs(old - lag) >= 0.03)) Runs.saveLag(fix.source, lag)
    }

    /** Was sich laut Sensor geändert hat, seit das Auto so schnell war, wie das GPS jetzt meldet, in m/s */
    private fun late(fix: Fix): Double {
        if (forward == null || last == null) return 0.0
        val lag = lagOf(fix.source)
        val most = 12 * min(2.0, max(0.0, time - fix.t) + lag)
        return since(fix.t - lag).coerceIn(-most, most)
    }

    /** Tempo nach einem neuen GPS-Wert. Er kommt etwas verspätet, der Sensor kennt, was seitdem geschah. */
    private fun blend(fix: Fix, next: Base): Double {
        if (fix.speed < 0.4 && started?.let { fix.t - it < 1.5 } != true) {
            started = null
            return 0.0
        }
        if (forward == null) return fix.speed
        val t = time
        val more = late(fix)
        if (started?.let { t - it < START } == true && fix.speed < speed && fix.speed < MOVING) return speed
        started = null
        // Gerade laut Sensor angehalten, das GPS hinkt noch nach
        if (t - halted < 2 && fix.speed < CREEP + max(0.0, 1.5 - (t - halted)) * held) return 0.0
        if (fix.speed < MOVING) return max(0.0, fix.speed + min(0.0, more))
        halted = Double.NEGATIVE_INFINITY
        val now = near(next, fix.speed + more, t - fix.t)
        // Kleine Unterschiede sind Rauschen und werden gemittelt, große holt die Anzeige sofort auf
        return if ((base?.speed ?: 0.0) >= MOVING && kotlin.math.abs(now - speed) < 1.5) (speed + now) / 2 else now
    }

    /** Schreibt das Tempo bis zum nächsten GPS-Wert fort. Je stärker es zuletzt im GPS stieg oder fiel, desto weiter darf es sich entfernen. */
    private fun predict(t: Double, along: Double, dt: Double, raw: Double) {
        val change = raw * dt
        gain += change
        gains += t to gain
        if (gains[0].first < t - 6) gains.subList(0, gains.indexOfFirst { it.first >= t - 5 }).clear()
        if (along < -0.5) braked = t
        brake = max(-along, brake * exp(-dt))
        if (along < -0.6 * brake) pressed = t
        pull = max(kotlin.math.abs(along), pull * exp(-dt))
        val from = base ?: return
        val age = t - from.t
        if (started?.let { t - it < START } == true && from.speed < MOVING) {
            speed = max(0.0, speed + change)
            return
        }
        if (age > AHEAD || (from.speed < MOVING && t - dense < 0.5)) return
        // Anhalten: Das GPS meldet den Stillstand erst bis zu zwei Sekunden später und nennt bis dahin ein zu hohes Tempo.
        // Im Stillstand endet die Verzögerung schlagartig. Löst jemand nur die Bremse, dauert das länger.
        val sudden = brake > 0.8 && t - pressed < 0.15 * ln(2.4 * brake) + 0.12 && speed < CREEP + (if (Runs.savedLag(lastFix?.source) == null) LAG else KNOWN_LAG) * brake
        if (speed > 0 && along > -0.25 && t - braked < 0.5 && (speed < CREEP || sudden)) {
            speed = 0.0
            halted = t
            held = brake
        }
        if (t - halted < 2) return
        if (from.speed < MOVING) {
            // So langsam darf der Sensor das Tempo nur senken, sonst liefe es in der Hand davon
            if (change < 0) speed = max(0.0, speed + change)
            return
        }
        speed = near(from, speed + change, age)
    }

    /** So weit darf das Tempo laut Sensor vom letzten GPS-Wert abweichen. Kennt die App die Fahrtrichtung und passte der Sensor zuletzt, zählt auch, wie stark es gerade zieht oder bremst, denn das GPS weiß davon noch nichts. */
    private fun near(from: Base, guess: Double, age: Double): Double {
        val sure = if (guessed || missed > 0 || lifted) 0.0 else min(pull, 12.0)
        val reach = (max(0.0, age) + 0.5 + lagOf(lastFix?.source)) * (2 + 1.8 * max(kotlin.math.abs(from.rate), sure))
        return guess.coerceIn(max(0.0, from.speed - reach), from.speed + reach)
    }

    /** Zwischenwert eines externen GPS: Das Tempo ist damit immer frisch, gelernt wird weiter nur einmal pro Sekunde. */
    fun quick(fix: Fix) {
        if (fix.source == GpsKind.OBD) return
        beat.add(fix.t)
        seen = System.currentTimeMillis()
        started = null
        halted = Double.NEGATIVE_INFINITY
        dense = fix.t
        speed = if (fix.speed < 0.4) 0.0 else max(0.0, fix.speed + late(fix))
        base = Base(fix.t, fix.speed, base?.rate ?: 0.0)
        peakSpeed = max(peakSpeed, fix.speed * 3.6)
    }

    /** Das GPS ist da, kennt aber kein Tempo. Zählt nur für die Statusanzeige. */
    fun onWeak(accuracy: Double?) = signal.note(Fix(time, 0.0, 3.0, accuracy = accuracy, guess = true))

    fun onFix(fix: Fix) {
        beat.add(fix.t)
        signal.note(fix)
        map?.confirm(!fix.guess && fix.speed > DRIVING)
        val before = lastFix
        lastFix = fix
        seen = System.currentTimeMillis()
        // Ohne gültiges Tempo oder mit einem Sprung im GPS stimmt der Vergleich nicht
        val rate = if (before != null && !before.guess && !fix.guess && fix.t > before.t && fix.t - before.t < 2.5) (fix.speed - before.speed) / (fix.t - before.t) else null
        if (!fix.guess) {
            val next = Base(fix.t, fix.speed, rate ?: 0.0)
            speed = blend(fix, next)
            base = next
            if (fix.speed > MOVING) countPeaks() else if (fix.speed < 0.4 || fix.t - (waiting?.t ?: fix.t) > 3) waiting = null // Im Stand oder in der Hand bewegt
        } else if (base.let { it == null || fix.t - it.t > 4 }) speed = 0.0 // Tempo unbekannt
        if (kmh > peakSpeed) peakSpeed = min(speed, fix.speed + 1) * 3.6
        if (before != null && rate != null && count >= 5 && kotlin.math.abs(rate) < 15) {
            val lag = lagOf(fix.source)
            val mean = meanOf(before.t - lag, fix.t - lag) ?: (sum * (1.0 / count))
            // In Kurven zieht es zur Seite. Fällt das mit Gas oder Bremse zusammen, würde sich die gelernte Richtung verdrehen
            val turn = if (before.course == null || fix.course == null) 0.0 else (fix.course - before.course + 540) % 360 - 180
            straight = Math.toRadians(kotlin.math.abs(turn)) / (fix.t - before.t) * fix.speed <= CURVE
            if (straight) learn(mean, rate, fix.t - before.t)
            learnLag(before, fix)
            check(mean, rate, before, fix)
        }
        sum = Vec(0.0, 0.0, 0.0)
        count = 0
    }

    /** Passt der Sensor mehrmals nacheinander nicht zum GPS, liegt das Gerät anders als gedacht. */
    private fun check(mean: Vec, rate: Double, before: Fix, fix: Fix) {
        val from = rest ?: return
        val ahead = forward ?: return
        // Solange der Nachlauf nicht gelernt ist, darf jeder mögliche passen
        val others = if (Runs.savedLag(fix.source) != null || !reaches(before)) emptyList() else LAGS.map { kotlin.math.abs(pullOf(before.t - it, fix.t - it) - rate) }
        val miss = (others + kotlin.math.abs(((mean - from) dot ahead) - rate)).min()
        // Eine nur angenommene Richtung muss sich schon bei mäßigem Gas oder Bremsen bewähren
        missed = if (miss > if (guessed) 1.5 else 3.0) missed + 1 else 0
        if (missed < if (guessed) 2 else 4) return
        refuted = guessed
        forget()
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
        if (align(center - raw * (wa / w), raw)) {
            guessed = false
            refuted = false
            keep()
        }
    }

    /** Karte der G-Kräfte eines Laufs, leer ohne bekannte Fahrtrichtung */
    fun forces(samples: List<Imu>, from: Double, to: Double): List<GPoint> {
        return GMap.of(samples, rest ?: return emptyList(), forward ?: return emptyList(), right ?: return emptyList(), from, to)
    }

    /** Zeit des letzten Sensorwerts. */
    val time get() = last?.t ?: 0.0

    fun current(): Live {
        val fix = lastFix
        val gps = fix != null && (last?.t ?: fix.t) - fix.t < if (speed < 0.5) HOLD / 1000 else 4
        val base = rest
        val ahead = forward
        val side = right
        val status = signal.status(rate = beat.rate(if (last != null) time else fix?.t ?: 0.0))
        if (base == null || ahead == null || side == null) {
            return Live(speed * 3.6, false, 0.0, 0.0, peakForward, peakBrake, peakSide, gps, peakSpeed, fix?.source, fix?.accuracy, boxed, status, peakLeft = peakLeft, peakRight = peakRight, settling = last != null && (speed < MOVING || !refuted))
        }
        val d = smooth - base
        return Live(
            speed * 3.6, true, (d dot ahead) / G, (d dot side) / G, peakForward, peakBrake, peakSide, gps, peakSpeed, fix?.source, fix?.accuracy, boxed, status, Runs.gMap.points, peakLeft, peakRight
        )
    }

    private companion object {
        const val G = 9.81
        const val CURVE = 1.0 // m/s², ab dieser Querbeschleunigung laut GPS lernt die App die Fahrtrichtung nicht weiter
        const val MOVING = 2.5 // m/s, erst ab dann schreibt der Sensor das GPS-Tempo fort
        const val AHEAD = 2 // s, höchstens so lange nach dem letzten GPS-Wert
        const val STEADY = 3 // s, so lange muss das Gerät in gleichmäßiger Fahrt ruhig liegen, dann nimmt die App die übliche Lage an
        const val CREEP = 1.2 // m/s, langsamer und die Bremse lässt nach: Das Auto steht
        const val LAG = 0.8 // s, so weit kann das angezeigte Tempo beim Bremsen hinterherhinken, solange der Nachlauf des GPS nicht gelernt ist
        const val KNOWN_LAG = 0.35 // s, und so weit danach
        // Nachlauf des GPS: Um so viele Sekunden beschreibt es ein älteres Tempo, als sein Zeitstempel sagt. Das ist je nach Gerät verschieden, die App lernt es beim Fahren.
        const val USUAL_LAG = 0.3
        const val USUAL_LAG_EXTERNAL = 0.05
        val LAGS = List(31) { it * 0.05 } // s, diese Werte vergleicht sie
        const val LAG_ENERGY = 12.0 // (m/s)², so viel Gas und Bremse braucht es dafür
        const val LAG_COUNT = 2 // und in so vielen Sekunden, eine einzelne kann täuschen
        const val LAG_COUNT_EXTERNAL = 4
        const val LAG_SPREAD = 0.3 // s, so weit weicht es üblicherweise vom üblichen Nachlauf ab
        const val LAG_SPREAD_EXTERNAL = 0.05
        const val TILTED = 1.5 // m/s², so stark ändert sich die Kraft nach unten beim Fahren nicht
        const val START = 2.5 // s, so lange rechnet der Sensor beim Start aus dem Stand dem GPS voraus
        const val DRIVING = 1.4 // m/s, ab dann zählen die G-Kräfte für die Karte
    }
}
