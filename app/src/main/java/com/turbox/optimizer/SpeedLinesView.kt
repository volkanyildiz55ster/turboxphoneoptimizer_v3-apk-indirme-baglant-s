package com.turbox.optimizer

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** Analiz sırasında göstergeden dışarı akan hız çizgileri. Bitince çizim tamamen durur. */
class SpeedLinesView(context: Context) : View(context) {
    private class Streak(val angle: Double, val offset: Float, val speed: Float, val length: Float, val accent: Boolean)
    private val d = resources.displayMetrics.density
    private val streaks = List(48) { Streak(Random.nextDouble() * Math.PI * 2, Random.nextFloat(), 1f + Random.nextFloat(), .08f + Random.nextFloat() * .14f, it % 3 == 0) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private var t = 0f
    private var animator: ValueAnimator? = null
    var centerY = 0f

    fun run() {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1700; interpolator = LinearInterpolator()
            addUpdateListener { t = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() { animator?.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(c: Canvas) {
        if (t <= 0f || t >= 1f) return
        val cx = width / 2f; val reach = hypot(cx, height * .75f)
        val fade = sin(t * Math.PI).toFloat()
        for (s in streaks) {
            val p = (s.offset + t * s.speed * 1.6f) % 1f
            val from = p * p * reach; val to = from + s.length * reach * (.3f + p)
            val co = cos(s.angle).toFloat(); val si = sin(s.angle).toFloat()
            paint.color = if (s.accent) Ui.GOOD else Ui.ICON
            paint.alpha = (150 * fade * p).toInt()
            paint.strokeWidth = (1f + 1.6f * p) * d
            c.drawLine(cx + co * from, centerY + si * from, cx + co * to, centerY + si * to, paint)
        }
    }
}
