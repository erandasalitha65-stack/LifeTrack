package lk.lifetrack.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** The LifeTrack look: colours, cards, buttons, icons and the bottom menu. */
object Ui {
    val BG = Color.parseColor("#1F2330")
    val CARD = Color.parseColor("#272C3A")
    val CARD2 = Color.parseColor("#343A4A")
    val FG = Color.parseColor("#ECECF2")
    val SUB = Color.parseColor("#9096A6")
    val PURPLE = Color.parseColor("#9B4F96")
    val PEACH = Color.parseColor("#F0907A")
    val GREEN = Color.parseColor("#7FD6A4")
    val ORANGE = Color.parseColor("#FFB74D")
    val VIOLET = Color.parseColor("#B79CF2")
    val RED = Color.parseColor("#EF5350")
    val BLUE = Color.parseColor("#5AC8FA")
    val BLUE2 = Color.parseColor("#3D7BF0")

    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

    fun window(a: Activity) {
        a.window.statusBarColor = BG
        a.window.navigationBarColor = BG
    }

    fun text(c: Context, s: String, size: Float, color: Int = FG, bold: Boolean = false) = TextView(c).apply {
        text = s; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    fun round(color: Int, radiusDp: Int, c: Context, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(c, radiusDp).toFloat()
        if (stroke > 0) setStroke(dp(c, stroke), strokeColor)
    }

    fun gradient(c: Context, radiusDp: Int) = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(PURPLE, PEACH)
    ).apply { cornerRadius = dp(c, radiusDp).toFloat() }

