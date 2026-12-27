package de.nullhundert.app

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.View

/** Tempo und G-Kräfte, etwa 20-mal pro Sekunde neu gezeichnet, solange gemessen wird. */
class LiveView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val colors = Palette.phone(context)
    private val hint = context.getString(R.string.live_learning_short)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val live = Runs.live?.current() ?: return
        LivePainter.phone(canvas, live, width.toFloat(), height.toFloat(), density, hint, colors)
        postInvalidateDelayed(50)
    }
}
