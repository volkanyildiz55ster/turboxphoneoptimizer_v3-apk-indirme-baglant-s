package com.turbox.optimizer

import android.animation.AnimatorSet
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Otomobil göstergesi: ibre önce sona kadar gider, sonra gerçek puana oturur. */
class GaugeView(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private var sp = d // yazılar gösterge boyutuyla ölçeklenir, böylece taşmaz
    private val start = 150f
    private val sweep = 240f
    private var needle = 0f
    private var score = 0
    private var burst = 0f
    private var animator: AnimatorSet? = null
    private val box = RectF()
    private val needlePath = Path()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val digits = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = Ui.TEXT; typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD) }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = Ui.MUTED }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES }

    private fun word() = context.getString(when { score < 40 -> R.string.state_low; score < 65 -> R.string.state_mid; else -> R.string.state_good })

    fun run(target: Int) {
        score = target
        contentDescription = context.getString(R.string.gauge_desc, target, word())
        animator?.cancel()
        val up = ValueAnimator.ofFloat(needle, 100f).apply { duration = 650; interpolator = AccelerateDecelerateInterpolator() }
        val settle = ValueAnimator.ofFloat(100f, target.toFloat()).apply { duration = 900; interpolator = OvershootInterpolator(1.1f) }
        for (a in listOf(up, settle)) a.addUpdateListener { needle = (it.animatedValue as Float).coerceIn(0f, 100f); invalidate() }
        val sparks = ValueAnimator.ofFloat(0f, 1f).apply { duration = 700; startDelay = 350; addUpdateListener { burst = it.animatedValue as Float; invalidate() } }
        burst = 0f
        animator = AnimatorSet().apply {
            play(up).before(settle)
            if (Ui.effects) play(sparks).after(up)
            start()
        }
    }

    override fun onDetachedFromWindow() { animator?.cancel(); super.onDetachedFromWindow() }

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        val size = min(width.toFloat(), 340 * d)
        setMeasuredDimension(width, (size * .88f).roundToInt())
    }

    override fun onDraw(c: Canvas) {
        val size = min(width.toFloat(), 340 * d)
        sp = size / 340f
        val cx = width / 2f; val cy = size * .5f
        val r = size / 2f - 14 * d
        box.set(cx - r, cy - r, cx + r, cy + r)
        val tint = Ui.scoreColor(needle)

        line.strokeWidth = 12 * d
        line.color = Ui.LINE
        c.drawArc(box, start, sweep, false, line)
        if (needle > 0f) {
            line.color = tint; line.alpha = 45; line.strokeWidth = 24 * d
            c.drawArc(box, start, sweep * needle / 100f, false, line)
            line.alpha = 255; line.strokeWidth = 12 * d
            c.drawArc(box, start, sweep * needle / 100f, false, line)
        }

        label.textSize = 11 * sp
        for (i in 0..50) {
            val a = Math.toRadians((start + sweep * i / 50f).toDouble())
            val co = cos(a).toFloat(); val si = sin(a).toFloat()
            val major = i % 10 == 0
            val outer = r - 15 * d; val inner = outer - (if (major) 12 else 6) * d
            line.strokeWidth = (if (major) 2.4f else 1.2f) * d
            line.color = if (i * 2 <= needle) tint else Ui.TICK
            c.drawLine(cx + co * outer, cy + si * outer, cx + co * inner, cy + si * inner, line)
            if (major) c.drawText("${i * 2}", cx + co * (inner - 14 * d), cy + si * (inner - 14 * d) + label.textSize * .36f, label)
        }

        // İbre puana oturunca ucundan kıvılcım saçılır
        if (burst > 0f && burst < 1f) {
            val a = Math.toRadians((start + sweep * needle / 100f).toDouble())
            val sx = cx + cos(a).toFloat() * r; val sy = cy + sin(a).toFloat() * r
            line.color = tint; line.alpha = (255 * (1 - burst)).toInt()
            for (i in 0 until 14) {
                val b = Math.PI * 2 * i / 14
                val far = (if (i % 2 == 0) 46 else 30) * d * burst; val near = far * .6f
                line.strokeWidth = 3 * d * (1 - burst)
                c.drawLine(sx + cos(b).toFloat() * near, sy + sin(b).toFloat() * near, sx + cos(b).toFloat() * far, sy + sin(b).toFloat() * far, line)
            }
        }

        c.save(); c.rotate(start + sweep * needle / 100f, cx, cy)
        needlePath.rewind()
        needlePath.moveTo(cx - 16 * d, cy - 4 * d); needlePath.lineTo(cx + r - 52 * d, cy - 1 * d)
        needlePath.lineTo(cx + r - 52 * d, cy + 1 * d); needlePath.lineTo(cx - 16 * d, cy + 4 * d); needlePath.close()
        fill.color = Ui.TEXT; c.drawPath(needlePath, fill); c.restore()
        fill.color = Ui.ACCENT; c.drawCircle(cx, cy, 11 * d, fill)
        fill.color = Ui.NIGHT; c.drawCircle(cx, cy, 4 * d, fill)

        digits.textSize = 54 * sp
        c.drawText("${needle.roundToInt()}", cx, cy + r * .60f, digits)
        label.textSize = 14 * sp
        c.drawText(word(), cx, cy + r * .60f + 22 * sp, label)
    }
}
