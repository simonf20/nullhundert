package de.nullhundert.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.roundToInt

/** Einheit für alle Tempo-Angaben. Gemessen und gespeichert wird immer in km/h, umgerechnet wird nur die Anzeige. */
object Units {

    private const val KMH_PER_MPH = 1.609344

    /** Wird über Runs.mph geändert, das die Wahl auch speichert. */
    var mph = false

    val name get() = if (mph) "mph" else "km/h"

    fun toUnit(kmh: Double) = if (mph) kmh / KMH_PER_MPH else kmh

    /** Auf 0,01 km/h gerundet, damit gleiche Eingaben den gleichen Abschnitt ergeben. */
    fun fromUnit(value: Double, inMph: Boolean = mph): Double {
        if (!inMph) return value
        val kmh = (value * KMH_PER_MPH * 100).roundToInt()
        // 64 mph sind gerundet genau 103 km/h. Um 0,01 daneben bleibt erkennbar, woher die Zahl stammt.
        return (if (kmh != 0 && kmh % 100 == 0) kmh - 1 else kmh) / 100.0
    }

    /** Ob jemand die Zahlen in mph eingegeben hat: Nur dort sind sie dann glatt. Sonst zählt die gewählte Einheit. */
    fun enteredInMph(vararg speeds: Double) = when {
        speeds.all { it % 1 == 0.0 } -> false
        speeds.all { abs(it / KMH_PER_MPH - (it / KMH_PER_MPH).roundToInt()) < 0.008 } -> true
        else -> mph
    }

    fun nameOf(inMph: Boolean) = if (inMph) "mph" else "km/h"

    /** Größtes ganzes Tempo in der Einheit */
    fun limit(kmh: Double, inMph: Boolean) = (if (inMph) kmh / KMH_PER_MPH else kmh).toInt()

    fun whole(kmh: Double, inMph: Boolean) = (if (inMph) kmh / KMH_PER_MPH else kmh).roundToInt()

    /** Ganze Zahl in der gewählten Einheit, 100 km/h ergibt 62 mph. */
    fun shown(kmh: Double) = toUnit(kmh).roundToInt()

    /** Leistung zuerst in kW, die Wahl aus den Einstellungen. Wird über Runs.kw geändert. */
    var mainKw by mutableStateOf(false)

    /** Ein Tipp auf einen Leistungswert wechselt überall zur anderen Einheit, bis zum nächsten Tipp oder Neustart. */
    private var turned by mutableStateOf(false)

    /** Die Kacheln für Drehmoment und Leistung zeigen die Werte samt der Reibung im Motor. */
    var friction by mutableStateOf(false)
        private set

    /** Berichte zeigen immer die Einheit aus den Einstellungen. */
    private var plain = false

    val kw get() = if (plain) mainKw else mainKw != turned
    val powerName get() = if (kw) "kW" else "PS"

    /** Gerechnet und gespeichert wird in PS. */
    fun toPower(ps: Double) = if (kw) ps / Garage.toPs(1.0) else ps

    fun turnPower() {
        turned = !turned
    }

    fun <T> asMain(make: () -> T): T {
        plain = true
        return try {
            make()
        } finally {
            plain = false
        }
    }

    /** Was ein Tipp auf die Kachel nacheinander zeigt: Leistung in beiden Einheiten, mit gross dazu alles samt Reibung. null ohne Auswahl. */
    fun turnsOf(key: ObdValue, gross: Boolean): Turns? = when {
        key == ObdValue.TORQUE && gross -> Turns(if (friction) 1 else 0, 2) { friction = !friction }
        key != ObdValue.POWER -> null
        else -> {
            val at = (if (turned) 1 else 0) + if (friction && gross) 2 else 0
            val count = if (gross) 4 else 2
            Turns(at, count) {
                val next = (at + 1) % count
                turned = next % 2 == 1
                if (gross) friction = next > 1
            }
        }
    }
}

/** Darstellungen einer Kachel: Platz der gezeigten, Anzahl und der Wechsel zur nächsten */
class Turns(val at: Int, val count: Int, val next: () -> Unit)
