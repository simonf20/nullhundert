package de.nullhundert.app

import androidx.annotation.StringRes
import java.util.UUID
import kotlin.math.max
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

// Fahrzeugdaten über einen OBD-Adapter mit ELM327-Befehlen, gleich wie obd.js in der iPhone-App.
// Die App liest nur (Dienst 01), sie ändert nichts am Auto.

private class Pid(val length: Int, val read: (IntArray) -> Double)

private fun word(b: IntArray) = b[0] * 256.0 + b[1]
private fun percent(b: IntArray) = b[0] * 100 / 255.0
private fun celsius(b: IntArray) = b[0] - 40.0

/** Einzelwerte des Autos. */
private val PIDS = mapOf(
    0x04 to Pid(1, ::percent), 0x05 to Pid(1, ::celsius), 0x0B to Pid(1) { it[0].toDouble() }, 0x0C to Pid(2) { word(it) / 4 },
    0x0D to Pid(1) { it[0].toDouble() }, 0x0E to Pid(1) { it[0] / 2.0 - 64 }, 0x0F to Pid(1, ::celsius), 0x10 to Pid(2) { word(it) / 100 },
    0x11 to Pid(1, ::percent), 0x33 to Pid(1) { it[0].toDouble() }, 0x42 to Pid(2) { word(it) / 1000 }, 0x44 to Pid(2) { word(it) / 32768 },
    0x46 to Pid(1, ::celsius), 0x49 to Pid(1, ::percent), 0x5C to Pid(1, ::celsius), 0x62 to Pid(1) { it[0] - 125.0 }, 0x63 to Pid(2, ::word)
)

/**
 * Was sich anzeigen lässt. from = benötigte Einzelwerte, once = davon reicht einer am Anfang, slow = ändert sich langsam.
 * low bis high ist auf der Achse im Diagramm immer zu sehen.
 */
enum class ObdValue(
    val key: String, @param:StringRes val title: Int, private val sign: String, val digits: Int, val low: Double, val high: Double,
    val from: List<Int>, val once: List<Int> = emptyList(), val slow: Boolean = false, val calc: (List<Double>) -> Double = { it[0] },
) {
    RPM("rpm", R.string.obd_rpm, "U/min", 0, 0.0, 3000.0, listOf(0x0C)),
    TORQUE("torque", R.string.torque, "Nm", 0, 0.0, 200.0, listOf(0x62), listOf(0x63), calc = { it[0] / 100 * it[1] }),
    POWER("power", R.string.obd_power, "PS", 0, 0.0, 100.0, listOf(0x62, 0x0C), listOf(0x63), calc = { it[0] / 100 * it[2] * it[1] / 7023.5 }),
    BOOST("boost", R.string.obd_boost, "bar", 2, 0.0, 1.0, listOf(0x0B), listOf(0x33), calc = { (it[0] - it[1]) / 100 }),
    PEDAL("pedal", R.string.obd_pedal, "%", 0, 0.0, 100.0, listOf(0x49)),
    THROTTLE("throttle", R.string.obd_throttle, "%", 0, 0.0, 100.0, listOf(0x11)),
    LOAD("load", R.string.obd_load, "%", 0, 0.0, 100.0, listOf(0x04)),
    CAR("car", R.string.obd_car, "km/h", 0, 0.0, 50.0, listOf(0x0D)),
    MAF("maf", R.string.obd_maf, "g/s", 0, 0.0, 100.0, listOf(0x10)),
    TIMING("timing", R.string.obd_timing, "°", 1, 0.0, 20.0, listOf(0x0E)),
    LAMBDA("lambda", R.string.obd_lambda, "λ", 2, 0.8, 1.2, listOf(0x44)),
    OIL("oil", R.string.obd_oil, "°C", 0, 20.0, 120.0, listOf(0x5C), slow = true),
    COOLANT("coolant", R.string.obd_coolant, "°C", 0, 20.0, 110.0, listOf(0x05), slow = true),
    INTAKE("intake", R.string.obd_intake, "°C", 0, 0.0, 60.0, listOf(0x0F), slow = true),
    OUTSIDE("outside", R.string.obd_outside, "°C", 0, 0.0, 30.0, listOf(0x46), slow = true),
    VOLT("volt", R.string.obd_volt, "V", 1, 11.0, 15.0, listOf(0x42), slow = true);

    val unit get() = if (this == RPM && Language.locale.language != "de") "rpm" else sign

    fun text(value: Double?) = value?.let { Garage.decimal(it, digits).replace('-', '−') } ?: "–"

    /** Ob das Auto alles liefert, was der Wert braucht. */
    fun isOffered(pids: Set<Int>) = pids.containsAll(from + once)

    companion object {
        val DEFAULTS = listOf(RPM, TORQUE, POWER, BOOST)
        const val MOST = 6

        fun of(key: String) = entries.find { it.key == key }
    }
}

