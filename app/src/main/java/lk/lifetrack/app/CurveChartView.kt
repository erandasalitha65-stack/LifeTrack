package lk.lifetrack.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.max
import kotlin.math.min

/**
 * Smooth animated line chart: the lines draw themselves from left to right,
 * then the last point and its label appear. Optional dashed goal line and a green "normal range" band.
 */
class CurveChartView(context: Context) : View(context) {

    class Series(val values: List<Float?>, val c1: Int, val c2: Int = c1, val main: Boolean = true)

    private var series: List<Series> = emptyList()
    private var labels: List<String> = emptyList()
    private var goal: Float? = null
    private var bandLow: Float? = null
    private var bandHigh: Float? = null
    private var tip: String? = null
    private var progress = 1f
    private var anim: ValueAnimator? = null
    var heightDp = 180

    private val d = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * d; strokeCap = Paint.Cap.ROUND }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 10f * d; strokeCap = Paint.Cap.ROUND }
    private val grid = Paint().apply { color = Color.argb(13, 255, 255, 255); strokeWidth = 1f * d }
    private val goalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.argb(115, 236, 236, 242); strokeWidth = 1.3f * d
        pathEffect = DashPathEffect(floatArrayOf(5 * d, 6 * d), 0f)
    }
    private val band = Paint().apply { color = Color.argb(20, 127, 214, 164) }
    private val bandLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.argb(150, 127, 214, 164); strokeWidth = 1.3f * d
        pathEffect = DashPathEffect(floatArrayOf(5 * d, 6 * d), 0f)
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.SUB; textSize = 11 * d; textAlign = Paint.Align.CENTER }
    private val tipBg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tipText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2A1712"); textSize = 12 * d; isFakeBoldText = true; textAlign = Paint.Align.CENTER }
    private val seg = Path()

    fun set(
        s: List<Series>, lbl: List<String>, goalLine: Float? = null,
        low: Float? = null, high: Float? = null, tooltip: String? = null, animate: Boolean = true
    ) {
        series = s; labels = lbl; goal = goalLine; bandLow = low; bandHigh = high; tip = tooltip
        anim?.cancel()
        if (animate && ValueAnimator.areAnimatorsEnabled()) {
            progress = 0f
            anim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1400; interpolator = DecelerateInterpolator()
                addUpdateListener { progress = it.animatedValue as Float; invalidate() }
                start()
            }
        } else { progress = 1f; invalidate() }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (heightDp * d).toInt())
    }

    override fun onDetachedFromWindow() { anim?.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val n = labels.size.coerceAtLeast(series.maxOfOrNull { it.values.size } ?: 0)
        if (n == 0) return
        val top = 26 * d; val bottom = height - 22 * d
        val left = 8 * d; val right = width - 8 * d
        val all = series.flatMap { it.values.filterNotNull() } + listOfNotNull(goal, bandLow, bandHigh)
        if (all.isEmpty()) return
        var lo = all.min(); var hi = all.max()
        val pad = max((hi - lo) * 0.15f, 1f); lo -= pad; hi += pad
        fun x(i: Int) = if (n == 1) (left + right) / 2 else left + (right - left) * i / (n - 1)
        fun y(v: Float) = bottom - (bottom - top) * (v - lo) / (hi - lo)

        for (i in 1 until n - 1) canvas.drawLine(x(i), top - 10 * d, x(i), bottom, grid)
        if (bandLow != null || bandHigh != null) {
            val yTop = y(bandHigh ?: hi); val yBot = y(bandLow ?: lo)
            canvas.drawRect(RectF(left, yTop, right, yBot), band)
            bandHigh?.let { canvas.drawLine(left, y(it), right, y(it), bandLine) }
            bandLow?.let { canvas.drawLine(left, y(it), right, y(it), bandLine) }
        }
        goal?.let { canvas.drawLine(left, y(it), right, y(it), goalPaint) }

        var tipX = 0f; var tipY = 0f; var tipColor = Ui.PEACH
        for (s in series) {
            val pts = s.values.mapIndexedNotNull { i, v -> v?.let { floatArrayOf(x(i), y(it)) } }
            if (pts.isEmpty()) continue
            val path = smooth(pts)
            val shader = LinearGradient(left, 0f, right, 0f, s.c1, s.c2, Shader.TileMode.CLAMP)
            line.shader = shader; glow.shader = shader
            line.alpha = if (s.main) 255 else 110
            glow.alpha = if (s.main) 55 else 0
            seg.reset()
            val m = PathMeasure(path, false)
            m.getSegment(0f, m.length * progress, seg, true)
            if (pts.size == 1) seg.addCircle(pts[0][0], pts[0][1], 0.1f, Path.Direction.CW)
            if (s.main) canvas.drawPath(seg, glow)
            canvas.drawPath(seg, line)
            if (progress > 0.85f) {
                val a = ((progress - 0.85f) / 0.15f * 255).toInt().coerceIn(0, 255)
                val last = pts.last()
                if (s.main) {
                    for (p in pts) { dot.color = Ui.BG; dot.alpha = a; canvas.drawCircle(p[0], p[1], 4.5f * d, dot) ; dot.color = s.c2; dot.alpha = a; canvas.drawCircle(p[0], p[1], 2.6f * d, dot) }
                    dot.color = Color.WHITE; dot.alpha = a; canvas.drawCircle(last[0], last[1], 5f * d, dot)
                }
                if (s === series.first { it.main }) { tipX = last[0]; tipY = last[1]; tipColor = s.c2 }
            }
        }
        // label of the last value
        val t = tip
        if (t != null && progress > 0.85f && tipY > 0f) {
            val a = ((progress - 0.85f) / 0.15f * 255).toInt().coerceIn(0, 255)
            val w = tipText.measureText(t) + 18 * d
            val cx = min(max(tipX, left + w / 2), right - w / 2)
            val r = RectF(cx - w / 2, tipY - 34 * d, cx + w / 2, tipY - 12 * d)
            tipBg.color = tipColor; tipBg.alpha = a
            canvas.drawRoundRect(r, 6 * d, 6 * d, tipBg)
            tipText.alpha = a
            canvas.drawText(t, cx, r.bottom - 7 * d, tipText)
        }
        // labels under the chart (at most ~7 shown)
        val every = max(1, (labels.size + 6) / 7)
        labels.forEachIndexed { i, l ->
            if (i % every == 0 || i == labels.size - 1) {
                text.color = if (i == labels.size - 1) Ui.FG else Ui.SUB
                canvas.drawText(l, x(i), height - 5 * d, text)
            }
        }
    }

    private fun smooth(p: List<FloatArray>): Path {
        val path = Path()
        path.moveTo(p[0][0], p[0][1])
        for (i in 0 until p.size - 1) {
            val p0 = if (i > 0) p[i - 1] else p[i]; val p1 = p[i]; val p2 = p[i + 1]; val p3 = if (i + 2 < p.size) p[i + 2] else p2
            path.cubicTo(
                p1[0] + (p2[0] - p0[0]) / 6, p1[1] + (p2[1] - p0[1]) / 6,
                p2[0] - (p3[0] - p1[0]) / 6, p2[1] - (p3[1] - p1[1]) / 6,
                p2[0], p2[1]
            )
        }
        return path
    }
}

