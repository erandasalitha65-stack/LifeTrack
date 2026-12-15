package lk.lifetrack.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import java.util.Locale

/** Bar chart of the last 7 days, with a dashed goal line. */
class BarChartView(context: Context) : View(context) {

    var values = IntArray(7)
    var labels = Array(7) { "" }
    var goal = 7500
    var labelFmt: ((Int) -> String)? = null

    private val d = resources.displayMetrics.density
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#90A4AE"); textAlign = Paint.Align.CENTER; textSize = 11 * d
    }
    private val goalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#66BB6A"); style = Paint.Style.STROKE; strokeWidth = 1.5f * d
        pathEffect = DashPathEffect(floatArrayOf(6 * d, 5 * d), 0f)
    }
    private val path = Path()

    fun set(v: IntArray, l: Array<String>, g: Int) {
        values = v; labels = l; goal = g.coerceAtLeast(1); invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (180 * d).toInt())
    }

    private fun short(v: Int): String =
        if (v >= 1000) String.format(Locale.US, "%.1fk", v / 1000f) else v.toString()

    override fun onDraw(canvas: Canvas) {
        val top = 22 * d
        val bottom = height - 22 * d
        val maxV = maxOf(values.maxOrNull() ?: 0, goal) * 1.1f
        val slot = width / values.size.toFloat()
        val bw = slot * 0.5f

        for (i in values.indices) {
            val v = values[i]
            val cx = slot * i + slot / 2f
            val h = (bottom - top) * (v / maxV)
            bar.color = when {
                v >= goal -> Color.parseColor("#66BB6A")
                i == values.size - 1 -> Color.parseColor("#4FC3F7")
                else -> Color.parseColor("#37505E")
            }
            if (v > 0) {
                canvas.drawRoundRect(cx - bw / 2, bottom - h, cx + bw / 2, bottom, 5 * d, 5 * d, bar)
                text.color = Color.parseColor("#CFD8DC")
                canvas.drawText(labelFmt?.invoke(v) ?: short(v), cx, bottom - h - 5 * d, text)
            }
            text.color = if (i == values.size - 1) Color.parseColor("#ECEFF1") else Color.parseColor("#90A4AE")
            canvas.drawText(labels[i], cx, height - 5 * d, text)
        }

        val gy = bottom - (bottom - top) * (goal / maxV)
        path.reset(); path.moveTo(0f, gy); path.lineTo(width.toFloat(), gy)
        canvas.drawPath(path, goalPaint)
    }
}
