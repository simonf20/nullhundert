package de.nullhundert.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import kotlin.math.max

/** Zeichnet den Geschwindigkeitsverlauf, für das Handy und für das Bild im Auto. */
class CurvePainter(private val unit: Float) {

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 4 * unit
        color = CORAL
    }
    private val faint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 2.5f * unit
        color = SOFT
    }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = unit
        color = LINE
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = SOFT
        textSize = 13 * unit
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK }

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
            canvas.drawCircle(x(at), y(curve[i] + (curve[i + 1] - curve[i]) * (at - i)), 5 * unit, dot)
        }
    }

    companion object {
        val GROUND = Color.rgb(17, 26, 58)
        val LINE = Color.rgb(51, 66, 122)
        val INK = Color.rgb(246, 242, 234)
        val SOFT = Color.rgb(174, 185, 220)
        val CORAL = Color.rgb(255, 122, 89)

        /** Großes Bild für den Player im Auto. */
        fun cover(run: SavedRun, size: Int): Bitmap {
            val s = size.toFloat()
            val (bitmap, canvas) = blank(size)
            val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = SOFT
                textSize = s * 0.1f
            }
            canvas.drawText("${run.headline.label} km/h", s * 0.08f, s * 0.16f, label)
            val number = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = INK
                textSize = s * 0.32f
                typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            }
            val width = number.measureText(run.headlineValue)
            if (width > s * 0.72f) number.textSize *= s * 0.72f / width
            canvas.drawText(run.headlineValue, s * 0.075f, s * 0.46f, number)
            val end = s * 0.075f + number.measureText(run.headlineValue)
            canvas.drawText(run.headlineUnit, end + s * 0.03f, s * 0.46f, label)
            CurvePainter(s / 320).draw(canvas, run.result.curve, s * 0.08f, s * 0.54f, s * 0.94f, s * 0.92f, dots(run))
            return bitmap
        }

        /** Stellen in der Kurve, an denen der Hauptwert beginnt und endet. */
        fun dots(run: SavedRun): List<Float> = run.headlineMarks()

        /** Bild für den Zustand: volle Fläche, wenn es losgehen kann. */
        fun status(active: Boolean, size: Int): Bitmap {
            val s = size.toFloat()
            val (bitmap, canvas) = blank(size)
            if (active) canvas.drawColor(CORAL)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = s * 0.07f
                color = if (active) GROUND else SOFT
            }
            canvas.drawLine(s * 0.22f, s * 0.76f, s * 0.78f, s * 0.76f, paint)
            val path = Path()
            path.moveTo(s * 0.22f, s * 0.76f)
            path.cubicTo(s * 0.3f, s * 0.46f, s * 0.46f, s * 0.3f, s * 0.78f, s * 0.26f)
            canvas.drawPath(path, paint)
            return bitmap
        }

        private fun blank(size: Int): Pair<Bitmap, Canvas> {
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(GROUND)
            return bitmap to canvas
        }
    }
}
