package de.nullhundert.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import kotlin.math.max

/** Farben einer Zeichnung: am Handy hell oder dunkel, im Auto immer dunkel mit Orange. */
class Palette(val ground: Int, val line: Int, val ink: Int, val soft: Int, val ghost: Int, val accent: Int) {
    companion object {
        val CAR = Palette(
            Color.rgb(28, 28, 30), Color.rgb(58, 58, 63), Color.WHITE,
            Color.rgb(165, 165, 173), Color.rgb(119, 119, 127), Color.rgb(255, 159, 10)
        )

        fun phone(context: Context) = Palette(
            context.getColor(R.color.card), context.getColor(R.color.line), context.getColor(R.color.ink),
            context.getColor(R.color.ink_soft), context.getColor(R.color.ghost), context.getColor(R.color.accent)
        )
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
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.ground }
    private val ring = Paint(line).apply { strokeWidth = 3.5f * unit }

    fun draw(canvas: Canvas, curve: List<Float>, left: Float, top: Float, right: Float, bottom: Float, dots: List<Float>,
        reference: List<Float> = emptyList(), shift: Float = 0f) {
        val maxSpeed = max(110f, (curve.maxOrNull() ?: 0f) * 1.08f)
        fun y(speed: Float) = bottom - (bottom - top) * speed / maxSpeed

        val marks = if (maxSpeed > 160) listOf(0f, 100f, 200f, 300f) else listOf(0f, 50f, 100f, 150f)
        val labelWidth = 34 * unit
        for (mark in marks) {
            if (mark > maxSpeed) continue
            canvas.drawLine(left + labelWidth, y(mark), right, y(mark), grid)
            canvas.drawText(mark.toInt().toString(), left, y(mark) + 4.5f * unit, text)
        }
        if (curve.size < 2) return

        val x0 = left + labelWidth
        fun x(index: Float) = x0 + (right - x0 - 6 * unit) * index / (curve.size - 1)
        // Vergleichslauf dahinter, am Beginn des Hauptwerts ausgerichtet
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
        fun cover(run: SavedRun, size: Int): Bitmap {
            val s = size.toFloat()
            val (bitmap, canvas) = blank(size)
            val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = CAR.soft
                textSize = s * 0.1f
            }
            canvas.drawText("${run.headline.label} km/h", s * 0.08f, s * 0.16f, label)
            val number = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = CAR.ink
                textSize = s * 0.32f
                typeface = Typeface.create("sans-serif", Typeface.BOLD)
            }
            val width = number.measureText(run.headlineValue)
            if (width > s * 0.72f) number.textSize *= s * 0.72f / width
            canvas.drawText(run.headlineValue, s * 0.075f, s * 0.46f, number)
            val end = s * 0.075f + number.measureText(run.headlineValue)
            canvas.drawText(run.headlineUnit, end + s * 0.03f, s * 0.46f, label)
            CurvePainter(s / 320, CAR).draw(canvas, run.result.curve, s * 0.08f, s * 0.54f, s * 0.94f, s * 0.92f, dots(run))
            return bitmap
        }

        /** Stellen in der Kurve, an denen der Hauptwert beginnt und endet. */
        fun dots(run: SavedRun): List<Float> = run.headlineMarks()

        /** Bild für den Zustand: orange Kurve, wenn es losgehen kann, sonst grau. Gestrichelt das Ziel. */
        fun status(active: Boolean, size: Int): Bitmap {
            val s = size.toFloat()
            val (bitmap, canvas) = blank(size)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = s * 0.025f
                pathEffect = DashPathEffect(floatArrayOf(s * 0.001f, s * 0.06f), 0f)
                color = CAR.ghost
            }
            canvas.drawLine(s * 0.18f, s * 0.38f, s * 0.82f, s * 0.38f, paint)
            paint.pathEffect = null
            paint.strokeWidth = s * 0.08f
            paint.color = if (active) CAR.accent else CAR.ghost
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
