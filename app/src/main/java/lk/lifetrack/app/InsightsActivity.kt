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
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Analysis: energy balance, sugar meter, weekly / monthly summary, weight & BMI. */
class InsightsActivity : Activity() {

    private val bg = Ui.BG
    private val card = Ui.CARD
    private val fg = Ui.FG
    private val sub = Ui.SUB
    private val accent = Ui.PEACH
    private val green = Ui.GREEN
    private val orange = Ui.ORANGE
    private val red = Ui.RED

    private val sugarLimit = 50.0   // grams per day

    private var days = 7
    private lateinit var content: LinearLayout

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun r(v: Double) = Math.round(v).toInt()
    private fun f(v: Int) = StepStore.fmt(v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        L.load(this)
        builtEn = L.en
        Ui.window(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(Ui.back(this))
        header.addView(label(L.t("විශ්ලේෂණ", "Analysis"), 22f, fg, true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        header.addView(Ui.outlineButton(this, "📄 PDF") { PdfReport.ask(this) })
        root.addView(header)

        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(content)

        root.addView(label(L.medNote(), 12f, Ui.ORANGE).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) }
        })
        root.addView(label("Eranda Salitha · Sri Lanka", 12f, Ui.SUB).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        })
        setContentView(Ui.page(this, ScrollView(this).apply { addView(root) }, Ui.Tab.ANALYSIS))
    }

    private var builtEn = false

    override fun onResume() {
        super.onResume()
        if (builtEn != L.en) { recreate(); return }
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

    /** Like a lab report: below / within / above the normal range. */
    private fun rangeWord(v: Double, low: Double, high: Double): String = when {
        v < low -> L.t("↓ අඩුයි", "↓ Low")
        v > high -> L.t("↑ වැඩියි", "↑ High")
        else -> L.t("✓ සාමාන්‍යයි", "✓ Normal")
    }

    private fun rangeLine(box: LinearLayout, text: String) {
        box.addView(label(text, 12f, sub).apply { setPadding(0, 0, 0, dp(10)) })
    }

    private fun bar(box: LinearLayout, frac: Double, color: Int) {
        val track = GradientDrawable().apply { setColor(Ui.CARD2); cornerRadius = dp(6).toFloat() }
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

    private fun tab(text: String, selected: Boolean, onClick: () -> Unit) = label(text, 15f, if (selected) Color.WHITE else fg, true).apply {
        gravity = Gravity.CENTER
        setPadding(0, dp(10), 0, dp(10))
        background = if (selected) Ui.gradient(this@InsightsActivity, 14) else GradientDrawable().apply { setColor(card); cornerRadius = dp(14).toFloat() }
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
        val burned = StepStore.burnedOn(this, today, todaySteps)
        val rest = StepStore.bmr(this) * 1.2
        val walk = StepStore.kcalOn(this, today, todaySteps)
        val weight = HealthStore.latestWeight(this) ?: StepStore.weightKg(this).toDouble()
        val proteinTarget = weight * 0.8   // lowest amount a healthy adult needs
        val proteinMax = weight * 2.0      // upper end usually thought safe for healthy adults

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
        val sugarColor = if (sugar > sugarLimit) red else if (sugar > 25) orange else green
        row(t, L.t("🍬 සීනි", "🍬 Sugar"), "${r(sugar)} g   " + rangeWord(sugar, 0.0, sugarLimit), sugarColor)
        bar(t, sugar / sugarLimit, sugarColor)
        rangeLine(t, L.t("සාමාන්‍ය පරාසය: 0 – ${r(sugarLimit)} g  (25 g ට අඩු නම් වඩා හොඳයි)",
            "Normal range: 0 – ${r(sugarLimit)} g  (under 25 g is better)"))
        // protein: shown like a lab report, with the normal range under it
        val prot = todayFood[1]
        val protColor = if (prot in proteinTarget..proteinMax) green else orange
        row(t, L.t("💪 ප්‍රෝටීන්", "💪 Protein"), "${r(prot)} g   " + rangeWord(prot, proteinTarget, proteinMax), protColor)
        bar(t, prot / proteinMax, protColor)
        rangeLine(t, L.t("සාමාන්‍ය පරාසය: ${r(proteinTarget)} – ${r(proteinMax)} g  (බර kg එකකට 0.8 – 2.0 g)",
            "Normal range: ${r(proteinTarget)} – ${r(proteinMax)} g  (0.8 – 2.0 g per kg of body weight)"))
        // saturated fat: under 10% of the day's calories (WHO); only foods with a known value count
        val eaten = FoodStore.entries(this, today)
        var sat = 0.0; var knownKcal = 0.0; var allKcal = 0.0
        for (e in eaten) {
            val k = e.kcal * e.qty
            allKcal += k
            val v = e.extras.firstOrNull { it.key == "sat_fat" && it.unit == "g" }?.value
            if (v != null) { sat += v * e.qty; knownKcal += k }
        }
        if (allKcal > 0) {
            val satLimit = burned * 0.10 / 9.0
            // share of the calories eaten (WHO: under 10%); works on low-calorie days too
            val satPct = if (knownKcal > 0) sat * 9 / knownKcal * 100 else 0.0
            val satColor = if (satPct > 10) orange else green
            val pct = if (allKcal > 0) Math.round(knownKcal / allKcal * 100) else 0
            val word = if (satPct > 10) L.t("↑ වැඩියි", "↑ High") else L.t("✓ සාමාන්‍යයි", "✓ Normal")
            row(t, L.t("🥥 සංතෘප්ත මේදය", "🥥 Saturated fat"),
                if (knownKcal > 0) "${r(sat)} g = ${r(satPct)}%   $word" else "—", satColor)
            if (knownKcal > 0) bar(t, satPct / 15.0, satColor)
            val known = if (pct < 95) L.t("  ·  අද කෑම වලින් $pct% කට විතරයි අගය තියෙන්නේ", "  ·  value known for only $pct% of today's food") else ""
            rangeLine(t, L.t(
                "කාපු කැලරි වලින් ${r(satPct)}%ක් සංතෘප්ත මේදයෙන්. සාමාන්‍ය පරාසය: 10% ට අඩුවෙන් (මුළු දවසටම ${r(satLimit)} g විතර)$known",
                "${r(satPct)}% of the calories eaten came from saturated fat. Normal range: under 10% (about ${r(satLimit)} g for the whole day)$known"))
        }
        // cholesterol from food: 300 mg a day is the usual upper mark
        var chol = 0.0; var cholKnown = 0.0
        for (e in eaten) {
            val v = e.extras.firstOrNull { it.key == "cholesterol" && it.unit == "mg" }?.value
            if (v != null) { chol += v * e.qty; cholKnown += e.kcal * e.qty }
        }
        if (allKcal > 0) {
            val cholLimit = 300.0
            val cholColor = if (chol > cholLimit) orange else green
            val pct = Math.round(cholKnown / allKcal * 100)
            row(t, L.t("🥚 කොලෙස්ටරෝල් (කෑමෙන්)", "🥚 Cholesterol (from food)"),
                if (cholKnown > 0) "${f(r(chol))} mg   " + rangeWord(chol, 0.0, cholLimit) else "—", cholColor)
            if (cholKnown > 0) bar(t, chol / cholLimit, cholColor)
            rangeLine(t, L.t(
                "සාමාන්‍ය පරාසය: 300 mg ට අඩුවෙන්  ·  අද කෑම වලින් $pct% කට අගය තියෙනවා. ලේ වල කොලෙස්ටරෝල් වලට කෑමේ කොලෙස්ටරෝල් වලට වඩා බලපාන්නේ සංතෘප්ත මේදය.",
                "Normal range: under 300 mg  ·  value known for $pct% of today's food. Saturated fat raises blood cholesterol more than cholesterol in food does."))
        }
        // sodium: food values + the cooking-salt estimate from Settings
        val na = FoodStore.sodium(eaten)
        if (na > 0) {
            val naColor = if (na > Salt.DAY_LIMIT_MG) orange else green
            row(t, L.t("🧂 සෝඩියම් (ලුණු)", "🧂 Sodium (salt)"), "${f(r(na))} mg   " + rangeWord(na, 0.0, Salt.DAY_LIMIT_MG), naColor)
            bar(t, na / Salt.DAY_LIMIT_MG, naColor)
            rangeLine(t, L.t(
                "සාමාන්‍ය පරාසය: 2,000 mg ට අඩුවෙන් (ලුණු 5 g)  ·  උයද්දි දාන ලුණු ${String.format(java.util.Locale.US, "%.1f", Salt.pct)}% ලෙස ඇස්තමේන්තු කළා (Settings)",
                "Normal range: under 2,000 mg (5 g salt)  ·  cooking salt estimated at ${String.format(java.util.Locale.US, "%.1f", Salt.pct)}% (Settings)"))
        }
        t.addView(label(L.t("නිරෝගී වැඩිහිටියන්ට. වකුගඩු රෝග වගේ තත්ත්වයක් තියෙනවා නම් දොස්තර කියන ප්‍රමාණය බලන්න.",
            "For healthy adults. With a condition such as kidney disease, follow your doctor's amount."), 11f, sub))
        content.addView(t)

        // ===== 7: week / month summary =====
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) }
        }
        tabs.addView(tab(L.t("පසුගිය දවස් 7", "Last 7 days"), days == 7) { days = 7; refresh() })
        tabs.addView(tab(L.t("පසුගිය දවස් 30", "Last 30 days"), days == 30) { days = 30; refresh() })
        content.addView(tabs)
        charts(today)

        val goal = StepStore.goal(this)
        var stepSum = 0; var kmSum = 0.0; var goalDays = 0; var bestSteps = 0; var bestDay: LocalDate? = null
        var foodDays = 0; var kcalSum = 0.0; var protSum = 0.0; var sugarSum = 0.0; var sugarOver = 0; var balSum = 0.0
        val topFoods = mutableMapOf<String, DoubleArray>()   // name -> [kcal, sugar]
        for (i in 0 until days) {
            val d = today.minusDays(i.toLong())
            val s = StepStore.steps(this, d)
            stepSum += s
            kmSum += StepStore.kmOn(this, d, s)
            if (s >= goal) goalDays++
            if (s > bestSteps) { bestSteps = s; bestDay = d }
            val entries = FoodStore.entries(this, d)
            if (entries.isNotEmpty() && d != today) {   // today is not finished yet
                val ft = FoodStore.totals(entries)
                foodDays++
                kcalSum += ft[0]; protSum += ft[1]; sugarSum += ft[4]
                if (ft[4] > sugarLimit) sugarOver++
                balSum += ft[0] - StepStore.burnedOn(this, d, s)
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
        row(s, L.t("📏 මුළු දුර", "📏 Total distance"), String.format(Locale.US, "%.1f km", kmSum))
        val nights = SleepStore.nights(this, days)
        if (nights.isNotEmpty()) {
            val avgSleep = nights.sumOf { it.minutes } / nights.size
            row(s, L.t("🌙 සාමාන්‍ය නින්ද", "🌙 Average sleep"), SleepStore.duration(avgSleep), if (avgSleep >= 7 * 60) green else orange)
            row(s, L.t("🌙 පැය 7ට අඩු රෑ", "🌙 Nights under 7 h"), "${nights.count { it.minutes < 7 * 60 }} / ${nights.size}")
        }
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
            val pAvg = protSum / foodDays
            row(s, L.t("💪 දවසේ සාමාන්‍ය ප්‍රෝටීන්", "💪 Average protein a day"), "${r(pAvg)} g   " + rangeWord(pAvg, proteinTarget, proteinMax),
                if (pAvg in proteinTarget..proteinMax) green else orange)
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
            if (shown.size >= 2) {
                val chart = CurveChartView(this).apply { heightDp = 170; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) } }
                chart.set(
                    listOf(CurveChartView.Series(shown.map { it.second.toFloat() }, Ui.VIOLET, Ui.PEACH)),
                    shown.map { it.first.format(DateTimeFormatter.ofPattern("M/d", Locale.US)) },
                    low = (18.5 * m * m).toFloat(), high = (24.9 * m * m).toFloat(),
                    tooltip = String.format(Locale.US, "%.1f kg", lastKg)
                )
                w.addView(chart)
                w.addView(label(L.t("කොළ තීරුව = ඔයාගේ උසට සාමාන්‍ය බර", "Green band = normal weight for your height"), 11f, sub))
            }
        }
        w.addView(label(L.t("+  අද බර දාන්න", "+  Add today's weight"), 16f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(12))
            background = Ui.gradient(this@InsightsActivity, 14)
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

    // ---------- animated charts ----------

    private fun dayLabel(d: LocalDate): String =
        if (days <= 7) d.format(DateTimeFormatter.ofPattern("EEE", Locale.US)) else d.format(DateTimeFormatter.ofPattern("M/d", Locale.US))

    private fun legend(box: LinearLayout, vararg items: Pair<String, Int>) {
        val rw = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(2), 0, dp(4)) }
        for ((name, color) in items) {
            rw.addView(View(this).apply {
                background = GradientDrawable().apply { setColor(color); cornerRadius = dp(4).toFloat() }
                layoutParams = LinearLayout.LayoutParams(dp(14), dp(4)).apply { gravity = Gravity.CENTER_VERTICAL; marginEnd = dp(6) }
            })
            rw.addView(label(name, 12f, sub).apply { setPadding(0, 0, dp(14), 0) })
        }
        box.addView(rw)
    }

    private fun chart(box: LinearLayout, h: Int = 180): CurveChartView =
        CurveChartView(this).apply {
            heightDp = h
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
            box.addView(this)
        }

    private fun charts(today: LocalDate) {
        val ds = (days - 1 downTo 0).map { today.minusDays(it.toLong()) }
        val labels = ds.map { dayLabel(it) }
        val goal = StepStore.goal(this)

        // steps
        val st = ds.map { StepStore.steps(this, it) }
        val sc = cardBox(L.t("👣 පියවර", "👣 Steps"))
        sc.addView(label(L.t("ඉරි ඉර = දවසේ ඉලක්කය ${f(goal)}", "Dashed line = daily goal ${f(goal)}"), 12f, sub))
        chart(sc).set(
            listOf(CurveChartView.Series(st.map { it.toFloat() }, Ui.PURPLE, Ui.PEACH)),
            labels, goalLine = goal.toFloat(), tooltip = f(st.last())
        )
        if (days == 30) {
            // the old 30-day list, newest first
            ds.reversed().forEach { d ->
                val n = StepStore.steps(this, d)
                row(sc, d.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)),
                    "${f(n)}  ·  " + String.format(Locale.US, "%.1f km", StepStore.kmOn(this, d, n)),
                    if (n >= goal) green else fg)
            }
        }
        content.addView(sc)

        // calories eaten / used / target
        val eaten = ds.map { d -> FoodStore.entries(this, d).let { e -> if (e.isEmpty()) null else FoodStore.totals(e)[0].toFloat() } }
        val used = ds.map { d -> StepStore.burnedOn(this, d, StepStore.steps(this, d)).toFloat() }
        val target = (StepStore.bmr(this) * 1.2 + StepStore.kcal(this, goal)).toFloat()
        val cc = cardBox(L.t("🔥 කැලරි", "🔥 Calories"))
        legend(cc, L.t("කාපු", "Eaten") to Ui.PEACH, L.t("වියදම් වුණු", "Used") to Ui.VIOLET)
        chart(cc, 200).set(
            listOf(
                CurveChartView.Series(used.map { it }, Ui.VIOLET, Ui.VIOLET, main = false),
                CurveChartView.Series(eaten, Ui.ORANGE, Ui.PEACH)
            ),
            labels, goalLine = target,
            tooltip = eaten.lastOrNull()?.let { "${f(r(it.toDouble()))} kcal" }
        )
        cc.addView(label(L.t("ඉරි ඉර = ඉලක්කයට ඇවිද්දොත් වියදම් වෙන කැලරි ${f(r(target.toDouble()))}",
            "Dashed line = calories used on a goal day ${f(r(target.toDouble()))}"), 11f, sub))
        content.addView(cc)

        // walking kcal
        val wk = ds.map { StepStore.kcalOn(this, it, StepStore.steps(this, it)).toFloat() }
        val wc = cardBox(L.t("🚶 ඇවිදීමෙන් දහනය වුණු කැලරි", "🚶 Calories burned walking"))
        chart(wc, 150).set(
            listOf(CurveChartView.Series(wk, Ui.GREEN, Color.parseColor("#4FC3A1"))),
            labels, tooltip = "${r(wk.last().toDouble())} kcal"
        )
        content.addView(wc)

        // water
        val wg = WaterStore.goal(this)
        val wat = ds.map { d -> WaterStore.total(this, d).let { if (it > 0) it / 1000f else null } }
        val wtc = cardBox(L.t("💧 බීපු වතුර (ලීටර්)", "💧 Water drunk (litres)"))
        wtc.addView(label(L.t("ඉරි ඉර = දවසේ ඉලක්කය ${WaterStore.fmtL(wg)}", "Dashed line = daily goal ${WaterStore.fmtL(wg)}"), 12f, sub))
        chart(wtc, 160).set(
            listOf(CurveChartView.Series(wat, Ui.BLUE2, Ui.BLUE)),
            labels, goalLine = wg / 1000f,
            tooltip = WaterStore.fmtL(WaterStore.total(this, today))
        )
        val wDays = ds.filter { it != today && WaterStore.total(this, it) > 0 }
        if (wDays.isNotEmpty()) {
            val avg = wDays.sumOf { WaterStore.total(this, it) } / wDays.size
            row(wtc, L.t("දවසේ සාමාන්‍යය", "Average a day"), WaterStore.fmtL(avg), if (avg >= wg) green else orange)
            row(wtc, L.t("ඉලක්කයට ආපු දවස්", "Days goal reached"), "${wDays.count { WaterStore.total(this, it) >= wg }} / ${wDays.size}")
        }
        content.addView(wtc)

        // GPS walks
        val walks = ds.reversed().flatMap { d -> WalkStore.walks(this, d).reversed().map { d to it } }
        val gc = cardBox(L.t("🗺 GPS ඇවිදීම්", "🗺 GPS walks"))
        if (walks.isEmpty()) {
            gc.addView(label(
                if (WalkStore.gpsEnabled(this)) L.t("විනාඩි 3කට වඩා දිගටම ඇවිද්දම මෙතන පෙන්නනවා.", "Walks longer than 3 minutes show here.")
                else L.t("GPS ඇවිදීම් නවත්තලා තියෙන්නේ. ⚙ සැකසුම් වල ඔන් කරන්න.", "GPS walks are off. Turn them on in ⚙ Settings."),
                13f, sub))
        }
        val tf = DateTimeFormatter.ofPattern("MMM d", Locale.US)
        for ((d, wl) in walks.take(15)) {
            val rw = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
                setOnLongClickListener {
                    AlertDialog.Builder(this@InsightsActivity)
                        .setMessage(L.t("මේ ඇවිදීම මකන්නද?", "Delete this walk?"))
                        .setPositiveButton(L.t("මකන්න", "Delete")) { _, _ -> WalkStore.delete(this@InsightsActivity, d, wl.start); refresh() }
                        .setNegativeButton(L.t("එපා", "No"), null).show()
                    true
                }
            }
            rw.addView(FrameLayout(this).apply {
                background = GradientDrawable().apply { setColor(Ui.CARD2); cornerRadius = dp(14).toFloat() }
                addView(RouteView(this@InsightsActivity).apply { sizeDp = 60; set(wl.route) })
            })
            rw.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                addView(label(String.format(Locale.US, "%.2f km", wl.meters / 1000.0), 17f, fg, true))
                addView(label(java.time.Instant.ofEpochMilli(wl.start).atZone(java.time.ZoneId.systemDefault()).let { it.format(tf) + "  " + L.time(it.toLocalTime()) }, 12f, sub))
                addView(label(L.t("විනාඩි ${wl.minutes}  ·  පියවර ${f(wl.steps)}", "${wl.minutes} min  ·  ${f(wl.steps)} steps") +
                    String.format(Locale.US, "  ·  %.1f km/h", wl.kmh), 12f, sub))
            })
            gc.addView(rw)
        }
        if (walks.isNotEmpty()) gc.addView(label(L.t("මකන්න ඇවිදීම ඔබාගෙන ඉන්න.", "Long-press a walk to delete it."), 11f, sub))
        content.addView(gc)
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
