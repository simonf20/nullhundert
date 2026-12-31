package de.nullhundert.app

import androidx.annotation.StringRes
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

// Fahrzeugdaten über einen OBD-Adapter mit ELM327-Befehlen, gleich wie obd.js in der iPhone-App.
// Die App liest nur (Dienste 01, 03, 07 und 0A). Einzige Ausnahme: Auf ausdrücklichen Wunsch löscht sie den Fehlerspeicher (Dienst 04).

private class Pid(val length: Int, val read: (IntArray) -> Double)

private fun word(b: IntArray) = b[0] * 256.0 + b[1]
private fun percent(b: IntArray) = b[0] * 100 / 255.0
private fun celsius(b: IntArray) = b[0] - 40.0
private fun trim(b: IntArray) = b[0] * 100 / 128.0 - 100
private fun ratio(b: IntArray) = word(b) / 32768
private fun hot(b: IntArray) = word(b) / 10 - 40

/** Erst sagt ein Byte, welche Fühler es gibt. NaN heißt: Den ersten gibt es nicht. */
private fun first(b: IntArray) = if (b[0] and 1 != 0) b[1] * 256.0 + b[2] else Double.NaN

/** Einzelwerte des Autos. */
private val PIDS = mapOf(
    0x04 to Pid(1, ::percent), 0x05 to Pid(1, ::celsius), 0x06 to Pid(1, ::trim), 0x07 to Pid(1, ::trim), 0x0B to Pid(1) { it[0].toDouble() },
    0x0C to Pid(2) { word(it) / 4 }, 0x0D to Pid(1) { it[0].toDouble() }, 0x0E to Pid(1) { it[0] / 2.0 - 64 }, 0x0F to Pid(1, ::celsius),
    0x10 to Pid(2) { word(it) / 100 }, 0x11 to Pid(1, ::percent), 0x23 to Pid(2) { word(it) / 10 }, 0x24 to Pid(4, ::ratio), 0x2F to Pid(1, ::percent),
    0x33 to Pid(1) { it[0].toDouble() }, 0x34 to Pid(4, ::ratio), 0x3C to Pid(2, ::hot), 0x3E to Pid(2, ::hot), 0x42 to Pid(2) { word(it) / 1000 },
    0x43 to Pid(2) { word(it) * 100 / 255 }, 0x52 to Pid(1, ::percent), 0x5B to Pid(1, ::percent), 0x61 to Pid(1) { it[0] - 125.0 },
    0x6D to Pid(11) { first(it) / 10 }, 0x72 to Pid(5) { if (it[0] and 2 != 0) it[2] * 100 / 255.0 else if (it[0] and 1 != 0) it[1] * 100 / 255.0 else Double.NaN }, 0x74 to Pid(5) { first(it) * 10 },
    0x75 to Pid(7) { if (it[0] and 4 != 0) (it[3] * 256 + it[4]) / 10.0 - 40 else Double.NaN }, 0x77 to Pid(5) { if (it[0] and 1 != 0) it[1] - 40.0 else Double.NaN },
    0x70 to Pid(10) { first(it) / 32 }, 0x78 to Pid(9) { first(it) / 10 - 40 }, 0x8E to Pid(1) { it[0] - 125.0 }, 0xA4 to Pid(4) { if (it[0] and 1 != 0 && it[1] shr 4 > 0) (it[1] shr 4).toDouble() else Double.NaN },
    0x44 to Pid(2, ::ratio), 0x46 to Pid(1, ::celsius), 0x49 to Pid(1, ::percent), 0x4F to Pid(4) { it[3] * 10.0 }, 0x59 to Pid(2) { word(it) / 10 },
    0x5C to Pid(1, ::celsius), 0x5D to Pid(2) { word(it) / 128 - 210 }, 0x5E to Pid(2) { word(it) / 20 }, 0x62 to Pid(1) { it[0] - 125.0 },
    0x63 to Pid(2, ::word), 0x87 to Pid(5) { (it[1] * 256.0 + it[2]) / 32 }
)