object Obd {
    /** Bluetooth-Merkmale gängiger Adapter: Antworten und Befehle. Der Veepeak nutzt das erste Paar. */
    val LINES: List<Pair<UUID, UUID>> = listOf(
        shortUuid("fff1") to shortUuid("fff2"), shortUuid("ffe1") to shortUuid("ffe1"), shortUuid("2af0") to shortUuid("2af1"),
        UUID.fromString("bef8d6c9-9c21-4c9e-b632-bd58c1009f9f").let { it to it }
    )
    private val NAME = Regex("obd|elm|vee?peak|v-?link|vgate|icar|carista|kiwi", RegexOption.IGNORE_CASE)

    fun isName(name: String) = NAME.containsMatchIn(name)

    /** Datenbytes aus der Antwort des Adapters, auch über mehrere Zeilen. null bei Fehlern wie „NO DATA“. */
    fun answerBytes(text: String): IntArray? {
        val lines = text.split('\r', '\n').map { it.filter { c -> !c.isWhitespace() }.uppercase() }.filter { it.isNotEmpty() }
        val parts = lines.filter { Regex("[0-9A-F]:[0-9A-F]+").matches(it) }
        val hex = if (parts.isNotEmpty()) {
            // Erst die Gesamtlänge, dann nummerierte Zeilen, am Ende mit Nullen aufgefüllt
            val length = lines.find { Regex("[0-9A-F]{3}").matches(it) }?.toInt(16)
            parts.joinToString("") { it.drop(2) }.let { if (length != null) it.take(length * 2) else it }
        } else {
            lines.find { Regex("41[0-9A-F]+").matches(it) && it.length % 2 == 0 }
        }
        if (hex == null || !hex.startsWith("41")) return null
        return hex.drop(2).chunked(2).filter { it.length == 2 }.map { it.toInt(16) }.toIntArray()
    }

    /** Zerlegt „0C 1A F8 0B 63“ in Einzelwerte. */
    fun readPids(bytes: IntArray?): Map<Int, Double> {
        val found = LinkedHashMap<Int, Double>()
        var i = 0
        while (bytes != null && i < bytes.size) {
            val pid = PIDS[bytes[i]] ?: break
            if (i + 1 + pid.length > bytes.size) break
            found[bytes[i]] = pid.read(bytes.copyOfRange(i + 1, i + 1 + pid.length))
            i += 1 + pid.length
        }
        return found
    }

    /** Bitmaske, welche der 32 Werte ab base + 1 das Auto kennt. */
    fun supported(bytes: IntArray?, base: Int): List<Int> {
        if (bytes == null || bytes.size < 5 || bytes[0] != base) return emptyList()
        return (0 until 32).filter { bytes[1 + it / 8] and (128 shr it % 8) != 0 }.map { base + 1 + it }
    }
}

/**
 * Fragt reihum die gewünschten Werte ab. write schickt an den Adapter, seine Antworten kommen über receive zurück.
 * onValues bekommt jede neue Runde, onReady einmal die Werte, die das Auto kennt. Alles läuft auf einem Thread.
 */
