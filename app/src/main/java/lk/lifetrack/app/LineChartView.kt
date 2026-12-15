package lk.lifetrack.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import java.util.Locale

/** Simple line chart (used for weight). */
class LineChartView(context: Context) : View(context) {

    private var values = doubleArrayOf()
    private var labels = arrayOf<String>()
    private val d = resources.displayMetrics.density

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4FC3F7"); style = Paint.Style.STROKE; strokeWidth = 2.5f * d
        strokeJoin = Paint.Join.ROUND
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#4FC3F7") }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#90A4AE"); textSize = 10 * d; textAlign = Paint.Align.CENTER
    }
    private val path = Path()

    fun set(v: DoubleArray, l: Array<String>) { values = v; labels = l; invalidate() }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (150 * d).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        if (values.isEmpty()) return
        val top = 20 * d; val bottom = height - 20 * d
        val left = 20 * d; val right = width - 20 * d
        var mn = values.minOrNull()!!; var mx = values.maxOrNull()!!
        if (mx - mn < 2) { mn -= 1; mx += 1 }
        fun x(i: Int) = if (values.size == 1) (left + right) / 2 else left + (right - left) * i / (values.size - 1)
        fun y(v: Double) = (bottom - (bottom - top) * ((v - mn) / (mx - mn))).toFloat()

        path.reset()
        values.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
        canvas.drawPath(path, line)
        val step = maxOf(1, values.size / 6)
        values.forEachIndexed { i, v ->
            canvas.drawCircle(x(i), y(v), 3.5f * d, dot)
            if (i % step == 0 || i == values.size - 1) {
                canvas.drawText(String.format(Locale.US, "%.1f", v), x(i), y(v) - 7 * d, text)
                canvas.drawText(labels.getOrElse(i) { "" }, x(i), height - 4 * d, text)
            }
        }
    }
}
