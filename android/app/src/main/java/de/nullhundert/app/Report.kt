package de.nullhundert.app

import android.content.Context
import android.util.Base64
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import org.json.JSONArray
import org.json.JSONObject

/** Zeilen „Wertung“, GPS und Steigung zu einer Fahrt, für die Fahrtdetails und zum Teilen: Name, Wert und Unsicherheit. */
fun qualityRows(context: Context, run: SavedRun): List<Triple<String, String, String?>> {
    val road = run.info.road ?: return emptyList()
    val slope = road.grade?.let {
        val sign = if (it < 0) "−" else "+"
        Pair("$sign${Garage.decimal(abs(it) * 100, 1)} %", "±${Garage.decimal(road.gradeSigma * 100, 1)}")
    }
    val rates = Takt.of(run)
    val air = PowerEstimate.airOf(run.info)
    val external = run.info.gps != null || run.info.boxed // Die Quellen stehen nur da, wenn nicht beide das Handy sind
    fun height(meters: Int) = "${if (meters < 0) "−" else ""}${abs(meters)}"
    infix fun String.to(value: String) = Triple(this, value, null as String?)
    return listOfNotNull(
        context.getString(R.string.verdict) to context.getString(if (run.valid) R.string.valid_run else R.string.invalid_run),
        run.problemText(context)?.let { context.getString(R.string.verdict_reason) to it },
        run.headlineSide?.takeIf { !run.headline.brakes }?.let { (value, unit) ->
            (if (run.headline.isWay) context.getString(R.string.speed_after, run.headline.label) else context.getString(R.string.distance_of, run.headline.label)) to "$value $unit"
        },
        (context.getString(R.string.gps_source) to (if (run.info.gps == GpsKind.OBD) "Android + OBD" else run.info.gps?.label ?: context.getString(R.string.inner_sensor))).takeIf { external },
        (context.getString(R.string.gyro_source) to (if (run.info.boxed) GpsKind.RACEBOX.label else context.getString(R.string.inner_sensor))).takeIf { external },
        run.info.sats?.let { context.getString(R.string.satellites) to "$it" },
        run.info.gpsRate?.let { context.getString(R.string.gps_rate) to Takt.gps(it) },
        rates?.let { context.getString(R.string.obd_rate) to Takt.hz(it.main) },
        // Die Drehzahl fährt in jeder Abfrage mit und kommt darum öfter
        rates?.takeIf { it.rpm > it.main * 1.2 }?.let { context.getString(R.string.obd_rate_rpm) to Takt.hz(it.rpm) },
        context.getString(R.string.place_accuracy) to "±${road.accuracy?.let { if (run.info.gps != null) Garage.decimal(it, 1) else "${it.roundToInt()}" }} m",
        Triple(context.getString(R.string.slope), slope?.first ?: context.getString(R.string.slope_unknown), slope?.second),
        Tools.level(run)?.let { Triple(context.getString(R.string.level_time), "${SavedRun.seconds(it.seconds)} s", "±${SavedRun.seconds(it.sigma)}") },
        road.altitude?.let { context.getString(R.string.altitude) to height(it.roundToInt()) },
        air?.let { Triple(context.getString(R.string.obd_outside), "${height(it.temperature.roundToInt())} °C", it.density?.let { dense -> "(${Garage.decimal(dense, 2)} kg/m³)" }) },
        air?.height?.let { context.getString(R.string.density_altitude) to "${height((it / 10).roundToInt() * 10)} m" }
    )
}

/**
 * Eine Fahrt oder der Vergleich zweier Fahrten zum Weitergeben an Leute ohne App, als PDF oder als Seite zum Ausprobieren, gleich wie bericht.js in der iPhone-App.
 * Beides entsteht aus derselben Vorlage (assets/bericht.html).
 */
class Report(private val context: Context) {

    companion object {
        private const val VIEWER = "https://simonf20.github.io/nullhundert/fahrt.html" // seite/fahrt.html
        private const val LONGEST = 1900 // Zeichen, längere Links schneiden manche Messenger ab
        private val SIZES = listOf(90 to 12, 60 to 12, 45 to 10, 45 to 7, 30 to 5, 20 to 3) // Werte je Verlauf und Zahl der Verläufe
    }

    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    /** Text zur Datei für andere, die Nullhundert haben oder ausprobieren wollen */
    fun message(what: String): String {
        val steps = listOf(R.string.share_step_get, R.string.share_step_save, R.string.share_step_open).mapIndexed { i, id -> "${i + 1}. ${text(id)}" }
        return "$what\n\n${text(R.string.share_how)}\n${steps.joinToString("\n")}"
    }

