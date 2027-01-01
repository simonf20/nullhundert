package de.nullhundert.app

import android.content.Context

/** Was in der Hauptkarte steht: der fertige Lauf, die laufende Zeit oder die Zeit, die es zu schlagen gilt. Die Uhr zeigt dasselbe. */
class MainCard(
    val state: CardState, val title: String, val label: String, val detail: String?, val value: String = "", val unit: String = "",
    /** Der zweite Wert eines fertigen Laufs mit Einheit */
    val side: Pair<String, String>? = null,
) {
    companion object {
        /** context liefert die Texte in der gewählten Sprache. brief = kurze Hinweise für die Uhr */
        fun of(context: Context, brief: Boolean = false): MainCard {
            val phase = Runs.shownPhase
            val running = phase == Phase.RUNNING
            val finished = Runs.finished
            if (finished != null && !running) {
                val gap = finished.gap()
                val record = finished.isBest && gap != null
                val split = finished.headline
                val better = if (!record) null else if (split.brakes) "${Garage.decimal(-gap, 1)} m" else "${SavedRun.seconds(-gap)} s"
                val visible = better?.takeIf { text -> text.any { it in '1'..'9' } } // „0,00 s besser“ sagt nichts
                return MainCard(
                    if (record) CardState.BEST else CardState.DONE, context.getString(if (record) R.string.finished_best else R.string.finished),
                    split.title, visible?.let { context.getString(R.string.better_by, it) } ?: finished.comparison(context),
                    finished.headlineValue, finished.headlineUnit, finished.headlineSide
                )
            }
            val main = Runs.main
            val target = Runs.bestRun(main, Runs.counted(Runs.own))?.text(main)
            val known = context.getString(if (main.brakes) R.string.best_braking else R.string.best_time)
            val plain = main.title
            val title = phase.title(context)
            val detail = if (brief) phase.brief(context) else phase.detail(context)
            if (running) return MainCard(CardState.RUNNING, title, target?.let { "$known: $it" } ?: plain, detail)
            return MainCard(
                if (phase == Phase.OFF) CardState.OFF else if (phase.canGo) CardState.READY else CardState.WAIT, title,
                if (target != null) "$known, ${main.label}" else plain, detail, target?.substringBefore(' ') ?: "–", if (main.brakes) "m" else "s"
            )
        }
    }
}