    /** Rounded card. */
    fun card(c: Context, padDp: Int = 16) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(c, padDp), dp(c, padDp - 2), dp(c, padDp), dp(c, padDp - 2))
        background = round(CARD, 18, c)
    }

    fun icon(c: Context, res: Int, color: Int, sizeDp: Int = 22) = ImageView(c).apply {
        setImageResource(res)
        setColorFilter(color, PorterDuff.Mode.SRC_IN)
        layoutParams = LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp))
    }

    /** Icon in a rounded square. */
    fun iconBox(c: Context, res: Int, color: Int, boxDp: Int = 44, bg: Int = CARD) = FrameLayout(c).apply {
        background = round(bg, 14, c)
        layoutParams = LinearLayout.LayoutParams(dp(c, boxDp), dp(c, boxDp))
        addView(ImageView(c).apply {
            setImageResource(res); setColorFilter(color, PorterDuff.Mode.SRC_IN)
            layoutParams = FrameLayout.LayoutParams(dp(c, 20), dp(c, 20), Gravity.CENTER)
        })
    }

    fun gradButton(c: Context, s: String, onClick: () -> Unit) = text(c, s, 14f, Color.WHITE, true).apply {
        gravity = Gravity.CENTER
        background = gradient(c, 14)
        minHeight = dp(c, 44)
        setPadding(dp(c, 16), 0, dp(c, 16), 0)
        setOnClickListener { onClick() }
    }

    fun outlineButton(c: Context, s: String, onClick: () -> Unit) = text(c, s, 14f, FG, true).apply {
        gravity = Gravity.CENTER
        background = round(Color.TRANSPARENT, 14, c, 1, CARD2)
        minHeight = dp(c, 44)
        setPadding(dp(c, 16), 0, dp(c, 16), 0)
        setOnClickListener { onClick() }
    }

    /** A page: scrolling content with the floating bottom menu over it. */
    fun page(a: Activity, scroll: android.widget.ScrollView, active: Tab): View {
        scroll.setBackgroundColor(BG)
        scroll.isFillViewport = true
        scroll.isVerticalScrollBarEnabled = false
        scroll.getChildAt(0)?.let { it.setPadding(it.paddingLeft, it.paddingTop, it.paddingRight, dp(a, 110)) }
        return FrameLayout(a).apply {
            setBackgroundColor(BG)
            addView(scroll, FrameLayout.LayoutParams(-1, -1))
            addView(bottomNav(a, active))
        }
    }

    /** Back arrow in a round box, used in page headers. */
    fun back(a: Activity) = iconBox(a, R.drawable.ic_back, FG, 40).apply {
        layoutParams = LinearLayout.LayoutParams(dp(a, 40), dp(a, 40)).apply { marginEnd = dp(a, 14) }
        setOnClickListener { a.finish() }
    }

    // ---------- bottom menu ----------

    enum class Tab { HOME, FOOD, SLEEP, REPORTS, ANALYSIS }

    private fun target(t: Tab): Class<*> = when (t) {
        Tab.HOME -> MainActivity::class.java
        Tab.FOOD -> FoodActivity::class.java
        Tab.SLEEP -> SleepActivity::class.java
        Tab.REPORTS -> ReportsActivity::class.java
        Tab.ANALYSIS -> InsightsActivity::class.java
    }

    /** Floating bottom menu. Put it in a FrameLayout over the page. */
    fun bottomNav(a: Activity, active: Tab): View {
        val bar = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = round(CARD, 22, a)
            elevation = dp(a, 12).toFloat()
            layoutParams = FrameLayout.LayoutParams(-1, dp(a, 64), Gravity.BOTTOM).apply {
                setMargins(dp(a, 18), 0, dp(a, 18), dp(a, 18))
            }
        }
        val items = listOf(
            Tab.HOME to R.drawable.ic_home, Tab.FOOD to R.drawable.ic_food, Tab.SLEEP to R.drawable.ic_moon,
            Tab.REPORTS to R.drawable.ic_doc, Tab.ANALYSIS to R.drawable.ic_chart
        )
        val names = mapOf(
            Tab.HOME to L.t("මුල", "Home"), Tab.FOOD to L.t("කෑම", "Food"), Tab.SLEEP to L.t("නින්ද", "Sleep"),
            Tab.REPORTS to L.t("වාර්තා", "Reports"), Tab.ANALYSIS to L.t("විශ්ලේෂණ", "Analysis")
        )
        for ((t, res) in items) {
            val on = t == active
            val cell = FrameLayout(a).apply {
                layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
                contentDescription = names[t]
                isClickable = true
                setOnClickListener {
                    if (!on) {
                        a.startActivity(Intent(a, target(t)).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                        a.overridePendingTransition(0, 0)
                    }
                }
            }
            cell.addView(FrameLayout(a).apply {
                background = if (on) round(Color.argb(36, 240, 144, 122), 14, a) else null
                layoutParams = FrameLayout.LayoutParams(dp(a, 52), dp(a, 44), Gravity.CENTER)
                addView(ImageView(a).apply {
                    setImageResource(res)
                    setColorFilter(if (on) PEACH else SUB, PorterDuff.Mode.SRC_IN)
                    layoutParams = FrameLayout.LayoutParams(dp(a, 22), dp(a, 22), Gravity.CENTER)
                })
            })
            bar.addView(cell)
        }
        return bar
    }
}

/** Soft purple / peach light circles behind a page. */
class BlobView(context: Context) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val d = resources.displayMetrics.density
        // big one, top right
        var cx = w - 40 * d; var cy = 190 * d; var r = 160 * d
        p.shader = RadialGradient(cx - r * 0.25f, cy - r * 0.15f, r,
            intArrayOf(Ui.PEACH, Ui.PURPLE, Color.argb(0, 155, 79, 150)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        p.alpha = 220
        canvas.drawCircle(cx, cy, r, p)
        // small one, left
        cx = 20 * d; cy = 330 * d; r = 90 * d
        p.shader = RadialGradient(cx + r * 0.2f, cy - r * 0.2f, r,
            intArrayOf(Color.parseColor("#F6A886"), Ui.PEACH, Color.argb(0, 240, 144, 122)), floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP)
        p.alpha = 210
        canvas.drawCircle(cx, cy, r, p)
    }
}