/** Ein Weg zu einem Wert. from = benötigte Einzelwerte, once = davon reicht einer am Anfang, also = die kommen seltener. */
class Way(val from: List<Int>, val once: List<Int> = emptyList(), val also: List<Int> = emptyList(), val calc: (List<Double>) -> Double? = { it[0] }) {
    /** Alle Einzelwerte in der Reihenfolge für calc */
    val parts = from + once + also
}

/** Wie oft ein Wert kommt: so oft wie möglich, seltener oder alle paar Sekunden. */
enum class Pace { FAST, MID, SLOW }

/**
 * Was sich anzeigen lässt. ways = Wege zum Wert, der erste, für den das Auto alles liefert, gilt.
 * low bis high ist auf der Achse im Diagramm immer zu sehen.
 */
enum class ObdValue(
    val key: String, @param:StringRes val title: Int, private val sign: String, val digits: Int, val low: Double, val high: Double,
    val pace: Pace, private vararg val ways: Way,
) {
    RPM("rpm", R.string.obd_rpm, "U/min", 0, 0.0, 3000.0, Pace.FAST, Way(listOf(0x0C))),

    /** 0x62 enthält nach der Norm auch das Drehmoment, das der Motor für seine eigene Reibung braucht. Nennt das Auto sie (0x8E), zieht die App sie ab. */
    TORQUE(
        "torque", R.string.torque, "Nm", 0, 0.0, 200.0, Pace.FAST, Way(listOf(0x62), listOf(0x63), listOf(0x8E)) { (it[0] - abs(it[2])) / 100 * it[1] },
        Way(listOf(0x62), listOf(0x63)) { it[0] / 100 * it[1] }
    ),
    POWER(
        "power", R.string.obd_power, "PS", 0, 0.0, 100.0, Pace.FAST, Way(listOf(0x62, 0x0C), listOf(0x63), listOf(0x8E)) { (it[0] - abs(it[3])) / 100 * it[2] * it[1] / 7023.5 },
        Way(listOf(0x62, 0x0C), listOf(0x63)) { it[0] / 100 * it[2] * it[1] / 7023.5 }
    ),
    TORQUE_GOAL("torqueGoal", R.string.obd_torque_goal, "Nm", 0, 0.0, 200.0, Pace.MID, Way(listOf(0x61), listOf(0x63)) { it[0] / 100 * it[1] }),

    /** Erst seit 2019 in der Norm, kaum ein Auto nennt ihn. Sonst rechnet die App ihn aus Drehzahl und Tempo aus, siehe GearBox. */
    GEAR("gear", R.string.obd_gear, "", 0, 0.0, 7.0, Pace.FAST, Way(listOf(0xA4)), Way(listOf(0x0C, 0x0D)) { null }),

    /** 0x0B endet bei 2,55 bar absolut. Autos mit mehr Druck nennen in 0x4F, wofür der höchste Wert steht. */
    BOOST(
        "boost", R.string.obd_boost, "bar", 2, 0.0, 1.0, Pace.FAST, Way(listOf(0x87), listOf(0x33)) { (it[0] - it[1]) / 100 },
        Way(listOf(0x0B), listOf(0x33, 0x4F)) { ((if (it[2] > 0) it[0] * it[2] / 255 else it[0]) - it[1]) / 100 },
        Way(listOf(0x0B), listOf(0x33)) { (it[0] - it[1]) / 100 }
    ),
    BOOST_GOAL("boostGoal", R.string.obd_boost_goal, "bar", 2, 0.0, 1.0, Pace.MID, Way(listOf(0x70), listOf(0x33)) { (it[0] - it[1]) / 100 }),
    TURBO("turbo", R.string.obd_turbo, "U/min", 0, 0.0, 100_000.0, Pace.MID, Way(listOf(0x74))),
    WASTEGATE("wastegate", R.string.obd_wastegate, "%", 0, 0.0, 100.0, Pace.MID, Way(listOf(0x72))),
    PEDAL("pedal", R.string.obd_pedal, "%", 0, 0.0, 100.0, Pace.FAST, Way(listOf(0x49))),
    THROTTLE("throttle", R.string.obd_throttle, "%", 0, 0.0, 100.0, Pace.MID, Way(listOf(0x11))),
    LOAD("load", R.string.obd_load, "%", 0, 0.0, 100.0, Pace.MID, Way(listOf(0x04))),
    FILL("fill", R.string.obd_fill, "%", 0, 0.0, 100.0, Pace.MID, Way(listOf(0x43))),
    CAR("car", R.string.obd_car, "km/h", 0, 0.0, 50.0, Pace.FAST, Way(listOf(0x0D))),
    TIMING("timing", R.string.obd_timing, "°", 1, 0.0, 20.0, Pace.FAST, Way(listOf(0x0E))),
    INJECT("inject", R.string.obd_inject, "°", 1, 0.0, 20.0, Pace.MID, Way(listOf(0x5D))),
    RAIL("rail", R.string.obd_rail, "bar", 0, 0.0, 200.0, Pace.MID, Way(listOf(0x23)), Way(listOf(0x59))),
    RAIL_GOAL("railGoal", R.string.obd_rail_goal, "bar", 0, 0.0, 200.0, Pace.MID, Way(listOf(0x6D))),
    FUEL("fuel", R.string.obd_fuel, "l/h", 1, 0.0, 20.0, Pace.MID, Way(listOf(0x5E))),
    MAF("maf", R.string.obd_maf, "g/s", 0, 0.0, 100.0, Pace.MID, Way(listOf(0x10))),
    MIX("mix", R.string.obd_mix, "λ", 2, 0.8, 1.2, Pace.MID, Way(listOf(0x34)), Way(listOf(0x24))),
    LAMBDA("lambda", R.string.obd_lambda, "λ", 2, 0.8, 1.2, Pace.MID, Way(listOf(0x44))),
    TRIM_SHORT("trimShort", R.string.obd_trim_short, "%", 1, -10.0, 10.0, Pace.MID, Way(listOf(0x06))),
    TRIM_LONG("trimLong", R.string.obd_trim_long, "%", 1, -10.0, 10.0, Pace.SLOW, Way(listOf(0x07))),
    INTAKE("intake", R.string.obd_intake, "°C", 0, 0.0, 60.0, Pace.SLOW, Way(listOf(0x0F))),
    COOLANT("coolant", R.string.obd_coolant, "°C", 0, 20.0, 110.0, Pace.SLOW, Way(listOf(0x05))),
    OIL("oil", R.string.obd_oil, "°C", 0, 20.0, 120.0, Pace.SLOW, Way(listOf(0x5C))),
    CAT_FRONT("catFront", R.string.obd_cat_front, "°C", 0, 200.0, 800.0, Pace.SLOW, Way(listOf(0x3C))),
    CAT_REAR("catRear", R.string.obd_cat_rear, "°C", 0, 200.0, 800.0, Pace.SLOW, Way(listOf(0x3E))),
    EXHAUST("exhaust", R.string.obd_exhaust, "°C", 0, 200.0, 800.0, Pace.SLOW, Way(listOf(0x78))),
    TURBINE("turbine", R.string.obd_turbine, "°C", 0, 200.0, 800.0, Pace.SLOW, Way(listOf(0x75))),
    COOLER("cooler", R.string.obd_cooler, "°C", 0, 0.0, 60.0, Pace.SLOW, Way(listOf(0x77))),
    OUTSIDE("outside", R.string.obd_outside, "°C", 0, 0.0, 30.0, Pace.SLOW, Way(listOf(0x46))),
    VOLT("volt", R.string.obd_volt, "V", 1, 11.0, 15.0, Pace.SLOW, Way(listOf(0x42))),
    TANK("tank", R.string.obd_tank, "%", 0, 0.0, 100.0, Pace.SLOW, Way(listOf(0x2F))),
    ETHANOL("ethanol", R.string.obd_ethanol, "%", 0, 0.0, 100.0, Pace.SLOW, Way(listOf(0x52))),
    BATTERY("battery", R.string.obd_battery, "%", 0, 0.0, 100.0, Pace.SLOW, Way(listOf(0x5B)));

    val unit get() = if (this == POWER) Units.powerName else plainUnit

    /** Einheit der gespeicherten Werte, bei der Leistung immer PS */
    val plainUnit get() = if (sign == "U/min" && Language.locale.language != "de") "rpm" else sign

    /** Wert in der gewählten Einheit */
    fun shown(value: Double) = if (this == POWER) Units.toPower(value) else value

    fun text(value: Double?) = value?.let { Garage.decimal(shown(it), digits).replace('-', '−') } ?: "–"

    /** Üblicher Weg, für die Schätzung der Abtastrate. Kaum ein Auto nennt den Gang selbst. */
    val usual get() = if (this == GEAR) ways[1] else ways[0]

    /** Der erste Weg, für den das Auto alles liefert, null ohne einen. */
    fun way(pids: Set<Int>) = ways.find { pids.containsAll(it.parts) }
    fun isOffered(pids: Set<Int>) = way(pids) != null

    companion object {
        val DEFAULTS = listOf(RPM, TORQUE, POWER, BOOST)

        /** Was nach der Fahrt am Anfang zu sehen ist */
        /** Bei diesen zählt auch der niedrigste Wert: zurückgenommene Zündung, zu wenig Kraftstoffdruck, schwache Batterie oder mageres und fettes Gemisch. */
        val LOW = listOf(TIMING, MIX, LAMBDA, TRIM_SHORT, TRIM_LONG, RAIL, VOLT, BATTERY)
        val SEEN = listOf(RPM, GEAR, TORQUE, POWER, BOOST, PEDAL, TIMING, MIX, INTAKE, COOLANT, OIL)

        /** Was es nur mit Verbrennungsmotor gibt. Für Elektroautos blendet die App es aus. */
        private val ENGINE_ONLY = setOf(
            GEAR, BOOST, BOOST_GOAL, TURBO, WASTEGATE, TURBINE, COOLER, THROTTLE, FILL, TIMING, INJECT, RAIL, RAIL_GOAL, FUEL, MAF, MIX, LAMBDA, TRIM_SHORT, TRIM_LONG, INTAKE, OIL, CAT_FRONT, CAT_REAR, EXHAUST, TANK, ETHANOL
        )

        /** Werte, die zum Auto passen: nach dem ersten Verbinden, was es liefert, davor nach dem Antrieb. */
        fun fitting(adapter: Device?, car: Car?): List<ObdValue> = adapter?.offers?.let { offers -> entries.filter { it in offers } }
            ?: entries.filter { car?.fuel != "E" || it !in ENGINE_ONLY }

        /** Das braucht die Motoranalyse. Während der Messung fragt die App diese Werte immer mit ab. */
        val ANALYSIS = entries - setOf(GEAR, FILL, TANK, ETHANOL, BATTERY)

        fun of(key: String) = entries.find { it.key == key }
    }
}