    private fun rounded(value: Double, digits: Int): Double = String.format(Locale.ROOT, "%.${digits}f", value).toDouble()

    private fun card(title: Int, items: List<List<String>>) = if (items.isEmpty()) null else JSONObject().put("title", text(title)).put("items", jsonRows(items))

    private fun table(title: Int, head: List<String>?, rows: List<List<String>>, foot: String = "") = if (rows.isEmpty()) null else {
        JSONObject().put("title", text(title)).put("head", head?.let { JSONArray(it) }).put("rows", jsonRows(rows)).put("foot", foot)
    }

    /** Höchstwerte, nur was in den Einstellungen gewählt ist */
    private fun peaks(max: Maxima, taught: Pair<Double, Double>?): List<JSONObject> {
        val all = mapOf(Force.SPEED to max.speed, Force.GAS to max.gas, Force.BRAKE to max.brake, Force.SIDE to max.side)
        val forces = Force.single(Runs.seenForces).map { it to all.getValue(it) }.filter { it.second > 0 }
            .map { (key, value) -> if (key == Force.SPEED) listOf(text(key.title), "${Units.toUnit(value).toInt()}", Units.name) else listOf(text(key.title), Garage.decimal(value, 2), "g") }
        val obd = Runs.obdValues.mapNotNull { key -> max.obd[key]?.let { if (key == ObdValue.PEDAL && taught != null) PedalTeacher.share(taught, it) else it }?.let { listOf(text(key.title), Garage.decimal(key.shown(it), key.digits).replace('-', '−'), key.unit) } }
        return listOfNotNull(card(R.string.report_peaks, forces), card(R.string.report_obd, obd))
    }

    private fun frame(title: String, value: String, unit: String, time: String, car: Car?) = JSONObject()
        .put("comma", Language.locale.language == "de").put("title", title).put("value", value).put("unit", unit).put("side", "").put("time", time)
        .put("car", car?.let { listOf(it.name, it.specText).filter(String::isNotEmpty).joinToString() }.orEmpty()).put("note", "")
        .put(
            "words", JSONObject().put("curves", text(R.string.report_curves)).put("way", text(R.string.report_way)).put("slow", text(R.string.report_way_hint))
                .put("play", text(R.string.replay_play)).put("pause", text(R.string.replay_pause)).put("time", text(R.string.moment))
        )
        .put("open", JSONObject().put("title", text(R.string.report_made)).put("text", text(R.string.report_made_text)))

    private fun JSONObject.curves(data: Channels, track: List<TrackPoint>) = apply {
        val kinds = Kind.all(data.only(Runs.obdValues)).filter { it.key != "way" }
        // Höhe zuletzt, wie auf dem iPhone
        val series = kinds.sortedBy { it.key == "height" }.map { kind ->
            JSONObject().put("name", text(kind.title)).put("unit", kind.unit).put("digits", kind.digits)
                .put("light", hex(kind.light.toArgb())).put("dark", hex(kind.dark.toArgb())).put("data", JSONArray(kind.values.map { rounded(it, kind.digits + 1) }))
        }
        put("step", data.step).put("way", JSONArray(data.way.map { rounded(it, 1) })).put("series", JSONArray(series))
        if (track.size > 1) put("track", jsonRows(track.map { listOf(rounded(it.lat, 6), rounded(it.lon, 6)) }))
    }

    private fun hex(color: Int) = String.format(Locale.ROOT, "#%06x", color and 0xFFFFFF)

    /** Inhalt der Fahrtdetails */
    fun of(opened: SavedRun) = Units.asMain { runOf(opened) }

