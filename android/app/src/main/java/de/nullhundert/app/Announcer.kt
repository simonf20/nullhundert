package de.nullhundert.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener

/** Spricht das Ergebnis, damit niemand aufs Display schauen muss. Musik wird dabei nur leiser. */
class Announcer(private val context: Context) {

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

    /** Zeichen wie ¼ liest nicht jede Stimme vor. */
    private fun sayable(name: String): String = when {
        name.startsWith("¼") -> context.getString(R.string.say_quarter)
        name.startsWith("⅛") -> context.getString(R.string.say_eighth)
        else -> name.replace(Regex(" m$"), " " + context.getString(R.string.say_meter)).replace(Regex(" ft$"), " " + context.getString(R.string.feet))
    }

    /** Etwa „0 auf 100 in 3,31 Sekunden“ */
    fun result(run: SavedRun): String {
        val split = run.headline
        return if (split.isWay) context.getString(
            R.string.say_way, sayable(split.label), run.headlineValue, run.headlineSide?.let { (value, unit) -> "$value $unit" }.orEmpty()
        ) else context.getString(
            if (split.brakes) R.string.say_meters else R.string.say_seconds,
            "${split.start}", "${split.end}" + if (split.foreign) " ${split.unitName}" else "", run.headlineValue
        )
    }

    fun announce(run: SavedRun) {
        val result = result(run)
        say(
            when {
                !run.valid -> "$result. ${context.getString(R.string.say_not_counted)}"
                (run.gap() ?: 0.0) < 0 -> "$result. ${context.getString(R.string.say_best)}"
                else -> result
            }
        )
    }

    fun say(text: String) {
        if (!ready) return
        audio.requestAudioFocus(focus)
        speech.setLanguage(Language.locale)
        speech.speak(text, TextToSpeech.QUEUE_FLUSH, null, text)
    }

    fun close() {
        audio.abandonAudioFocusRequest(focus)
        speech.shutdown()
    }
}
