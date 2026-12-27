package de.nullhundert.app

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale

/** Deutsch oder Englisch, nach dem Handy oder selbst gewählt. Texte stehen in values und values-de. */
object Language {

    const val AUTO = "auto"
    val CHOICES = listOf(AUTO, "de", "en")

    private var cached: Pair<Locale, Context>? = null

    /** Auch für Zahlen und Datum. Andere Sprachen als Deutsch bekommen Englisch. */
    var locale: Locale = Locale.GERMANY
        private set

    /** Der Kontext mit Texten in der gewählten Sprache. */
    fun wrap(base: Context): Context {
        val chosen = base.getSharedPreferences("runs", Context.MODE_PRIVATE).getString("language", AUTO)
        val code = if (chosen == null || chosen == AUTO) Resources.getSystem().configuration.locales[0].language else chosen
        locale = if (code == "de") Locale.GERMANY else Locale.UK
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }

    /** Für den Dienst im Auto: folgt einer Änderung auch, während er läuft. */
    fun resources(base: Context): Resources {
        val known = cached
        if (known != null && known.first == locale) return known.second.resources
        return wrap(base).also { cached = locale to it }.resources
    }
}
