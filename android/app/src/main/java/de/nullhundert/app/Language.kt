package de.nullhundert.app

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale

/** Hell, dunkel oder wie das Handy. */
enum class Design(val mode: Int) {
    AUTO(0), LIGHT(Configuration.UI_MODE_NIGHT_NO), DARK(Configuration.UI_MODE_NIGHT_YES);

    companion object {
        fun of(prefs: SharedPreferences) = entries.find { it.name == prefs.getString("design", null) } ?: AUTO
    }
}

/** Deutsch oder Englisch, nach dem Handy oder selbst gewählt. Texte stehen in values und values-de. */
object Language {

    const val AUTO = "auto"
    val CHOICES = listOf(AUTO, "de", "en")

    private var cached: Pair<Locale, Context>? = null

    /** Auch für Zahlen und Datum. Andere Sprachen als Deutsch bekommen Englisch. */
    var locale: Locale = Locale.GERMANY
        private set

    /** Der Kontext mit Texten in der gewählten Sprache und dem gewählten Design. */
    fun wrap(base: Context): Context {
        val prefs = base.getSharedPreferences("runs", Context.MODE_PRIVATE)
        val chosen = prefs.getString("language", AUTO)
        val code = if (chosen == null || chosen == AUTO) Resources.getSystem().configuration.locales[0].language else chosen
        locale = if (code == "de") Locale.GERMANY else Locale.UK
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        val design = Design.of(prefs)
        if (design != Design.AUTO) config.uiMode = config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or design.mode
        return base.createConfigurationContext(config)
    }

    /** Für den Dienst im Auto: folgt einer Änderung auch, während er läuft. */
    fun resources(base: Context): Resources {
        val known = cached
        if (known != null && known.first == locale) return known.second.resources
        return wrap(base).also { cached = locale to it }.resources
    }
}
