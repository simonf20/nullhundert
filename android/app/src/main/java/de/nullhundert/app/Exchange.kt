package de.nullhundert.app

import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Dateien zum Speichern und Einlesen, gleich wie tausch.js in der iPhone-App.
 * CSV: Messwerte, dazu in einer Kommentarzeile alles, was die App zum Wiederherstellen braucht (JSON).
 * GPX: der Weg mit Höhe, Zeit und Tempo für Karten-Apps. Fremde GPX-Dateien lassen sich als Fahrt einlesen.
 */
object Exchange {

    private const val MARK_RUN = "# nullhundert-run: "
    private const val MARK_DRIVE = "# nullhundert-drive: "
    private const val STEP = 0.1
    private const val MAX_POINTS = 100_000
    private const val MAX_CURVE = 3000
    private const val MAX_OBD = 20_000

    class Imported(val run: SavedRun? = null, val drive: Drive? = null, val points: List<DrivePoint> = emptyList())

    // --- Schreiben ---

    private fun specsInto(o: JSONObject, s: Specs) = o.put("kw", s.kw).put("nm", s.nm).put("rpm", s.rpm).put("kg", s.kg)
        .put("area", s.area).put("cw", s.cw).put("tyre", s.tyre)

    /** Fotos liegen nur auf dem eigenen Gerät. */
    fun carJson(car: Car): JSONObject = specsInto(JSONObject(), car.stock).put("id", car.id).put("make", car.make).put("model", car.model)
        .put("color", String.format(Locale.ROOT, "#%06X", car.color and 0xFFFFFF)).put("year", car.year).put("ccm", car.ccm)
        .put("fuel", car.fuel).put("drive", car.drive).put("engineKw", car.engineKw).put("electricKw", car.electricKw)
        .put("width", car.width).put("height", car.height).put("zero", car.zero)
        .put("mod", car.mod?.let { specsInto(JSONObject(), it).put("note", it.note) })

    private fun Double.known() = takeIf { !it.isNaN() }

    /** Erste Zeile für die CSV eines Laufs. */
    fun runLine(run: SavedRun): String {
        val info = run.info
        val timings = JSONObject()
        for ((split, t) in run.result.timings) {
            timings.put(
                "${Split.plain(split.from)}-${Split.plain(split.to)}",
                JSONObject().put("seconds", t.seconds).put("sigma", t.sigma.known()).put("meters", t.meters.known())
            )
        }
        val json = JSONObject().put("version", 1).put("time", run.time).put("demo", info.demo).put("timings", timings)
            .put("curve", JSONArray(run.result.curve.map { rounded(it.toDouble(), 1) })).put("topSpeed", run.result.topSpeed)
            .put("fine", run.result.fine.takeIf { it.isNotEmpty() }?.let { list -> JSONArray(list.map { rounded(it.toDouble(), 2) }) })
            .put("rollout", run.result.rollout.known()).put("car", info.car?.let(::carJson)).put("guest", info.guest)
            .put("load", info.load?.toJson()).put("weather", info.weather?.toJson())
            .put("road", info.road?.run {
                JSONObject().put("grade", grade).put("gradeSigma", gradeSigma).put("accuracy", accuracy).put("gap", gap)
                    .put("pressure", pressure).put("altitude", altitude).put("course", course)
            })
        if (info.heights.isNotEmpty()) json.put("heights", jsonRows(info.heights.map { listOf(it.t, it.height) }))
        if (info.track.isNotEmpty()) json.put("track", jsonRows(info.track.map { listOf(it.t, it.lat, it.lon) }))
        json.put("gps", info.gps?.key).put("obd", info.obdJson()).put("side", info.side).put("boxed", info.boxed).put("gpsRate", info.gpsRate).put("name", info.given).put("sats", info.sats)
        return MARK_RUN + json
    }

    fun driveRows(points: List<DrivePoint>) = points.joinToString("\n") { p ->
        "${p.t},${p.lat},${p.lon},${p.kmh},${p.height ?: ""},${p.along}" + p.obd.joinToString("") { ",$it" }
    }

