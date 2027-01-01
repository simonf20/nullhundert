package de.nullhundert.app

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

// Wie oft GPS und OBD-Adapter Werte liefern, gleich wie takt.js in der iPhone-App

/** Zählt Werte in den letzten Sekunden. */
class Beat(private val span: Double = 5.0) {
    private val list = ArrayDeque<Double>()

    /** at = Zeit des Werts in s */
    fun add(at: Double) {
        val last = list.lastOrNull()
        if (last != null && (at < last || at - last > span)) list.clear() // Uhr gestellt oder lange nichts gehört
        list.addLast(at)
        while (at - list.first() > span) list.removeFirst()
    }

    /** Werte pro Sekunde, null mit zu wenigen. now = jetzige Zeit derselben Uhr, dann verfällt die Angabe, sobald nichts mehr kommt. */
    fun rate(now: Double): Double? {
        val last = list.lastOrNull() ?: return null
        val first = list.first()
        return if (list.size < 3 || last - first < 1 || now - last > span) null else (list.size - 1) / (last - first)
    }
}

private fun middle(list: List<Double>) = if (list.isEmpty()) null else list.sorted()[list.size / 2]

/** Laufender Takt des OBD-Adapters */
class ObdBeat {
    private val keys = HashMap<ObdValue, Beat>()
    private var last: Pair<Double, Double?> = -9.0 to null

    fun add(at: Double, values: Map<ObdValue, Double>) {
        for (key in values.keys) keys.getOrPut(key) { Beat() }.add(at)
    }

    /** Alle 2 s ein neuer Wert, damit die Anzeige ruhig bleibt */
    fun rate(now: Double): Double? {
        if (abs(now - last.first) >= 2 || last.second == null) last = now to count(now)
        return last.second
    }

    private fun count(now: Double): Double? {
        fun of(list: Collection<ObdValue>) = middle(list.mapNotNull { keys[it]?.rate(now) })
        return of(Takt.MAIN) ?: of(keys.keys)
    }
}

object Takt {
    // Diese fahren in jeder Abfrage mit oder entstehen aus anderen Werten. Der Takt der übrigen sagt mehr.
    private val EVERY = setOf(ObdValue.RPM, ObdValue.CAR, ObdValue.GEAR, ObdValue.POWER)
    val MAIN = ObdValue.entries.filter { it.pace == Pace.FAST && it !in EVERY }
    private val CORE = setOf(0x0C, 0x0D) // Drehzahl und Tempo, siehe Elm.poll

    /** main für Drehmoment, Ladedruck und Ähnliches, rpm für die Drehzahl */
    class Rates(val main: Double, val rpm: Double)

    /** Takt eines Laufs, null ohne genügend Werte */
    fun of(run: SavedRun): Rates? {
        fun rate(key: ObdValue): Double? {
            // Von gleichen Werten sind nur Anfang und Ende gespeichert, dieser Abstand sagt nichts über den Takt
            val gaps = run.info.obd[key].orEmpty().zipWithNext().filter { (a, b) -> a.value != b.value }.map { (a, b) -> b.t - a.t }.filter { it > 0 }
            return if (gaps.size < 5) null else middle(gaps)?.let { 1 / it }
        }
        val rpm = rate(ObdValue.RPM)
        val main = middle(MAIN.mapNotNull(::rate)) ?: rpm ?: return null
        return Rates(main, rpm ?: main)
    }

    /**
     * Welcher Takt mit diesen Werten zu erwarten ist, null ohne häufige Werte.
     * lap = Dauer einer Abfrage in ms und batch = Werte je Abfrage, beides vom Adapter gemessen. Vorher gilt, was üblich ist.
     */
    fun expected(keys: List<ObdValue>, lap: Double = 85.0, batch: Int = 6): Rates? {
        val fast = keys.filter { it.pace == Pace.FAST }.flatMap { it.usual.from }.toSet()
        if (fast.isEmpty()) return null
        val mid = (keys.filter { it.pace == Pace.MID }.flatMap { it.usual.from } + keys.flatMap { it.usual.also }).toSet() - fast
        val core = if (batch >= 4 && fast.containsAll(CORE)) CORE.size else 0
        val size = batch - core
        val parts = max(1, ceil((fast.size - core) / size.toDouble()).toInt())
        val free = parts * size - (fast.size - core)
        val all = parts + if (mid.isNotEmpty() && free == 0) ceil(min(mid.size, size) / size.toDouble()) / 3 else 0.0
        val main = 1000 / lap / all
        return Rates(main, if (core > 0) 1000 / lap else main)
    }

    /** „12 Hz“, unter 10 mit einer Nachkommastelle */
    fun hz(rate: Double) = "${Garage.decimal(rate, if (rate < 9.95) 1 else 0)}\u00A0Hz"

    /** Gemessener Takt des GPS als runder Wert, wenn er dicht an einem üblichen liegt, sonst so, wie er ist */
    fun gps(rate: Double) = listOf(1, 2, 5, 10, 20, 25).find { abs(rate / it - 1) < 0.15 }?.let { "$it\u00A0Hz" } ?: hz(rate)
}
