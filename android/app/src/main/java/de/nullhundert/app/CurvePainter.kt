package de.nullhundert.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import kotlin.math.max

/** Farben einer Zeichnung: am Handy hell oder dunkel, im Auto immer dunkel mit Orange. */
class Palette(val ground: Int, val line: Int, val ink: Int, val soft: Int, val ghost: Int, val accent: Int, private val shades: IntArray? = null) {
    /** Malt den Hintergrund, mit Verlauf wie bei der Hauptkarte am Handy. */
    fun fill(canvas: Canvas, size: Float) {
        if (shades == null) return canvas.drawColor(ground)
        canvas.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, size, size, shades, null, Shader.TileMode.CLAMP) })
    }

    companion object {
        val CAR = Palette(
            Color.rgb(28, 28, 30), Color.rgb(58, 58, 63), Color.WHITE,
            Color.rgb(165, 165, 173), Color.rgb(119, 119, 127), Color.rgb(255, 159, 10)
        )

        /** Bild im Auto in der Farbe der Hauptkarte am Handy. */
        fun car(state: CardState): Palette {
            val (ground, ink) = when (state) {
                CardState.RUNNING -> Color.rgb(255, 159, 10) to Color.rgb(26, 15, 0)
                CardState.READY -> Color.rgb(27, 122, 53) to Color.WHITE
                CardState.BEST -> Color.rgb(232, 188, 60) to Color.rgb(42, 29, 0)
                CardState.WAIT -> Color.rgb(72, 72, 76) to Color.WHITE
                else -> Color.rgb(0, 96, 223) to Color.WHITE
            }
            // Dieselben Verläufe wie stateLook in Theme.kt
            val shades = when (state) {
                CardState.RUNNING -> longArrayOf(0xFFFFB340, 0xFFFF9500)
                CardState.READY -> longArrayOf(0xFF238842, 0xFF14662B)
                CardState.BEST -> longArrayOf(0xFFE8BC3C, 0xFFFBE79A, 0xFFE8BC3C)
                CardState.WAIT -> longArrayOf(0xFF5C5C62, 0xFF3A3A3E)
                else -> longArrayOf(0xFF1A72EA, 0xFF004FC0)
            }.map { it.toInt() }.toIntArray()
            fun faint(alpha: Int) = Color.argb(alpha, Color.red(ink), Color.green(ink), Color.blue(ink))
            return Palette(ground, faint(70), ink, faint(215), faint(140), if (state == CardState.RUNNING || state == CardState.BEST) ink else Color.rgb(255, 179, 64), shades)
        }
    }
}