class Elm(
    private val write: (String) -> Unit, private val wanted: () -> List<ObdValue>,
    private val onValues: (Map<ObdValue, Double>) -> Unit, private val onReady: (List<ObdValue>) -> Unit,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private var buffer = ""
    private var open: CompletableDeferred<String>? = null

    /** Letzte Einzelwerte */
    private val known = HashMap<Int, Double>()
    private var batch = 1

    fun receive(text: String) {
        buffer += text.replace("\u0000", "")
        val end = buffer.indexOf('>')
        if (end < 0) return
        val answer = buffer.take(end)
        buffer = buffer.drop(end + 1)
        open?.complete(answer)
        open = null
    }

    private suspend fun ask(command: String, timeout: Long = 1500): String {
        val answer = CompletableDeferred<String>()
        open = answer
        write("$command\r")
        return withTimeoutOrNull(timeout) { answer.await() } ?: "".also { open = null }
    }

    private fun hex(pid: Int) = pid.toString(16).uppercase().padStart(2, '0')

    /** Endet erst, wenn die Coroutine abgebrochen wird. */
    suspend fun run() {
        ask("ATZ", 3000)
        // Echo, Zeilenvorschub, Leerzeichen und Kopfzeilen aus, Protokoll selbst suchen, kurze Wartezeiten
        for (command in listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATSP0", "ATAT2")) ask(command)
        val pids = HashSet<Int>()
        while (pids.isEmpty()) {
            pids += Obd.supported(Obd.answerBytes(ask("0100", 12_000)), 0) // die Suche nach dem Protokoll dauert
            if (pids.isEmpty()) delay(2000) // Zündung noch aus
        }
        for (base in listOf(0x20, 0x40, 0x60)) {
            if (base !in pids) break
            pids += Obd.supported(Obd.answerBytes(ask("01${hex(base)}")), base)
        }
        // Nur CAN-Autos beantworten mehrere Werte auf einmal
        batch = if (Regex("[6-9]").containsMatchIn(ask("ATDPN").replace(Regex("^\\s*A?"), ""))) 6 else 1
        onReady(ObdValue.entries.filter { it.isOffered(pids) })
        poll(pids)
    }

    private suspend fun poll(pids: Set<Int>) {
        var slowAt = 0L
        var slowNext = 0
        var misses = 0
        while (true) {
            val keys = wanted().filter { it.isOffered(pids) }
            val fast = LinkedHashSet<Int>()
            val slow = LinkedHashSet<Int>()
            for (key in keys) {
                (if (key.slow) slow else fast) += key.from
                fast += key.once.filter { it !in known }
            }
            val round = fast.toMutableList()
            if (slow.isNotEmpty() && now() - slowAt > SLOW / slow.size) {
                round += slow.elementAt(slowNext++ % slow.size)
                slowAt = now()
            }
            if (round.isEmpty()) {
                delay(300)
                continue
            }
            val fresh = HashSet<Int>()
            for (part in round.chunked(batch)) {
                val found = Obd.readPids(Obd.answerBytes(ask("01" + part.joinToString("", transform = ::hex))))
                known += found
                fresh += found.keys
            }
            misses = if (fresh.isEmpty()) misses + 1 else 0
            // Manche Adapter können keine Sammelanfragen
            if (misses == 3 && batch > 1) batch = 1
            if (misses > 3) delay(500)
            val values = LinkedHashMap<ObdValue, Double>()
            for (key in keys) {
                val all = key.from + key.once
                if (key.from.any { it in fresh } && all.all { it in known }) values[key] = key.calc(all.map(known::getValue))
            }
            if (values.isNotEmpty()) onValues(values)
        }
    }

    private companion object {
        const val SLOW = 3000L // ms zwischen langsamen Werten
    }
}

/** t in Sekunden ab dem Anfang der Kurve. */
class ObdPoint(val t: Double, val value: Double)

/** Für die Kacheln: aktuelle Werte und Maxima der gewünschten keys. */
class ObdView(val keys: List<ObdValue>, val now: Map<ObdValue, Double>, val max: Map<ObdValue, Double>)

/** Verlauf der letzten Minuten, dazu aktueller Wert und Maximum seit dem Beginn des Laufs. */
class ObdLog {
    private val rows = ArrayDeque<Pair<Double, Map<ObdValue, Double>>>()
    private val now = HashMap<ObdValue, Double>()
    private val at = HashMap<ObdValue, Double>()
    val max = HashMap<ObdValue, Double>()

    fun reset() {
        rows.clear()
        now.clear()
        at.clear()
        max.clear()
    }

    fun add(t: Double, values: Map<ObdValue, Double>) {
        rows.addLast(t to values)
        while (rows.first().first < t - KEEP) rows.removeFirst()
        for ((key, value) in values) {
            now[key] = value
            at[key] = t
            max[key] = max(max[key] ?: value, value)
        }
    }

    fun resetPeaks() {
        max.clear()
        max.putAll(now)
    }

    /** t ist die Zeit des Sensors. */
    fun view(keys: List<ObdValue>, t: Double) = ObdView(keys, now.filter { t - (at[it.key] ?: 0.0) < 5 }, max.toMap())

    /** Werte eines Laufs, leer ohne Daten. */
    fun during(begin: Double, seconds: Double): Map<ObdValue, List<ObdPoint>> {
        val found = LinkedHashMap<ObdValue, MutableList<ObdPoint>>()
        for ((t, values) in rows) {
            if (t < begin - 1 || t > begin + seconds + 1) continue
            for ((key, v) in values) found.getOrPut(key) { ArrayList() } += ObdPoint(rounded(t - begin, 2), rounded(v, 2))
        }
        return found.filterValues { it.size > 1 }
    }

    private companion object {
        const val KEEP = 320 // s, länger als der längste Lauf
    }
}
