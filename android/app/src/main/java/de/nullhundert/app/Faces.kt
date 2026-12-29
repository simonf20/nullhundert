package de.nullhundert.app

import android.content.Context
import android.graphics.Typeface

/** Schriften für selbst gezeichnete Diagramme und Bilder, gleich wie in der übrigen App. */
object Faces {
    var normal: Typeface = Typeface.DEFAULT
        private set
    var bold: Typeface = Typeface.DEFAULT_BOLD
        private set

    fun init(context: Context) {
        normal = runCatching { context.resources.getFont(R.font.google_sans) }.getOrNull() ?: return
        bold = Typeface.create(normal, Typeface.BOLD)
    }
}
