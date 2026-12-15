package lk.lifetrack.app

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.os.SystemClock
import android.view.View
import kotlin.math.max
import kotlin.math.min

/**
 * Heart-beat (ECG) line that follows walking pace.
 * Standing / slow: green, slow beat. Brisk walk: orange, faster. Running: red, fastest.
 * When walking stops it eases back to green and a slow beat over a few seconds.
 */
class EcgView(context: Context) : View(context) {

    private val d = resources.displayMetrics.density
    private val green = Color.parseColor("#7FD6A4")
    private val orange = Color.parseColor("#FFB74D")
    private val red = Color.parseColor("#EF5350")
    private val argb = ArgbEvaluator()

    private val base = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.5f * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val beam = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2.4f * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }

    private val path = Path()
    private val seg = Path()
    private var measure: PathMeasure? = null
    private var length = 0f
    private var builtW = 0
    private var builtH = 0

    // pace
    private val stepTimes = ArrayDeque<Long>()      // time of each recent step
    private var lastTotal = -1
    private var intensity = 0f                       // shown value, eased
    private var phase = 0f
    private var lastFrame = 0L

    /** Call with today's total steps whenever it changes. */
    fun onSteps(total: Int) {
        val now = SystemClock.elapsedRealtime()
        if (lastTotal >= 0 && total > lastTotal) {
            val added = min(total - lastTotal, 50)
            repeat(added) { stepTimes.addLast(now) }
        }
        lastTotal = total
        while (stepTimes.size > 400) stepTimes.removeFirst()
        if (!running) invalidate()
    }

    /** Steps per minute over the last 15 seconds. */
    private fun cadence(now: Long): Float {
        while (stepTimes.isNotEmpty() && now - stepTimes.first() > 15_000) stepTimes.removeFirst()
        return stepTimes.size * 4f
    }

    /** 0 = still or slow (< 60 steps/min), 0.6 = brisk walk (~110), 1 = running (>= 140). */
    private fun targetFor(spm: Float): Float = when {
        spm < 60f -> 0f
        spm < 110f -> (spm - 60f) / 50f * 0.6f
        else -> min(1f, 0.6f + (spm - 110f) / 30f * 0.4f)
    }

    private fun colorFor(x: Float): Int =
        if (x < 0.5f) argb.evaluate(x / 0.5f, green, orange) as Int
        else argb.evaluate((x - 0.5f) / 0.5f, orange, red) as Int

    private val running: Boolean
        get() = isAttachedToWindow && windowVisibility == VISIBLE && ValueAnimator.areAnimatorsEnabled()

    private fun build(w: Int, h: Int) {
        path.reset()
        val mid = h * 0.55f
        val amp = h * 0.42f
        // two beats across the width
        val beatW = w / 2f
        path.moveTo(0f, mid)
        for (b in 0 until 2) {
            val x0 = b * beatW
            fun p(fx: Float, fy: Float) = path.lineTo(x0 + beatW * fx, mid - amp * fy)
            p(0.18f, 0f); p(0.24f, 0.18f); p(0.30f, 0f); p(0.36f, 0f)
            p(0.41f, 1f); p(0.47f, -0.75f); p(0.53f, 0f); p(0.60f, 0f)
            p(0.68f, 0.25f); p(0.78f, 0f); p(1f, 0f)
        }
        measure = PathMeasure(path, false)
        length = measure!!.length
        builtW = w; builtH = h
    }

    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0) return
        if (width != builtW || height != builtH) build(width, height)
        val now = SystemClock.elapsedRealtime()
        val dt = if (lastFrame == 0L) 0f else min((now - lastFrame) / 1000f, 0.1f)
        lastFrame = now

        // ease toward the target: fast to rise, slow (a few seconds) to calm down
        val target = targetFor(cadence(now))
        val rate = if (target > intensity) 1.6f else 0.45f
        intensity += (target - intensity) * min(1f, rate * dt)
        if (!running) intensity = target

        val col = colorFor(intensity)
        val cycle = 2.6f - 1.8f * intensity          // seconds for the beam to cross: 2.6 s -> 0.8 s
        phase = (phase + dt / cycle) % 1f

        // taller spikes when moving fast
        val scaleY = 1f + 0.25f * intensity
        canvas.save()
        canvas.scale(1f, scaleY, 0f, height * 0.55f)

        base.color = col; base.alpha = 40
        canvas.drawPath(path, base)

        val m = measure ?: return
        val segLen = length * 0.22f
        val end = phase * (length + segLen)
        val start = max(0f, end - segLen)
        seg.reset()
        if (m.getSegment(start, min(end, length), seg, true)) {
            glowPaint.color = col; glowPaint.alpha = 60; glowPaint.strokeWidth = (6f + 4f * intensity) * d
            canvas.drawPath(seg, glowPaint)
            beam.color = col
            canvas.drawPath(seg, beam)
        }
        canvas.restore()

        if (running) postInvalidateOnAnimation()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastFrame = 0L
        invalidate()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        lastFrame = 0L
        if (visibility == VISIBLE) invalidate()
    }
}
