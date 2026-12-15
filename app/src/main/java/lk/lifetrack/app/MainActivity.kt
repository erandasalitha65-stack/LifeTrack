package lk.lifetrack.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

class MainActivity : Activity() {

    private val bg = Color.parseColor("#101418")
    private val card = Color.parseColor("#1B2128")
    private val fg = Color.parseColor("#ECEFF1")
    private val sub = Color.parseColor("#90A4AE")
    private val green = Color.parseColor("#66BB6A")
    private val amber = Color.parseColor("#FFB74D")

    private lateinit var ring: RingView
    private lateinit var kmText: TextView
    private lateinit var kcalText: TextView
    private lateinit var minText: TextView
    private lateinit var status: TextView
    private lateinit var foodText: TextView
    private lateinit var chart: BarChartView
    private lateinit var weekText: TextView
    private lateinit var history: LinearLayout

    private var asked = false
    private val SI_DAYS = arrayOf("සඳු", "අඟ", "බදා", "බ්‍රහ", "සිකු", "සෙන", "ඉරි")
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        L.load(this)
        setContentView(buildUi())
    }

    override fun onResume() {
        super.onResume()
        StepStore.prefs(this).registerOnSharedPreferenceChangeListener(prefListener)
        ensurePermissions()
        refresh()
    }

    override fun onPause() {
        StepStore.prefs(this).unregisterOnSharedPreferenceChangeListener(prefListener)
        super.onPause()
    }

    // ---------- permissions ----------

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun ensurePermissions() {
        val need = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 29 && !granted(Manifest.permission.ACTIVITY_RECOGNITION))
            need += Manifest.permission.ACTIVITY_RECOGNITION
        if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS))
            need += Manifest.permission.POST_NOTIFICATIONS
        if (need.isNotEmpty() && !asked) {
            asked = true
            requestPermissions(need.toTypedArray(), 1)
        } else {
            StepService.start(this)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        StepService.start(this)
        refresh()
    }

    private fun ignoringBattery(): Boolean =
        getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    // ---------- UI ----------

    private fun cardBox(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = GradientDrawable().apply { setColor(card); cornerRadius = dp(18).toFloat() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
    }

    private fun label(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private fun stat(name: String): Pair<LinearLayout, TextView> {
        val v = label("0", 22f, fg, true).apply { gravity = Gravity.CENTER }
        val n = label(name, 12f, sub).apply { gravity = Gravity.CENTER }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            addView(v); addView(n)
        }
        return box to v
    }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }

        // header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(label("LifeTrack", 24f, fg, true).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(label("🍛", 24f, fg).apply {
            setPadding(dp(12), dp(4), dp(4), dp(4))
            setOnClickListener { startActivity(Intent(this@MainActivity, FoodActivity::class.java)) }
        })
        header.addView(label("⚙", 26f, sub).apply {
            setPadding(dp(12), dp(4), dp(4), dp(4))
            setOnClickListener { openSettings() }
        })
        root.addView(header)

        // ring
        ring = RingView(this).apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) } }
        root.addView(ring)

        // stats
        val stats = cardBox().apply { orientation = LinearLayout.HORIZONTAL }
        val (b1, t1) = stat(L.t("කි.මී.", "km")); kmText = t1
        val (b2, t2) = stat(L.t("කැලරි (ඇවිදීම)", "kcal walking")); kcalText = t2
        val (b3, t3) = stat(L.t("ඇවිදපු විනාඩි", "walk minutes")); minText = t3
        stats.addView(b1); stats.addView(b2); stats.addView(b3)
        root.addView(stats)

        // today's food summary (tap to open the food diary)
        foodText = label("", 15f, fg).apply {
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply { setColor(card); cornerRadius = dp(18).toFloat() }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
            setOnClickListener { startActivity(Intent(this@MainActivity, FoodActivity::class.java)) }
        }
        root.addView(foodText)

        // medical reports
        root.addView(label(L.t("🩺  වෛද්‍ය වාර්තා   ›", "🩺  Medical reports   ›"), 15f, fg).apply {
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply { setColor(card); cornerRadius = dp(18).toFloat() }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
            setOnClickListener { startActivity(Intent(this@MainActivity, ReportsActivity::class.java)) }
        })

        // analysis
        root.addView(label(L.t("📊  විශ්ලේෂණ  (කැලරි · සීනි · සාරාංශය · බර)   ›", "📊  Analysis  (calories · sugar · summary · weight)   ›"), 15f, fg).apply {
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply { setColor(card); cornerRadius = dp(18).toFloat() }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
            setOnClickListener { startActivity(Intent(this@MainActivity, InsightsActivity::class.java)) }
        })

        // status / warnings
        status = label("", 14f, amber).apply {
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply { setColor(Color.parseColor("#2A2418")); cornerRadius = dp(14).toFloat() }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
            visibility = View.GONE
        }
        root.addView(status)

        // last 7 days
        val week = cardBox()
        week.addView(label(L.t("පසුගිය දවස් 7", "Last 7 days"), 16f, fg, true))
        chart = BarChartView(this).apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) } }
        week.addView(chart)
        weekText = label("", 13f, sub).apply { setPadding(0, dp(8), 0, 0) }
        week.addView(weekText)
        root.addView(week)

        // history
        val hist = cardBox()
        hist.addView(label(L.t("ඉතිහාසය (දවස් 30)", "History (30 days)"), 16f, fg, true))
        history = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        hist.addView(history)
        root.addView(hist)

        root.addView(label("Eranda Salitha · Sri Lanka", 12f, Color.parseColor("#546E7A")).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) }
        })

        return ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
            addView(root)
        }
    }

    private fun refresh() {
        if (!::ring.isInitialized) return
        val today = LocalDate.now()
        val goal = StepStore.goal(this)
        val steps = StepStore.steps(this, today)

        ring.setData(steps, goal)
        kmText.text = String.format(Locale.US, "%.2f", StepStore.km(this, steps))
        kcalText.text = String.format(Locale.US, "%.0f", StepStore.kcal(this, steps))
        minText.text = (steps / 100).toString()

        val ft = FoodStore.totals(FoodStore.entries(this, today))
        foodText.text = L.t("🍛  අද කෑම:  ", "🍛  Food today:  ") + "${StepStore.fmt(Math.round(ft[0]).toInt())} kcal   ·   " +
            L.t("ප්‍රෝටීන්", "Protein") + " ${Math.round(ft[1])}g   ·   " + L.t("සීනි", "Sugar") + " ${Math.round(ft[4])}g   ›"

        // status line
        when {
            !StepService.hasPermission(this) -> showStatus(
                L.t("⚠ පියවර ගණන් වෙන්නේ නැහැ. මෙතන ඔබලා \"Physical activity\" permission එක Allow කරන්න.", "⚠ Steps are not being counted. Tap here and allow \"Physical activity\" permission.")
            ) {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
            StepStore.prefs(this).getBoolean(StepStore.KEY_SENSOR_MISSING, false) -> showStatus(
                L.t("⚠ මේ ෆෝන් එකේ පියවර sensor එකක් නැහැ. ඒ නිසා පියවර ගණන් කරන්න බැහැ.", "⚠ This phone has no step sensor, so steps cannot be counted."), null
            )
            !ignoringBattery() -> showStatus(
                L.t("ඉඟිය: මෙතන ඔබලා \"Allow\" තෝරන්න. එතකොට screen එක off වුණත් ගණන් කිරීම නවතින්නේ නැහැ.", "Tip: tap here and choose \"Allow\" so counting never stops when the screen is off.")
            ) {
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                } catch (e: Exception) {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
            else -> status.visibility = View.GONE
        }

        // last 7 days
        val vals = IntArray(7)
        val labels = Array(7) { "" }
        var reached = 0
        for (i in 0 until 7) {
            val day = today.minusDays((6 - i).toLong())
            vals[i] = StepStore.steps(this, day)
            labels[i] = if (L.en) day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US) else SI_DAYS[day.dayOfWeek.value - 1]
            if (vals[i] >= goal) reached++
        }
        chart.set(vals, labels, goal)
        val total = vals.sum()
        weekText.text = L.t("මුළු", "Total") + " ${StepStore.fmt(total)}  ·  " + L.t("සාමාන්‍ය", "Average") + " ${StepStore.fmt(total / 7)}/" + L.t("දවසට", "day") + "  ·  " + L.t("ඉලක්කයට ආපු", "Goal reached") + " $reached/7"

        // history list
        history.removeAllViews()
        val f = if (L.en) DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US) else DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
        var any = false
        for (i in 0 until 30) {
            val day = today.minusDays(i.toLong())
            val s = StepStore.steps(this, day)
            if (s == 0 && i != 0) continue
            any = true
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(9), 0, dp(9))
            }
            row.addView(label(if (i == 0) L.t("අද", "Today") else day.format(f), 14f, fg).apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            val done = s >= goal
            row.addView(label(StepStore.fmt(s) + if (done) "  ✓" else "", 14f, if (done) green else sub, done))
            history.addView(row)
        }
        if (!any) history.addView(label(L.t("තාම පියවර නැහැ.", "No steps yet."), 14f, sub))
    }

    private fun showStatus(msg: String, click: (() -> Unit)?) {
        status.text = msg
        status.visibility = View.VISIBLE
        status.setOnClickListener(if (click == null) null else View.OnClickListener { click() })
    }

    // ---------- settings ----------

    private fun numberField(box: LinearLayout, title: String, value: Int): EditText {
        box.addView(label(title, 13f, sub).apply { setPadding(0, dp(10), 0, 0) })
        val e = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(value.toString())
            setTextColor(fg)
        }
        box.addView(e)
        return e
    }

    private fun openSettings() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(6), dp(22), 0)
        }
        val g = numberField(box, L.t("දවසේ ඉලක්කය (පියවර)", "Daily goal (steps)"), StepStore.goal(this))
        val h = numberField(box, L.t("උස (cm)", "Height (cm)"), StepStore.heightCm(this))
        val w = numberField(box, L.t("බර (kg)", "Weight (kg)"), StepStore.weightKg(this))
        val a = numberField(box, L.t("වයස", "Age"), StepStore.age(this))
        val maleBox = android.widget.CheckBox(this).apply {
            text = L.t("පිරිමි", "Male"); setTextColor(fg); isChecked = StepStore.male(this@MainActivity)
        }
        box.addView(maleBox)
        box.addView(label(L.t("භාෂාව / Language", "Language / භාෂාව"), 13f, sub).apply { setPadding(0, dp(14), 0, 0) })
        val langGroup = android.widget.RadioGroup(this).apply { orientation = android.widget.RadioGroup.HORIZONTAL }
        val siBtn = android.widget.RadioButton(this).apply { text = "සිංහල"; setTextColor(fg); id = View.generateViewId() }
        val enBtn = android.widget.RadioButton(this).apply { text = "English"; setTextColor(fg); id = View.generateViewId() }
        langGroup.addView(siBtn); langGroup.addView(enBtn)
        langGroup.check(if (L.en) enBtn.id else siBtn.id)
        box.addView(langGroup)

        AlertDialog.Builder(this)
            .setTitle(L.t("සැකසුම් (Settings)", "Settings"))
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val goal = g.text.toString().toIntOrNull()?.coerceIn(500, 100_000) ?: StepStore.goal(this)
                val height = h.text.toString().toIntOrNull()?.coerceIn(80, 250) ?: StepStore.heightCm(this)
                val weight = w.text.toString().toIntOrNull()?.coerceIn(20, 250) ?: StepStore.weightKg(this)
                val age = a.text.toString().toIntOrNull()?.coerceIn(10, 110) ?: StepStore.age(this)
                val weightChanged = weight != StepStore.weightKg(this)
                StepStore.prefs(this).edit()
                    .putInt(StepStore.KEY_GOAL, goal)
                    .putInt(StepStore.KEY_HEIGHT, height)
                    .putInt(StepStore.KEY_WEIGHT, weight)
                    .putInt(StepStore.KEY_AGE, age)
                    .putBoolean(StepStore.KEY_MALE, maleBox.isChecked)
                    .apply()
                if (weightChanged) HealthStore.setWeight(this, LocalDate.now(), weight.toDouble())
                val wantEn = langGroup.checkedRadioButtonId == enBtn.id
                if (wantEn != L.en) {
                    L.set(this, wantEn)
                    Notifs.update(this)
                    recreate()
                    return@setPositiveButton
                }
                Notifs.update(this)
                refresh()
            }
            .setNegativeButton(L.t("අවලංගු", "Cancel"), null)
            .show()
    }
}
