package de.nullhundert.app

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock

/** Kurzer Ton zur Schaltempfehlung, auch bei gesperrtem Handy. Musik läuft dabei normal weiter. */
object ShiftTone {
    private const val PAUSE = 1200L // ms, so lange kommt kein zweiter Ton
    private var pool: SoundPool? = null
    private var sound = 0
    private var last: Int? = null // Gang, für den der Ton schon kam
    private var at = 0L

    /** Lädt den Ton, damit er später ohne Verzögerung kommt. */
    fun init(context: Context) {
        if (pool != null) return
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        pool = SoundPool.Builder().setMaxStreams(1).setAudioAttributes(attributes).build().also { sound = it.load(context.applicationContext, R.raw.schaltton, 1) }
    }

    fun play() {
        pool?.play(sound, 1f, 1f, 1, 0, 1f)
    }

    /** Einmal je Schaltvorgang, sobald es so weit ist. */
    fun update(tracker: LiveTracker?) {
        if (!Runs.shiftOn || !Runs.shiftTone) return
        val advice = CarData.advice(tracker)
        val now = SystemClock.elapsedRealtime()
        if (advice == null) last = null else if (advice.now && advice.next != last && now - at > PAUSE) {
            last = advice.next
            at = now
            play()
        }
    }
}
