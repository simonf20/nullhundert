package de.nullhundert.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.OffsetDateTime
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Lädt Text. FileNotFoundException heißt: Antwort 404. */
private fun download(address: String): String {
    val connection = URL(address).openConnection() as HttpURLConnection
    connection.connectTimeout = 15_000
    connection.readTimeout = 15_000
    try {
        if (connection.responseCode == 404) throw FileNotFoundException(address)
        if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
        return connection.inputStream.use { it.reader().readText() }
    } finally {
        connection.disconnect()
    }
}

/** Autoliste aus dem niederländischen Zulassungsregister, jeden Monat neu auf GitHub Pages. */
object CarList {

    class Make(val file: String, val name: String)

    /** kw ist bei Hybriden nur der Verbrenner, dazu electric. */
    class Variant(
        val year: Int, val fuel: String, val ccm: Int, val kw: Double, val electric: Double,
        val kg: Double, val width: Double, val height: Double,
    ) {
        fun toCar(make: String, model: String) = Car(
            System.currentTimeMillis().toString(), make, model, year = year, fuel = fuel, ccm = ccm,
            width = width.takeIf { it > 0 }, height = height.takeIf { it > 0 },
            // Das Register kennt bei Hybriden nur die einzelnen Motoren, nicht die gemeinsame Leistung
            engineKw = kw.takeIf { electric > 0 }, electricKw = electric.takeIf { it > 0 },
            stock = Specs(kw = kw, kg = kg)
        )
    }

    class Model(val name: String, val variants: List<Variant>)

    private const val ADDRESS = "https://simonf20.github.io/nullhundert/"
    private const val FRESH = 14 * 86_400_000L // danach fragt die App nach einer neuen Liste

    suspend fun makes(context: Context): List<Make> = load(context, "marken") { text ->
        JSONObject(text).getJSONArray("marken").map { getJSONArray(it) }.map { Make(it.getString(0), it.getString(1)) }
    }

    suspend fun models(context: Context, make: Make): List<Model> = load(context, make.file) { text ->
        JSONArray(text).map { getJSONArray(it) }.map { model ->
            Model(
                model.getString(0),
                model.getJSONArray(1).map { getJSONArray(it) }.map {
                    Variant(
                        it.getInt(0), it.getString(1), it.getInt(2), it.getDouble(3), it.getDouble(4), it.getDouble(5),
                        it.optDouble(6, 0.0), it.optDouble(7, 0.0)
                    )
                }
            )
        }
    }

    /** Ohne Netz gilt der letzte geladene Stand. Wirft IOException, wenn es keinen gibt. */
    private suspend fun <T> load(context: Context, name: String, read: (String) -> T): T = withContext(Dispatchers.IO) {
        val saved = File(File(context.filesDir, "cars"), "$name.json")
        val old = if (saved.exists()) saved.readText() else null
        if (old != null && System.currentTimeMillis() - saved.lastModified() < FRESH) {
            try {
                return@withContext read(old)
            } catch (e: JSONException) {
                Log.w("Nullhundert", "Autoliste unlesbar, wird neu geladen", e)
            }
        }
        try {
            val text = download("$ADDRESS$name.json")
            val list = read(text)
            saved.parentFile?.mkdirs()
            saved.writeText(text)
            list
        } catch (e: IOException) {
            read(old ?: throw e)
        } catch (e: JSONException) {
            throw IOException("Autoliste unlesbar", e)
        }
    }

    private inline fun <T> JSONArray.map(read: JSONArray.(Int) -> T): List<T> = List(length()) { read(it) }
}

/** Wetter zum Zeitpunkt eines Laufs. Wind in km/h, direction ist seine Herkunft in Grad, pressure gilt auf Meereshöhe. */
data class Weather(
    val temperature: Double, val wind: Double?, val direction: Double?, val pressure: Double?, val station: String?,
) {
    fun toJson(): JSONObject = JSONObject().put("temperature", temperature).put("wind", wind)
        .put("direction", direction).put("pressure", pressure).put("station", station)

    companion object {
        fun parse(o: JSONObject) = Weather(
            o.getDouble("temperature"), o.number("wind"), o.number("direction"), o.number("pressure"), o.text("station")
        )
    }
}

/** Lädt zu neuen Läufen Messwerte des Deutschen Wetterdienstes über Bright Sky (frei nutzbar, ohne Schlüssel). */
object WeatherLoader {

    private const val ADDRESS = "https://api.brightsky.dev/weather"
    private const val HOUR = 3_600_000L
    private const val PAUSE = 5 * 60_000L // Abstand zwischen zwei Versuchen
    private const val MAX_AGE = 3 * 86_400_000L

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val tries = mutableMapOf<Long, Long>()

    /** Vom Main-Thread aufrufen. Ohne Netz klappt es beim nächsten Öffnen der App. */
    fun update() {
        if (!Runs.loadsWeather) return
        val now = System.currentTimeMillis()
        for (run in Runs.all) {
            val place = run.info.road?.place ?: continue
            if (now - run.time > MAX_AGE || now - (tries[run.time] ?: 0) < PAUSE) continue
            tries[run.time] = now
            worker.execute {
                try {
                    val weather = load(place, run.time)
                    // Der Ort wird danach nicht mehr gebraucht
                    main.post { Runs.update(run.time) { it.copy(weather = weather, road = it.road?.copy(place = null)) } }
                } catch (e: IOException) {
                    Log.w("Nullhundert", "Wetter nicht geladen", e)
                } catch (e: JSONException) {
                    Log.w("Nullhundert", "Wetter unlesbar", e)
                }
            }
        }
    }

    /** null ohne Station in der Nähe. */
    private fun load(place: Place, time: Long): Weather? {
        val hour = time / HOUR * HOUR
        val text = try {
            download(
                "$ADDRESS?lat=${place.lat}&lon=${place.lon}" +
                    "&date=${Instant.ofEpochMilli(hour)}&last_date=${Instant.ofEpochMilli(hour + HOUR)}"
            )
        } catch (e: FileNotFoundException) {
            return null
        }
        val answer = JSONObject(text)
        val hours = answer.getJSONArray("weather")
        val found = (0 until hours.length()).map { hours.getJSONObject(it) }.filter { !it.isNull("temperature") }
            .minByOrNull { abs(OffsetDateTime.parse(it.getString("timestamp")).toInstant().toEpochMilli() - time) } ?: return null
        val sources = answer.getJSONArray("sources")
        val station = (0 until sources.length()).map { sources.getJSONObject(it) }
            .find { it.optInt("id") == found.optInt("source_id") }?.text("station_name")
        return Weather(
            found.getDouble("temperature"), found.number("wind_speed"), found.number("wind_direction"),
            found.number("pressure_msl"), station
        )
    }
}
