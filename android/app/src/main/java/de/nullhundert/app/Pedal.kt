package de.nullhundert.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Verfolgt das Anlernen des Gaspedals, gleich wie pedal.js in der iPhone-App. Viele Autos melden nicht 0 bis 100 %, sondern die Spannung des Fühlers, etwa 15 bis 80 %. */
class PedalTeacher {

    /** Pedal nicht berühren, ganz durchtreten, fertig */
    enum class Step { REST, PRESS, DONE }

    var step = Step.REST
        private set

    /** Letzter Wert vom Auto */
    var now: Double? = null
        private set
    var top: Double? = null
        private set

    /** Der Motor läuft. Dann lernt die App nichts, er würde hochdrehen. */
    var engine = false
        private set

    /** Losgelassen und durchgetreten */
    var range: Pair<Double, Double>? = null
        private set
    private var low = 0.0
    private var calm: Triple<Double, Double, Double>? = null // seit wann, Wert, kleinster

    fun restart() {
        step = Step.REST
        now = null
        top = null
        engine = false
        range = null
        calm = null
    }

    /** t in s */
    fun add(t: Double, values: Map<ObdValue, Double>) {
        values[ObdValue.RPM]?.let { engine = it > 0 }
        if (engine) {
            if (step != Step.DONE) {
                step = Step.REST
                top = null
                calm = null
            }
            return
        }
        val v = values[ObdValue.PEDAL] ?: return
        now = v
        if (step == Step.REST) {
            val before = calm?.takeIf { abs(v - it.second) <= STILL } ?: Triple(t, v, v)
            val next = before.copy(third = min(before.third, v))
            calm = next
            // Über 40 % steht der Fuß schon auf dem Pedal
            if (t - next.first >= CALM && v < 40) {
                step = Step.PRESS
                low = next.third
                top = v
            }
        } else if (step == Step.PRESS) {
            low = min(low, v)
            val most = max(top ?: v, v)
            top = most
            if (most - low >= TRAVEL && v < low + 5) {
                step = Step.DONE
                range = rounded(low, 1) to rounded(most, 1)
            }
        }
    }

    companion object {
        private const val CALM = 1.2 // s ohne Bewegung, dann gilt das Pedal als losgelassen
        private const val STILL = 1.5 // %, so viel darf der Wert dabei schwanken
        private const val TRAVEL = 35 // %, weniger Weg war nicht ganz durchgetreten

        /** Pedalweg in %, aus dem Wert vom Auto und den angelernten Stellungen */
        fun share(range: Pair<Double, Double>, value: Double) = ((value - range.first) / (range.second - range.first) * 100).coerceIn(0.0, 100.0)
    }
}
