package de.nullhundert.app

import android.content.Context
import androidx.annotation.StringRes
import kotlin.math.abs
import kotlin.math.roundToInt

/** Was in Android Auto unter der großen Zahl steht, wählbar in den Einstellungen. Gegenstück zu autowerte.js in der iPhone-App. */
enum class CarValue(@param:StringRes val title: Int, val obd: ObdValue? = null) {
    TIME(R.string.time), WAY(R.string.way), GAS(R.string.along), SIDE(R.string.lateral), SLOPE(R.string.slope),
    RPM(ObdValue.RPM), GEAR(ObdValue.GEAR), TORQUE(ObdValue.TORQUE), POWER(ObdValue.POWER), BOOST(ObdValue.BOOST), OIL(ObdValue.OIL), COOLANT(ObdValue.COOLANT);

    constructor(obd: ObdValue) : this(obd.title, obd)

    companion object {
        val USUAL = listOf(TIME, WAY, GAS)
        const val MOST = 4 // mehr passt nicht in die Zeile

        /** Alles, was zur Wahl steht, mit den Fahrzeugdaten, die das Auto liefert */
        fun choice(adapter: Device?, car: Car?): List<CarValue> {
            val fitting = ObdValue.fitting(adapter, car)
            return entries.filter { it.obd == null || it.obd in fitting }
        }

        /**
         * Die gewählten Werte in einer Zeile, etwa „3,4 s, 41 m, 0,82 g“. Was es gerade nicht gibt, fehlt: Zeit und Strecke ohne laufende Zeit, g-Kräfte im Stand oder ohne Fahrtrichtung.
         * way = fertiger Text, denn bei einer Strecke als Ziel steht sie schon groß da und hier die Geschwindigkeit. grade = Steigung als Anteil
         */
        fun line(context: Context, list: List<CarValue>, seconds: Double?, way: String?, live: Live, grade: Double?, obd: Map<ObdValue, Double>): String {
            val moves = live.kmh > 3
            val pulls = live.aligned && moves
            return list.mapNotNull { value ->
                val now = value.obd?.let { obd[it] ?: return@mapNotNull null }
                when (value) {
                    TIME -> seconds?.let { "${Garage.decimal(it, 1)} s" }
                    WAY -> way
                    GAS -> LivePainter.g(live.forward).takeIf { pulls }?.let { if (SIDE in list) context.getString(R.string.car_along, it) else "$it g" }
                    SIDE -> LivePainter.g(live.right).takeIf { pulls }?.let { context.getString(R.string.car_lateral, it) }
                    SLOPE -> grade?.takeIf { moves }?.let { (if (it <= -0.0005) "−" else "+") + Garage.decimal(abs(it) * 100, 1) + " %" }
                    GEAR -> context.getString(R.string.car_gear, now!!.roundToInt())
                    OIL -> context.getString(R.string.car_oil, value.obd!!.text(now) + " °C")
                    COOLANT -> context.getString(R.string.car_coolant, value.obd!!.text(now) + " °C")
                    else -> "${value.obd!!.text(now)} ${value.obd.unit}"
                }
            }.joinToString()
        }

        /** Beispiel für die Vorschau */
        fun sample(context: Context, list: List<CarValue>) = line(
            context, list, 3.4, "41 m", Live(74.0, true, 0.82, 0.04, 0.0, 0.0, 0.0), 0.012,
            mapOf(
                ObdValue.RPM to 5530.0, ObdValue.GEAR to 3.0, ObdValue.TORQUE to 440.0, ObdValue.POWER to 360.0, ObdValue.BOOST to 1.45, ObdValue.OIL to 98.0, ObdValue.COOLANT to 90.0
            )
        )
    }
}
