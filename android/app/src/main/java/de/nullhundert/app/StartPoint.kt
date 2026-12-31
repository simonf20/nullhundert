package de.nullhundert.app

import android.content.Context
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import org.json.JSONObject

/** Wo eine Fahrt begann und in welche Richtung (Grad). rolling = Sie begann aus der Fahrt. */
data class StartPoint(val time: Long, val lat: Double, val lon: Double, val course: Double, val rolling: Boolean) {

    fun toJson(): JSONObject = JSONObject().put("time", time).put("lat", lat).put("lon", lon).put("course", course).put("rolling", rolling)

    companion object {
        fun parse(o: JSONObject) = StartPoint(o.getLong("time"), o.getDouble("lat"), o.getDouble("lon"), o.getDouble("course"), o.optBoolean("rolling"))
    }
}

/** ahead = er kommt noch, here = erreicht, past = daran vorbei, against = Gegenrichtung, far = noch weit weg */
enum class Near { AHEAD, HERE, PAST, AGAINST, FAR }

class Approach(val state: Near, val meters: Double)

/** Gemerkter Startpunkt: Die nächste Messung soll an derselben Stelle beginnen. Gleich wie startpunkt.js in der iPhone-App. */
object Spots {
    private const val HERE = 12.0 // m, so genau trifft man den Punkt mit GPS
    private const val ASIDE = 40.0 // m neben der Linie, dahinter ist es eine andere Straße
    private const val NEAR = 1500.0 // m, ab hier zählt die Fahrtrichtung
    private const val RAD = PI / 180
    private const val STEP = 0.1

    private fun east(lat: Double, from: Double, to: Double) = (to - from) * 111_320 * cos(lat * RAD)
    private fun turn(a: Double, b: Double) = abs((a - b + 540) % 360 - 180)

    /** Stelle in der Kurve, an der das Beschleunigen begann: aus dem Stand der Anfang, sonst das niedrigste Tempo vor dem höchsten. */
    private fun beginOf(curve: List<Float>): Int {
        if (curve[0] < 3) return 0
        val top = curve.indexOf(curve.max())
        return (0..top).minByOrNull { curve[it] } ?: 0
    }

    private val known = HashMap<Long, StartPoint?>()

    /** null ohne Weg oder beim Bremsen */
    fun of(run: SavedRun): StartPoint? = known.getOrPut(run.time) { find(run) }

    private fun find(run: SavedRun): StartPoint? {
        val track = run.info.track
        if (track.size < 2 || run.brakes) return null
        val way = Track.channels(run, 0f).way
        val at = beginOf(run.result.curve)
        val start = Track.placeAt(track, at * STEP)
        // Richtung aus den ersten 60 m, davor ist sie im Stand zu ungenau
        val far = way.indexOfFirst { it > way[at] + 60 }.takeIf { it >= 0 } ?: (way.size - 1)
        val end = Track.placeAt(track, far * STEP)
        val x = east(start.lat, start.lon, end.lon)
        val y = (end.lat - start.lat) * 111_320
        if (hypot(x, y) < 15) return null
        return StartPoint(run.time, start.lat, start.lon, ((atan2(x, y) / RAD + 360) % 360).roundToInt().toDouble(), at > 0)
    }

    /** Abstand der Startpunkte in m und ob es in dieselbe Richtung ging, null, wenn ein Ort fehlt. */
    fun apart(a: SavedRun, b: SavedRun): Pair<Int, Boolean>? {
        val x = of(a) ?: return null
        val y = of(b) ?: return null
        return hypot(east(x.lat, x.lon, y.lon), (y.lat - x.lat) * 111_320).roundToInt() to (turn(x.course, y.course) < 30)
    }

    /** Ob beide Fahrten an derselben Stelle in dieselbe Richtung begannen. */
    fun alike(a: SavedRun, b: SavedRun) = apart(a, b)?.let { (meters, same) -> same && meters <= 50 } == true

    /** Wo das Auto gerade ist, vom Startpunkt aus gesehen. */
    fun approach(spot: StartPoint, fix: Fix): Approach? {
        val place = fix.position ?: return null
        val x = east(place.lat, place.lon, spot.lon)
        val y = (spot.lat - place.lat) * 111_320
        val meters = hypot(x, y)
        val ahead = x * sin(spot.course * RAD) + y * cos(spot.course * RAD) // in Fahrtrichtung bis zum Punkt
        val aside = sqrt(max(0.0, meters * meters - ahead * ahead))
        // Bei Fahrt etwas früher, denn bis zum nächsten GPS-Wert und zum Gasgeben vergeht Zeit
        if (ahead >= -HERE && ahead <= max(HERE, fix.speed * 0.8) && aside <= ASIDE) return Approach(Near.HERE, abs(ahead))
        if (meters > NEAR) return Approach(Near.FAR, meters)
        val course = fix.course
        if (fix.speed > 2 && course != null && turn(course, spot.course) > 90) return Approach(Near.AGAINST, meters)
        if (aside > ASIDE) return Approach(Near.FAR, meters)
        return Approach(if (ahead > 0) Near.AHEAD else Near.PAST, abs(ahead))
    }

    fun distance(m: Double) = if (m >= 1000) "${Garage.decimal(m / 1000, 1)} km" else "${if (m >= 100) (m / 10).roundToInt() * 10 else m.roundToInt()} m"

    /** Was gerade zum Startpunkt zu sagen ist. Am Punkt und startbereit zählt wieder der normale Hinweis. */
    fun hint(context: Context, phase: Phase): String? {
        val spot = Runs.spot ?: return null
        val near = Runs.near ?: return null
        if (phase == Phase.OFF || phase == Phase.RUNNING || (near.state == Near.HERE && phase == Phase.READY)) return null
        return text(context, near, spot.rolling)
    }

    /** Der Satz dazu, für Karte, Auto und Uhr. */
    fun text(context: Context, near: Approach, rolling: Boolean): String {
        val x = distance(near.meters)
        return when (near.state) {
            Near.HERE -> context.getString(if (rolling) R.string.spot_go else R.string.spot_here)
            Near.AHEAD -> context.getString(if (rolling) R.string.spot_go_in else R.string.spot_in, x)
            Near.PAST -> context.getString(R.string.spot_past, x)
            Near.AGAINST -> context.getString(R.string.spot_against, x)
            Near.FAR -> context.getString(R.string.spot_far, x)
        }
    }
}

/** Sagt beim Näherkommen Bescheid, jeden Abstand nur einmal. */
class SpotCaller {
    /** Ob seit dem Start der Messung schon etwas gesagt wurde */
    var told = false
    private var last = Double.MAX_VALUE

    /** Meter zum Vorlesen, 0 am Startpunkt, null, wenn es nichts zu sagen gibt. */
    fun next(near: Approach): Int? {
        val before = last
        if (near.state == Near.HERE) {
            last = 0.0
            return if (before > 0 && before < Double.MAX_VALUE) 0 else null
        }
        if (near.state != Near.AHEAD) {
            last = Double.MAX_VALUE
            return null
        }
        last = near.meters
        // Nur der kleinste erreichte Abstand zählt, sonst redet die App nach einem Tunnel mehrmals
        val least = CALLS.lastOrNull { near.meters <= it } ?: return null
        return least.takeIf { before < Double.MAX_VALUE && before > it }
    }

    private companion object {
        val CALLS = listOf(500, 200, 100, 50) // m
    }
}