object Obd {
    /** Ob das gemeldete Drehmoment die eigene Reibung schon nicht mehr enthält. */
    fun isNet(pids: Set<Int>) = 0x8E in pids

    /** Eigene Reibung des Motors in Nm, grob aus Hubraum (cm³) und Drehzahl. */
    fun friction(ccm: Int, rpm: Double) = ccm / 1000.0 * (6 + rpm / 450)

    /** Drehmoment und Leistung ohne die Reibung. Nur positive Werte ändern sich. */
    fun withoutFriction(values: Map<ObdValue, Double>, ccm: Int, rpm: Double?): Map<ObdValue, Double> {
        val torque = values[ObdValue.TORQUE] ?: return values
        if (ccm == 0 || rpm == null || rpm <= 0 || torque <= 0) return values
        val net = max(0.0, torque - friction(ccm, rpm))
        return values + (ObdValue.TORQUE to net) + (if (ObdValue.POWER in values) mapOf(ObdValue.POWER to net * rpm / 7023.5) else emptyMap())
    }

    /** Drehmoment und Leistung ohne und mit Reibung. own = Das Auto hat sie schon abgezogen. Ohne Hubraum fehlt der zweite Teil. */
    fun bothWays(values: Map<ObdValue, Double>, ccm: Int, rpm: Double?, own: Boolean): Pair<Map<ObdValue, Double>, Map<ObdValue, Double>> {
        val torque = values[ObdValue.TORQUE]
        if (ccm <= 0 || rpm == null || rpm <= 0 || torque == null || torque <= 0) return values to emptyMap()
        val other = if (own) values + (ObdValue.TORQUE to torque + friction(ccm, rpm)) + (if (ObdValue.POWER in values) mapOf(ObdValue.POWER to (torque + friction(ccm, rpm)) * rpm / 7023.5) else emptyMap())
        else withoutFriction(values, ccm, rpm)
        val (net, gross) = if (own) values to other else other to values
        return net to gross.filterKeys { it == ObdValue.TORQUE || it == ObdValue.POWER }
    }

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

