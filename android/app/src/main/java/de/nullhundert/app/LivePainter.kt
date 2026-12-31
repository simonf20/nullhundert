package de.nullhundert.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Zeichnet Tempo und G-Kreis. Der Punkt zeigt, wohin es einen drückt: beim Gasgeben nach hinten (unten), beim Bremsen nach vorn,
 * in der Rechtskurve nach links. Der äußere Ring steht für 1,2 g. Die Fläche ist die Karte der Höchstwerte in jeder Richtung.
 */
object LivePainter {

    private const val RANGE = 1.2f
    private val bold get() = Faces.bold

    private fun fill(c: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c }

    private fun text(c: Int, size: Float, face: Typeface = Faces.normal) = fill(c).apply {
        textSize = size
        typeface = face
    }

    fun g(value: Double): String = String.format(Language.locale, "%.2f", abs(value))

    /** Auto: quadratisches Bild, Tempo oben, Kreis unten. way ist der Weg im Lauf in m, wenn das Ziel eine Strecke ist. Er steht dann statt des Tempos da. */
    fun car(live: Live, size: Int, colors: Palette = Palette.CAR, way: Double? = null, lights: List<Lamp> = emptyList()): Bitmap {
        val s = size.toFloat()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        colors.fill(canvas, s)
        val speed = text(colors.ink, s * 0.34f, bold)
        val value = if (way != null) "${way.roundToInt()}" else Units.shown(live.kmh).toString()
        canvas.drawText(value, s * 0.07f, s * 0.34f, speed)
        canvas.drawText(if (way != null) "m" else Units.name, s * 0.1f + speed.measureText(value), s * 0.34f, text(colors.soft, s * 0.09f))
        circle(canvas, live, s * 0.7f, s * (if (lights.isEmpty()) 0.68f else 0.63f), s * (if (lights.isEmpty()) 0.24f else 0.22f), s / 320, colors)
        if (live.aligned) {
            canvas.drawText(g(hypot(live.forward, live.right)), s * 0.07f, s * (if (lights.isEmpty()) 0.72f else 0.66f), text(colors.accent, s * 0.17f, bold))
            canvas.drawText("g", s * 0.08f, s * (if (lights.isEmpty()) 0.84f else 0.77f), text(colors.soft, s * 0.09f))
        }
        // Vor der Fahrt unten, ob GPS, Kalibrierung und OBD bereit sind. Der dunkle Rand hebt die Punkte auch auf grünem Grund ab.
        var x = s * 0.075f
        val label = text(colors.ink, s * 0.062f)
        for (light in lights) {
            val r = s * 0.02f
            val y = s * 0.93f
            val tone = if (light.state > 1) 0xFFFF9F0A.toInt() else if (light.state > 0) 0xFF1FE066.toInt() else if (light.state < 0) 0xFFFF3B30.toInt() else colors.ghost
            canvas.drawCircle(x + r, y - s * 0.02f, r * 1.45f, fill(0x66000000))
            canvas.drawCircle(x + r, y - s * 0.02f, r, fill(tone))
            canvas.drawText(light.name, x + r * 3.4f, y, label)
            x += r * 3.4f + label.measureText(light.name) + s * 0.055f
        }
        return bitmap
    }

    fun circle(canvas: Canvas, live: Live, cx: Float, cy: Float, radius: Float, unit: Float, colors: Palette, rim: Int? = null) {
        val ring = fill(colors.line).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * unit
        }
        if (rim != null) {
            // In der App mit Farbe: blauer Rand, feine blaue Linien, der Punkt orange wie die Nadel im Logo
            canvas.drawCircle(cx, cy, radius, fill(rim).apply { alpha = 18 })
            ring.color = rim
            ring.alpha = 140
            ring.strokeWidth = 2.5f * unit
        }
        canvas.drawCircle(cx, cy, radius, ring)
        if (rim != null) {
            ring.alpha = 64
            ring.strokeWidth = 1.5f * unit
        }
        canvas.drawCircle(cx, cy, radius * 0.5f / RANGE, ring)
        canvas.drawCircle(cx, cy, radius * 1f / RANGE, ring)
        canvas.drawLine(cx - radius, cy, cx + radius, cy, ring)
        canvas.drawLine(cx, cy - radius, cx, cy + radius, ring)
        // Der Ring ist das Ende der Skala, stärkere Kräfte stehen am Rand
        fun place(p: GPoint): Pair<Float, Float> {
            val scale = radius / max(RANGE.toDouble(), p.force)
            return (cx - p.right * scale).toFloat() to (cy + p.forward * scale).toFloat()
        }
        if (live.map.isNotEmpty()) {
            val tone = rim ?: colors.soft
            val path = GMap.outline(live.map, ::place)
            canvas.drawPath(path, fill(tone).apply { alpha = 56 })
            canvas.drawPath(path, fill(tone).apply {
                style = Paint.Style.STROKE
                strokeJoin = Paint.Join.ROUND
                strokeWidth = 2 * unit
            })
            for (p in live.map) place(p).let { (x, y) -> canvas.drawCircle(x, y, (if (radius > 60 * unit) 3.2f else 2.4f) * unit, fill(tone)) }
        }
        if (!live.aligned) return
        val (x, y) = place(GPoint(live.right, live.forward))
        canvas.drawCircle(x, y, 10.5f * unit, fill(colors.ground))
        canvas.drawCircle(x, y, 8.5f * unit, fill(if (rim == null) colors.accent else 0xFFFF9F0A.toInt()))
    }
}
