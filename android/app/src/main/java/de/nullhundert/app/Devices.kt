package de.nullhundert.app

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.floor
import kotlin.math.max
import org.json.JSONArray
import org.json.JSONObject

/**
 * Nachrichten externer GPS-Geräte lesen, gleich wie geraete.js in der iPhone-App. Kennt kein Android.
 * RaceBox: Beschreibung des Herstellers („RaceBox BLE Protocol“). dragy: inoffiziell, aus öffentlichen Projekten.
 * Beide verpacken ihre Werte im UBX-Format von u-blox. Eine Bluetooth-Meldung enthält ein Stück davon oder mehrere Nachrichten.
 */
enum class GpsKind(val label: String, val rate: Int, private val pattern: String, val notify: UUID, val shake: UUID? = null) {
    RACEBOX("RaceBox", 25, "^RaceBox.*", UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")),

    /** Sendet erst, wenn die App zwei zufällige Bytes richtig beantwortet. */
    DRAGY("dragy", 10, "^(DRG70|DRG71|DRGPR|DRGLT).*", shortUuid("fd02"), shortUuid("fd03")),

    /** Tempo vom OBD-Adapter, Ort vom Handy, siehe CarSpeed. Kein eigenes Gerät. */
    OBD("OBD + GPS", 10, "(?!)", shortUuid("0000"));

    val key get() = name.lowercase()

    companion object {
        fun of(name: String) = entries.find { Regex(it.pattern, RegexOption.IGNORE_CASE).matches(name) }
        fun byKey(key: String?) = entries.find { it.key == key }
    }
}

fun shortUuid(short: String): UUID = UUID.fromString("0000$short-0000-1000-8000-00805f9b34fb")

/** Antwort auf die zwei Bytes vom dragy. */
fun shakeAnswer(b: ByteArray) = byteArrayOf(b[0], b[1], (b[0].toInt() xor b[1].toInt()).toByte(), (b[0].toInt() and b[1].toInt()).toByte())

/** Zwischenwerte externer Geräte zählen nur bei der Auswertung. Hier bleibt etwa ein Wert pro Sekunde wie beim Handy. */
fun List<Fix>.whole() = filter { !it.between }

/** Setzt Nachrichten aus Bluetooth-Stücken zusammen. onMessage(Klasse, Id, Inhalt) */
class UbxReader(private val onMessage: (Int, Int, ByteBuffer) -> Unit) {

    private var buffer = ByteArray(0)

    fun add(bytes: ByteArray) {
        val b = buffer + bytes
        fun at(i: Int) = b[i].toInt() and 255
        var i = 0
        while (b.size - i >= 8) {
            val length = at(i + 4) or (at(i + 5) shl 8)
            if (at(i) != 0xB5 || at(i + 1) != 0x62 || length > MAX_LENGTH) {
                i++
                continue
            }
            if (b.size - i < length + 8) break
            var first = 0
            var second = 0
            for (k in i + 2 until i + 6 + length) {
                first = (first + at(k)) and 255
                second = (second + first) and 255
            }
            if (first != at(i + 6 + length) || second != at(i + 7 + length)) {
                i++
                continue
            }
            onMessage(at(i + 2), at(i + 3), ByteBuffer.wrap(b.copyOfRange(i + 6, i + 6 + length)).order(ByteOrder.LITTLE_ENDIAN))
            i += length + 8
        }
        buffer = b.copyOfRange(i, b.size)
    }

    private companion object {
        const val MAX_LENGTH = 1024
    }
}

/**
 * clock ist die Uhr des Geräts in Sekunden. fix hat noch keine Zeit und ist null ohne brauchbares GPS.
 * force ist die Beschleunigung samt Schwerkraft in m/s², nur bei RaceBox: Mittel aus 1000 Werten pro Sekunde. dragy sendet keine.
 */
class GpsMessage(val satellites: Int, val clock: Double, val force: Vec?, val fix: Fix?) {

