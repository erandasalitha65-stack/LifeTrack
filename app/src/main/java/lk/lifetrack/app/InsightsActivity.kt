package lk.lifetrack.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Analysis: energy balance, sugar meter, weekly / monthly summary, weight & BMI. */
class InsightsActivity : Activity() {

    private val bg = Color.parseColor("#101418")
    private val card = Color.parseColor("#1B2128")
    private val fg = Color.parseColor("#ECEFF1")
    private val sub = Color.parseColor("#90A4AE")
    private val accent = Color.parseColor("#4FC3F7")
    private val green = Color.parseColor("#66BB6A")
    private val orange = Color.parseColor("#FFB74D")
    private val red = Color.parseColor("#EF5350")

    private val sugarLimit = 50.0   // grams per day

    private var days = 7
    private lateinit var content: LinearLayout

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun r(v: Double) = Math.round(v).toInt()
    private fun f(v: Int) = StepStore.fmt(v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        L.load(this)
        window.statusBarColor = bg
        window.navigationBarColor = bg

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(label("‹", 30f, fg).apply { setPadding(dp(4), 0, dp(14), 0); setOnClickListener { finish() } })
        header.addView(label(L.t("විශ්ලේෂණ", "Analysis"), 22f, fg, true))
        root.addView(header)

        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(content)

        root.addView(label(L.t("මේ ගණන් ආසන්න ඇස්තමේන්තු පමණි. වෛද්‍ය උපදෙස් වෙනුවට නොවේ.", "These numbers are rough estimates, not medical advice."), 12f, sub).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) }
        })
        root.addView(label("Eranda Salitha · Sri Lanka", 12f, Color.parseColor("#546E7A")).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        })
        setContentView(ScrollView(this).apply { setBackgroundColor(bg); isFillViewport = true; addView(root) })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    // ---------- helpers ----------

    private fun label(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = t; if (size > 0) textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private fun cardBox(title: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = GradientDrawable().apply { setColor(card); cornerRadius = dp(18).toFloat() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        addView(label(title, 16f, fg, true).apply { setPadding(0, 0, 0, dp(6)) })
    }

    private fun row(box: LinearLayout, name: String, value: String, color: Int = fg) {
        val rw = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, dp(6)) }
        rw.addView(label(name, 14f, sub).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        rw.addView(label(value, 15f, color, true))
        box.addView(rw)
    }

    private fun bar(box: LinearLayout, frac: Double, color: Int) {
        val track = GradientDrawable().apply { setColor(Color.parseColor("#22303A")); cornerRadius = dp(6).toFloat() }
        val fill = ClipDrawable(
            GradientDrawable().apply { setColor(color); cornerRadius = dp(6).toFloat() },
            Gravity.START, ClipDrawable.HORIZONTAL
        )
        val pb = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressDrawable = LayerDrawable(arrayOf<Drawable>(track, fill)).apply {
                setId(0, android.R.id.background); setId(1, android.R.id.progress)
            }
            max = 1000
            progress = (frac.coerceIn(0.0, 1.0) * 1000).toInt()
            layoutParams = LinearLayout.LayoutParams(-1, dp(12)).apply { topMargin = dp(4); bottomMargin = dp(6) }
        }
        box.addView(pb)
    }

    private fun tab(text: String, selected: Boolean, onClick: () -> Unit) = label(text, 15f, if (selected) Color.parseColor("#0B1A22") else fg, true).apply {
        gravity = Gravity.CENTER
        setPadding(0, dp(10), 0, dp(10))
        background = GradientDrawable().apply { setColor(if (selected) accent else card); cornerRadius = dp(14).toFloat() }
        layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4); marginEnd = dp(4) }
        setOnClickListener { onClick() }
    }

    // ---------- main ----------

    private fun refresh() {
        content.removeAllViews()
        val today = LocalDate.now()

        // ===== 1 + 3: today =====
        val todayFood = FoodStore.totals(FoodStore.entries(this, today))
        val todaySteps = StepStore.today(this)
        val burned = StepStore.burned(this, todaySteps)
        val rest = StepStore.bmr(this) * 1.2
        val walk = StepStore.kcal(this, todaySteps)
        val weight = HealthStore.latestWeight(this) ?: StepStore.weightKg(this).toDouble()
        val proteinTarget = weight * 0.8

        val t = cardBox(L.t("අද", "Today"))
        row(t, L.t("🍛 කාපු කැලරි", "🍛 Calories eaten"), "${f(r(todayFood[0]))} kcal", orange)
        row(t, L.t("🔥 වියදම් වුණු කැලරි (ආසන්න)", "🔥 Calories used (approx.)"), "${f(r(burned))} kcal", accent)
        t.addView(label("   " + L.t("සාමාන්‍ය ජීවිතයට", "Daily life") + " ${f(r(rest))}  +  " + L.t("ඇවිදීමට", "walking") + " ${f(r(walk))}", 12f, sub))
        val bal = todayFood[0] - burned
        if (todayFood[0] > 0) {
            row(
                t, L.t("⚖ වෙනස", "⚖ Difference"),
                (if (bal >= 0) "+" else "−") + "${f(r(Math.abs(bal)))} kcal",
                if (Math.abs(bal) < 250) green else orange
            )
            t.addView(label(
                if (bal >= 0) L.t("වියදම් කරපු ප්‍රමාණයට වඩා වැඩියෙන් කාලා තියෙනවා.", "You have eaten more than you used.")
                else L.t("වියදම් කරපු ප්‍රමාණයට වඩා අඩුවෙන් කාලා තියෙනවා. දවස තාම ඉවර නැත්නම් මේ ගණන වෙනස් වෙයි.", "You have eaten less than you used. This will change until the day is over."),
                12f, sub
            ))
        } else {
            t.addView(label(L.t("අද කෑම තාම දාලා නැහැ. 🍛 ආහාර සටහනේ දාන්න.", "No food added today yet. Add it in the 🍛 food diary."), 13f, sub).apply { setPadding(0, dp(6), 0, 0) })
        }

        // sugar meter
        val sugar = todayFood[4]
        row(t, L.t("🍬 සීනි", "🍬 Sugar"), "${r(sugar)} / ${r(sugarLimit)} g", if (sugar > sugarLimit) red else if (sugar > 25) orange else green)
        bar(t, sugar / sugarLimit, if (sugar > sugarLimit) red else if (sugar > 25) orange else green)
        // protein
        val prot = todayFood[1]
        row(t, L.t("💪 ප්‍රෝටීන්", "💪 Protein"), "${r(prot)} / ${r(proteinTarget)} g", if (prot >= proteinTarget) green else orange)
        bar(t, prot / proteinTarget, if (prot >= proteinTarget) green else accent)
        t.addView(label(L.t("සීනි: දවසට 50g ට අඩුවෙන් (25g ට අඩු නම් වඩා හොඳයි).  ප්‍රෝටීන්: බර kg එකකට 0.8g විතර.", "Sugar: under 50 g a day (under 25 g is better).  Protein: about 0.8 g per kg of body weight."), 11f, sub))
        content.addView(t)

        // ===== 7: week / month summary =====
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) }
        }
        tabs.addView(tab(L.t("පසුගිය දවස් 7", "Last 7 days"), days == 7) { days = 7; refresh() })
        tabs.addView(tab(L.t("පසුගිය දවස් 30", "Last 30 days"), days == 30) { days = 30; refresh() })
        content.addView(tabs)

        val goal = StepStore.goal(this)
        var stepSum = 0; var goalDays = 0; var bestSteps = 0; var bestDay: LocalDate? = null
        var foodDays = 0; var kcalSum = 0.0; var protSum = 0.0; var sugarSum = 0.0; var sugarOver = 0; var balSum = 0.0
        val topFoods = mutableMapOf<String, DoubleArray>()   // name -> [kcal, sugar]
        for (i in 0 until days) {
            val d = today.minusDays(i.toLong())
            val s = StepStore.steps(this, d)
            stepSum += s
            if (s >= goal) goalDays++
            if (s > bestSteps) { bestSteps = s; bestDay = d }
            val entries = FoodStore.entries(this, d)
            if (entries.isNotEmpty() && d != today) {   // today is not finished yet
                val ft = FoodStore.totals(entries)
                foodDays++
                kcalSum += ft[0]; protSum += ft[1]; sugarSum += ft[4]
                if (ft[4] > sugarLimit) sugarOver++
                balSum += ft[0] - StepStore.burned(this, s)
            }
            for (e in entries) {
                val a = topFoods.getOrPut(e.show()) { DoubleArray(2) }
                a[0] += e.kcal * e.qty; a[1] += e.sugar * e.qty
            }
        }

        val s = cardBox(L.t("📊 සාරාංශය (දවස් $days)", "📊 Summary ($days days)"))
        row(s, L.t("👣 දවසේ සාමාන්‍ය පියවර", "👣 Average steps a day"), f(stepSum / days))
        row(s, L.t("🎯 ඉලක්කයට ආපු දවස්", "🎯 Days goal reached"), "$goalDays / $days", if (goalDays * 2 >= days) green else orange)
        if (bestDay != null) {
            row(s, L.t("🏆 හොඳම දවස", "🏆 Best day"), "${bestDay.format(DateTimeFormatter.ofPattern("MMM d", Locale.US))} · ${f(bestSteps)}", green)
        }
        row(s, L.t("📏 මුළු දුර", "📏 Total distance"), String.format(Locale.US, "%.1f km", StepStore.km(this, stepSum)))
        if (foodDays > 0) {
            row(s, L.t("🍛 දවසේ සාමාන්‍ය කැලරි", "🍛 Average calories a day"), "${f(r(kcalSum / foodDays))} kcal", orange)
            val avgBal = balSum / foodDays
            row(
                s, L.t("⚖ දවසේ සාමාන්‍ය වෙනස", "⚖ Average difference a day"),
                (if (avgBal >= 0) "+" else "−") + "${f(r(Math.abs(avgBal)))} kcal",
                if (Math.abs(avgBal) < 250) green else orange
            )
            s.addView(label(
                when {
                    avgBal > 250 -> L.t("මේ විදිහටම ගියොත් බර ටිකෙන් ටික වැඩි වෙන්න පුළුවන්.", "If this continues, weight may slowly go up.")
                    avgBal < -250 -> L.t("මේ විදිහටම ගියොත් බර ටිකෙන් ටික අඩු වෙන්න පුළුවන්.", "If this continues, weight may slowly go down.")
                    else -> L.t("කාපු ප්‍රමාණයයි වියදම් වුණු ප්‍රමාණයයි දළ වශයෙන් සමානයි. බර එක තැන තියෙන්න ඕනේ.", "Eaten and used are about equal. Weight should stay about the same.")
                }, 12f, sub
            ))
            row(s, L.t("💪 දවසේ සාමාන්‍ය ප්‍රෝටීන්", "💪 Average protein a day"), "${r(protSum / foodDays)} g", if (protSum / foodDays >= proteinTarget) green else orange)
            row(s, L.t("🍬 දවසේ සාමාන්‍ය සීනි", "🍬 Average sugar a day"), "${r(sugarSum / foodDays)} g", if (sugarSum / foodDays > sugarLimit) red else green)
            row(s, L.t("🍬 සීනි 50g ට වැඩි දවස්", "🍬 Days over 50 g sugar"), "$sugarOver / $foodDays", if (sugarOver > 0) orange else green)
            s.addView(label(L.t("කෑම දාපු දවස් $foodDays ක් අනුව (අද ඇතුළත් නැහැ).", "Based on $foodDays days with food added (not today)."), 11f, sub))
        } else {
            s.addView(label(L.t("කෑම ගැන සාරාංශයට ඊයේ හෝ ඊට කලින් දවස් වල කෑම දාලා තියෙන්න ඕනේ.", "For a food summary, add food for yesterday or earlier days."), 12f, sub).apply { setPadding(0, dp(6), 0, 0) })
        }

        if (topFoods.isNotEmpty()) {
            s.addView(label(L.t("වැඩියෙන්ම කැලරි ආපු කෑම", "Most calories from"), 14f, accent, true).apply { setPadding(0, dp(12), 0, 0) })
            topFoods.entries.sortedByDescending { it.value[0] }.take(3).forEach {
                row(s, it.key, "${f(r(it.value[0]))} kcal")
            }
            val sweet = topFoods.entries.filter { it.value[1] > 0 }.sortedByDescending { it.value[1] }.take(3)
            if (sweet.isNotEmpty()) {
                s.addView(label(L.t("වැඩියෙන්ම සීනි ආපු කෑම", "Most sugar from"), 14f, accent, true).apply { setPadding(0, dp(12), 0, 0) })
                sweet.forEach { row(s, it.key, "${r(it.value[1])} g") }
            }
        }
        content.addView(s)

        // ===== 8: weight & BMI =====
        val w = cardBox(L.t("⚖ බර සහ BMI", "⚖ Weight and BMI"))
        val all = HealthStore.weights(this)
        if (all.isEmpty()) {
            w.addView(label(L.t("තාම බර දාලා නැහැ.", "No weight added yet."), 13f, sub))
        } else {
            val (lastDate, lastKg) = all.last()
            val bmi = HealthStore.bmi(this, lastKg)
            row(w, L.t("අලුත්ම බර", "Latest weight") + " (${lastDate})", String.format(Locale.US, "%.1f kg", lastKg))
            row(w, "BMI", String.format(Locale.US, "%.1f", bmi), if (bmi in 18.5..24.99) green else orange)
            w.addView(label(HealthStore.bmiLabel(bmi) + L.t("  (සාමාන්‍ය පරාසය 18.5 - 24.9)", "  (normal range 18.5 - 24.9)"), 12f, sub))
            val m = StepStore.heightCm(this) / 100.0
            w.addView(label(
                String.format(Locale.US, L.t("ඔයාගේ උසට සාමාන්‍ය බර පරාසය: %.0f - %.0f kg", "Normal weight for your height: %.0f - %.0f kg"), 18.5 * m * m, 24.9 * m * m),
                12f, sub
            ))
            val periodStart = today.minusDays((days - 1).toLong())
            val inPeriod = all.filter { !it.first.isBefore(periodStart) }
            if (inPeriod.size >= 2) {
                val ch = inPeriod.last().second - inPeriod.first().second
                row(w, L.t("දවස් $days තුළ වෙනස", "Change in $days days"), String.format(Locale.US, "%+.1f kg", ch))
            }
            val shown = all.takeLast(30)
            val chart = LineChartView(this).apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) } }
            chart.set(
                shown.map { it.second }.toDoubleArray(),
                shown.map { it.first.format(DateTimeFormatter.ofPattern("M/d", Locale.US)) }.toTypedArray()
            )
            if (shown.size >= 2) w.addView(chart)
        }
        w.addView(label(L.t("+  අද බර දාන්න", "+  Add today's weight"), 16f, Color.parseColor("#0B1A22"), true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(12))
            background = GradientDrawable().apply { setColor(accent); cornerRadius = dp(14).toFloat() }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
            setOnClickListener { addWeight() }
        })
        if (all.isNotEmpty()) {
            w.addView(label(L.t("බර ලැයිස්තුව / මකන්න  ›", "Weight list / delete  ›"), 13f, accent).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0)
                setOnClickListener { weightList() }
            })
        }
        content.addView(w)
    }

    private fun addWeight() {
        val e = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "kg"; setTextColor(fg)
            HealthStore.latestWeight(this@InsightsActivity)?.let { setText(String.format(Locale.US, "%.1f", it)) }
        }
        val box = LinearLayout(this).apply { setPadding(dp(22), dp(8), dp(22), 0); addView(e, LinearLayout.LayoutParams(-1, -2)) }
        AlertDialog.Builder(this)
            .setTitle(L.t("අද බර (kg)", "Today's weight (kg)"))
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val kg = e.text.toString().toDoubleOrNull()
                if (kg != null && kg in 20.0..300.0) {
                    HealthStore.setWeight(this, LocalDate.now(), kg)
                    refresh()
                }
            }
            .setNegativeButton(L.t("අවලංගු", "Cancel"), null)
            .show()
    }

    private fun weightList() {
        val all = HealthStore.weights(this).reversed()
        val items = all.map { String.format(Locale.US, "%s      %.1f kg", it.first, it.second) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(L.t("බර ලැයිස්තුව (මකන්න ඔබන්න)", "Weight list (tap to delete)"))
            .setItems(items) { _, i ->
                AlertDialog.Builder(this)
                    .setTitle(L.t("${all[i].first} බර මකන්නද?", "Delete weight of ${all[i].first}?"))
                    .setPositiveButton(L.t("මකන්න", "Delete")) { _, _ -> HealthStore.removeWeight(this, all[i].first); refresh() }
                    .setNegativeButton(L.t("එපා", "No"), null)
                    .show()
            }
            .setNegativeButton(L.t("වසන්න", "Close"), null)
            .show()
    }
}
