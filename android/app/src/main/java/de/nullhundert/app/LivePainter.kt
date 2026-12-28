package de.nullhundert.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/** Zeichnet Tempo und G-Kreis. Oben ist Gas, unten Bremse, der äußere Ring steht für 1,2 g. */
object LivePainter {

    private const val RANGE = 1.2f
    private val bold = Typeface.create("sans-serif", Typeface.BOLD)

    private fun fill(c: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c }

    private fun text(c: Int, size: Float, face: Typeface? = null) = fill(c).apply {
        textSize = size
        if (face != null) typeface = face
    }

    fun g(value: Double): String = String.format(Language.locale, "%.2f", abs(value))

    /** Handy: Tempo links, Kreis rechts. Während des Laufs steht das Tempo in der Hauptkarte, hier dann die G-Kraft. */
    fun phone(
        canvas: Canvas, live: Live, width: Float, height: Float, unit: Float, hint: String, colors: Palette, running: Boolean
    ) {
        val radius = min(height / 2 - 8 * unit, width * 0.24f)
        val cx = width - radius - 4 * unit
        circle(canvas, live, cx, height / 2, radius, unit, colors)

        val speed = text(colors.ink, 72 * unit, bold)
        val value = when {
            !running -> Units.shown(live.kmh).toString()
            live.aligned -> g(hypot(live.forward, live.right))
            else -> "–"
        }
        val room = cx - radius - 16 * unit
        val needed = speed.measureText("2,88")
        if (needed > room) speed.textSize *= room / needed
        val base = height / 2 + 14 * unit
        canvas.drawText(value, 0f, base, speed)
        canvas.drawText(if (running) "g" else Units.name, 2 * unit, base + 24 * unit, text(colors.soft, 16 * unit))
        if (running) return
        val line = if (live.aligned) "${g(hypot(live.forward, live.right))} g" else hint
        canvas.drawText(line, 2 * unit, base + 48 * unit, text(colors.ink, 16 * unit))
    }

    /** Auto: quadratisches Bild, Tempo oben, Kreis unten. */
    fun car(live: Live, size: Int): Bitmap {
        val s = size.toFloat()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Palette.CAR.ground)
        val speed = text(Palette.CAR.ink, s * 0.34f, bold)
        val value = Units.shown(live.kmh).toString()
        canvas.drawText(value, s * 0.07f, s * 0.34f, speed)
        canvas.drawText(Units.name, s * 0.1f + speed.measureText(value), s * 0.34f, text(Palette.CAR.soft, s * 0.09f))
        circle(canvas, live, s * 0.7f, s * 0.68f, s * 0.24f, s / 320, Palette.CAR)
        if (live.aligned) {
            canvas.drawText(g(hypot(live.forward, live.right)), s * 0.07f, s * 0.72f, text(Palette.CAR.accent, s * 0.17f, bold))
            canvas.drawText("g", s * 0.08f, s * 0.84f, text(Palette.CAR.soft, s * 0.09f))
        }
        return bitmap
    }

    private fun circle(canvas: Canvas, live: Live, cx: Float, cy: Float, radius: Float, unit: Float, colors: Palette) {
        val ring = fill(colors.line).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * unit
        }
        canvas.drawCircle(cx, cy, radius, ring)
        canvas.drawCircle(cx, cy, radius * 0.5f / RANGE, ring)
        canvas.drawCircle(cx, cy, radius * 1f / RANGE, ring)
        canvas.drawLine(cx - radius, cy, cx + radius, cy, ring)
        canvas.drawLine(cx, cy - radius, cx, cy + radius, ring)
        if (!live.aligned) return
        val total = hypot(live.forward, live.right).toFloat()
        val scale = radius / RANGE * if (total > RANGE) RANGE / total else 1f
        val x = cx + live.right.toFloat() * scale
        val y = cy - live.forward.toFloat() * scale
        val trail = fill(colors.accent).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 4 * unit
        }
        canvas.drawLine(cx, cy, x, y, trail)
        canvas.drawCircle(x, y, 9 * unit, fill(colors.accent))
    }
}
