package de.nullhundert.app

import kotlin.math.max
import kotlin.math.min

enum class Zone { OUT, IN, DONE }

/**
 * Mitlaufende Zeit für das Ziel, gleich wie stoppuhr.js in der iPhone-App.
 * Nur für die Anzeige während der Fahrt. Die genaue Zeit rechnet danach RunAnalyzer aus der ganzen Aufzeichnung.
 */
class Stopwatch {

    private var begin: Double? = null
    private var end: Double? = null

    /** Tempo beim letzten Aufruf und wann es sich zuletzt geändert hat. */
    private var before: Double? = null
    private var changed = 0.0

    /** Bisher schnellstes Tempo, beim Bremsen das langsamste. */
    private var peak = 0.0
    private var peakTime = 0.0

    /** Startwert gerade durchfahren, noch nicht sicher. */
    private var crossed: Double? = null
    private var now = 0.0
    private var way = 0.0 // m seit dem Beginn

    val active get() = begin != null && end == null

    /** Für die Messanzeige: außerhalb des Messbereichs, darin, oder kurz nach dem Ziel. */
    val zone: Zone
        get() = when {
            active -> Zone.IN
            end?.let { now - it < SHOW_END } == true -> Zone.DONE
            else -> Zone.OUT
        }

    /** Sekunden seit dem Start, null ohne Lauf. Nach dem Ziel bleibt die Zeit stehen. */
    val seconds: Double? get() = begin?.let { max(0.0, (end ?: now) - it) }

    /** Meter seit dem Start, null ohne Lauf. */
    val meters: Double? get() = begin?.let { way }

    fun reset() {
        begin = null
        end = null
        before = null
        changed = 0.0
        crossed = null
        now = 0.0
    }

    /** launched ist der erkannte Start aus dem Stand auf der Uhr von t, sonst null. */
    fun update(t: Double, kmh: Double, launched: Double?, main: Split, rollout: Boolean) {
        val last = before
        val since = changed
        if (kmh != last) changed = t
        if (active) way += kmh / 3.6 * min(1.0, max(0.0, t - now))
        before = kmh
        now = t
        if (last == null) return
        if (main.from == 0.0 && !main.brakes) {
            if (launched == null) {
                if (active) begin = null
                return
            }
            val stopped = end
            if (begin == null || (stopped != null && launched > stopped)) {
                begin = launched + if (rollout) FIRST_FOOT else 0.0
                end = null
                way = 0.0
            }
            if (end == null && (if (main.isWay) way >= main.meters else kmh >= main.to)) end = t
            return
        }
        val sign = if (main.brakes) -1 else 1
        fun ahead(a: Double, b: Double) = sign * (a - b) > 0
        if (!active) {
            if (!ahead(last, main.from) && ahead(kmh, main.from)) {
                // Kommt das Tempo nur vom GPS, springt es einmal pro Sekunde. Dann lag der Start dazwischen.
                crossed = t - (kmh - main.from) / (kmh - last) * min(1.5, t - since)
            }
            if (!ahead(kmh, main.from)) crossed = null
            // Beim Rollen um den Startwert herum soll die Uhr nicht anspringen
            if (crossed != null && sign * (kmh - main.from) > SURE) {
                begin = crossed
                crossed = null
                end = null
                peak = kmh
                peakTime = t
                way = 0.0
            }
            return
        }
        if (sign * (kmh - peak) > 0.5) {
            peak = kmh
            peakTime = t
        }
        if (sign * (kmh - if (main.brakes) max(main.to, 0.5) else main.to) >= 0) {
            end = t
        } else if (t - peakTime > (if (kmh > FAST) 2 else 1) * STALL || sign * (kmh - peak) < (if (main.brakes) -6 else -3)) { // Beim Bremsen springt das GPS stärker
            begin = null
        }
    }

    private companion object {
        const val FIRST_FOOT = 0.35 // s, so lange dauert der erste Fuß etwa
        const val SURE = 2 // km/h über dem Startwert, erst dann gilt er als durchfahren
        const val STALL = 1.5 // s ohne Fortschritt, dann war es kein Lauf
        const val SHOW_END = 10 // s, so lange gilt das Ziel danach als erreicht
        const val FAST = 150 // km/h, darüber geht es langsamer voran und STALL gilt doppelt
    }
}