/** Zeichnet den Geschwindigkeitsverlauf, für das Handy und für das Bild im Auto. */
class CurvePainter(private val unit: Float, private val colors: Palette) {

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 4 * unit
        color = colors.accent
    }
    private val faint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 2 * unit
        pathEffect = DashPathEffect(floatArrayOf(4 * unit, 5 * unit), 0f)
        color = colors.ghost
    }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = unit
        color = colors.line
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colors.soft
        textSize = 13 * unit
        typeface = Faces.normal
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.ground }
    private val ring = Paint(line).apply { strokeWidth = 3.5f * unit }

    fun draw(canvas: Canvas, curve: List<Float>, left: Float, top: Float, right: Float, bottom: Float, dots: List<Float>,
        reference: List<Float> = emptyList(), shift: Float = 0f) {
        val maxSpeed = max(110f, (curve.maxOrNull() ?: 0f) * 1.08f)
        fun y(speed: Float) = bottom - (bottom - top) * speed / maxSpeed

        // Runde Werte in der gewählten Einheit
        val limit = Units.toUnit(maxSpeed.toDouble())
        val step = if (limit > 160) 100 else if (limit > 100) 50 else 30
        val labelWidth = 34 * unit
        for (mark in 0..limit.toInt() step step) {
            val at = y(Units.fromUnit(mark.toDouble()).toFloat())
            canvas.drawLine(left + labelWidth, at, right, at, grid)
            canvas.drawText(mark.toString(), left, at + 4.5f * unit, text)
        }
        if (curve.size < 2) return

        val x0 = left + labelWidth
        fun x(index: Float) = x0 + (right - x0 - 6 * unit) * index / (curve.size - 1)
        // Vergleichslauf dahinter, am Beginn des Abschnitts ausgerichtet
        val ghost = Path()
        var drawing = false
        for (i in reference.indices) {
            val at = i + shift
            if (at < 0 || at > curve.size - 1 || reference[i] > maxSpeed) continue
            if (drawing) ghost.lineTo(x(at), y(reference[i])) else ghost.moveTo(x(at), y(reference[i]))
            drawing = true
        }
        if (drawing) canvas.drawPath(ghost, faint)

        val path = Path()
        path.moveTo(x(0f), y(curve[0]))
        for (i in 1 until curve.size) path.lineTo(x(i.toFloat()), y(curve[i]))
        val area = Path(path)
        area.lineTo(x(curve.size - 1f), bottom)
        area.lineTo(x(0f), bottom)
        area.close()
        val tint = line.color and 0xFFFFFF
        canvas.drawPath(area, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, top, 0f, bottom, tint or (0x57 shl 24), tint or (0x05 shl 24), Shader.TileMode.CLAMP) })
        canvas.drawPath(path, line)

        for (at in dots) {
            val i = at.toInt().coerceIn(0, curve.size - 2)
            val cy = y(curve[i] + (curve[i + 1] - curve[i]) * (at - i))
            canvas.drawCircle(x(at), cy, 5.5f * unit, dot)
            canvas.drawCircle(x(at), cy, 5.5f * unit, ring)
        }
    }

    companion object {
        private val CAR = Palette.CAR

        /** Großes Bild für den Player im Auto. */
        fun cover(run: SavedRun, size: Int, colors: Palette = CAR): Bitmap {
            val s = size.toFloat()
            val (bitmap, canvas) = blank(size)
            colors.fill(canvas, s)
            val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colors.soft
                textSize = s * 0.1f
                typeface = Faces.normal
            }
            canvas.drawText(run.headline.title, s * 0.08f, s * 0.16f, label)
            val number = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colors.ink
                textSize = s * 0.32f
                typeface = Faces.bold
            }
            val width = number.measureText(run.headlineValue)
            if (width > s * 0.72f) number.textSize *= s * 0.72f / width
            canvas.drawText(run.headlineValue, s * 0.075f, s * 0.46f, number)
            val end = s * 0.075f + number.measureText(run.headlineValue)
            canvas.drawText(run.headlineUnit, end + s * 0.03f, s * 0.46f, label)
            CurvePainter(s / 320, colors).draw(canvas, run.result.curve, s * 0.08f, s * 0.54f, s * 0.94f, s * 0.92f, dots(run))
            return bitmap
        }

        /** Bild beim Wechseln des Ziels im Auto. */
        fun goal(split: Split, name: String, size: Int): Bitmap {
            val s = size.toFloat()
            val colors = Palette.car(CardState.DONE)
            val (bitmap, canvas) = blank(size)
            colors.fill(canvas, s)
            fun paint(size: Float, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                textSize = size
                typeface = Faces.bold
            }
            canvas.drawText(name, s * 0.08f, s * 0.24f, paint(s * 0.11f, colors.soft))
            val number = paint(s * 0.34f, colors.ink)
            val text = if (split.isWay) split.label else "${split.start}-${split.end}"
            val width = number.measureText(text)
            if (width > s * 0.84f) number.textSize *= s * 0.84f / width
            canvas.drawText(text, s * 0.075f, s * 0.58f, number)
            if (!split.isWay) canvas.drawText(split.unitName, s * 0.08f, s * 0.76f, paint(s * 0.11f, colors.soft))
            return bitmap
        }

        /** Stellen in der Kurve, an denen der Abschnitt beginnt und endet. */
        fun dots(run: SavedRun): List<Float> = run.headlineMarks()

        /** Bild für den Zustand wie im Logo: orange Kurve auf Blau, wenn es losgehen kann, sonst alles grau. Gestrichelt das Ziel. */
        fun status(active: Boolean, size: Int): Bitmap {
            val s = size.toFloat()
            val (bitmap, canvas) = blank(size)
            Palette.car(if (active) CardState.OFF else CardState.WAIT).fill(canvas, s)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = s * 0.025f
                pathEffect = DashPathEffect(floatArrayOf(s * 0.001f, s * 0.06f), 0f)
                color = Color.argb(150, 255, 255, 255)
            }
            canvas.drawLine(s * 0.18f, s * 0.38f, s * 0.82f, s * 0.38f, paint)
            paint.pathEffect = null
            paint.strokeWidth = s * 0.08f
            paint.color = if (active) CAR.accent else Color.rgb(165, 165, 173)
            val path = Path()
            path.moveTo(s * 0.18f, s * 0.78f)
            path.cubicTo(s * 0.34f, s * 0.56f, s * 0.5f, s * 0.4f, s * 0.82f, s * 0.24f)
            canvas.drawPath(path, paint)
            return bitmap
        }

        private fun blank(size: Int): Pair<Bitmap, Canvas> {
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(CAR.ground)
            return bitmap to canvas
        }
    }
}