/** Shape of a GPS walk (no street map, works without internet). */
class RouteView(context: Context) : View(context) {
    private var pts: List<DoubleArray> = emptyList()
    private val d = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    var sizeDp = 64

    fun set(route: List<DoubleArray>) { pts = route; invalidate() }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val s = (sizeDp * d).toInt(); setMeasuredDimension(s, s)
    }

    override fun onDraw(canvas: Canvas) {
        if (pts.size < 2) return
        val lat0 = pts.minOf { it[0] }; val lat1 = pts.maxOf { it[0] }
        val lng0 = pts.minOf { it[1] }; val lng1 = pts.maxOf { it[1] }
        val k = Math.cos(Math.toRadians((lat0 + lat1) / 2))
        val spanX = max((lng1 - lng0) * k, 1e-6); val spanY = max(lat1 - lat0, 1e-6)
        val pad = 8 * d
        val scale = min((width - 2 * pad) / spanX, (height - 2 * pad) / spanY)
        val ox = (width - spanX * scale) / 2; val oy = (height - spanY * scale) / 2
        fun px(p: DoubleArray) = (ox + (p[1] - lng0) * k * scale).toFloat()
        fun py(p: DoubleArray) = (height - oy - (p[0] - lat0) * scale).toFloat()
        val path = Path()
        pts.forEachIndexed { i, p -> if (i == 0) path.moveTo(px(p), py(p)) else path.lineTo(px(p), py(p)) }
        line.shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), Ui.PURPLE, Ui.PEACH, Shader.TileMode.CLAMP)
        canvas.drawPath(path, line)
        dot.color = Ui.GREEN; canvas.drawCircle(px(pts.first()), py(pts.first()), 4f * d, dot)
        dot.color = Ui.PEACH; canvas.drawCircle(px(pts.last()), py(pts.last()), 4f * d, dot)
    }
}
