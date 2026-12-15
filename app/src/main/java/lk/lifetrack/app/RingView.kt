package lk.lifetrack.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.min

/** The big progress ring with today's step count in the middle. */
class RingView(context: Context) : View(context) {

    private var shown = 0f
    private var steps = -1
    private var goal = 7500
    private var anim: ValueAnimator? = null
    private val d = resources.displayMetrics.density
    private val rect = RectF()

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.parseColor("#22303A"); strokeCap = Paint.Cap.ROUND
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#ECEFF1"); textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#90A4AE"); textAlign = Paint.Align.CENTER
    }

    fun setData(newSteps: Int, newGoal: Int) {
        goal = newGoal.coerceAtLeast(1)
        if (newSteps == steps) { invalidate(); return }
        steps = newSteps
        anim?.cancel()
        anim = ValueAnimator.ofFloat(shown, newSteps.toFloat()).apply {
            duration = 600
            addUpdateListener { shown = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = min(w, (290 * d).toInt())
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val size = min(width, height).toFloat()
        val stroke = size * 0.075f
        val r = size / 2f - stroke
        val cx = width / 2f
        val cy = height / 2f
        rect.set(cx - r, cy - r, cx + r, cy + r)

        track.strokeWidth = stroke
        arc.strokeWidth = stroke
        canvas.drawOval(rect, track)

        val frac = shown / goal
        arc.color = if (frac >= 1f) Color.parseColor("#66BB6A") else Color.parseColor("#4FC3F7")
        val sweep = 360f * frac.coerceAtMost(1f)
        if (sweep > 0.5f) canvas.drawArc(rect, -90f, sweep, false, arc)

        small.textSize = size * 0.06f
        canvas.drawText(L.t("අද", "TODAY"), cx, cy - size * 0.15f, small)

        big.textSize = size * 0.19f
        canvas.drawText(StepStore.fmt(shown.toInt()), cx, cy + size * 0.06f, big)

        small.textSize = size * 0.055f
        canvas.drawText(L.t("ඉලක්කය ${StepStore.fmt(goal)}", "of ${StepStore.fmt(goal)} steps"), cx, cy + size * 0.16f, small)
        val pct = (frac * 100).toInt()
        small.color = arc.color
        canvas.drawText("$pct%", cx, cy + size * 0.25f, small)
        small.color = Color.parseColor("#90A4AE")
    }
}
