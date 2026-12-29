package de.nullhundert.app

import kotlin.math.roundToInt

/** Einheit für alle Tempo-Angaben. Gemessen und gespeichert wird immer in km/h, umgerechnet wird nur die Anzeige. */
object Units {

    private const val KMH_PER_MPH = 1.609344

    /** Wird über Runs.mph geändert, das die Wahl auch speichert. */
    var mph = false

    /** Strich in Abschnitten wie 0 - 100, wird über Runs.tight geändert. An den Abständen bricht keine Zeile um. */
    var tight = false
    val dash get() = if (tight) "-" else "\u00A0-\u00A0"

    val name get() = if (mph) "mph" else "km/h"

    fun toUnit(kmh: Double) = if (mph) kmh / KMH_PER_MPH else kmh

    /** Auf 0,01 km/h gerundet, damit gleiche Eingaben den gleichen Abschnitt ergeben. */
    fun fromUnit(value: Double) = if (mph) (value * KMH_PER_MPH * 100).roundToInt() / 100.0 else value

    /** Ganze Zahl in der gewählten Einheit, 100 km/h ergibt 62 mph. */
    fun shown(kmh: Double) = toUnit(kmh).roundToInt()
}
