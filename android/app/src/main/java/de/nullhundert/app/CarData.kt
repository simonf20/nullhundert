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

    /** Drehmoment und Leistung der letzten Antwort samt der Reibung im Motor */
    var gross: Map<ObdValue, Double> = emptyMap()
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

    /** Kleinste und größte Pedalstellung, die das Auto des Laufs je gemeldet hat */
    fun pedal(run: SavedRun): List<Double> = pedalOf(stored().optJSONObject(if (run.info.demo) DEMO else run.owner)) + listOfNotNull(Runs.highest.obd[ObdValue.PEDAL].takeIf { !run.info.demo && run.owner == owner })

    /** Ob das gewählte Auto schon einmal gezeigt hat, wo der Anschlag des Pedals liegt */
    val knowsPedal: Boolean
        get() {
            val key = Runs.learned + owner
            if (pedalSeen?.first != key) pedalSeen = key to pedalOf(stored().optJSONObject(owner))
            return Motor.pedalKnown(pedalSeen?.second.orEmpty() + listOfNotNull(Runs.highest.obd[ObdValue.PEDAL]))
        }
    private var pedalSeen: Pair<String, List<Double>>? = null // zuletzt gelesen, der Adapter fragt laufend

    private fun pedalOf(o: JSONObject?) = o?.optJSONArray("pedal")?.let { listOf(it.getDouble(0), it.getDouble(1)) }.orEmpty()

    /** Zu Beginn einer Messung: das Gelernte des gewählten Autos. */
    fun recall() {
        val known = stored().optJSONObject(owner)
        box = GearBox(gearsOf(known))
        Runs.log.pedal = pedalOf(known).takeIf { it.size == 2 }?.let { it[0] to it[1] }
        speed = CarSpeed(known?.optJSONObject("speed")?.let { SpeedFit(it.getDouble("factor"), it.getDouble("delay")) } ?: SpeedFit())
    }

    fun remember() {
        val table = box.table
        val pedal = Runs.log.pedal
        if (table.isEmpty() && pedal == null) return
        val fit = speed.fit
        val entry = JSONObject().put("gears", JSONArray(table.map { JSONArray(listOf(it.ratio, it.seen)) }))
            .put("speed", JSONObject().put("factor", fit.factor).put("delay", fit.delay))
        if (pedal != null) entry.put("pedal", JSONArray(listOf(pedal.first, pedal.second)))
        val all = stored()
        entry.put("shift", all.optJSONObject(owner)?.optJSONObject("shift"))
        Runs.learned = all.put(owner, entry).toString()
    }

    /** Schaltpunkte für die Empfehlung, mit der Fahrt, aus der sie stammen. */
    class ShiftTable(val time: Long, val points: List<ShiftPoint>)

    private var table: Pair<String?, ShiftTable?>? = null // zuletzt gelesen, die Anzeige fragt 20-mal pro Sekunde

    private fun tableOf(owner: String) = stored().optJSONObject(owner)?.optJSONObject("shift")?.let { o ->
        ShiftTable(o.optLong("time"), o.optJSONArray("points")?.rows().orEmpty().map { ShiftPoint(it.getInt(0), it.getInt(1), it.getDouble(2)) })
    }

    fun shiftTable(run: SavedRun) = tableOf(if (run.info.demo) DEMO else run.owner)

    fun saveShifts(run: SavedRun, points: List<ShiftPoint>) {
        val all = stored()
        val key = if (run.info.demo) DEMO else run.owner
        val entry = all.optJSONObject(key) ?: JSONObject()
        entry.put("shift", JSONObject().put("time", run.time).put("points", jsonRows(points.map { listOf(it.gear, it.rpm, it.kmh) })))
        Runs.learned = all.put(key, entry).toString()
    }

    /** Ob es Zeit zum Hochschalten ist. t ist die Zeit des Sensors. */
    fun advice(live: LiveTracker?): ShiftAdvice? {
        if (!Runs.shiftOn || live == null) return null
        val t = live.time
        if (Runs.log.fresh(ObdValue.RPM, t) == null) return null
        val key = Runs.learned + owner
        if (table?.first != key) table = key to tableOf(owner)
        val now = live.current()
        return ShiftCoach.advice(table?.second?.points, now.kmh, now.forward, box.gear, Runs.log.fresh(ObdValue.PEDAL, t))
    }

    fun forget(which: (String) -> Boolean) {
        val all = stored()
        all.keys().asSequence().filter(which).toList().forEach(all::remove)
        Runs.learned = all.toString()
    }

    /** Was der Adapter abfragt: das Angehakte, beim Messen auf Wunsch alles für die Motoranalyse. Der Gang braucht Drehzahl und Tempo. */
    fun asked(measuring: Boolean): List<ObdValue> {
        val shown = Runs.shownValues(isDemo = false)
        return (shown + (if (measuring && Runs.recordAll) ObdValue.ANALYSIS else emptyList()) + (if (ObdValue.GEAR in shown) listOf(ObdValue.RPM, ObdValue.CAR) else emptyList()) +
            (if (Runs.obdSpeed) listOf(ObdValue.CAR) else emptyList()) + (if (Runs.shiftOn) listOf(ObdValue.RPM, ObdValue.CAR, ObdValue.PEDAL) else emptyList()) +
            (if (knowsPedal) emptyList() else listOf(ObdValue.PEDAL))).distinct()
    }

    /** Ergänzt den Gang und merkt sich die Werte. Liefert das Tempo als Messwert, wenn es vom Adapter kommen soll. */
    fun take(t: Double, raw: Map<ObdValue, Double>): Fix? {
        // Ohne die eigene Reibung des Motors. Manche Autos nennen das Drehmoment schon so.
        val (values, full) = Obd.bothWays(raw, Runs.car?.ccm ?: 0, raw[ObdValue.RPM] ?: Runs.log.fresh(ObdValue.RPM, t), !Runs.demo && Runs.obd?.net == true)
        gross = full
        val rpm = values[ObdValue.RPM]
        val kmh = values[ObdValue.CAR]
        val gear = if (rpm != null && kmh != null) box.add(t, rpm, kmh) else null
        // Nennt das Auto den Gang selbst, gilt seine Angabe
        latest = if (gear != null && ObdValue.GEAR !in values) values + (ObdValue.GEAR to gear.toDouble()) else values
        Runs.log.add(t, latest, full)
        val fix = if (kmh != null) speed.onObd(t, kmh) else null
        return fix.takeIf { Runs.obdSpeed }
    }

    /** Messwert vom GPS, auf Wunsch mit dem Tempo aus dem Auto. */
    fun fix(raw: Fix): Fix = speed.onFix(raw).let { if (Runs.obdSpeed) it else raw }
}
