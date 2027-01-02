package de.nullhundert.app

import android.content.Context
import android.os.SystemClock

/** Status für Android Auto und die Smartwatch. state: 1 = grün, 2 = orange, -1 = rot, 0 = nicht vorhanden */
class Lamp(val name: String, val state: Int) {
    companion object {
        private const val RECENT = 10 * 60_000L // ms, so lange bleibt ein verlorener OBD-Adapter rot

        /** GPS, Kalibrierung und OBD. context liefert die Texte in der gewählten Sprache. */
        fun all(context: Context, live: Live?): List<Lamp> {
            val gps = live?.status
            val obd = if (Runs.demo) Runs.demoObd else Runs.obd?.let { Radio.status(it).state == LinkState.ON } == true
            val lost = !Runs.demo && Radio.obdLost > 0 && SystemClock.elapsedRealtime() - Radio.obdLost < RECENT
            return listOf(
                Lamp("GPS", if (gps?.good == true) 1 else if (gps?.fair == true) 2 else -1),
                Lamp(context.getString(R.string.calibration_short), if (live?.aligned == true) 1 else if (live?.settling == true) 2 else -1),
                Lamp("OBD", if (obd) (if (CarData.needsPedal) 2 else 1) else if (lost) -1 else 0)
            )
        }
    }
}
