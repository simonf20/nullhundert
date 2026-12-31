package de.nullhundert.app

import kotlin.math.max
import kotlin.math.min

/** Leiste, die beim schnellen Rollen nach unten verschwindet und beim Rollen nach oben wiederkommt. Gleich wie rollen.js in der iPhone-App. */
class Hiding {
    var hidden = false
        private set
    private var time = 0L
    private var way = 0f // am Stück schnell nach unten (positiv) oder nach oben (negativ)

    /** step = gerollter Weg in dp, nach unten positiv, now in ms. Liefert, ob die Leiste weg sein soll. */
    fun moved(step: Float, now: Long): Boolean {
        val pause = now - time
        if (step == 0f || pause <= 0) return hidden
        time = now
        if (step > 0) {
            way = if (pause < 100 && step / pause > FAST) max(0f, way) + step else 0f
            if (way > DOWN) hidden = true
        } else {
            way = min(0f, way) + step
            if (way < -UP) hidden = false
        }
        return hidden
    }

    private companion object {
        const val FAST = 0.7f // dp je Millisekunde, langsamer rollt man beim Lesen
        const val DOWN = 30f // dp, so weit muss es schnell nach unten gehen
        const val UP = 16f
    }
}
