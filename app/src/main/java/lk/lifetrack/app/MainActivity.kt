package lk.lifetrack.app

import android.Manifest
import android.app.Activity
import android.animation.ValueAnimator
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
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

class MainActivity : Activity() {

    private val bg = Ui.BG
    private val card = Ui.CARD
    private val fg = Ui.FG
    private val sub = Ui.SUB
    private val green = Ui.GREEN
    private val amber = Ui.ORANGE

    private lateinit var stepsText: TextView
    private lateinit var goalText: TextView
    private lateinit var dayText: TextView
    private lateinit var ecg: EcgView
    private lateinit var tileFood: TextView
    private lateinit var tileSleep: TextView
    private lateinit var tileReport: TextView
    private lateinit var status: TextView
    private lateinit var foodList: LinearLayout
    private lateinit var sleepBox: LinearLayout

    private var asked = false
    private var shownSteps = 0
    private var stepAnim: ValueAnimator? = null
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        // a step: only update the step numbers (fast); anything else: whole page
        if (key != null && (key.startsWith("live_") || key.startsWith("d_") || key == "last_raw" || key == "last_elapsed")) showSteps()
        else refresh()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.window(this)
        L.load(this)
        DefaultFoods.ensure(this)   // built-in Sri Lankan food list, the first time only
        builtEn = L.en
        setContentView(buildUi())
    }

    private var builtEn = false
    private var noticeOpen = false
    private var waterUpdate: () -> Unit = {}

    override fun onResume() {
        super.onResume()
        if (builtEn != L.en) { recreate(); return }
        StepStore.prefs(this).registerOnSharedPreferenceChangeListener(prefListener)
        // the important notice comes first, once; permissions are asked after "I understand"
        if (!Notice.accepted(this)) {
            if (!noticeOpen) { noticeOpen = true; Notice.show(this, true) { noticeOpen = false; ensurePermissions() } }
        } else ensurePermissions()
        refresh()
        showSleepCard()
    }

    /** Last night's sleep as one small row: confirm (✓), fix (✏️) or add. */
    private fun showSleepCard() {
        sleepBox.removeAllViews()
        val n = SleepStore.get(this, LocalDate.now())
        val openSleep = { go(SleepActivity::class.java) }
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.round(Ui.CARD, 16, this@MainActivity)
            setPadding(dp(10), dp(8), dp(8), dp(8))
            setOnClickListener { openSleep() }
        }
        row.addView(Ui.iconBox(this, R.drawable.ic_moon, Ui.VIOLET, 34, Ui.CARD2))
        val mid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(6), 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        row.addView(mid)
        fun pill(text: String, filled: Boolean, click: () -> Unit) = label(text, 13f, if (filled) Color.WHITE else fg, true).apply {
            gravity = Gravity.CENTER
            background = if (filled) Ui.gradient(this@MainActivity, 12) else Ui.round(Color.TRANSPARENT, 12, this@MainActivity, 1, Ui.CARD2)
            setPadding(dp(12), 0, dp(12), 0)
            layoutParams = LinearLayout.LayoutParams(-2, dp(34)).apply { marginStart = dp(6) }
            setOnClickListener { click() }
        }
        if (n == null) {
            mid.addView(label(L.t("ඊයේ රෑ නින්ද", "Last night's sleep"), 12f, sub))
            mid.addView(label(L.t("සටහනක් නැහැ", "Not recorded"), 14f, fg, true))
            row.addView(pill(L.t("+ දාන්න", "+ Add"), true, openSleep))
        } else {
            mid.addView(label("${SleepStore.timeOf(n.start)} → ${SleepStore.timeOf(n.end)}", 14f, fg, true).apply { setSingleLine() })
            mid.addView(label(SleepStore.short(n.minutes) + if (n.ok) "  ✓" else L.t("  ·  හරිද?", "  ·  right?"), 12f,
                if (n.ok) Ui.GREEN else Ui.ORANGE))
            if (!n.ok) {
                row.addView(pill("✓", true) { n.ok = true; SleepStore.save(this, n); showSleepCard() })
                row.addView(pill("✏️", false, openSleep))
            } else {
                row.addView(Ui.icon(this, R.drawable.ic_chev, Ui.SUB, 18))
            }
        }
        sleepBox.addView(row)
    }

    override fun onPause() {
        StepStore.prefs(this).unregisterOnSharedPreferenceChangeListener(prefListener)
        LifeWidget.updateAll(this)   // water / sleep may have changed in the app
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
        // smart GPS walks: ask once at the first start (can be changed in Settings)
        val p = StepStore.prefs(this)
        if (WalkStore.gpsEnabled(this) && !granted(Manifest.permission.ACCESS_FINE_LOCATION) && !p.getBoolean("loc_asked", false)) {
            p.edit().putBoolean("loc_asked", true).apply()
            need += Manifest.permission.ACCESS_FINE_LOCATION
            need += Manifest.permission.ACCESS_COARSE_LOCATION
        }
        if (need.isNotEmpty() && !asked) {
            asked = true
            requestPermissions(need.toTypedArray(), 1)
        } else {
            StepService.start(this)
            SleepStore.register(this)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        StepService.start(this)
        SleepStore.register(this)
        refresh()
    }

    private fun ignoringBattery(): Boolean =
        getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    // ---------- UI ----------

    private fun label(t: String, size: Float, color: Int, bold: Boolean = false) = Ui.text(this, t, size, color, bold)

    private fun go(c: Class<*>) = startActivity(Intent(this, c))

    private fun tile(res: Int, tint: Int, sub: String, onClick: () -> Unit): Pair<LinearLayout, TextView> {
        val v = label("—", 16f, fg, true)
        val box = Ui.card(this, 12).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(5); marginEnd = dp(5) }
            addView(Ui.icon(this@MainActivity, res, tint, 18))
            addView(v.apply { setPadding(0, dp(6), 0, dp(2)) })
            addView(label(sub, 11f, this@MainActivity.sub))
            setOnClickListener { onClick() }
        }
        return box to v
    }

    private fun buildUi(): View {
        val frame = FrameLayout(this).apply { setBackgroundColor(bg) }
        frame.addView(BlobView(this).apply { layoutParams = FrameLayout.LayoutParams(-1, dp(460)) })

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(18), dp(22), dp(110))
        }

        // header
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)) })
        header.addView(label("LifeTrack", 18f, fg, true).apply {
            gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            contentDescription = L.t("සැකසුම්", "Settings")
            isClickable = true
            setOnClickListener { openSettings() }
            addView(android.widget.ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.ic_settings); setColorFilter(fg, android.graphics.PorterDuff.Mode.SRC_IN)
                layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)
            })
        })
        root.addView(header)

        // title
        root.addView(label(L.t("අද දවස", "Today"), 22f, fg, true).apply { setPadding(0, dp(14), 0, 0) })
        dayText = label("", 12f, sub).apply { setPadding(0, dp(2), 0, dp(14)) }
        root.addView(dayText)

        // glass card with today's steps and the heart line
        val glass = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.argb(150, 39, 44, 58)); cornerRadius = dp(22).toFloat()
                setStroke(dp(1), Color.argb(42, 255, 255, 255))
            }
            layoutParams = LinearLayout.LayoutParams(-1, dp(220))
            clipToOutline = true
            setOnClickListener { go(InsightsActivity::class.java) }
        }
        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(20), dp(22), 0)
        }
        val topRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        topRow.addView(label(L.t("අද පියවර", "TODAY"), 12f, Color.argb(190, 236, 236, 242)).apply {
            letterSpacing = 0.15f; layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        topRow.addView(label("STEPS", 13f, fg, true).apply { letterSpacing = 0.1f })
        inner.addView(topRow)
        stepsText = label("0", 40f, fg, true).apply { setPadding(0, dp(16), 0, 0); letterSpacing = 0.03f }
        inner.addView(stepsText)
        goalText = label("", 12f, Color.argb(190, 236, 236, 242))
        inner.addView(goalText)
        glass.addView(inner)
        ecg = EcgView(this).apply { layoutParams = FrameLayout.LayoutParams(-1, dp(78), Gravity.BOTTOM).apply { bottomMargin = dp(4) } }
        glass.addView(ecg)
        root.addView(glass)

        // three small tiles
        val tiles = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14); marginStart = -dp(5); marginEnd = -dp(5) }
        }
        val (t1, v1) = tile(R.drawable.ic_food, Ui.PEACH, L.t("කාපු kcal", "kcal eaten")) { go(FoodActivity::class.java) }; tileFood = v1
        val (t2, v2) = tile(R.drawable.ic_moon, Ui.VIOLET, L.t("ඊයේ නින්ද", "last night")) { go(SleepActivity::class.java) }; tileSleep = v2
        val (t3, v3) = tile(R.drawable.ic_doc, Ui.GREEN, L.t("අලුත් වාර්තාව", "latest report")) { go(ReportsActivity::class.java) }; tileReport = v3
        tiles.addView(t1); tiles.addView(t2); tiles.addView(t3)
        root.addView(tiles)

        // water
        val (wCard, wUpdate) = WaterStore.card(this, { LocalDate.now() })
        wCard.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
        root.addView(wCard)
        waterUpdate = wUpdate

        // warnings (permission, battery)
        status = label("", 13f, amber).apply {
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = Ui.round(Color.argb(26, 255, 183, 77), 16, this@MainActivity, 1, Color.argb(77, 255, 183, 77))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
            visibility = View.GONE
        }
        root.addView(status)

        // last night's sleep: one small row, above the food list
        sleepBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
        }
        root.addView(sleepBox)

        // today's food
        val fh = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(22) }
        }
        fh.addView(label(L.t("අද කාපු කෑම", "Eaten today"), 18f, fg, true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        fh.addView(label(L.t("+ එකතු කරන්න", "+ Add"), 13f, Ui.PEACH).apply {
            setPadding(dp(8), dp(8), 0, dp(2)); setOnClickListener { go(FoodActivity::class.java) }
        })
        root.addView(fh)
        foodList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(foodList)

        root.addView(label(L.medNote(), 11f, Ui.ORANGE).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(22) }
        })
        root.addView(label("LifeTrack · Eranda Salitha · Sri Lanka", 11f, sub).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        })

        frame.addView(ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(root)
            layoutParams = FrameLayout.LayoutParams(-1, -1)
        })
        frame.addView(Ui.bottomNav(this, Ui.Tab.HOME))
        return frame
    }

    /** Step numbers only (called on every step). */
    private fun showSteps() {
        if (!::stepsText.isInitialized) return
        val steps = StepStore.today(this)
        val goal = StepStore.goal(this)
        ecg.onSteps(steps)
        stepAnim?.cancel()
        val from = shownSteps
        stepAnim = ValueAnimator.ofInt(from, steps).apply {
            duration = if (steps - from > 50) 700 else 250
            addUpdateListener { stepsText.text = StepStore.fmt(it.animatedValue as Int) }
            start()
        }
        shownSteps = steps
        goalText.text = L.t("ඉලක්කය ", "Goal ") + StepStore.fmt(goal) + "  ·  " +
            String.format(Locale.US, "%.1f", StepStore.kmOn(this, java.time.LocalDate.now(), steps)) + L.t(" කි.මී.", " km") + "  ·  " +
            "${Math.round(StepStore.kcalOn(this, java.time.LocalDate.now(), steps))} kcal"
        val pct = if (goal > 0) steps * 100 / goal else 0
        dayText.text = if (pct >= 100) L.t("ඉලක්කය සම්පූර්ණයි!", "Goal reached!") else L.t("ඉලක්කයෙන් $pct% ක් ඉවරයි", "$pct% of your goal")
    }

    private fun refresh() {
        if (!::stepsText.isInitialized) return
        val today = LocalDate.now()
        showSteps()

        val entries = FoodStore.entries(this, today)
        val ft = FoodStore.totals(entries)
        waterUpdate()
        tileFood.text = StepStore.fmt(Math.round(ft[0]).toInt())
        val night = SleepStore.get(this, today)
        tileSleep.text = night?.let { SleepStore.short(it.minutes) } ?: "—"
        val lastRep = ReportStore.reports(this).lastOrNull()
        tileReport.text = lastRep?.date?.let {
            try { LocalDate.parse(it).format(DateTimeFormatter.ofPattern("d MMM", Locale.US)) } catch (e: Exception) { it }
        } ?: "—"

        // food list: newest first, up to 8, then a link to the rest
        foodList.removeAllViews()
        if (entries.isEmpty()) {
            foodList.addView(label(L.t("තාම කිසිම දෙයක් දාලා නැහැ.", "Nothing added yet."), 13f, sub).apply { setPadding(0, dp(12), 0, 0) })
        }
        val tints = intArrayOf(Ui.ORANGE, Ui.PEACH, Ui.GREEN, Ui.VIOLET)
        entries.takeLast(8).reversed().forEachIndexed { i, e ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(12), 0, 0)
                setOnClickListener { go(FoodActivity::class.java) }
            }
            row.addView(Ui.iconBox(this, R.drawable.ic_food, tints[i % tints.size]))
            val mid = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), 0, dp(8), 0)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            mid.addView(label(e.show(), 15f, fg, true))
            val amount = if (e.per100) (FoodStore.countText(e)?.let { "$it  ·  " } ?: "") + "${Math.round(e.qty * 100)} ${e.unit}" else "× ${e.qty}"
            mid.addView(label((if (e.time.isNotEmpty()) L.time(e.time) + "  ·  " else "") + amount, 12f, sub))
            row.addView(mid)
            val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
            right.addView(label("${Math.round(e.kcal * e.qty)}", 15f, fg, true).apply { gravity = Gravity.END })
            right.addView(label("kcal", 11f, sub).apply { gravity = Gravity.END })
            row.addView(right)
            foodList.addView(row)
        }
        if (entries.size > 8) {
            foodList.addView(label(L.t("තව කෑම ${entries.size - 8}ක් · සියල්ල බලන්න ›", "${entries.size - 8} more · see all ›"), 13f, Ui.PEACH).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(14), 0, dp(4))
                setOnClickListener { go(FoodActivity::class.java) }
            })
        }

        // warnings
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
    }

    private fun showStatus(msg: String, click: (() -> Unit)?) {
        status.text = msg
        status.visibility = View.VISIBLE
        status.setOnClickListener(if (click == null) null else View.OnClickListener { click() })
    }

    // ---------- settings ----------

    private fun openSettings() = startActivity(Intent(this, SettingsActivity::class.java))
}