    companion object {
        const val G = 9.80665

        /** null bei anderen Nachrichten. */
        fun read(type: Int, id: Int, d: ByteBuffer): GpsMessage? {
            // Tempo, Kurs, Tempofehler. Alles andere steht bei beiden an der gleichen Stelle.
            val at = when {
                type == 0xFF && id == 0x01 && d.limit() >= 80 -> Triple(48, 52, 56) // RaceBox
                type == 0x01 && id == 0x07 && d.limit() >= 92 -> Triple(60, 64, 68) // u-blox NAV-PVT, dragy
                else -> return null
            }
            val satellites = d.get(23).toInt() and 255
            val clock = (d.getInt(0).toLong() and 0xFFFFFFFFL) / 1000.0
            fun g(at: Int) = d.getShort(at) / 1000.0 * G
            val force = if (type == 0xFF) Vec(g(68), g(70), g(72)) else null
            if (d.get(20).toInt() != 3 || d.get(21).toInt() and 1 == 0) return GpsMessage(satellites, clock, force, null)
            val speed = max(0.0, d.getInt(at.first) / 1000.0)
            val lat = d.getInt(28) / 1e7
            val lon = d.getInt(24) / 1e7
            return GpsMessage(
                satellites, clock, force,
                Fix(
                    0.0, speed, d.getInt(at.third) / 1000.0, d.getInt(36) / 1000.0, d.getInt(44) / 1000.0,
                    if (speed > 1) (d.getInt(at.second) / 1e5 + 360) % 360 else null,
                    Place(Math.round(lat * 10) / 10.0, Math.round(lon * 10) / 10.0), d.getInt(40) / 1000.0, Place(lat, lon)
                )
            )
        }
    }
}

/** Rechnet die Uhr des Geräts auf die des Handys um. Der kleinste Abstand zwischen beiden passt am besten, alles darüber ist Wartezeit im Funk. */
class DeviceClock {

    private var lag = Double.NaN
    private var last = Double.NaN

    /** arrived in Sekunden auf der Uhr der Sensoren. null bei doppelten oder veralteten Werten. */
    fun stamp(clock: Double, arrived: Double): Double? {
        // Springt sie zurück, hat das Gerät gerade erst die Uhrzeit bekommen, oder eine neue GPS-Woche beginnt
        if (clock < last - 1) lag = Double.NaN else if (clock <= last) return null
        last = clock
        val now = arrived - clock
        // Ein Sprung heißt: Das Gerät hat seine Uhr gestellt
        if (lag.isNaN() || now < lag || now > lag + 5) lag = now
        return clock + lag
    }
}

/**
 * Füllt die 25 Werte pro Sekunde der RaceBox auf 100 auf, so viele liefert auch der Sensor im Handy.
 * Sendet sie langsamer, etwa während sie selbst mit wenigen Werten aufzeichnet, bleibt der Sensor im Handy zuständig.
 */
class ForceStream(private val onImu: (Imu) -> Unit) {

    private var before = Vec(0.0, 0.0, 0.0)
    private var time = Double.NaN
    private var quick = 0
    private var slow = 0

    val active get() = quick >= 10

    fun add(now: Double, v: Vec) {
        val old = before
        val from = time
        if (now <= from && now > from - 1) return
        before = v
        time = now
        val gap = now - from
        if (gap.isNaN() || gap <= 0) return
        if (gap <= FAST) {
            quick++
            slow = 0
        } else if (++slow >= 5) {
            quick = 0
        }
        if (!active || gap > HOLE) return
        val parts = max(1, Math.round(gap * 100).toInt())
        for (i in 1..parts) {
            val part = i.toDouble() / parts
            val between = old + (v - old) * part
            onImu(Imu(from + gap * part, between.x, between.y, between.z))
        }
    }

    private companion object {
        const val FAST = 0.06 // s, langsamere Werte taugen nicht für die Beschleunigung
        const val HOLE = 2.0 // s, so lange Lücken im Funk werden überbrückt
    }
}

/**
 * Macht aus Bluetooth-Stücken Werte auf der Uhr der Sensoren. onImu bekommt die Beschleunigung der RaceBox.
 * onStatus bekommt jede Nachricht und ob das Gerät auch die Beschleunigung misst.
 * Nur ein Fix pro Sekunde treibt Start- und Stopperkennung an wie beim Handy-GPS, die übrigen (between) machen die Zeiten genauer.
 */
class GpsStream(kind: GpsKind, private val onFix: (Fix) -> Unit, onImu: (Imu) -> Unit = {}, private val onStatus: (GpsMessage, Boolean) -> Unit = { _, _ -> }) {

    private val clock = DeviceClock()
    private val forces = ForceStream(onImu)
    private var second = Double.NaN
    private var arrived = 0.0
    private val reader = UbxReader { type, id, content ->
        val message = GpsMessage.read(type, id, content) ?: return@UbxReader
        val time = clock.stamp(message.clock, arrived)
        if (time != null && message.force != null) forces.add(time, message.force)
        onStatus(message, forces.active)
        val fix = message.fix
        if (time != null && fix != null) {
            val whole = floor(message.clock + 1e-6)
            onFix(Fix(time, fix.speed, fix.sigma, fix.altitude, fix.altitudeSigma, fix.course, fix.place, fix.accuracy, fix.position, kind, whole == second))
            second = whole
        }
    }

