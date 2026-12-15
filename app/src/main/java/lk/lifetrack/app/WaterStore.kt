package lk.lifetrack.app

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/** Water drunk each day: a list of (time, ml). */
object WaterStore {

    class Drink(val time: String, val ml: Int)

    const val KEY_GOAL = "water_goal"
    private fun key(d: LocalDate) = "water_$d"

    /** Daily goal in ml. Default: about 35 ml per kg of body weight. */
    fun goal(c: Context): Int {
        val g = StepStore.prefs(c).getInt(KEY_GOAL, 0)
        if (g > 0) return g
        val kg = HealthStore.latestWeight(c) ?: StepStore.weightKg(c).toDouble()
        return (Math.round(kg * 35 / 250.0) * 250).toInt().coerceIn(1500, 4000)
    }

    fun setGoal(c: Context, ml: Int) = StepStore.prefs(c).edit().putInt(KEY_GOAL, ml).apply()

    fun drinks(c: Context, d: LocalDate): List<Drink> {
        val js = StepStore.prefs(c).getString(key(d), null) ?: return emptyList()
        val a = JSONArray(js)
        return (0 until a.length()).map { i -> a.getJSONArray(i).let { Drink(it.getString(0), it.getInt(1)) } }
    }

    fun total(c: Context, d: LocalDate): Int = drinks(c, d).sumOf { it.ml }

    fun add(c: Context, d: LocalDate, ml: Int) {
        val a = StepStore.prefs(c).getString(key(d), null)?.let { JSONArray(it) } ?: JSONArray()
        val time = if (d == LocalDate.now()) LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm", Locale.US)) else ""
        a.put(JSONArray().put(time).put(ml))
        StepStore.prefs(c).edit().putString(key(d), a.toString()).apply()
    }

    fun removeAt(c: Context, d: LocalDate, index: Int) {
        val a = StepStore.prefs(c).getString(key(d), null)?.let { JSONArray(it) } ?: return
        if (index !in 0 until a.length()) return
        a.remove(index)
        StepStore.prefs(c).edit().putString(key(d), a.toString()).apply()
    }

    fun fmtL(ml: Int): String = if (ml >= 1000) String.format(Locale.US, "%.2f L", ml / 1000.0).replace(".00 L", " L") else "$ml ml"

    // ---------- the water card (Home and Food screens) ----------

    /** A card with an animated glass, today's total and quick buttons. [day] gives the date to use. */
    fun card(a: Activity, day: () -> LocalDate, onChange: () -> Unit = {}): Pair<View, () -> Unit> {
        val d = a.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val box = Ui.card(a)
        val top = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
        val glass = GlassView(a)
        top.addView(glass, LinearLayout.LayoutParams(dp(54), dp(72)))
        val mid = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        mid.addView(Ui.text(a, L.t("💧 බීපු වතුර", "💧 Water drunk"), 13f, Ui.SUB))
        val big = Ui.text(a, "", 24f, Ui.FG, true)
        mid.addView(big)
        val small = Ui.text(a, "", 12f, Ui.SUB)
        mid.addView(small)
        top.addView(mid)
        box.addView(top)

        val btns = LinearLayout(a).apply { setPadding(0, dp(14), 0, 0) }
        lateinit var update: () -> Unit
        fun quick(label: String, ml: Int, filled: Boolean) = (if (filled) Ui.gradButton(a, label) {} else Ui.outlineButton(a, label) {}).apply {
            if (filled) background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Ui.BLUE2, Ui.BLUE)
            ).apply { cornerRadius = dp(14).toFloat() }
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(0, dp(54), 1f).apply { marginEnd = dp(6) }
            setOnClickListener {
                if (ml > 0) { add(a, day(), ml); update(); onChange() }
                else other(a, day()) { update(); onChange() }
            }
        }
        btns.addView(quick(L.t("+ වීදුරුවක්", "+ Glass") + "\n250 ml", 250, true))
        btns.addView(quick(L.t("+ බෝතලයක්", "+ Bottle") + "\n500 ml", 500, true))
        btns.addView(quick(L.t("වෙනත් /\nලැයිස්තුව", "Other /\nlist"), 0, false).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = 0
        })
        box.addView(btns)

        update = {
            val dd = day()
            val tot = total(a, dd)
            val g = goal(a)
            glass.setLevel(tot.toFloat() / g)
            big.text = "${fmtL(tot)}  /  ${fmtL(g)}"
            val glasses = Math.round(tot / 250f)
            small.text = when {
                tot >= g -> L.t("✅ අද ඉලක්කය සම්පූර්ණයි!", "✅ Goal reached today!")
                else -> L.t("වීදුරු $glasses ක්  ·  තව ${fmtL(g - tot)} ඕනේ", "$glasses glasses  ·  ${fmtL(g - tot)} to go")
            }
            small.setTextColor(if (tot >= g) Ui.GREEN else Ui.SUB)
        }
        update()
        return box to update
    }

    /** Type an amount, and see / delete today's drinks. */
    private fun other(a: Activity, d: LocalDate, then: () -> Unit) {
        val dp = { v: Int -> (v * a.resources.displayMetrics.density).toInt() }
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(8), dp(22), 0) }
        val e = EditText(a).apply {
            inputType = InputType.TYPE_CLASS_NUMBER; hint = "ml"; setTextColor(Ui.FG)
        }
        box.addView(Ui.text(a, L.t("ප්‍රමාණය (ml)", "Amount (ml)"), 12f, Ui.SUB))
        box.addView(e)
        val list = drinks(a, d)
        lateinit var dlg: AlertDialog
        if (list.isNotEmpty()) {
            box.addView(Ui.text(a, L.t("බීපු ඒවා (මකන්න ඔබන්න)", "Drinks (tap to delete)"), 12f, Ui.SUB).apply { setPadding(0, dp(14), 0, dp(4)) })
            list.forEachIndexed { i, x ->
                box.addView(TextView(a).apply {
                    text = (if (x.time.isNotEmpty()) L.time(x.time) + "     " else "") + "💧 ${x.ml} ml"
                    textSize = 15f; setTextColor(Ui.FG)
                    setPadding(0, dp(8), 0, dp(8))
                    setOnClickListener {
                        AlertDialog.Builder(a).setMessage(L.t("${x.ml} ml මකන්නද?", "Delete ${x.ml} ml?"))
                            .setPositiveButton(L.t("මකන්න", "Delete")) { _, _ -> removeAt(a, d, i); dlg.dismiss(); then() }
                            .setNegativeButton(L.t("එපා", "No"), null).show()
                    }
                })
            }
        }
        dlg = AlertDialog.Builder(a)
            .setTitle(L.t("💧 වතුර", "💧 Water"))
            .setView(android.widget.ScrollView(a).apply { addView(box) })
            .setPositiveButton(L.t("එකතු කරන්න", "Add")) { _, _ ->
                val ml = e.text.toString().toIntOrNull()
                if (ml != null && ml in 10..3000) { add(a, d, ml); then() }
            }
            .setNegativeButton(L.t("වසන්න", "Close"), null)
            .create()
        dlg.show()
    }
}

