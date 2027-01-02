package de.nullhundert.app

import android.content.Context
import kotlin.math.abs
import kotlin.math.ceil

/** Während der Fahrt ist die App bereit, wenn das Ziel nicht im Stand beginnt. */
private val Phase.waitsForRise get() = (this == Phase.WAIT_STOP || this == Phase.READY) && Runs.main.from > 0

/** Losgefahren, aber die Zeit für das Ziel beginnt erst bei einer höheren Geschwindigkeit. */
val Phase.isEarly get() = this == Phase.RUNNING && !Runs.timing && Runs.main.from > 0

val Phase.canGo get() = this == Phase.READY || this == Phase.RUNNING || waitsForRise

fun Phase.title(context: Context): String =
    context.getString(if (waitsForRise) R.string.phase_ready else titleRes)

fun Phase.detail(context: Context): String =
    when {
        this != Phase.OFF && Runs.poorGps -> context.getString(R.string.gps_poor_now)
        Spots.hint(context, this) != null -> Spots.hint(context, this).orEmpty()
        !waitsForRise && !isEarly -> context.getString(if (Runs.onBox(this != Phase.OFF)) boxDetail ?: detailRes else detailRes)
        Runs.main.brakes -> context.getString(R.string.phase_braking_detail, Units.shown(Runs.main.from), Units.name)
        else -> context.getString(if (isEarly) R.string.phase_early_detail else R.string.phase_rolling_detail, Units.shown(Runs.main.from), Units.name)
    }

/** Kurzer Hinweis für Auto und Uhr, dort ist wenig Platz. */
fun Phase.brief(context: Context): String = when {
    this != Phase.OFF && Runs.poorGps -> context.getString(R.string.gps_poor_brief)
    Spots.hint(context, this) != null || waitsForRise -> detail(context)
    this == Phase.READY -> context.getString(R.string.phase_ready_brief)
    this == Phase.SETTLING -> context.getString(if (Runs.onBox(true)) R.string.still_box else R.string.still_phone)
    else -> detail(context)
}

/** Etwa „1,2 % Gefälle“. */
fun slopeText(context: Context, grade: Double): String = context.getString(
    if (grade < 0) R.string.downhill else R.string.uphill, String.format(Language.locale, "%.1f", abs(grade) * 100)
)

/** Warum der Lauf nicht zählt, null bei gültigen Läufen. */
fun SavedRun.problemText(context: Context): String? = when (problem) {
    Problem.GAP -> context.getString(R.string.gps_gap, Garage.decimal(info.road?.gap ?: 0.0, 1), Garage.decimal(SavedRun.MAX_GAP, 1))
    Problem.ACCURACY -> context.getString(R.string.gps_poor, ceil(info.road?.accuracy ?: 0.0).toInt(), SavedRun.gpsLimits(info.gps).second)
    Problem.SLOPE -> "${slopeText(context, info.road?.grade ?: 0.0)} (max. ${(SavedRun.MAX_SLOPE * 100).toInt()} %)"
    null -> null
}

/** Vergleich mit dem besten anderen Lauf, null ohne Vergleich. */
fun SavedRun.comparison(context: Context): String? {
    problemText(context)?.let { return context.getString(R.string.not_counted, it) }
    val gap = gap() ?: return null
    val amount = if (headline.brakes) {
        String.format(Language.locale, "%.1f m", abs(gap))
    } else {
        String.format(Language.locale, "%.2f s", abs(gap))
    }
    // Ist der Unterschied kleiner als die Anzeige, steht keine Null da
    if (amount.none { it in '1'..'9' }) return context.getString(if (gap < 0) R.string.finished_best else R.string.same_best)
    return context.getString(if (gap < 0) R.string.new_best else R.string.behind_best, amount)
}

private val Phase.titleRes: Int
    get() = when (this) {
        Phase.OFF -> R.string.phase_off
        Phase.NO_GPS -> R.string.phase_no_gps
        Phase.WAIT_STOP -> R.string.phase_wait_stop
        Phase.SETTLING -> R.string.phase_settling
        Phase.READY -> R.string.phase_ready
        Phase.RUNNING -> R.string.phase_running
    }

private val Phase.detailRes: Int
    get() = when (this) {
        Phase.OFF -> R.string.phase_off_detail
        Phase.NO_GPS -> R.string.phase_no_gps_detail
        Phase.WAIT_STOP -> R.string.phase_wait_stop_detail
        Phase.SETTLING -> R.string.phase_settling_detail
        Phase.READY -> R.string.phase_ready_detail
        Phase.RUNNING -> R.string.phase_running_detail
    }

/** Hinweise, die mit einer RaceBox ihr gelten und nicht dem Handy. */
private val Phase.boxDetail: Int?
    get() = when (this) {
        Phase.OFF -> R.string.phase_off_box
        Phase.SETTLING -> R.string.phase_settling_box
        Phase.READY -> R.string.phase_ready_box
        else -> null
    }