    /** time = Ankunft in Sekunden auf der Uhr der Sensoren. */
    fun add(bytes: ByteArray, time: Double) {
        arrived = time
        reader.add(bytes)
    }

    companion object {
        /** Baut eine Nachricht, wie das Gerät sie sendet, für Demo und Tests. */
        fun pack(kind: GpsKind, clock: Double, fix: Fix, force: Vec? = null): ByteArray {
            val racebox = kind == GpsKind.RACEBOX
            val size = if (racebox) 80 else 92
            val d = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
            fun int(at: Int, value: Double) = d.putInt(at, Math.round(value).toInt())
            d.putInt(0, Math.round(clock * 1000).toInt())
            d.put(20, 3).put(21, 1).put(23, 17)
            int(24, (fix.position?.lon ?: 0.0) * 1e7)
            int(28, (fix.position?.lat ?: 0.0) * 1e7)
            int(36, (fix.altitude ?: 0.0) * 1000)
            int(40, (fix.accuracy ?: 0.0) * 1000)
            int(44, (fix.altitudeSigma ?: 0.0) * 1000)
            int(if (racebox) 48 else 60, fix.speed * 1000)
            int(if (racebox) 52 else 64, (fix.course ?: 0.0) * 1e5)
            int(if (racebox) 56 else 68, fix.sigma * 1000)
            if (racebox && force != null) {
                listOf(force.x, force.y, force.z).forEachIndexed { i, v -> d.putShort(68 + 2 * i, Math.round(v / GpsMessage.G * 1000).toInt().toShort()) }
            }
            val body = byteArrayOf(if (racebox) -1 else 1, if (racebox) 1 else 7, size.toByte(), 0) + d.array()
            var first = 0
            var second = 0
            for (b in body) {
                first = (first + (b.toInt() and 255)) and 255
                second = (second + first) and 255
            }
            return byteArrayOf(0xB5.toByte(), 0x62) + body + byteArrayOf(first.toByte(), second.toByte())
        }
    }
}

/** Gemerktes Gerät. kind = null heißt OBD-Adapter. offers = Werte, die das Auto kennt, codes = gespeicherte Fehler, null = noch unbekannt. */
data class Device(
    val address: String, val name: String, val kind: GpsKind? = null, val offers: List<ObdValue>? = null, val codes: List<String>? = null,
    /** Noch nicht bestätigte und dauerhafte Fehler, codesAt = wann ausgelesen, cleared = zuletzt gelöscht */
    val pending: List<String> = emptyList(), val permanent: List<String> = emptyList(), val codesAt: Long? = null, val cleared: Cleared? = null,
    /** Das Auto nennt seine Reibung, das Drehmoment ist schon ohne sie. */
    val net: Boolean = false,
) {

    fun toJson(): JSONObject = JSONObject().put("address", address).put("name", name).put("kind", kind?.key)
        .put("offers", offers?.let { list -> JSONArray(list.map { it.key }) }).put("codes", codes?.let { JSONArray(it) })
        .put("pending", JSONArray(pending)).put("permanent", JSONArray(permanent)).put("codesAt", codesAt)
        .put("net", net)
        .put("clearedAt", cleared?.time).put("cleared", cleared?.let { JSONArray(it.codes) })

    companion object {
        fun parse(o: JSONObject) = Device(
            o.getString("address"), o.getString("name"), GpsKind.byKey(o.text("kind")),
            o.optJSONArray("offers")?.let { list -> List(list.length()) { list.getString(it) }.mapNotNull(ObdValue::of) },
            o.texts("codes"), o.texts("pending").orEmpty(), o.texts("permanent").orEmpty(), o.optLong("codesAt").takeIf { it > 0 },
            o.texts("cleared")?.let { Cleared(o.optLong("clearedAt"), it) }, o.optBoolean("net")
        )

        private fun JSONObject.texts(key: String) = optJSONArray(key)?.let { list -> List(list.length()) { list.getString(it) } }
    }
}

/** Zuletzt gelöschte Fehler. */
data class Cleared(val time: Long, val codes: List<String>)

/** Ein Fund bei der Suche. obd = sicher ein OBD-Adapter. */
class Found(val address: String, val name: String, val kind: GpsKind?, val obd: Boolean) {
    val known get() = kind != null || obd
}

enum class LinkState { OFF, DENIED, SEARCH, CAR, ON, STRANGE }

/** Was ein Gerät gerade macht. fix = false heißt: Es sucht noch Satelliten. force heißt: Es misst auch die Beschleunigung. */
data class LinkStatus(val state: LinkState, val satellites: Int = 0, val fix: Boolean = false, val force: Boolean = false)