/** A glass that fills up with a moving wave. */
class GlassView(context: Context) : View(context) {
    private var level = 0f          // shown level 0..1
    private var phase = 0f
    private val d = resources.displayMetrics.density
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f * d; color = Color.argb(120, 236, 236, 242) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wave2 = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glassPath = Path()
    private val wp = Path()
    private var levelAnim: ValueAnimator? = null
    private val waveAnim = ValueAnimator.ofFloat(0f, (2 * PI).toFloat()).apply {
        duration = 2400; repeatCount = ValueAnimator.INFINITE
        interpolator = null
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    fun setLevel(v: Float) {
        val to = v.coerceIn(0f, 1f)
        levelAnim?.cancel()
        if (!ValueAnimator.areAnimatorsEnabled()) { level = to; invalidate(); return }
        levelAnim = ValueAnimator.ofFloat(level, to).apply {
            duration = 900; interpolator = DecelerateInterpolator()
            addUpdateListener { level = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (ValueAnimator.areAnimatorsEnabled()) waveAnim.start() }
    override fun onDetachedFromWindow() { waveAnim.cancel(); levelAnim?.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val top = 3 * d; val bot = h - 3 * d
        val inset = w * 0.12f
        glassPath.reset()
        glassPath.moveTo(3 * d, top)
        glassPath.lineTo(w - 3 * d, top)
        glassPath.lineTo(w - inset, bot - 6 * d)
        glassPath.quadTo(w - inset, bot, w - inset - 6 * d, bot)
        glassPath.lineTo(inset + 6 * d, bot)
        glassPath.quadTo(inset, bot, inset, bot - 6 * d)
        glassPath.close()

        if (level > 0.005f) {
            canvas.save()
            canvas.clipPath(glassPath)
            val y = bot - (bot - top - 4 * d) * level
            val amp = 3f * d * (if (level >= 0.99f) 0.4f else 1f)
            fill.shader = LinearGradient(0f, y, 0f, bot, Ui.BLUE, Ui.BLUE2, Shader.TileMode.CLAMP)
            wave2.color = Color.argb(90, 90, 200, 250)
            for ((paint, shift) in listOf(wave2 to 1.6f, fill to 0f)) {
                wp.reset()
                wp.moveTo(0f, bot)
                var x = 0f
                while (x <= w) {
                    wp.lineTo(x, y + amp * sin((x / w * 2 * PI + phase + shift).toFloat()))
                    x += 2 * d
                }
                wp.lineTo(w, bot); wp.close()
                canvas.drawPath(wp, paint)
            }
            canvas.restore()
        }
        canvas.drawPath(glassPath, outline)
    }
}
