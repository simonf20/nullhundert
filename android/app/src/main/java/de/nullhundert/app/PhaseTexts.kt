package de.nullhundert.app

import android.content.Context
import kotlin.math.abs

/** Während der Fahrt ist die App bereit, wenn der Hauptwert nicht im Stand beginnt. */
private val Phase.waitsForRise get() = this == Phase.WAIT_STOP && Runs.main.from > 0

val Phase.canGo get() = this == Phase.READY || this == Phase.RUNNING || waitsForRise

fun Phase.title(context: Context): String =
    context.getString(if (waitsForRise) R.string.phase_ready else titleRes)

fun Phase.detail(context: Context): String =
    when {
        !waitsForRise -> context.getString(detailRes)
        Runs.main.brakes -> context.getString(R.string.phase_braking_detail, Units.shown(Runs.main.from), Units.name)
        else -> context.getString(R.string.phase_rolling_detail, Units.shown(Runs.main.from), Units.name)
    }

/** Vergleich mit dem besten anderen Lauf, null ohne Vergleich. */
fun SavedRun.comparison(context: Context): String? {
    val gap = gap() ?: return null
    val amount = if (headline.brakes) {
        String.format(Language.locale, "%.1f m", abs(gap))
    } else {
        String.format(Language.locale, "%.2f s", abs(gap))
    }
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