    private fun runOf(opened: SavedRun): JSONObject {
        val run = opened.about(Runs.rangeFocus)
        val (from, to) = run.span()
        val data = Track.channels(run, from, detail = true)
        val timings = run.timings().toList()
        val rollout = run.rollout
        // Mit 1-ft-Rollout nur eine Zeile, für das Ende des gewählten Abschnitts
        fun rolled(name: String, seconds: Double, more: String = "") = "$name (1 ft): ${SavedRun.seconds(seconds - rollout)} s$more"
        val times = card(R.string.times, timings.map { (split, timing) ->
            if (split.brakes) listOf(split.label, Garage.decimal(timing.meters, 1), "m") else listOf(split.label, SavedRun.seconds(timing.seconds), "s")
        })
        val ways = card(R.string.ways, timings.map { it.first }.filter { !it.isWay && !it.brakes }.mapNotNull { split -> run.way(split)?.let { listOf(split.label, Garage.decimal(it, 1), "m") } })
        val steps = run.steps()
        val lead = listOfNotNull(times, ways)
        val head = listOf("", text(R.string.time))
        val marks = run.marks()
        val tables = listOfNotNull(
            table(R.string.report_steps, head + text(R.string.distance), if (steps.size < 3) emptyList() else steps.map { (label, seconds, meters) ->
                listOf(label, "${SavedRun.seconds(seconds)} s", "${Garage.decimal(meters, 1)} m")
            }, if (steps.isEmpty()) "" else run.topStep(steps).let { (label, seconds, meters) -> rolled(label, seconds, ", ${Garage.decimal(meters - RunAnalyzer.ONE_FOOT, 1)} m") }),
            table(R.string.by_way, head + text(R.string.speed_brief), if (marks.isEmpty()) emptyList() else marks.map { (name, end) ->
                listOf(name, "${SavedRun.seconds(end.seconds)} s", "${Units.shown(end.kmh)} ${Units.name}")
            }, if (marks.isEmpty()) "" else run.topMark(marks).let { (name, end) -> rolled(name, end.seconds) }),
            table(R.string.report_details, null, if (run.rated) qualityRows(context, run).map { (name, value, spread) -> listOf(name, listOfNotNull(value, spread).joinToString(" ")) } + uncertainty(run) else emptyList())
        )
        val note = listOfNotNull(
            weatherText(run),
            if (timings.any { (split) -> Runs.usesRollout(split) }) text(R.string.rollout_used) else null
        )
        val time = (if (run.info.demo) "${text(R.string.demo)}, " else "") + run.date()
        return frame(listOfNotNull(run.headline.title, run.info.given).joinToString(" · "), run.headlineValue, run.headlineUnit, time, run.car)
            .put("side", run.headlineSide?.let { "${it.first} ${it.second}" }.orEmpty()).put("note", note.joinToString())
            .put("lead", lead.size).put("cards", JSONArray(lead + peaks(Maxima.of(listOf(run)), CarData.taught(run)))).put("tables", JSONArray(tables))
            .put("power", power(listOf(run), listOf(engineFor(run))))
            .put("zero", Track.finer(run, from).roundToInt()).put("marker", Track.finer(run, to).roundToInt())
            .curves(data, if (run.info.track.size > 1) Track.course(run.info.track, data.way, data.step) else emptyList())
    }

    /** Wie genau die Zeit ist, in der App steht das unter jeder Zeit */
    private fun uncertainty(run: SavedRun) = listOfNotNull(run.timings()[run.headline]?.sigma?.takeIf { it.isFinite() }?.let { listOf(text(R.string.time_uncertainty), "±${SavedRun.seconds(it * 2)} s") })

    /** Etwa „6 °C, Wind 12 km/h“, mit dense steht die Luftdichte dahinter */
    private fun weatherText(run: SavedRun, dense: Boolean = false) = PowerEstimate.airOf(run.info)?.let { air ->
        val density = air.density?.takeIf { dense }?.let { " (${Garage.decimal(it, 2)} kg/m³)" }.orEmpty()
        listOfNotNull("${air.temperature.roundToInt()} °C$density", run.info.weather?.wind?.let { text(R.string.wind, "${Units.shown(it)}", Units.name) }).joinToString()
    }

    private fun engineFor(run: SavedRun) = if (Motor.hasEngine(run)) engineOf(run) else null

