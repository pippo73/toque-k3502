package app.toque.ui

import android.animation.ArgbEvaluator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View

/**
 * Heating intensity as a row of flames growing left to right (K3502).
 * Tap or drag to pick a level; flames up to the level are lit, the rest stay dim.
 */
class FlameSlider(c: Context, private val levels: Int = 10, private val onPick: (Int) -> Unit) : View(c) {
    var value: Int = 0
        set(v) { if (field != v) { field = v; invalidate() } }
    /** Without heating there is no intensity: flames greyed, touches ignored. */
    var active: Boolean = true
        set(v) { if (field != v) { field = v; invalidate() } }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val core = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    private val mix = ArgbEvaluator()

    private fun colorAt(i: Int): Int =
        mix.evaluate(i / (levels - 1f), Ui.WARN, Ui.DANGER) as Int

    override fun onDraw(canvas: Canvas) {
        val slot = width / levels.toFloat()
        val bottom = height - Ui.uf(4f)
        val maxH = height - Ui.uf(10f)
        for (i in 0 until levels) {
            val h = maxH * (0.42f + 0.58f * i / (levels - 1f))
            val fw = slot * 0.62f
            val cx = slot * (i + 0.5f)
            val lit = active && i < value
            // Unlit flames stay as faint embers of their own colour; greyed out without heating.
            fill.color = when { lit -> colorAt(i); active -> (colorAt(i) and 0x00FFFFFF) or 0x40000000; else -> Ui.STROKE }
            flame(cx, bottom, fw, h)
            canvas.drawPath(path, fill)
            if (lit) {
                core.color = 0xCCFFE9A8.toInt()
                flame(cx, bottom, fw * 0.45f, h * 0.5f)
                canvas.drawPath(path, core)
            }
        }
    }

    /** A teardrop flame standing on [bottom], tip slightly bent. */
    private fun flame(cx: Float, bottom: Float, w: Float, h: Float) {
        val top = bottom - h
        path.reset()
        path.moveTo(cx, bottom)
        path.cubicTo(cx - w * 0.62f, bottom, cx - w * 0.55f, bottom - h * 0.5f, cx + w * 0.06f, top)
        path.cubicTo(cx + w * 0.58f, bottom - h * 0.45f, cx + w * 0.6f, bottom, cx, bottom)
        path.close()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val v = ((e.x / width) * levels).toInt().coerceIn(0, levels - 1) + 1
                onPick(v)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> return true
        }
        return super.onTouchEvent(e)
    }
}