    fun driveCsv(drive: Drive, points: List<DrivePoint>) =
        "$MARK_DRIVE${drive.toJson().put("version", 1)}\nt_s,lat,lon,speed_kmh,height_m,accel_g${drive.obd.joinToString("") { ",${it.key}" }}\n${driveRows(points)}\n"

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** height ist hier die Höhe über dem Meer, time der Zeitpunkt von Sekunde 0. */
    private fun gpx(name: String, time: Long, points: List<DrivePoint>) = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<gpx version=\"1.1\" creator=\"Nullhundert\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        append("<trk><name>${escape(name)}</name><trkseg>\n")
        for (p in points) {
            append("<trkpt lat=\"${p.lat}\" lon=\"${p.lon}\">")
            if (p.height != null) append(String.format(Locale.ROOT, "<ele>%.1f</ele>", p.height))
            append("<time>${Instant.ofEpochMilli(time + (p.t * 1000).toLong())}</time>")
            append(String.format(Locale.ROOT, "<extensions><speed>%.2f</speed></extensions></trkpt>\n", p.kmh / 3.6))
        }
        append("</trkseg></trk>\n</gpx>\n")
    }

    fun driveGpx(drive: Drive, points: List<DrivePoint>, name: String) =
        gpx(name, drive.time, points.map { p -> p.copy(height = p.height?.plus(drive.altitude ?: 0.0)) })

    /** Ein Lauf ist nach seinem Ende benannt, darum zählt die Zeit rückwärts. */
    fun runGpx(run: SavedRun, name: String): String {
        val curve = run.result.curve
        val heights = run.info.heights
        val base = run.info.road?.altitude ?: 0.0
        return gpx(name, run.time - ((curve.size - 1) * STEP * 1000).toLong(), run.info.track.map { p ->
            val height = if (heights.isEmpty()) null else Track.heightAt(heights, p.t) - heights[0].height + base
            DrivePoint(p.t, p.lat, p.lon, curve[(p.t / STEP).roundToInt().coerceIn(0, curve.size - 1)].toDouble(), height, 0.0)
        })
    }

    // --- Einlesen ---
    // Die Datei kann von überall kommen. Übernommen werden nur bekannte Felder mit sinnvollen Werten.

    private class Bad : Exception()

    private fun fail(): Nothing = throw Bad()
    private fun valid(v: Double, min: Double, max: Double) = if (v >= min && v <= max) v else fail()
    private fun JSONObject.need(key: String, min: Double, max: Double) = valid(getDouble(key), min, max)
    private fun JSONObject.opt(key: String, min: Double, max: Double) = number(key)?.let { valid(it, min, max) }
    private fun JSONObject.short(key: String, most: Int = 80) = text(key).orEmpty().take(most)
    private fun time(o: JSONObject) = o.need("time", 1e12, 5e12).toLong()
    private fun guest(o: JSONObject) = o.number("guest")?.toLong() ?: 0L

    private fun specs(o: JSONObject) = Specs(
        o.opt("kw", 0.0, 1e5), o.opt("nm", 0.0, 1e5), o.opt("rpm", 0.0, 1e5), o.opt("kg", 0.0, 1e5), o.opt("area", 0.0, 1e5),
        o.opt("cw", 0.0, 1e5), o.short("tyre", 20), o.short("note")
    )

    fun car(o: JSONObject): Car {
        val color = o.short("color").takeIf { Regex("#[0-9a-fA-F]{6}").matches(it) }?.let { it.drop(1).toInt(16) or (0xFF shl 24) }
        return Car(
            o.short("id").ifEmpty { fail() }, o.short("make"), o.short("model"), color ?: Garage.COLORS.first(), null,
            o.opt("year", 1885.0, 2100.0)?.toInt(), o.opt("ccm", 0.0, 1e5)?.toInt() ?: 0, o.text("fuel")?.takeIf { it in "BDEGHW" && it.length == 1 },
            o.text("drive")?.takeIf { it in "FRA" && it.length == 1 }, o.opt("engineKw", 0.0, 1e5), o.opt("electricKw", 0.0, 1e5),
            o.opt("width", 0.0, 1000.0), o.opt("height", 0.0, 1000.0), o.opt("zero", 0.0, 100.0), specs(o),
            o.optJSONObject("mod")?.let(::specs)
        )
    }

    private fun rows(o: JSONObject, key: String): List<JSONArray> {
        val list = o.optJSONArray(key) ?: return emptyList()
        if (list.length() > MAX_CURVE) fail()
        return list.rows()
    }

    private fun run(o: JSONObject): SavedRun {
        val timings = LinkedHashMap<Split, Timing>()
        val saved = o.getJSONObject("timings")
        for (key in saved.keys()) {
            val (from, to) = Regex("""(\d+(?:\.\d+)?)-(\d+(?:\.\d+)?)""").matchEntire(key)?.destructured ?: fail()
            val t = saved.getJSONObject(key)
            timings[Split(from.toDouble(), to.toDouble())] = Timing(
                t.need("seconds", 0.0, 1000.0), t.opt("sigma", 0.0, 1000.0) ?: Double.NaN, t.opt("meters", 0.0, 1e5) ?: Double.NaN
            )
        }
        val values = o.getJSONArray("curve")
        if (timings.isEmpty() || timings.size > 60 || values.length() < 2 || values.length() > MAX_CURVE) fail()
        val curve = List(values.length()) { valid(values.getDouble(it), 0.0, 1000.0).toFloat() }
        val finer = o.optJSONArray("fine")?.takeIf { it.length() == (curve.size - 1) * RunAnalyzer.FINER + 1 }
        val fine = List(finer?.length() ?: 0) { valid(finer!!.getDouble(it), 0.0, 1000.0).toFloat() }
        val road = o.optJSONObject("road")?.let {
            Road(
                it.opt("grade", -1.0, 1.0), it.need("gradeSigma", 0.0, 1.0), it.opt("pressure", 300.0, 1200.0), it.opt("altitude", -1000.0, 10_000.0),
                it.opt("course", 0.0, 360.0), null, it.opt("accuracy", 0.0, 1e5), it.opt("gap", 0.0, 1e5) ?: 0.0
            )
        }
        val load = o.optJSONObject("load")?.let {
            Load(it.need("people", 1.0, 9.0).toInt(), it.need("extra", 0.0, 2000.0), it.opt("tank", 0.0, 1.0), it.opt("temperature", -90.0, 90.0))
        }
        val weather = o.optJSONObject("weather")?.let {
            Weather(
                it.need("temperature", -90.0, 90.0), it.opt("wind", 0.0, 500.0), it.opt("direction", 0.0, 360.0),
                it.opt("pressure", 800.0, 1200.0), it.short("station").ifEmpty { null }
            )
        }
        return SavedRun(
            time(o), RunResult(timings, curve, o.need("topSpeed", 0.0, 1000.0), o.opt("rollout", 0.0, 60.0) ?: Double.NaN, fine = fine),
            RunInfo(
                o.optJSONObject("car")?.let(::car), guest(o), road, load, weather, o.optBoolean("demo"),
                rows(o, "heights").map { HeightPoint(it.getDouble(0), valid(it.getDouble(1), -10_000.0, 10_000.0)) },
                rows(o, "track").map { TrackPoint(it.getDouble(0), valid(it.getDouble(1), -90.0, 90.0), valid(it.getDouble(2), -180.0, 180.0)) },
                GpsKind.byKey(o.text("gps")), obd(o.optJSONObject("obd")), o.opt("side", 0.0, 10.0) ?: 0.0, o.optBoolean("boxed"), o.optBoolean("net"), gpsRate = o.opt("gpsRate", 0.0, 100.0), name = o.short("name", 60).ifEmpty { null }, sats = o.opt("sats", 0.0, 200.0)?.roundToInt()
            )
        )
    }

    private fun obd(o: JSONObject?): Map<ObdValue, List<ObdPoint>> = ObdValue.entries.filter { o?.has(it.key) == true }.associateWith { key ->
        val list = o!!.getJSONArray(key.key)
        if (list.length() > MAX_OBD) fail()
        list.rows().map { ObdPoint(it.getDouble(0), valid(it.getDouble(1), -1e6, 1e6)) }
    }

    /** Eckdaten einer Fahrt, auch aus dem eigenen Speicher. */
    fun drive(o: JSONObject): Drive {
        val max = o.getJSONObject("max")
        val keys = o.optJSONArray("obd")
        if (keys != null && keys.length() > 40) fail()
        return Drive(
            time(o), o.need("seconds", 0.0, 1e7), o.need("meters", 0.0, 1e8),
            Maxima(
                max.need("speed", 0.0, 1000.0), max.need("gas", 0.0, 10.0), max.need("brake", 0.0, 10.0), max.need("side", 0.0, 10.0),
                Maxima.obdOf(max).onEach { valid(it.value, -1e6, 1e6) }, max.optDouble("left", 0.0), max.optDouble("right", 0.0),
                Maxima.obdOf(max, "low").onEach { valid(it.value, -1e6, 1e6) }, Maxima.obdOf(max, "gross").onEach { valid(it.value, 0.0, 1e5) }
            ),
            o.need("climb", 0.0, 1e5), o.opt("altitude", -1000.0, 10_000.0), o.optJSONObject("car")?.let(::car), guest(o), o.optBoolean("demo"),
            List(keys?.length() ?: 0) { ObdValue.of(keys!!.getString(it)) ?: fail() },
            if (o.opt("fav") is String) o.getString("fav").take(60) else null, o.short("name", 60).ifEmpty { null }
        )
    }

    fun drivePoints(lines: List<String>): List<DrivePoint> = lines.map { line ->
        val p = line.split(",").map { it.trim().toDoubleOrNull() }
        DrivePoint(
            valid(p[0] ?: fail(), 0.0, 1e7), valid(p[1] ?: fail(), -90.0, 90.0), valid(p[2] ?: fail(), -180.0, 180.0),
            valid(p[3] ?: fail(), 0.0, 1000.0), p.getOrNull(4), p.getOrNull(5) ?: 0.0,
            p.drop(6).take(20).map { valid(it ?: 0.0, -1e6, 1e6) }
        )
    }

    private val POINT = Regex("""<trkpt\b([^>]*)>([\s\S]*?)</trkpt>""")

    /** GPX als Fahrt, auch aus anderen Apps. Tempo und Beschleunigung ergeben sich aus Ort und Zeit, wenn sie fehlen. */
    private fun gpx(content: String): Imported {
        class Found(val at: Long, val lat: Double, val lon: Double, val ele: Double?, val speed: Double?)

        fun attribute(head: String, name: String) = Regex("""\b$name\s*=\s*["']([^"']+)["']""").find(head)?.groupValues?.get(1)?.toDoubleOrNull()
        fun inner(body: String, name: String) = Regex("""<(?:\w+:)?$name>\s*([^<]+?)\s*<""").find(body)?.groupValues?.get(1)
        val found = ArrayList<Found>()
        for (match in POINT.findAll(content)) {
            val (head, body) = match.destructured
            val at = try {
                OffsetDateTime.parse(inner(body, "time") ?: continue).toInstant().toEpochMilli()
            } catch (e: java.time.format.DateTimeParseException) {
                continue
            }
            val lat = attribute(head, "lat") ?: continue
            val lon = attribute(head, "lon") ?: continue
            if (!(abs(lat) <= 90) || !(abs(lon) <= 180)) continue
            found += Found(at, lat, lon, inner(body, "ele")?.toDoubleOrNull(), inner(body, "speed")?.toDoubleOrNull()?.takeIf { it >= 0 && it < 150 })
            if (found.size > MAX_POINTS) fail()
        }
        found.sortBy { it.at }
        if (found.size < 5) fail()
        val recorder = DriveRecorder { found[0].at }
        var before: Fix? = null
        for (p in found) {
            val t = (p.at - found[0].at) / 1000.0
            val last = before
            if (last != null && t <= last.t) continue
            val from = last?.position
            val speed = p.speed ?: if (last == null || from == null) 0.0 else {
                min(150.0, Track.distance(TrackPoint(last.t, from.lat, from.lon), TrackPoint(t, p.lat, p.lon)) / (t - last.t))
            }
            before = Fix(t, speed, 0.5, p.ele, p.ele?.let { 3.0 }, position = Place(p.lat, p.lon)).also(recorder::onFix)
        }
        return Imported(drive = recorder.summary(1.0) ?: fail(), points = recorder.points)
    }

    /** null heißt: keine lesbare Datei von Nullhundert und kein GPX. */
    fun read(content: String): Imported? = try {
        if (Regex("<gpx\\b").containsMatchIn(content.take(2000))) {
            gpx(content)
        } else {
            val lines = content.lines()
            val marked = lines.find { it.startsWith(MARK_RUN) || it.startsWith(MARK_DRIVE) } ?: fail()
            if (marked.startsWith(MARK_RUN)) {
                Imported(run = run(JSONObject(marked.removePrefix(MARK_RUN))))
            } else {
                val points = drivePoints(lines.filter { it.firstOrNull()?.isDigit() == true })
                if (points.size < 2 || points.size > MAX_POINTS) fail()
                Imported(drive = drive(JSONObject(marked.removePrefix(MARK_DRIVE))), points = points)
            }
        }
    } catch (e: Bad) {
        null
    } catch (e: JSONException) {
        null
    } catch (e: IndexOutOfBoundsException) {
        null
    }
}