    /** Leistungskurve einer oder zweier Fahrten, null ohne Fahrzeugdaten */
    private fun power(runs: List<SavedRun>, raw: List<EngineInfo?>): JSONObject? {
        val infos = raw.map { it?.takeIf { info -> info.torque.isNotEmpty() && info.peakTorque != null && info.peakPower != null && info.plateau != null }?.inUnit() ?: return null }
        val first = infos[0]
        if (infos.any { it.electric != first.electric }) return null
        val axis = first.axis
        val (from, to) = spanOf(first, infos.getOrNull(1))
        fun curve(name: Int, unit: String, color: Pair<Color, Color>, rows: (EngineInfo) -> List<RpmPoint>, peak: (EngineInfo) -> List<String>) =
            JSONObject().put("name", text(name)).put("unit", unit).put("light", hex(color.first.toArgb())).put("dark", hex(color.second.toArgb()))
                .put("runs", JSONArray(infos.map { info -> jsonRows(rows(info).map { listOf(it.rpm, rounded(it.value, 1)) }) })).put("peaks", jsonRows(infos.map(peak)))
        val notes = infos.mapIndexed { i, info -> listOfNotNull(text(originOf(runs[i], info, Runs.grossCurve)), if (info.full) null else text(R.string.power_partial)).joinToString(" ") }
        return JSONObject().put("title", text(R.string.power_curve)).put("label", text(if (first.electric) R.string.power_plot_speed else R.string.power_plot))
            .put("from", from).put("to", to).put("step", if (to - from > axis.wide) axis.ticks.second else axis.ticks.first).put("grid", axis.step).put("unit", axis.unit).put("at", first.peakPower!!.rpm)
            .put("curves", JSONArray(listOf(
                curve(if (first.electric) R.string.wheel_torque else R.string.torque, "Nm", TORQUE, EngineInfo::torque) { info ->
                    val (low, high) = info.plateau!!
                    listOf("${info.peakTorque!!.value.roundToInt()} Nm", text(R.string.at_rpm, if (low == high) "$low" else "$low–$high", axis.unit))
                },
                curve(if (infos.all { it.measured }) R.string.obd_power else if (infos.any { it.measured }) R.string.power else R.string.power_live, Units.powerName, POWER, EngineInfo::power) { info ->
                    listOf("${info.peakPower!!.value.roundToInt()} ${Units.powerName}", text(R.string.at_rpm, "${info.peakPower!!.rpm}", axis.unit))
                }
            )))
            .put("notes", JSONArray(if (notes.distinct().size > 1) notes.mapIndexed { i, note -> "${text(R.string.run_number, i + 1)}: $note" } else notes.take(1)))
    }

    /** Zwei Fahrten im Vergleich, die zweite ist gestrichelt. Orte sind nicht enthalten. */
    fun of(a: SavedRun, b: SavedRun) = Units.asMain { pairOf(listOf(a.about(Runs.rangeFocus), b.about(Runs.rangeFocus))) }

    /** Nimmt den Streckenverlauf aus einem Bericht, wenn er nicht mitsoll */
    fun placed(report: JSONObject, place: Boolean) = report.apply { if (!place) remove("track") }

    /** Der Vergleich und dazu die Berichte zu beiden Fahrten, mit place auch ihr Streckenverlauf */
    fun full(a: SavedRun, b: SavedRun, place: Boolean): JSONObject {
        val details = listOf(a, b).mapIndexed { i, run ->
            placed(of(run), place).apply { put("title", "${text(R.string.run_number, i + 1)}: ${getString("title")}") }
        }
        return of(a, b).put("details", JSONArray(details)).put("overview", text(R.string.comparison))
    }

