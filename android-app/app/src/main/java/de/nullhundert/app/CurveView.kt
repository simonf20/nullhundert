package de.nullhundert.app

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.View

class CurveView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val painter = CurvePainter(density, Palette.phone(context))
    private var curve: List<Float> = emptyList()
    private var dots: List<Float> = emptyList()
    private var reference: List<Float> = emptyList()
    private var shift = 0f

    fun show(run: SavedRun?) {
        curve = run?.result?.curve.orEmpty()
        dots = run?.let { CurvePainter.dots(it) }.orEmpty()
        val best = run?.best()
        reference = best?.result?.curve.orEmpty()
        shift = if (run != null && best != null) run.startIndex() - best.crossingOf(run.headline) else 0f
        contentDescription = run?.let {
            context.getString(R.string.curve_description, it.result.topSpeed.toInt())
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        painter.draw(canvas, curve, 0f, 8 * density, width.toFloat(), height - 10 * density, dots, reference, shift)
    }
}