    /**
     * Fehlercodes aus der Antwort auf „03“, „07“ oder „0A“, etwa P0299. head ist der Anfang der Antwort („43“, „47“, „4A“).
     * counted = nach dem Anfang steht erst die Anzahl. null, wenn das Auto nicht geantwortet hat.
     */
    fun readCodes(text: String, counted: Boolean, head: String = "43"): List<String>? {
        val lines = text.split('\r', '\n').map { it.filter { c -> !c.isWhitespace() }.uppercase() }.filter { it.isNotEmpty() }
        val long = lines.filter { Regex("[0-9A-F]:[0-9A-F]+").matches(it) }.joinToString("") { it.drop(2) }
        val parts = lines.filter { it.startsWith(head) && Regex("[0-9A-F]+").matches(it) } + listOf(long).filter { it.startsWith(head) }
        if (parts.isEmpty()) return null
        return parts.flatMap { part ->
            val most = if (counted) part.drop(2).take(2).toIntOrNull(16) ?: 0 else 99
            part.drop(if (counted) 4 else 2).chunked(4).filter { it.length == 4 }.take(most).filter { it != "0000" }.map { code ->
                val first = code[0].digitToInt(16)
                "${"PCBU"[first shr 2]}${first and 3}${code.drop(1)}"
            }
        }.distinct()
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

/** Gespeicherte, noch nicht bestätigte und dauerhafte Fehler. */
class Codes(val stored: List<String>, val pending: List<String>, val permanent: List<String>)

enum class ClearState { OK, RUNNING, REFUSED, SILENT }

/** Ergebnis des Löschens, mit den Fehlern, die danach noch da sind. */
class ClearAnswer(val state: ClearState, val codes: Codes? = null)

/**
 * Fragt reihum die gewünschten Werte ab. write schickt an den Adapter, seine Antworten kommen über receive zurück.
 * onValues bekommt jede neue Runde, onReady einmal die Werte, die das Auto kennt, und die gespeicherten Fehler. Alles läuft auf einem Thread.
 */
class Elm(
    private val write: (String) -> Unit, private val wanted: () -> List<ObdValue>,
    private val onValues: (Map<ObdValue, Double>) -> Unit, private val onReady: (List<ObdValue>, List<String>?, Boolean) -> Unit,
    /** false: Das Auto antwortet nicht mehr, etwa mit Zündung aus. true: Es ist wieder da. */
    private val onAlive: (Boolean) -> Unit = {},
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private var buffer = ""
    private var open: CompletableDeferred<String>? = null

    /** Letzte Einzelwerte */
    private val known = HashMap<Int, Double>()
    var batch = 1
        private set
    private var can = false

    /** Auftrag zwischen zwei Runden, etwa Fehler auslesen. drop meldet, dass die Verbindung abgerissen ist. */
    private class Job(val run: suspend () -> Unit, val drop: () -> Unit)

    private val jobs = ArrayDeque<Job>()
    private var active: Job? = null
    private var ready = false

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

    /** Führt job zwischen zwei Runden aus. null, wenn das Auto noch fehlt oder die Verbindung abreißt. */
    private suspend fun <T> between(job: suspend () -> T?): T? {
        if (!ready) return null
        val done = CompletableDeferred<T?>()
        jobs.addLast(Job({ done.complete(job()) }, { done.complete(null) }))
        return done.await()
    }

    private suspend fun allCodes(): Codes? {
        val stored = Obd.readCodes(ask("03", 3000), can)
        val pending = Obd.readCodes(ask("07", 3000), can, "47")
        val permanent = Obd.readCodes(ask("0A", 3000), can, "4A")
        return stored?.let { Codes(it, pending.orEmpty(), permanent.orEmpty()) }
    }

    /** Alle Fehler, null ohne Antwort. */
    suspend fun readAll(): Codes? = between { allCodes() }

    /** Löscht den Fehlerspeicher. Bei laufendem Motor schickt die App nichts. */
    suspend fun clear(): ClearAnswer = between {
        val rpm = Obd.readPids(Obd.answerBytes(ask("010C")))[0x0C]
        if (rpm == null) return@between null
        if (rpm > 0) return@between ClearAnswer(ClearState.RUNNING)
        val lines = ask("04", 6000).split('\r', '\n').map { it.filter { c -> !c.isWhitespace() }.uppercase() }
        when {
            lines.any { it.startsWith("44") } -> {
                delay(1000)
                ClearAnswer(ClearState.OK, allCodes())
            }
            lines.any { it.startsWith("7F04") } -> ClearAnswer(ClearState.REFUSED)
            else -> null
        }
    } ?: ClearAnswer(ClearState.SILENT)

    /** Endet erst, wenn die Coroutine abgebrochen wird. */
    suspend fun run() = try {
        connect()
    } finally {
        ready = false
        active?.drop?.invoke()
        jobs.forEach { it.drop() }
        jobs.clear()
    }

    private suspend fun connect() {
        ask("ATZ", 3000)
        // Echo, Zeilenvorschub, Leerzeichen und Kopfzeilen aus, Protokoll selbst suchen, kurze Wartezeiten
        for (command in listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATSP0", "ATAT2")) ask(command)
        val pids = HashSet<Int>()
        while (pids.isEmpty()) {
            pids += Obd.supported(Obd.answerBytes(ask("0100", 12_000)), 0) // die Suche nach dem Protokoll dauert
            if (pids.isEmpty()) delay(2000) // Zündung noch aus
        }
        for (base in listOf(0x20, 0x40, 0x60, 0x80, 0xA0)) {
            if (base !in pids) break
            pids += Obd.supported(Obd.answerBytes(ask("01${hex(base)}")), base)
        }
        // Nur CAN-Autos beantworten mehrere Werte auf einmal
        can = Regex("[6-9]").containsMatchIn(ask("ATDPN").replace(Regex("^\\s*A?"), ""))
        batch = if (can) 6 else 1
        val codes = Obd.readCodes(ask("03", 3000), can)
        onReady(ObdValue.entries.filter { it.isOffered(pids) }, codes, Obd.isNet(pids))
        ready = true
        poll(pids)
    }

    private var alive = true

    /** Dauer einer Abfrage im Mittel in ms, 0 = noch nicht gemessen */
    var lap = 0.0
        private set

    private fun tell(there: Boolean) {
        if (there == alive) return
        alive = there
        onAlive(there)
    }

    /** Fragt nach, ob das Auto noch da ist. */
    private suspend fun check() = tell(Obd.supported(Obd.answerBytes(ask("0100")), 0).isNotEmpty())

    private suspend fun poll(pids: Set<Int>) {
        var slowAt = 0L
        var slowNext = 0
        var midNext = 0
        var count = 0
        var misses = 0
        while (true) {
            while (jobs.isNotEmpty()) {
                active = jobs.removeFirst()
                active?.run?.invoke()
                active = null
            }
            val ways = wanted().mapNotNull { key -> key.way(pids)?.let { key to it } }
            val fast = LinkedHashSet<Int>()
            for ((key, way) in ways) {
                if (key.pace == Pace.FAST) fast += way.from
                fast += way.once.filter { it !in known }
            }
            fun others(pace: Pace) = ways.filter { it.first.pace == pace }.flatMap { it.second.from }
            val mid = (others(Pace.MID) + ways.flatMap { it.second.also }).distinct() - fast
            val slow = others(Pace.SLOW).distinct() - fast
            val round = fast.toMutableList()
            if (slow.isNotEmpty() && now() - slowAt > SLOW / slow.size) {
                round += slow[slowNext++ % slow.size]
                slowAt = now()
            }
            // Seltenere Werte füllen freie Plätze der Sammelanfrage, sonst bekommen sie jede dritte Runde eine eigene
            // Drehzahl und Tempo fahren in jeder Sammelanfrage mit, damit der Gang so oft wie möglich kommt
            val core = if (batch >= 4 && fast.containsAll(GEAR)) GEAR else emptyList()
            val size = batch - core.size
            val free = (size - (round.size - core.size) % size) % size
            val room = minOf(mid.size, if (free > 0) free else if (count % 3 == 0 || fast.isEmpty()) size else 0)
            repeat(room) { round += mid[midNext++ % mid.size] }
            count++
            if (round.isEmpty()) {
                delay(300)
                if (count % 10 == 0) check()
                continue
            }
            var heard = false
            for (part in (round - core.toSet()).chunked(size).ifEmpty { listOf(emptyList()) }) {
                val asked = now()
                val found = Obd.readPids(Obd.answerBytes(ask("01" + (core + part).joinToString("", transform = ::hex))))
                if (found.isNotEmpty()) (now() - asked).toDouble().let { lap = if (lap == 0.0) it else lap * 0.9 + it * 0.1 }
                known += found
                if (found.isNotEmpty()) heard = true
                report(ways, found.keys)
            }
            misses = if (heard) 0 else misses + 1
            // Manche Adapter können keine Sammelanfragen
            if (misses == 3 && batch > 1) batch = 1
            if (heard) tell(true)
            if (misses > 3) delay(500)
            if (misses > 5) check()
        }
    }

    /** Rechnet aus einer Antwort die Werte aus. fresh = die neuen Einzelwerte, der erste eines Wegs muss dabei sein. */
    private fun report(ways: List<Pair<ObdValue, Way>>, fresh: Set<Int>) {
        val values = LinkedHashMap<ObdValue, Double>()
        for ((key, way) in ways) {
            val all = way.parts
            if (way.from.first() in fresh && all.all { it in known }) way.calc(all.map(known::getValue))?.takeIf { !it.isNaN() }?.let { values[key] = it }
        }
        if (values.isNotEmpty()) onValues(values)
    }

    private companion object {
        const val SLOW = 3000L // ms zwischen langsamen Werten
        val GEAR = listOf(0x0c, 0x0d) // Drehzahl und Tempo, daraus wird der Gang
    }
}

/** t in Sekunden ab dem Anfang der Kurve. */
class ObdPoint(val t: Double, val value: Double)

/** Für die Kacheln: aktuelle Werte und Maxima der gewünschten keys. */
class ObdView(val keys: List<ObdValue>, val now: Map<ObdValue, Double>, val max: Map<ObdValue, Double>, val min: Map<ObdValue, Double> = emptyMap(), val gross: Map<ObdValue, Double> = emptyMap(), val full: Map<ObdValue, Double> = emptyMap(), val taught: Pair<Double, Double>? = null)

/** Verlauf der letzten Minuten, dazu aktueller Wert und Maximum seit dem Beginn des Laufs. */
class ObdLog {
    private val rows = ArrayDeque<Pair<Double, Map<ObdValue, Double>>>()
    private val now = HashMap<ObdValue, Double>()
    private val at = HashMap<ObdValue, Double>()
    val max = HashMap<ObdValue, Double>()

    /** Höchstes Drehmoment und höchste Leistung samt der Reibung im Motor */
    val gross = HashMap<ObdValue, Double>()

    /** nur ObdValue.LOW */
    val min = HashMap<ObdValue, Double>()
    /** Kleinste und größte Pedalstellung dieses Autos, bleibt über die Läufe erhalten */
    var pedal: Pair<Double, Double>? = null
    private var heard = 0L // Uhrzeit der letzten Werte in ms
    private var full: Map<ObdValue, Double> = emptyMap() // wie gross, nur jetzt gerade

    /** Ob der Adapter gerade Werte liefert. Nur ausgewählt oder verbunden zu sein reicht nicht. */
    val active get() = System.currentTimeMillis() - heard < QUIET

    fun reset() {
        rows.clear()
        now.clear()
        at.clear()
        max.clear()
        gross.clear()
        min.clear()
        heard = 0L
    }

    fun add(t: Double, values: Map<ObdValue, Double>, full: Map<ObdValue, Double> = emptyMap()) {
        this.full = full
        for ((key, value) in full) gross[key] = max(gross[key] ?: 0.0, value)
        values[ObdValue.PEDAL]?.let { v -> pedal = pedal?.let { min(it.first, v) to max(it.second, v) } ?: (v to v) }
        heard = System.currentTimeMillis()
        rows.addLast(t to values)
        while (rows.first().first < t - KEEP) rows.removeFirst()
        for ((key, value) in values) {
            now[key] = value
            at[key] = t
            max[key] = max(max[key] ?: value, value)
            if (key in ObdValue.LOW) min[key] = min(min[key] ?: value, value)
        }
    }

    fun resetPeaks() {
        max.clear()
        max.putAll(now)
        gross.clear()
        min.clear()
        min.putAll(now.filterKeys { it in ObdValue.LOW })
    }

    /** Wert von höchstens age Sekunden vor t */
    fun fresh(key: ObdValue, t: Double, age: Double = 1.0) = now[key]?.takeIf { t - (at[key] ?: 0.0) < age }

    /** t ist die Zeit des Sensors. */
    fun view(keys: List<ObdValue>, t: Double, taught: Pair<Double, Double>? = null) = ObdView(keys, now.filter { t - (at[it.key] ?: 0.0) < 5 }, max.toMap(), min.toMap(), gross.toMap(), full, taught)

    /** Werte eines Laufs, leer ohne Daten. */
    fun during(begin: Double, seconds: Double): Map<ObdValue, List<ObdPoint>> {
        val found = LinkedHashMap<ObdValue, MutableList<ObdPoint>>()
        for ((t, values) in rows) {
            if (t < begin - 1 || t > begin + seconds + 1) continue
            for ((key, v) in values) {
                val list = found.getOrPut(key) { ArrayList() }
                val point = ObdPoint(rounded(t - begin, 2), rounded(v, if (key.digits == 0) 0 else 2))
                // Bleibt ein Wert gleich, reichen Anfang und Ende
                if (list.size > 1 && list.takeLast(2).all { it.value == point.value }) list[list.lastIndex] = point else list += point
            }
        }
        return found.filterValues { it.size > 1 }
    }

    private companion object {
        const val QUIET = 5000 // ms ohne neue Werte, dann verschwinden die Kacheln
        const val KEEP = 320 // s, länger als der längste Lauf
    }
}