    private fun pairOf(pair: List<SavedRun>): JSONObject {
        val (a, b) = pair
        val infos = pair.map(::engineFor)
        val motor = infos.all { it != null }
        val tables = if (motor) pairTables(context, a, b, infos[0], infos[1]) else pairTables(context, a, b, null, null)
        val first = listOf("times", "engine").mapNotNull { key -> tables.find { it.key == key } }
        val same = a.headline == b.headline
        val names = listOf(1, 2).map { text(R.string.run_number, it) }
        val runs = pair.mapIndexed { i, run ->
            val side = listOfNotNull(if (same) null else run.headline.title, run.headlineSide?.let { "${it.first} ${it.second}" })
            val car = listOfNotNull(run.car?.name, run.car?.specText, if (modified(a, b)) stateName(context, run) else null).filter(String::isNotEmpty)
            val slope = run.info.road?.grade?.let { "${text(R.string.slope)} ${if (it < 0) "−" else "+"}${Garage.decimal(abs(it) * 100, 1)} %" }
            JSONObject().put("name", names[i]).put("label", run.info.given.orEmpty()).put("value", run.headlineValue).put("unit", run.headlineUnit).put("side", side.joinToString())
                .put("time", (if (run.info.demo) "${text(R.string.demo)}, " else "") + run.date()).put("car", car.joinToString()).put("note", listOfNotNull(weatherText(run, dense = true), slope).joinToString())
        }
        val down = a.headline.brakes
        val gap = if (same) "Δ ${Versus("", a.measure(a.headline), b.measure(b.headline), "", if (down) 1 else 2, false).texts[2]} ${if (down) "m" else "s"}" else ""

        // Gemeinsames Raster: 0 ist der Anfang des Abschnitts, außerhalb einer Fahrt fehlen ihre Werte
        val shared = sharedValues(a, b)
        val data = pair.map { Track.channels(it, it.span().first, detail = true).only(shared) }
        val starts = pair.map { Track.finer(it, it.span().first).toDouble() }
        val step = data.minOf { it.step }
        val before = data.indices.maxOf { starts[it] * data[it].step }
        val count = ((before + data.indices.maxOf { (data[it].speed.size - 1 - starts[it]) * data[it].step }) / step).roundToInt() + 1
        fun spread(values: List<Double>, n: Int, digits: Int) = JSONArray(List(count) { i ->
            val at = (i * step - before) / data[n].step + starts[n]
            if (at < -0.01 || at > values.size - 0.99) JSONObject.NULL else {
                val low = at.toInt().coerceIn(0, values.size - 1)
                rounded(values[low] + (values[min(values.size - 1, low + 1)] - values[low]) * max(0.0, at - low), digits + 1)
            }
        })
        val flat = data.any { it.height == null }
        val (one, two) = data.map { each -> Kind.all(if (flat) Channels(each.step, each.speed, each.g, null, each.way, each.obd) else each).filter { it.key != "way" }.sortedBy { it.key == "height" } }
        val series = one.mapIndexed { i, kind ->
            JSONObject().put("name", text(kind.title)).put("unit", kind.unit).put("digits", kind.digits).put("light", hex(kind.light.toArgb())).put("dark", hex(kind.dark.toArgb()))
                .put("data", spread(kind.values, 0, kind.digits)).put("other", spread(two[i].values, 1, kind.digits))
        }
        val title = text(R.string.comparison) + if (same) ": ${a.headline.title}" else ""
        return frame(title, "", "", "", null).put("note", placeNote(context, a, b).orEmpty())
            .put("pair", JSONObject().put("gap", gap).put("hint", text(R.string.report_gap)).put("runs", JSONArray(runs)))
            .put("lead", 0).put("cards", JSONArray()).put("power", if (motor) power(pair, infos) else null).put("early", first.size)
            .put("tables", JSONArray((first + tables.filter { it !in first }).map { table ->
                val head = (names + "Δ").map { if (table.unit.isEmpty()) it else "$it [${table.unit}]" }
                JSONObject().put("title", table.title).put("head", JSONArray(listOf("") + head)).put("foot", table.note.orEmpty()).put("rows", JSONArray(table.rows.map { row ->
                    val cells = row.texts
                    JSONArray().put(if (row.unit.isEmpty() || row.unit == table.unit) row.name else "${row.name} [${row.unit}]").put(cells[0]).put(cells[1])
                        .put(row.good?.let { JSONArray().put(cells[2]).put(if (it) "good" else "bad") } ?: cells[2])
                }))
            }))
            .put("step", step).put("zero", (before / step).roundToInt())
            .put("marker", ((before + pair.indices.minOf { Track.finer(pair[it], pair[it].span().second) * data[it].step - starts[it] * data[it].step }) / step).roundToInt())
            .put("series", JSONArray(series))
    }

    /** Dasselbe für eine ganze Aufzeichnung */
    fun of(drive: Drive, points: List<DrivePoint>) = Units.asMain { driveOf(drive, points) }

