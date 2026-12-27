package de.nullhundert.app

/** Entscheidet, wann die Messung von selbst endet. Zeiten in Millisekunden. */
class AutoStop {

    private var lastMoved = 0L
    private var wasLinked = false
    private var lostAt: Long? = null

    fun begin(now: Long) {
        lastMoved = now
        wasLinked = false
        lostAt = null
    }

    /** Auto fährt oder jemand bedient die App. */
    fun active(now: Long) {
        lastMoved = now
    }

    fun linkChanged(linked: Boolean, now: Long) {
        if (linked) {
            wasLinked = true
            lostAt = null
        } else if (wasLinked && lostAt == null) {
            lostAt = now
        }
    }

    /** idleMinutes = 0 schaltet das Ende nach Stillstand aus. */
    fun isDue(now: Long, idleMinutes: Int, onDisconnect: Boolean): Boolean {
        val lost = lostAt
        if (onDisconnect && lost != null && now - lost >= GRACE) return true
        return idleMinutes > 0 && now - lastMoved >= idleMinutes * 60_000L
    }

    private companion object {
        /** Kurze Aussetzer bei kabelloser Verbindung sollen die Messung nicht beenden. */
        const val GRACE = 30_000L
    }
}
