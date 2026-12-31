package de.nullhundert.app

import java.util.Locale
import kotlin.math.roundToInt

/** Schreibt CSV mit Komma und Punkt, lesbar etwa mit pandas.read_csv(datei, comment="#"). */
object CsvExport {

    /**
     * Jede Zeile ist ein Messwert, t in Sekunden seit Beginn der Aufzeichnung.
     * alt_m ist beim GPS die Höhe über dem Meer (vor Android 14 über dem Ellipsoid), beim Barometer (air) die Änderung seit dem Start der Messung.
     */
    fun raw(run: SavedRun, recording: Recording): String = buildString {
        header(run)
        append("type,t_s,ax_ms2,ay_ms2,az_ms2,speed_ms,speed_sigma_ms,pressure_hpa,alt_m,alt_sigma_m\n")
        val begin = minOf(
            recording.samples.firstOrNull()?.t ?: Double.MAX_VALUE, recording.fixes.firstOrNull()?.t ?: Double.MAX_VALUE
        )
        val rows = recording.samples.map {
            it.t to "imu,${n(it.t - begin)},${n(it.x)},${n(it.y)},${n(it.z)},,,,,"
        } + recording.fixes.map {
            it.t to "gps,${n(it.t - begin)},,,,${n(it.speed)},${n(it.sigma)},,${opt(it.altitude)},${opt(it.altitudeSigma)}"
        } + recording.air.map {
            it.t to "air,${n(it.t - begin)},,,,,,${n(it.pressure)},${n(it.altitude)},"
        }
        rows.sortedBy { it.first }.forEach { append(it.second).append('\n') }
    }

    /** Für ältere Läufe gibt es nur die berechnete Kurve. */
    fun curve(run: SavedRun): String = buildString {
        header(run)
        append("t_s,speed_kmh\n")
        run.result.curve.forEachIndexed { i, v -> append(n(i * 0.1)).append(',').append(n(v.toDouble())).append('\n') }
    }

    private fun StringBuilder.header(run: SavedRun) {
        append("# Nullhundert, ${run.date()}\n")
        run.result.timings.forEach { (split, timing) ->
            append("# ${Split.plain(split.from)}-${Split.plain(split.to)} km/h: ${n(timing.seconds)} s, sigma ${n(timing.sigma)} s")
            if (!timing.meters.isNaN()) append(", ${n(timing.meters)} m")
            append('\n')
        }
        run.info.car?.let {
            val (kw, _, _, kg) = it.current
            append("# car: ${it.name}${if (it.mod != null) ", modified" else ""}, ${kw?.roundToInt() ?: "?"} kW, ${kg?.roundToInt() ?: "?"} kg\n")
        }
        if (!run.result.rollout.isNaN()) append("# 1 ft rollout: ${n(run.result.rollout)} s, not subtracted\n")
    }

    private fun opt(value: Double?) = value?.let(::n).orEmpty()

    private fun n(value: Double) = String.format(Locale.ROOT, "%.4f", value)
}