    private fun driveOf(drive: Drive, points: List<DrivePoint>): JSONObject {
        val data = DriveRecorder.channels(points, drive.obd, 1200).travel(CarData.taught(drive.owner))
        val (value, unit) = distanceText(drive.meters).split(' ')
        val whole = points.track()
        val rows = listOf(
            listOf(text(R.string.duration), "${Garage.decimal(drive.seconds / 60, 1)} min"),
            listOf(text(R.string.average), "${Units.shown(drive.meters / max(1.0, drive.seconds) * 3.6)} ${Units.name}"),
            listOf(text(R.string.climb), "${drive.climb.roundToInt()} m")
        )
        return frame(listOfNotNull(text(R.string.drive_title), drive.given).joinToString(" · "), value, unit, shortMoment(drive.time), drive.vehicle)
            .put("lead", 0).put("cards", JSONArray(peaks(Maxima.of(emptyList(), listOf(drive)), CarData.taught(drive.owner)))).put("tables", JSONArray(listOfNotNull(table(R.string.report_details, null, rows))))
            .put("zero", 0).put("marker", 0).put("speed", max(1, (data.speed.size * data.step / 60).roundToInt()))
            .curves(data, data.speed.indices.map { i -> Track.placeAt(whole, i * data.step).let { TrackPoint(i * data.step, it.lat, it.lon) } })
    }

    /** Ganze Zahl in Stücken zu 7 Bit, das Vorzeichen steht im letzten Bit */
    private fun ByteArrayOutputStream.push(value: Long) {
        var rest = abs(value) * 2 + if (value < 0) 1 else 0
        while (rest > 127) {
            write((rest % 128).toInt() + 128)
            rest /= 128
        }
        write(rest.toInt())
    }

    /** Link, der die ganze Fahrt in sich trägt, gleich wie linkOf in bericht.js. Der Teil nach dem # bleibt im Browser und geht an keinen Server. */
    fun link(report: JSONObject): String {
        val words = context.assets.open("woerter.txt").use { it.readBytes() }
        var link = ""
        for ((most, kinds) in SIZES) {
            link = link(report, words, most, kinds)
            if (link.length <= LONGEST) break
        }
        return link
    }

    private fun link(report: JSONObject, words: ByteArray, most: Int, kinds: Int): String {
        val series = report.getJSONArray("series").let { list -> List(min(kinds, list.length())) { list.getJSONObject(it) } }
        val count = series[0].getJSONArray("data").length()
        val n = min(most, count)
        val apart = (count - 1.0) / max(1, n - 1)
        val track = report.optJSONArray("track")
        val info = JSONObject(report.toString()).apply {
            remove("way")
            remove("power") // macht den Link zu lang
            put("step", getDouble("step") * apart).put("zero", getDouble("zero") / apart).put("marker", (getDouble("marker") / apart).roundToInt())
            put("series", JSONArray(series.map { one -> JSONObject(one.toString()).apply { remove("data") } })).put("count", n).put("track", track != null)
        }
        val text = info.toString().toByteArray()
        val bytes = ByteArrayOutputStream()
        bytes.push(text.size.toLong())
        bytes.write(text)
        fun add(factor: Double, value: (Int) -> Double) {
            var before = 0L
            for (i in 0 until n) {
                val now = (value((i * apart).roundToInt()) * factor).let { if (it.isNaN()) before else it.roundToLong() } // Lücken behalten den letzten Wert
                bytes.push(now - before)
                before = now
            }
        }
        report.getJSONArray("way").let { way -> add(1.0, way::getDouble) }
        if (track != null) for (k in 0..1) add(1e6) { track.getJSONArray(it).getDouble(k) }
        for (one in series) one.getJSONArray("data").let { data -> add(10.0.pow(one.getInt("digits"))) { data.optDouble(it) } }
        val packed = ByteArrayOutputStream()
        val deflater = Deflater(9, true)
        deflater.setDictionary(words)
        DeflaterOutputStream(packed, deflater).use { it.write(bytes.toByteArray()) }
        deflater.end()
        return "$VIEWER#2" + Base64.encodeToString(packed.toByteArray(), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    /** Fertige Seite. print = schlicht und ohne Knöpfe, für das PDF */
    fun page(report: JSONObject, print: Boolean): String {
        val json = report.put("print", print).toString().replace("<", "\\u003c").replace("\u2028", " ").replace("\u2029", " ")
        val frame = context.assets.open("bericht.html").use { it.readBytes().decodeToString() }
        return frame.replace("__SPRACHE__", Language.locale.language).replace("\"__DATEN__\"", json)
    }
}
