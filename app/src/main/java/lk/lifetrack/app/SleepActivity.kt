package lk.lifetrack.app

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

/** Sleep: last night (guessed, then confirmed), going-to-sleep / woke-up buttons, last 7 nights. */
class SleepActivity : Activity() {

    private val bg = Ui.BG
    private val card = Ui.CARD
    private val fg = Ui.FG
    private val sub = Ui.SUB
    private val accent = Ui.VIOLET
    private val green = Ui.GREEN
    private val orange = Ui.ORANGE
    private val SI_DAYS = arrayOf("සඳු", "අඟ", "බදා", "බ්‍රහ", "සිකු", "සෙන", "ඉරි")

    private lateinit var content: LinearLayout

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun t(si: String, en: String) = L.t(si, en)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        L.load(this)
        builtEn = L.en
        Ui.window(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(24)) }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(Ui.back(this))
        header.addView(label(t("🌙 නින්ද", "🌙 Sleep"), 22f, fg, true))
        root.addView(header)
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(content)
        root.addView(label(t("ෆෝන් එක හෙලවෙන්නේ නැති කාලය, එළිය සහ screen එක off වෙලා තිබුණ කාලය අනුව Google services නින්ද අනුමාන කරනවා. ඒක වැරදි නම් හදන්න.",
            "Google services guess your sleep from when the phone is still, dark and the screen is off. Fix it if it is wrong."), 12f, sub).apply {
            gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) }
        })
        // is automatic sleep working? (permission, Google answer, last data)
        statusBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        root.addView(statusBox)
        root.addView(label("Eranda Salitha · Sri Lanka", 12f, Ui.SUB).apply {
            gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        })
        setContentView(Ui.page(this, ScrollView(this).apply { addView(root) }, Ui.Tab.SLEEP))
        SleepStore.register(this)
    }

    private var builtEn = false
    private lateinit var statusBox: LinearLayout

    private fun showStatus() {
        statusBox.removeAllViews()
        statusBox.addView(label(SleepStore.status(this), 12f, sub).apply { gravity = Gravity.CENTER })
        if (!SleepStore.permissionOk(this) && android.os.Build.VERSION.SDK_INT >= 29) {
            statusBox.addView(Ui.outlineButton(this, t("අවසරය දෙන්න", "Allow")) {
                requestPermissions(arrayOf(android.Manifest.permission.ACTIVITY_RECOGNITION), 7)
            }.apply { layoutParams = LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(8) } })
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        SleepStore.register(this)
        statusBox.postDelayed({ showStatus() }, 1500)   // Google answers after a moment
    }

    override fun onPause() {
        LifeWidget.updateAll(this)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (builtEn != L.en) { recreate(); return }
        refresh()
        showStatus()
        statusBox.postDelayed({ if (!isFinishing) showStatus() }, 1500)   // Google answers after a moment
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private fun cardBox(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = GradientDrawable().apply { setColor(card); cornerRadius = dp(18).toFloat() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
    }

    private fun button(text: String, filled: Boolean, onClick: () -> Unit) = label(text, 16f,
        if (filled) Color.WHITE else fg, true).apply {
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(13), dp(10), dp(13))
        background = if (filled) Ui.gradient(this@SleepActivity, 14) else GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadius = dp(14).toFloat(); setStroke(dp(1), Ui.CARD2) }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        setOnClickListener { onClick() }
    }

    private fun refresh() {
        content.removeAllViews()
        val today = LocalDate.now()

        // ----- last night -----
        val c1 = cardBox().apply { gravity = Gravity.CENTER_HORIZONTAL }
        c1.addView(label(t("ඊයේ රෑ නින්ද", "Last night"), 13f, sub).apply { gravity = Gravity.CENTER })
        val n = SleepStore.get(this, today)
        if (n == null) {
            c1.addView(label("—", 34f, fg, true).apply { gravity = Gravity.CENTER })
            c1.addView(label(t("තාම සටහනක් නැහැ. Google services නින්ද අනුමාන කරන්න දවසක් දෙකක් යන්න පුළුවන්. ඕනේ නම් අතින් දාන්න.",
                "No record yet. Google can take a day or two to start. You can add it by hand."), 12f, sub).apply { gravity = Gravity.CENTER })
            c1.addView(button(t("+ ඊයේ රෑ නින්ද දාන්න", "+ Add last night"), true) { editNight(null, today) })
        } else {
            c1.addView(label(SleepStore.duration(n.minutes), 30f, fg, true).apply { gravity = Gravity.CENTER })
            c1.addView(label("${SleepStore.timeOf(n.start)}  →  ${SleepStore.timeOf(n.end)}", 16f, accent).apply { gravity = Gravity.CENTER })
            c1.addView(label(
                if (n.src == "manual") t("✍ අතින් දාපු", "✍ Added by you")
                else if (n.ok) t("✓ තහවුරු කළා", "✓ Confirmed") else t("🤖 ස්වයංක්‍රීයව අනුමාන කළා", "🤖 Guessed automatically"),
                12f, if (n.ok) green else orange
            ).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) })
            if (!n.ok) {
                c1.addView(label(t("හරිද?", "Is this right?"), 15f, fg, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0) })
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(button(t("✓ හරි", "✓ Yes"), true) { n.ok = true; SleepStore.save(this, n); refresh() }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { topMargin = dp(8); marginEnd = dp(6) }
                })
                row.addView(button(t("✏️ හදන්න", "✏️ Fix"), false) { editNight(n, today) }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { topMargin = dp(8); marginStart = dp(6) }
                })
                c1.addView(row)
                c1.addView(label(t("නිදාගත්තේ නැහැ (මකන්න)", "I did not sleep then (delete)"), 13f, sub).apply {
                    gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0)
                    setOnClickListener { SleepStore.delete(this@SleepActivity, today); refresh() }
                })
            } else {
                c1.addView(label(t("වෙනස් කරන්න  ›", "Change  ›"), 13f, accent).apply {
                    gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0); setOnClickListener { editNight(n, today) }
                })
            }
        }
        content.addView(c1)

        // ----- buttons -----
        val pend = SleepStore.pendingStart(this)
        if (pend == null) {
            content.addView(button(t("😴  දැන් නිදාගන්නවා", "😴  Going to sleep now"), false) {
                SleepStore.startNow(this); refresh()
            })
        } else {
            content.addView(label(t("😴 ${SleepStore.timeOf(pend)} ඉඳන් නිදාගෙන", "😴 Asleep since ${SleepStore.timeOf(pend)}"), 14f, accent).apply {
                gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
            })
            content.addView(button(t("☀️  දැන් නැගිට්ටා", "☀️  I just woke up"), true) {
                val n2 = SleepStore.wakeNow(this)
                if (n2 == null) info(t("නින්ද විනාඩි 10ට වඩා අඩු නිසා සටහන් කළේ නැහැ.", "Less than 10 minutes, so not saved."))
                refresh()
            })
            content.addView(label(t("අවලංගු කරන්න", "Cancel"), 13f, sub).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0)
                setOnClickListener { SleepStore.cancelPending(this@SleepActivity); refresh() }
            })
        }

        // ----- last 7 nights -----
        val c2 = cardBox()
        c2.addView(label(t("පසුගිය රෑ 7", "Last 7 nights"), 16f, fg, true))
        val vals = IntArray(7)
        val labels = Array(7) { "" }
        for (i in 0 until 7) {
            val d = today.minusDays((6 - i).toLong())
            vals[i] = SleepStore.get(this, d)?.minutes ?: 0
            labels[i] = if (L.en) d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US) else SI_DAYS[d.dayOfWeek.value - 1]
        }
        val chart = CurveChartView(this).apply {
            heightDp = 170
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        val lastIdx = vals.indexOfLast { it > 0 }
        chart.set(
            listOf(CurveChartView.Series(vals.map { if (it > 0) it / 60f else null }, Ui.PURPLE, Ui.VIOLET)),
            labels.toList(), low = 7f, high = 9f,
            tooltip = if (lastIdx >= 0) String.format(Locale.US, "%.1f h", vals[lastIdx] / 60f) else null
        )
        c2.addView(chart)
        val have = vals.filter { it > 0 }
        if (have.isNotEmpty()) {
            val avg = have.sum() / have.size
            c2.addView(label(t("සාමාන්‍යය: ", "Average: ") + SleepStore.duration(avg) +
                "   ·   " + t("පැය 7ට අඩු රෑ: ", "Nights under 7 h: ") + "${have.count { it < 7 * 60 }}/${have.size}", 13f, sub).apply {
                setPadding(0, dp(8), 0, 0)
            })
        }
        c2.addView(label(t("කොළ තීරුව = පැය 7–9 (වැඩිහිටියන්ට සාමාන්‍යයෙන් ඕනේ ප්‍රමාණය)", "Green band = 7–9 h (what adults usually need)"), 11f, sub).apply {
            setPadding(0, dp(4), 0, 0)
        })
        content.addView(c2)

        // ----- list -----
        val c3 = cardBox()
        c3.addView(label(t("නින්ද ලැයිස්තුව (දවස් 14)", "Sleep list (14 days)"), 16f, fg, true))
        val list = SleepStore.nights(this, 14)
        if (list.isEmpty()) c3.addView(label("—", 14f, sub).apply { setPadding(0, dp(8), 0, 0) })
        for (x in list) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(9), 0, dp(9))
                setOnClickListener { editNight(x, x.wake) }
            }
            row.addView(label("${x.wake}   ${SleepStore.timeOf(x.start)} → ${SleepStore.timeOf(x.end)}", 14f, fg).apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            row.addView(label(SleepStore.short(x.minutes), 14f, if (x.minutes >= 7 * 60) green else orange, true))
            c3.addView(row)
        }
        c3.addView(button(t("+ වෙන දවසක නින්දක් දාන්න", "+ Add sleep for another day"), false) { pickDayThenEdit() })
        content.addView(c3)
    }

    private fun info(msg: String) {
        AlertDialog.Builder(this).setMessage(msg).setPositiveButton(t("හරි", "OK"), null).show()
    }

    private fun pickDayThenEdit() {
        val d = LocalDate.now()
        DatePickerDialog(this, { _, y, m, day ->
            val wake = LocalDate.of(y, m + 1, day)
            editNight(SleepStore.get(this, wake), wake)
        }, d.year, d.monthValue - 1, d.dayOfMonth).show()
    }

    /** Pick "went to sleep" and "woke up" times. Wake date = [wake]; sleep time after noon = the evening before. */
    private fun editNight(n: SleepStore.Night?, wake: LocalDate) {
        val s0 = n?.let { java.time.Instant.ofEpochMilli(it.start).atZone(java.time.ZoneId.systemDefault()).toLocalTime() } ?: LocalTime.of(22, 0)
        val e0 = n?.let { java.time.Instant.ofEpochMilli(it.end).atZone(java.time.ZoneId.systemDefault()).toLocalTime() } ?: LocalTime.of(6, 0)
        TimePickerDialog(this, { _, sh, sm ->
            TimePickerDialog(this, { _, eh, em ->
                val st = LocalTime.of(sh, sm)
                val et = LocalTime.of(eh, em)
                val startDay = if (st.isAfter(et)) wake.minusDays(1) else wake
                val s = SleepStore.millis(startDay, st)
                val e = SleepStore.millis(wake, et)
                if (e - s < 10 * 60000L) {
                    info(t("වෙලාවල් වැරදියි. ආයෙත් බලන්න.", "The times are not right. Please try again."))
                } else {
                    SleepStore.save(this, SleepStore.Night(wake, s, e, n?.src ?: "manual", true))
                    refresh()
                }
            }, e0.hour, e0.minute, false).apply { setTitle(t("☀️ නැගිට්ට වෙලාව", "☀️ Woke up at")) }.show()
        }, s0.hour, s0.minute, false).apply { setTitle(t("😴 නිදාගත්ත වෙලාව", "😴 Went to sleep at")) }.show()
    }
}
