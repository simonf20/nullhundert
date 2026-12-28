package de.nullhundert.app

import android.util.Log
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Fahrzeugdaten während der Fahrt: Gang, Tempo aus dem Auto und was die App dabei über das Auto lernt. */
object CarData {

    private const val DEMO = "demo" // Die Demo hat ihr eigenes Auto
    private var box = GearBox()
    private var speed = CarSpeed()

    /** Letzte Runde vom Adapter, mit dem Gang ergänzt. */
    var latest: Map<ObdValue, Double> = emptyMap()
        private set

    private val owner get() = if (Runs.demo) DEMO else SavedRun.ownerOf(Runs.car, Runs.guest)

    private fun stored() = try {
        JSONObject(Runs.learned ?: "{}")
    } catch (e: JSONException) {
        Log.w("Nullhundert", "Gelerntes unlesbar", e)
        JSONObject()
    }

    /** Gelernte Verhältnisse für die Motoranalyse eines Laufs. */
    fun gears(run: SavedRun): List<GearRatio> = gearsOf(stored().optJSONObject(if (run.info.demo) DEMO else run.owner))

    private fun gearsOf(o: JSONObject?) = o?.optJSONArray("gears")?.rows().orEmpty().map { GearRatio(it.getDouble(0), it.getInt(1)) }

    /** Zu Beginn einer Messung: das Gelernte des gewählten Autos. */
    fun recall() {
        val known = stored().optJSONObject(owner)
        box = GearBox(gearsOf(known))
        speed = CarSpeed(known?.optJSONObject("speed")?.let { SpeedFit(it.getDouble("factor"), it.getDouble("delay")) } ?: SpeedFit())
    }

    fun remember() {
        val table = box.table
        if (table.isEmpty()) return
        val fit = speed.fit
        val entry = JSONObject().put("gears", JSONArray(table.map { JSONArray(listOf(it.ratio, it.seen)) }))
            .put("speed", JSONObject().put("factor", fit.factor).put("delay", fit.delay))
        Runs.learned = stored().put(owner, entry).toString()
    }

    fun forget(which: (String) -> Boolean) {
        val all = stored()
        all.keys().asSequence().filter(which).toList().forEach(all::remove)
        Runs.learned = all.toString()
    }

    /** Was der Adapter abfragt: das Angezeigte, beim Messen alles für die Motoranalyse. Der Gang braucht Drehzahl und Tempo. */
    fun asked(measuring: Boolean): List<ObdValue> {
        val shown = Runs.shownValues(isDemo = false)
        return (shown + (if (measuring) ObdValue.ANALYSIS else emptyList()) + (if (ObdValue.GEAR in shown) listOf(ObdValue.RPM, ObdValue.CAR) else emptyList()) +
            (if (Runs.obdSpeed) listOf(ObdValue.CAR) else emptyList())).distinct()
    }

    /** Ergänzt den Gang und merkt sich die Werte. Liefert das Tempo als Messwert, wenn es vom Adapter kommen soll. */
    fun take(t: Double, values: Map<ObdValue, Double>): Fix? {
        val rpm = values[ObdValue.RPM]
        val kmh = values[ObdValue.CAR]
        val gear = if (rpm != null && kmh != null) box.add(t, rpm, kmh) else null
        latest = if (gear != null) values + (ObdValue.GEAR to gear.toDouble()) else values
        Runs.log.add(t, latest)
        val fix = if (kmh != null) speed.onObd(t, kmh) else null
        return fix.takeIf { Runs.obdSpeed }
    }

    /** Messwert vom GPS, auf Wunsch mit dem Tempo aus dem Auto. */
    fun fix(raw: Fix): Fix = speed.onFix(raw).let { if (Runs.obdSpeed) it else raw }
}
