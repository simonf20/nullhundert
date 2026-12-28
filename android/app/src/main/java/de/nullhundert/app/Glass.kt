package de.nullhundert.app

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer

/** Titelleiste aus Milchglas: Die Seite wird in page aufgenommen und unter der Leiste unscharf noch einmal gezeichnet. Vor Android 12 ist die Leiste deckend. */
class Glass(val page: GraphicsLayer, val blurred: GraphicsLayer)

private val CAN_BLUR = Build.VERSION.SDK_INT >= 31

@Composable
fun rememberGlass() = Glass(rememberGraphicsLayer(), rememberGraphicsLayer())

/** Für die Fläche mit den Seiten. Sie beginnt wie die Leiste ganz oben am Bildschirm und darf nur einmal vorkommen, auch beim Wechsel der Seiten. */
fun Modifier.glassUnder(glass: Glass, ground: Color) = if (!CAN_BLUR) this else drawWithContent {
    glass.page.record {
        drawRect(ground)
        this@drawWithContent.drawContent()
    }
    drawLayer(glass.page)
}

/** Für die Leiste */
fun Modifier.glassOver(glass: Glass, ground: Color) = if (!CAN_BLUR) background(ground) else clipToBounds().drawBehind {
    val radius = 22 * density
    glass.blurred.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
    glass.blurred.record { drawLayer(glass.page) }
    drawLayer(glass.blurred)
    drawRect(ground.copy(alpha = 0.72f))
}
