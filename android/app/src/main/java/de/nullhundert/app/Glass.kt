package de.nullhundert.app

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer

/** Leisten aus Milchglas: Die Seite wird in page aufgenommen und unter den Leisten unscharf noch einmal gezeichnet. Vor Android 12 sind sie deckend. */
class Glass(val page: GraphicsLayer, val top: GraphicsLayer, val bottom: GraphicsLayer)

private val CAN_BLUR = Build.VERSION.SDK_INT >= 31

@Composable
fun rememberGlass() = Glass(rememberGraphicsLayer(), rememberGraphicsLayer(), rememberGraphicsLayer())

/** Für die Fläche mit den Seiten. Sie beginnt wie die Leiste ganz oben am Bildschirm und darf nur einmal vorkommen, auch beim Wechsel der Seiten. */
fun Modifier.glassUnder(glass: Glass, ground: Color) = if (!CAN_BLUR) this else drawWithContent {
    glass.page.record {
        drawRect(ground)
        this@drawWithContent.drawContent()
    }
    drawLayer(glass.page)
}

/** Anteil der Leistenfarbe unten und oben, der Rest scheint durch. Oben gedeckt heißt: nur minimal. */
private const val COVER = 0.78f
private const val COVER_TOP = 0.93f

/** Deckt so, dass die Leiste über dem leeren Hintergrund genau die Farbe bar hat. */
private fun cover(bar: Color, ground: Color, share: Float): Color {
    fun part(want: Float, below: Float) = ((want - below * (1 - share)) / share).coerceIn(0f, 1f)
    return Color(part(bar.red, ground.red), part(bar.green, ground.green), part(bar.blue, ground.blue), share)
}

/** Für die transparente Leiste oben: Der Inhalt bleibt dahinter sichtbar, der Titel lesbar. Nach unten läuft die Farbe aus. */
fun Modifier.clearOver(bar: Color) = drawBehind { drawRect(Brush.verticalGradient(0f to bar.copy(alpha = 0.88f), 0.7f to bar.copy(alpha = 0.72f), 1f to bar.copy(alpha = 0f))) }

/** Für die Leisten: oben am Bildschirm, mit bottom = true unten. */
fun Modifier.glassOver(glass: Glass, bar: Color, ground: Color, bottom: Boolean = false) = if (!CAN_BLUR) background(bar) else clipToBounds().drawBehind {
    val radius = 22 * density
    val layer = if (bottom) glass.bottom else glass.top // Jede Leiste braucht eine eigene Ebene
    layer.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
    layer.record { translate(top = if (bottom) size.height - glass.page.size.height else 0f) { drawLayer(glass.page) } }
    drawLayer(layer)
    drawRect(cover(bar, ground, if (bottom) COVER else COVER_TOP))
}
