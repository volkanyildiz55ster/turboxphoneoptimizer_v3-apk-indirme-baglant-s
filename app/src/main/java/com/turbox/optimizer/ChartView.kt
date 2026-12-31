package com.turbox.optimizer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Tek serili zaman grafiği. Dokunulan andaki değeri gösterir; uzun boşluklarda çizgiyi böler. */
@SuppressLint("ViewConstructor")
class ChartView(
    context: Context, private val points: List<Sample>, private val from: Long, private val to: Long,
    private val min: Float, private val max: Float, private val color: Int, private val warnAt: Float?,
    private val value: (Sample) -> Float, private val label: (Float) -> String
) : View(context) {
    private val d = resources.displayMetrics.density
    private val locale: Locale = resources.configuration.locales[0]
    private val week = to - from > 2 * History.DAY
    private val gap = if (week) 6 * 3_600_000L else 2 * 3_600_000L
    private var picked: Sample? = null
    private val path = Path()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11 * d }

    private val left = 42 * d
    private val top = 22 * d
    private fun x(t: Long) = left + (width - left - 8 * d) * (t - from) / (to - from).toFloat()
    private fun y(v: Float) = top + (height - top - 22 * d) * (1 - (v.coerceIn(min, max) - min) / (max - min))

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (150 * d).toInt())

    override fun onDraw(c: Canvas) {
        for (i in 0..2) {
            val v = min + (max - min) * i / 2
            line.color = Ui.LINE; line.strokeWidth = d; c.drawLine(left, y(v), width - 8 * d, y(v), line)
            ink.color = Ui.MUTED; ink.textAlign = Paint.Align.RIGHT; c.drawText(label(v), left - 6 * d, y(v) + 4 * d, ink)
        }
        if (warnAt != null) { line.color = Ui.CORAL; line.strokeWidth = 1.5f * d; c.drawLine(left, y(warnAt), width - 8 * d, y(warnAt), line) }
        val f = SimpleDateFormat(if (week) "d MMM" else "HH:mm", locale)
        ink.color = Ui.MUTED
        for (i in 0..2) {
            ink.textAlign = when (i) { 0 -> Paint.Align.LEFT; 1 -> Paint.Align.CENTER; else -> Paint.Align.RIGHT }
            val t = from + (to - from) * i / 2; c.drawText(f.format(Date(t)), x(t), height - 5 * d, ink)
        }
        path.rewind(); var last: Sample? = null
        for (p in points) {
            val px = x(p.time); val py = y(value(p))
            if (last == null || p.time - last.time > gap) { path.moveTo(px, py); path.lineTo(px + .1f, py) } else path.lineTo(px, py)
            last = p
        }
        line.color = color; line.strokeWidth = 2.5f * d; c.drawPath(path, line)
        picked?.let { p ->
            line.color = Ui.TICK; line.strokeWidth = d; c.drawLine(x(p.time), top, x(p.time), height - 22 * d, line)
            ink.color = color; c.drawCircle(x(p.time), y(value(p)), 5 * d, ink)
            val s = SimpleDateFormat(if (week) "d MMM HH:mm" else "HH:mm", locale).format(Date(p.time)) + "  " + label(value(p))
            val half = ink.measureText(s) / 2
            ink.color = Ui.TEXT; ink.textAlign = Paint.Align.CENTER
            c.drawText(s, x(p.time).coerceIn(left + half, width - half - 8 * d), 12 * d, ink)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_DOWN || e.action == MotionEvent.ACTION_MOVE) {
            parent.requestDisallowInterceptTouchEvent(true)
            picked = points.minByOrNull { abs(x(it.time) - e.x) }; invalidate(); return true
        }
        return super.onTouchEvent(e)
    }
}
