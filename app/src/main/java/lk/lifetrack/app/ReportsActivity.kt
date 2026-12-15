package lk.lifetrack.app

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate

/** Type in lab report results, see the latest values (in range or not) and how they changed. */
class ReportsActivity : Activity() {

    private val bg = Color.parseColor("#101418")
    private val card = Color.parseColor("#1B2128")
    private val fg = Color.parseColor("#ECEFF1")
    private val sub = Color.parseColor("#90A4AE")
    private val accent = Color.parseColor("#4FC3F7")
    private val green = Color.parseColor("#66BB6A")
    private val orange = Color.parseColor("#FFB74D")

    private lateinit var latestBox: LinearLayout
    private lateinit var reportsBox: LinearLayout

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        L.load(this)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        setContentView(buildUi())
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun label(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private fun cardBox(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = GradientDrawable().apply { setColor(card); cornerRadius = dp(18).toFloat() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
    }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(label("‹", 30f, fg).apply { setPadding(dp(4), 0, dp(14), 0); setOnClickListener { finish() } })
        header.addView(label(L.t("වෛද්‍ය වාර්තා", "Medical reports"), 22f, fg, true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        header.addView(label("📋", 22f, fg).apply {
            setPadding(dp(12), dp(4), dp(4), dp(4)); setOnClickListener { testsDialog() }
        })
        root.addView(header)

        root.addView(label(L.t("+  අලුත් වාර්තාවක් එකතු කරන්න", "+  Add a new report"), 18f, Color.parseColor("#0B1A22"), true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(16))
            background = GradientDrawable().apply { setColor(accent); cornerRadius = dp(16).toFloat() }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
            setOnClickListener { chooseGroups() }
        })

        val latest = cardBox()
        latest.addView(label(L.t("අලුත්ම ප්‍රතිඵල", "Latest results"), 16f, fg, true))
        latest.addView(label(L.t("කොළ = සාමාන්‍ය පරාසයේ   ·   තැඹිලි = පරාසයෙන් පිට", "Green = in normal range   ·   Orange = outside range"), 12f, sub).apply { setPadding(0, dp(4), 0, 0) })
        latestBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        latest.addView(latestBox)
        root.addView(latest)

        val reps = cardBox()
        reps.addView(label(L.t("වාර්තා (දිනය අනුව)", "Reports (by date)"), 16f, fg, true))
        reportsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        reps.addView(reportsBox)
        root.addView(reps)

        root.addView(label(L.t("මෙම අගයන් තොරතුරු සඳහා පමණි. ප්‍රතිඵල ගැන වෛද්‍යවරයාගෙන් අහන්න.", "For information only. Ask your doctor about your results."), 12f, sub).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) }
        })
        root.addView(label("Eranda Salitha · Sri Lanka", 12f, Color.parseColor("#546E7A")).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        })
        return ScrollView(this).apply { setBackgroundColor(bg); isFillViewport = true; addView(root) }
    }

    private fun statusColor(s: Int?) = when (s) { 0 -> green; null -> fg; else -> orange }
    private fun statusTag(s: Int?) = when (s) { 1 -> L.t("  ↑ වැඩියි", "  ↑ high"); -1 -> L.t("  ↓ අඩුයි", "  ↓ low"); else -> "" }

    private fun refresh() {
        val tests = ReportStore.tests(this)
        val reports = ReportStore.reports(this)

        // latest values, grouped
        latestBox.removeAllViews()
        var any = false
        for (g in ReportStore.GROUPS) {
            val inGroup = tests.filter { it.group == g && ReportStore.history(reports, it.id).isNotEmpty() }
            if (inGroup.isEmpty()) continue
            any = true
            latestBox.addView(label(L.pick(g), 14f, accent, true).apply { setPadding(0, dp(14), 0, dp(2)) })
            for (t in inGroup) {
                val h = ReportStore.history(reports, t.id)
                val (date, value) = h.last()
                val st = ReportStore.status(t, value)
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(8), 0, dp(8))
                    setOnClickListener { historyDialog(t) }
                }
                val left = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                }
                left.addView(label(t.name, 15f, fg))
                var info = L.t("පරාසය", "Range") + " ${ReportStore.rangeText(t)} ${t.unit}   ·   $date"
                if (h.size >= 2) info += "   ·   " + L.t("කලින්", "Before") + ": ${h[h.size - 2].second}"
                left.addView(label(info, 11f, sub))
                row.addView(left)
                row.addView(label(value + statusTag(st), 16f, statusColor(st), true))
                latestBox.addView(row)
            }
        }
        if (!any) latestBox.addView(label(L.t("තාම වාර්තා නැහැ. උඩ තියෙන බොත්තමෙන් එකතු කරන්න.", "No reports yet. Add one with the button above."), 14f, sub).apply {
            setPadding(0, dp(12), 0, 0)
        })

        // reports by date (newest first)
        reportsBox.removeAllViews()
        for (r in reports.reversed()) {
            val out = r.values.count { (id, v) ->
                val t = tests.firstOrNull { it.id == id }
                t != null && (ReportStore.status(t, v) ?: 0) != 0
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, dp(10))
                setOnClickListener { reportOptions(r) }
            }
            row.addView(label("📄  ${r.date}", 15f, fg).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            row.addView(label(
                L.t("පරීක්ෂණ", "Tests") + " ${r.values.size}" + if (out > 0) "  ·  $out " + L.t("පිට", "outside") else "",
                13f, if (out > 0) orange else sub
            ))
            reportsBox.addView(row)
        }
        if (reports.isEmpty()) reportsBox.addView(label("—", 14f, sub).apply { setPadding(0, dp(10), 0, 0) })
    }

    // ---------- add / edit a report ----------

    private fun chooseGroups() {
        val groups = ReportStore.GROUPS.toTypedArray()
        val shownGroups = groups.map { L.pick(it) }.toTypedArray()
        val checked = BooleanArray(groups.size)
        AlertDialog.Builder(this)
            .setTitle(L.t("මොන පරීක්ෂණද?", "Which tests?"))
            .setMultiChoiceItems(shownGroups, checked) { _, i, on -> checked[i] = on }
            .setPositiveButton(L.t("ඊළඟ", "Next")) { _, _ ->
                val chosen = groups.filterIndexed { i, _ -> checked[i] }
                if (chosen.isNotEmpty()) reportForm(null, chosen)
            }
            .setNegativeButton(L.t("අවලංගු", "Cancel"), null)
            .show()
    }

    private fun reportForm(existing: ReportStore.Report?, groups: List<String>) {
        val tests = ReportStore.tests(this).filter { it.group in groups }
        var date = existing?.date ?: LocalDate.now().toString()

        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(6), dp(22), dp(6)) }
        val dateView = label("📅  $date   " + L.t("(වෙනස් කරන්න ඔබන්න)", "(tap to change)"), 15f, accent, true).apply { setPadding(0, dp(6), 0, dp(10)) }
        dateView.setOnClickListener {
            val d = LocalDate.parse(date)
            DatePickerDialog(this, { _, y, m, day ->
                date = LocalDate.of(y, m + 1, day).toString()
                dateView.text = "📅  $date   " + L.t("(වෙනස් කරන්න ඔබන්න)", "(tap to change)")
            }, d.year, d.monthValue - 1, d.dayOfMonth).show()
        }
        box.addView(dateView)
        box.addView(label(L.t("ඔයාගේ වාර්තාවේ තියෙන අගයන් විතරක් දාන්න. අනිත් ඒවා හිස්ව තියන්න.", "Enter only the values on your report. Leave the others empty."), 12f, sub))

        val fields = mutableMapOf<Long, EditText>()
        for (g in groups) {
            val inGroup = tests.filter { it.group == g }
            if (inGroup.isEmpty()) continue
            box.addView(label(L.pick(g), 14f, accent, true).apply { setPadding(0, dp(14), 0, 0) })
            for (t in inGroup) {
                box.addView(label("${t.name}  (${t.unit})   [${ReportStore.rangeText(t)}]", 12f, sub).apply {
                    setPadding(0, dp(8), 0, 0)
                })
                val e = EditText(this).apply {
                    setTextColor(fg)
                    inputType = InputType.TYPE_CLASS_TEXT   // allows "<0.03" or ">90"
                    setText(existing?.values?.get(t.id) ?: "")
                }
                box.addView(e)
                fields[t.id] = e
            }
        }

        AlertDialog.Builder(this)
            .setTitle(if (existing == null) L.t("අලුත් වාර්තාව", "New report") else L.t("වාර්තාව වෙනස් කරන්න", "Edit report"))
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Save") { _, _ ->
                val all = ReportStore.reports(this)
                val target = all.firstOrNull { it.id == existing?.id }
                    ?: ReportStore.Report((all.maxOfOrNull { it.id } ?: 0L) + 1L, date, mutableMapOf()).also { all += it }
                target.date = date
                for ((id, e) in fields) {
                    val s = e.text.toString().trim()
                    if (s.isEmpty()) target.values.remove(id) else target.values[id] = s
                }
                if (target.values.isEmpty()) all.remove(target)
                ReportStore.saveReports(this, all)
                refresh()
            }
            .setNegativeButton(L.t("අවලංගු", "Cancel"), null)
            .show()
    }

    private fun reportOptions(r: ReportStore.Report) {
        AlertDialog.Builder(this)
            .setTitle("📄  ${r.date}")
            .setItems(arrayOf(L.t("බලන්න / වෙනස් කරන්න", "View / edit"), L.t("මකන්න", "Delete"))) { _, w ->
                if (w == 0) {
                    val tests = ReportStore.tests(this)
                    val groups = ReportStore.GROUPS.filter { g ->
                        tests.any { it.group == g && r.values.containsKey(it.id) }
                    }
                    reportForm(r, groups.ifEmpty { ReportStore.GROUPS })
                } else {
                    AlertDialog.Builder(this)
                        .setTitle(L.t("${r.date} වාර්තාව මකන්නද?", "Delete the ${r.date} report?"))
                        .setPositiveButton(L.t("මකන්න", "Delete")) { _, _ ->
                            val all = ReportStore.reports(this)
                            all.removeAll { it.id == r.id }
                            ReportStore.saveReports(this, all)
                            refresh()
                        }
                        .setNegativeButton(L.t("එපා", "No"), null)
                        .show()
                }
            }
            .setNegativeButton(L.t("වසන්න", "Close"), null)
            .show()
    }

    private fun historyDialog(t: ReportStore.Test) {
        val h = ReportStore.history(ReportStore.reports(this), t.id).reversed()
        val lines = h.joinToString("\n") { (d, v) ->
            val st = ReportStore.status(t, v)
            "$d      $v ${t.unit}${statusTag(st)}"
        }
        AlertDialog.Builder(this)
            .setTitle(t.name)
            .setMessage(L.t("සාමාන්‍ය පරාසය", "Normal range") + ": ${ReportStore.rangeText(t)} ${t.unit}\n\n$lines")
            .setPositiveButton(L.t("හරි", "OK"), null)
            .show()
    }

    // ---------- tests list (names, units, ranges) ----------

    private fun testsDialog() {
        val tests = ReportStore.tests(this)
        val names = tests.map { "${it.name}   [${ReportStore.rangeText(it)}]" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(L.t("පරීක්ෂණ ලැයිස්තුව", "Test list"))
            .setItems(names) { _, i -> editTest(tests[i]) }
            .setPositiveButton(L.t("+ අලුත් පරීක්ෂණයක්", "+ New test")) { _, _ -> editTest(null) }
            .setNegativeButton(L.t("වසන්න", "Close"), null)
            .show()
    }

    private fun editTest(t: ReportStore.Test?) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(4), dp(22), 0) }
        fun field(title: String, value: String, number: Boolean): EditText {
            box.addView(label(title, 12f, sub).apply { setPadding(0, dp(8), 0, 0) })
            val e = EditText(this).apply {
                setText(value); setTextColor(fg)
                inputType = if (number) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                else InputType.TYPE_CLASS_TEXT
            }
            box.addView(e); return e
        }
        val n = field(L.t("පරීක්ෂණයේ නම", "Test name"), t?.name ?: "", false)
        val u = field(L.t("ඒකකය (mg/dL, g/dl ...)", "Unit (mg/dL, g/dl ...)"), t?.unit ?: "", false)
        val lo = field(L.t("අවම අගය (නැත්නම් හිස්ව තියන්න)", "Lowest normal value (or leave empty)"), t?.let { if (it.low.isNaN()) "" else ReportStore.n(it.low) } ?: "", true)
        val hi = field(L.t("උපරිම අගය (නැත්නම් හිස්ව තියන්න)", "Highest normal value (or leave empty)"), t?.let { if (it.high.isNaN()) "" else ReportStore.n(it.high) } ?: "", true)

        var group = t?.group ?: ReportStore.GROUPS.last()
        val groupView = label(L.t("කාණ්ඩය", "Group") + ": ${L.pick(group)}  ›", 14f, accent, true).apply { setPadding(0, dp(14), 0, dp(6)) }
        groupView.setOnClickListener {
            AlertDialog.Builder(this).setItems(ReportStore.GROUPS.map { L.pick(it) }.toTypedArray()) { _, i ->
                group = ReportStore.GROUPS[i]; groupView.text = L.t("කාණ්ඩය", "Group") + ": ${L.pick(group)}  ›"
            }.show()
        }
        box.addView(groupView)

        val b = AlertDialog.Builder(this)
            .setTitle(if (t == null) L.t("අලුත් පරීක්ෂණයක්", "New test") else L.t("පරීක්ෂණය වෙනස් කරන්න", "Edit test"))
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Save") { _, _ ->
                val name = n.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton
                val all = ReportStore.tests(this)
                val target = all.firstOrNull { it.id == t?.id }
                    ?: ReportStore.Test((all.maxOfOrNull { it.id } ?: 0L) + 1L, name, "", Double.NaN, Double.NaN, group)
                        .also { all += it }
                target.name = name
                target.unit = u.text.toString().trim()
                target.low = lo.text.toString().toDoubleOrNull() ?: Double.NaN
                target.high = hi.text.toString().toDoubleOrNull() ?: Double.NaN
                target.group = group
                ReportStore.saveTests(this, all)
                refresh()
            }
            .setNegativeButton(L.t("අවලංගු", "Cancel"), null)
        if (t != null) {
            b.setNeutralButton(L.t("මකන්න", "Delete")) { _, _ ->
                val all = ReportStore.tests(this)
                all.removeAll { it.id == t.id }
                ReportStore.saveTests(this, all)
                refresh()
            }
        }
        b.show()
    }
}
