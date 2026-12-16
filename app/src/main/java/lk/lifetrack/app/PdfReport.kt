package lk.lifetrack.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Handler
import android.os.Looper
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A printable A4 PDF of the user's data, shared with the normal Android share screen. */
object PdfReport {

    enum class Part { SUMMARY, LABS, WEIGHT, FOOD_DAYS, FOOD_TABLE }

    // ---------- the "what to put in the PDF" window ----------

    fun ask(a: Activity, only: Part? = null) {
        if (only != null) { make(a, 30, setOf(only)); return }
        val d = a.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(6), dp(22), 0) }
        box.addView(Ui.text(a, L.t("කාලය", "Period"), 12f, Ui.SUB))
        val rg = RadioGroup(a)
        val periods = listOf(7, 30, 90)
        val ids = periods.map { p ->
            RadioButton(a).apply { text = L.t("පසුගිය දවස් $p", "Last $p days"); setTextColor(Ui.FG); id = android.view.View.generateViewId() }
                .also { rg.addView(it) }.id
        }
        rg.check(ids[1])
        box.addView(rg)
        box.addView(Ui.text(a, L.t("ඇතුළත් කරන්න", "Include"), 12f, Ui.SUB).apply { setPadding(0, dp(12), 0, 0) })
        val names = mapOf(
            Part.SUMMARY to L.t("දවසින් දවස සාරාංශය (පියවර, කැලරි, නින්ද, වතුර)", "Day by day summary (steps, calories, sleep, water)"),
            Part.LABS to L.t("වෛද්‍ය වාර්තා ප්‍රතිඵල", "Medical report results"),
            Part.WEIGHT to L.t("බර සහ BMI", "Weight and BMI"),
            Part.FOOD_DAYS to L.t("කාපු කෑම (දවසින් දවස)", "Food eaten (each day)"),
            Part.FOOD_TABLE to L.t("කෑම වගුව (100g ට)", "Food table (per 100 g)")
        )
        val checks = Part.values().associateWith { p ->
            CheckBox(a).apply { text = names[p]; setTextColor(Ui.FG); isChecked = p != Part.FOOD_TABLE }.also { box.addView(it) }
        }
        AlertDialog.Builder(a)
            .setTitle(L.t("📄 PDF වාර්තාව", "📄 PDF report"))
            .setView(android.widget.ScrollView(a).apply { addView(box) })
            .setPositiveButton(L.t("හදන්න", "Make")) { _, _ ->
                val days = periods[ids.indexOf(rg.checkedRadioButtonId).coerceAtLeast(0)]
                val parts = checks.filter { it.value.isChecked }.keys
                if (parts.isNotEmpty()) make(a, days, parts)
            }
            .setNegativeButton(L.t("අවලංගු", "Cancel"), null)
            .show()
    }

    private fun make(a: Activity, days: Int, parts: Set<Part>) {
        val wait = AlertDialog.Builder(a).setMessage(L.t("PDF හදනවා...", "Making the PDF...")).setCancelable(false).show()
        Thread {
            val file = try { build(a, days, parts) } catch (e: Exception) { null }
            Handler(Looper.getMainLooper()).post {
                wait.dismiss()
                if (file == null) {
                    AlertDialog.Builder(a).setMessage(L.t("PDF හදන්න බැරි වුණා.", "Could not make the PDF.")).setPositiveButton("OK", null).show()
                    return@post
                }
                val uri = FileProvider.getUriForFile(a, "${a.packageName}.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                a.startActivity(Intent.createChooser(send, L.t("PDF එක යවන්න / Save", "Share / save the PDF")))
            }
        }.start()
    }

    // ---------- drawing the pages ----------

    private const val W = 595   // A4 in points
    private const val H = 842
    private const val M = 40f   // margin

    private class Writer(val c: Context, val title: String, val sub: String) {
        val doc = PdfDocument()
        var page: PdfDocument.Page? = null
        lateinit var cv: Canvas
        var y = 0f
        var pageNo = 0
        val accent = Color.parseColor("#9B4F96")
        val dark = Color.parseColor("#222222")
        val grey = Color.parseColor("#6B6F7B")
        val line = Paint().apply { color = Color.parseColor("#DDDDE3"); strokeWidth = 0.7f }
        val band = Paint().apply { color = Color.parseColor("#F4F2F7") }

        fun tp(size: Float, color: Int = dark, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size; this.color = color
            typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
        }

        fun newPage() {
            finishPage()
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create())
            cv = page!!.canvas
            y = M
            if (pageNo == 1) {
                text(title, 20f, accent, true)
                text(sub, 10f, grey)
                y += 8f
            }
        }

        fun finishPage() {
            page?.let {
                val p = tp(8f, grey)
                cv.drawText("LifeTrack · Eranda Salitha · Sri Lanka", M, H - 20f, p)
                val n = "$pageNo"
                cv.drawText(n, W - M - p.measureText(n), H - 20f, p)
                doc.finishPage(it)
            }
            page = null
        }

        fun room(h: Float) { if (page == null || y + h > H - 44f) newPage() }

        fun layout(s: String, size: Float, color: Int, bold: Boolean, width: Float): StaticLayout =
            StaticLayout.Builder.obtain(s, 0, s.length, tp(size, color, bold), width.toInt().coerceAtLeast(10))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).build()

        fun text(s: String, size: Float = 10f, color: Int = dark, bold: Boolean = false) {
            val l = layout(s, size, color, bold, W - 2 * M)
            room(l.height.toFloat())
            cv.save(); cv.translate(M, y); l.draw(cv); cv.restore()
            y += l.height + 3f
        }

        fun heading(s: String) {
            room(40f)
            y += 10f
            text(s, 14f, accent, true)
            cv.drawLine(M, y, W - M, y, line)
            y += 6f
        }

        /** A table; widths are fractions of the page width. The header repeats on new pages. */
        fun table(head: List<String>, widths: List<Float>, rows: List<List<String>>, alignRightFrom: Int = 1) {
            val total = W - 2 * M
            val cols = widths.map { it * total }
            fun drawRow(cells: List<String>, bold: Boolean, shade: Boolean) {
                val ls = cells.mapIndexed { i, s -> layout(s, 8.5f, if (bold) grey else dark, bold, cols[i] - 6f) }
                val h = (ls.maxOf { it.height } + 6).toFloat()
                room(h)
                if (shade) cv.drawRect(M, y, W - M, y + h, band)
                var x = M
                ls.forEachIndexed { i, l ->
                    val tx = if (i >= alignRightFrom) x + cols[i] - 3f - l.getLineWidth(0) else x + 3f
                    cv.save(); cv.translate(tx, y + 3f); l.draw(cv); cv.restore()
                    x += cols[i]
                }
                y += h
                cv.drawLine(M, y, W - M, y, line)
            }
            room(40f)
            drawRow(head, true, false)
            rows.forEachIndexed { i, r ->
                val before = pageNo
                room(16f)
                if (pageNo != before) drawRow(head, true, false)
                drawRow(r, false, i % 2 == 1)
            }
            y += 6f
        }

        fun save(f: File) {
            finishPage()
            f.outputStream().use { doc.writeTo(it) }
            doc.close()
        }
    }

    private fun n0(v: Double) = StepStore.fmt(Math.round(v).toInt())
    private fun n1(v: Double): String = if (v == Math.floor(v)) v.toLong().toString() else String.format(Locale.US, "%.1f", v)

    fun build(c: Context, days: Int, parts: Set<Part>): File {
        val today = LocalDate.now()
        val from = today.minusDays((days - 1).toLong())
        val df = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
        val dShort = DateTimeFormatter.ofPattern("EEE d MMM", Locale.US)
        val onlyTable = parts == setOf(Part.FOOD_TABLE)
        val w = Writer(
            c,
            if (onlyTable) L.t("LifeTrack - කෑම වගුව", "LifeTrack - Food table") else L.t("LifeTrack - සෞඛ්‍ය වාර්තාව", "LifeTrack - Health report"),
            if (onlyTable) L.t("හැදුවේ: ${today.format(df)}", "Made on ${today.format(df)}")
            else L.t("${from.format(df)} සිට ${today.format(df)} දක්වා (දවස් $days)", "${from.format(df)} to ${today.format(df)} ($days days)") +
                "   ·   " + L.t("උස", "Height") + " ${StepStore.heightCm(c)} cm   ·   " + L.t("වයස", "Age") + " ${StepStore.age(c)}"
        )
        w.newPage()
        val dates = (0 until days).map { today.minusDays(it.toLong()) }   // newest first

        if (Part.SUMMARY in parts) {
            w.heading(L.t("දවසින් දවස සාරාංශය", "Day by day summary"))
            val rows = dates.map { d ->
                val st = StepStore.steps(c, d)
                val fe = FoodStore.entries(c, d)
                val ft = FoodStore.totals(fe)
                val sl = SleepStore.get(c, d)
                val wa = WaterStore.total(c, d)
                listOf(
                    d.format(dShort),
                    StepStore.fmt(st),
                    String.format(Locale.US, "%.1f", StepStore.kmOn(c, d, st)),
                    if (fe.isEmpty()) "-" else n0(ft[0]),
                    n0(StepStore.burnedOn(c, d, st)),
                    if (fe.isEmpty()) "-" else n0(ft[1]),
                    if (fe.isEmpty()) "-" else n0(ft[4]),
                    if (wa > 0) WaterStore.fmtL(wa) else "-",
                    sl?.let { SleepStore.short(it.minutes) } ?: "-"
                )
            }
            w.table(
                listOf(L.t("දිනය", "Date"), L.t("පියවර", "Steps"), "km", L.t("කාපු kcal", "Eaten kcal"), L.t("වියදම් kcal", "Used kcal"),
                    L.t("ප්‍රෝටීන් g", "Protein g"), L.t("සීනි g", "Sugar g"), L.t("වතුර", "Water"), L.t("නින්ද", "Sleep")),
                listOf(0.16f, 0.10f, 0.07f, 0.11f, 0.11f, 0.11f, 0.09f, 0.11f, 0.14f), rows
            )
            // averages
            val stepAvg = dates.sumOf { StepStore.steps(c, it) } / days
            val foodDays = dates.filter { it != today && FoodStore.entries(c, it).isNotEmpty() }
            val sleeps = dates.mapNotNull { SleepStore.get(c, it)?.minutes }
            var s = L.t("සාමාන්‍යය: පියවර ${StepStore.fmt(stepAvg)} / දවසට", "Averages: ${StepStore.fmt(stepAvg)} steps a day")
            if (foodDays.isNotEmpty()) {
                val k = foodDays.sumOf { FoodStore.totals(FoodStore.entries(c, it))[0] } / foodDays.size
                val p = foodDays.sumOf { FoodStore.totals(FoodStore.entries(c, it))[1] } / foodDays.size
                s += L.t("   ·   කැලරි ${n0(k)}   ·   ප්‍රෝටීන් ${n0(p)} g", "   ·   ${n0(k)} kcal   ·   protein ${n0(p)} g")
            }
            if (sleeps.isNotEmpty()) s += L.t("   ·   නින්ද ", "   ·   sleep ") + SleepStore.short(sleeps.sum() / sleeps.size)
            w.text(s, 9f, w.grey)
        }

        if (Part.LABS in parts) {
            w.heading(L.t("වෛද්‍ය වාර්තා ප්‍රතිඵල", "Medical report results"))
            val tests = ReportStore.tests(c)
            val reports = ReportStore.reports(c)
            val rows = mutableListOf<List<String>>()
            val link = FoodLink.on(c)
            var linkShown = false
            for (g in ReportStore.GROUPS) for (t in tests.filter { it.group == g }) {
                val h = ReportStore.history(reports, t.id)
                if (h.isEmpty()) continue
                val last = h.takeLast(4).reversed().joinToString("\n") { (d, v) ->
                    val st = ReportStore.status(t, v)
                    "$d:  $v" + when (st) { 1 -> "  ↑"; -1 -> "  ↓"; else -> "" } +
                        (if (link) FoodLink.line(c, t, d)?.let { linkShown = true; "\n   $it" } ?: "" else "")
                }
                rows += listOf(L.pick(t.name), "${ReportStore.rangeText(t)} ${t.unit}".trim(), last)
            }
            if (rows.isEmpty()) w.text(L.t("තාම වාර්තා නැහැ.", "No reports yet."), 10f, w.grey)
            else {
                w.table(listOf(L.t("පරීක්ෂණය", "Test"), L.t("සාමාන්‍ය පරාසය", "Normal range"), L.t("ප්‍රතිඵල (අලුත්ම මුලින්)", "Results (newest first)")),
                    listOf(0.34f, 0.26f, 0.40f), rows, alignRightFrom = 9)
                w.text(L.t("↑ = පරාසයට වැඩි   ↓ = පරාසයට අඩු", "↑ = above range   ↓ = below range"), 8.5f, w.grey)
                if (linkShown) w.text(FoodLink.note(), 8.5f, w.grey)
            }
        }

        if (Part.WEIGHT in parts) {
            w.heading(L.t("බර සහ BMI", "Weight and BMI"))
            val ws = HealthStore.weights(c).reversed()
            if (ws.isEmpty()) w.text(L.t("තාම බර දාලා නැහැ.", "No weight added yet."), 10f, w.grey)
            else w.table(listOf(L.t("දිනය", "Date"), "kg", "BMI"), listOf(0.4f, 0.3f, 0.3f),
                ws.take(30).map { (d, kg) -> listOf(d.format(df), n1(kg), String.format(Locale.US, "%.1f", HealthStore.bmi(c, kg))) })
        }

        if (Part.FOOD_DAYS in parts) {
            w.heading(L.t("කාපු කෑම", "Food eaten"))
            var any = false
            for (d in dates) {
                val fe = FoodStore.entries(c, d)
                if (fe.isEmpty()) continue
                any = true
                val ft = FoodStore.totals(fe)
                w.room(50f)
                w.text(d.format(dShort) + "   ·   ${n0(ft[0])} kcal   ·   " + L.t("ප්‍රෝටීන්", "protein") + " ${n0(ft[1])} g   ·   " +
                    L.t("සීනි", "sugar") + " ${n0(ft[4])} g", 10.5f, w.dark, true)
                w.table(listOf(L.t("වෙලාව", "Time"), L.t("කෑම", "Food"), L.t("ප්‍රමාණය", "Amount"), "kcal", L.t("ප්‍රෝටීන් g", "Protein g")),
                    listOf(0.14f, 0.42f, 0.16f, 0.13f, 0.15f),
                    fe.map { e ->
                        listOf(if (e.time.isNotEmpty()) L.time(e.time) else "", e.show(),
                            if (e.per100) "${n1(Math.round(e.qty * 1000) / 10.0)} ${e.unit}" else "× ${n1(e.qty)}",
                            n0(e.kcal * e.qty), n0(e.protein * e.qty))
                    }, alignRightFrom = 2)
            }
            if (!any) w.text(L.t("මේ කාලයේ කෑම දාලා නැහැ.", "No food added in this period."), 10f, w.grey)
        }

        if (Part.FOOD_TABLE in parts) {
            w.heading(L.t("කෑම වගුව (100g / 100ml ට)", "Food table (per 100 g / 100 ml)"))
            val foods = FoodStore.foods(c).filter { it.per100 }
            if (foods.isEmpty()) w.text(L.t("කෑම වගුව හිස්.", "The food table is empty."), 10f, w.grey)
            else w.table(
                listOf(L.t("කෑම", "Food"), L.t("ඒකකය", "Unit"), "kcal", L.t("ප්‍රෝටීන්", "Protein"), L.t("කාබෝ", "Carbs"), L.t("මේදය", "Fat"), L.t("සීනි", "Sugar"), L.t("තන්තු", "Fibre"), "GI"),
                listOf(0.28f, 0.07f, 0.09f, 0.09f, 0.09f, 0.09f, 0.09f, 0.1f, 0.1f),
                foods.map { listOf(it.show(), it.unit, n1(it.kcal), n1(it.protein), n1(it.carbs), n1(it.fat), n1(it.sugar),
                    n1(it.fibre), if (it.gi.isNaN()) "–" else n1(it.gi)) },
                alignRightFrom = 2
            )
        }

        if (!onlyTable) {
            w.y += 6f
            w.text(L.medNote(), 8.5f, w.grey)
        }

        val dir = File(c.cacheDir, "exports").apply { mkdirs() }
        val f = File(dir, (if (onlyTable) "LifeTrack-food-table-" else "LifeTrack-report-") + today.format(df) + ".pdf")
        w.save(f)
        return f
    }
}
