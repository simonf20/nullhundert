package de.nullhundert.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Spricht das Ergebnis, damit niemand aufs Display schauen muss. Musik wird dabei nur leiser. */
class Announcer(context: Context) {

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .build()

    private var ready = false
    private val speech: TextToSpeech = TextToSpeech(context.applicationContext) { status -> onInit(status) }

    private fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        speech.setLanguage(Locale.GERMANY)
        speech.setAudioAttributes(attributes)
        speech.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) {
                audio.abandonAudioFocusRequest(focus)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                audio.abandonAudioFocusRequest(focus)
            }
        })
        ready = true
    }

    fun announce(run: SavedRun) {
        if (!ready) return
        audio.requestAudioFocus(focus)
        val split = run.headline
        speech.speak(
            "${split.from} auf ${split.to} in ${run.headlineValue} ${if (split.brakes) "Metern" else "Sekunden"}" +
                if ((run.gap() ?: 0.0) < 0) ". Neuer Bestwert." else "",
            TextToSpeech.QUEUE_FLUSH, null, run.id
        )
    }

    fun close() {
        audio.abandonAudioFocusRequest(focus)
        speech.shutdown()
    }
}
