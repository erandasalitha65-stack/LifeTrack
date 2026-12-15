package lk.lifetrack.app

import java.util.Locale
import java.time.format.DateTimeFormatter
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
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.time.LocalDate

/** Type in lab report results, see the latest values (in range or not) and how they changed. */
class ReportsActivity : Activity() {

    private val bg = Ui.BG
    private val card = Ui.CARD
    private val fg = Ui.FG
    private val sub = Ui.SUB
    private val accent = Ui.PEACH
    private val green = Ui.GREEN
    private val orange = Ui.ORANGE

    private lateinit var latestBox: LinearLayout
    private lateinit var reportsBox: LinearLayout

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        L.load(this)
        builtEn = L.en
        Ui.window(this)
        setContentView(buildUi())
    }

    private var builtEn = false

    override fun onResume() {
        super.onResume()
        if (builtEn != L.en) { recreate(); return }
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
        header.addView(Ui.back(this))
        header.addView(label(L.t("වෛද්‍ය වාර්තා", "Medical reports"), 22f, fg, true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        header.addView(Ui.outlineButton(this, "📄 PDF") { PdfReport.ask(this) })
        header.addView(label("📋", 22f, fg).apply {
            setPadding(dp(12), dp(4), dp(4), dp(4)); setOnClickListener { testsDialog() }
        })
        root.addView(header)

        root.addView(label(L.t("+  අලුත් වාර්තාවක් එකතු කරන්න", "+  Add a new report"), 18f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(16))
            background = Ui.gradient(this@ReportsActivity, 16)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
            setOnClickListener { chooseGroups() }
        })

        root.addView(label(L.t("📄  PDF / ඡායාරූපයෙන් තනියම කියවන්න", "📄  Read from PDF / photo"), 16f, fg, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(14))
            background = GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadius = dp(16).toFloat(); setStroke(dp(1), Ui.CARD2) }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
            setOnClickListener { chooseSource() }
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

        root.addView(label(L.medNote() + "\n" + L.t("ප්‍රතිඵල ගැන වෛද්‍යවරයාගෙන් අහන්න.", "Ask your doctor about your results."), 12f, Ui.ORANGE).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) }
        })
        root.addView(label("Eranda Salitha · Sri Lanka", 12f, Ui.SUB).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        })
        return Ui.page(this, ScrollView(this).apply { addView(root) }, Ui.Tab.REPORTS)
    }

    private fun statusColor(s: Int?) = when (s) { 0 -> green; null -> fg; else -> orange }
    private fun statusTag(s: Int?) = when (s) { 1 -> L.t("  ↑ වැඩියි", "  ↑ high"); -1 -> L.t("  ↓ අඩුයි", "  ↓ low"); else -> "" }

    private fun refresh() {
        val tests = ReportStore.tests(this)
        val reports = ReportStore.reports(this)

        // latest values, grouped
        latestBox.removeAllViews()
        var any = false
        val link = FoodLink.on(this)
        var linkShown = false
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
                if (link) FoodLink.line(this, t, date)?.let { left.addView(label(it, 11f, Ui.PEACH)); linkShown = true }
                row.addView(left)
                row.addView(label(value + statusTag(st), 16f, statusColor(st), true))
                latestBox.addView(row)
            }
        }
        if (linkShown) latestBox.addView(label(FoodLink.note(), 11f, sub).apply { setPadding(0, dp(10), 0, 0) })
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
        val link = FoodLink.on(this) && FoodLink.rule(t) != null
        val lines = h.joinToString(if (link) "\n\n" else "\n") { (d, v) ->
            val st = ReportStore.status(t, v)
            "$d      $v ${t.unit}${statusTag(st)}" +
                (if (link) FoodLink.line(this, t, d)?.let { "\n      $it" } ?: "" else "")
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(4), dp(22), 0)
        }
        box.addView(label(L.t("සාමාන්‍ය පරාසය", "Normal range") + ": ${ReportStore.rangeText(t)} ${t.unit}", 13f, sub))
        // trend chart, oldest → newest, green band = normal range
        val nums = h.reversed().mapNotNull { (d, v) -> ReportStore.number(v)?.let { d to it.toFloat() } }
        if (nums.size >= 2) {
            val chart = CurveChartView(this).apply {
                heightDp = 170
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
            }
            val shortDate = { d: String -> try { LocalDate.parse(d).format(DateTimeFormatter.ofPattern("M/d/yy", Locale.US)) } catch (e: Exception) { d } }
            chart.set(
                listOf(CurveChartView.Series(nums.map { it.second }, Ui.PURPLE, Ui.PEACH)),
                nums.map { shortDate(it.first) },
                low = t.low.takeIf { !it.isNaN() }?.toFloat(),
                high = t.high.takeIf { !it.isNaN() }?.toFloat(),
                tooltip = h.first().second + " " + t.unit
            )
            box.addView(chart)
        }
        box.addView(label(lines, 14f, fg).apply { setPadding(0, dp(12), 0, 0); setLineSpacing(0f, 1.3f) })
        if (link) box.addView(label(FoodLink.note(), 12f, sub).apply { setPadding(0, dp(12), 0, 0) })
        AlertDialog.Builder(this)
            .setTitle(t.name)
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(L.t("හරි", "OK"), null)
            .show()
    }

    // ---------- read a report from PDF files or photos ----------

    private var photoUri: Uri? = null
    private val REQ_FILES = 51
    private val REQ_CAMERA = 52

    private fun chooseSource() {
        AlertDialog.Builder(this)
            .setTitle(L.t("වාර්තාව කොහෙන්ද?", "Where is the report?"))
            .setItems(arrayOf(
                L.t("📄 PDF / ඡායාරූප files තෝරන්න (කීපයක් වුණත්)", "📄 Choose PDF / photo files (one or more)"),
                L.t("📷 Camera එකෙන් ඡායාරූපයක් ගන්න", "📷 Take a photo")
            )) { _, w ->
                if (w == 0) {
                    try {
                        val i = Intent(Intent.ACTION_GET_CONTENT).apply {
                            type = "*/*"
                            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/pdf", "image/*"))
                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                            addCategory(Intent.CATEGORY_OPENABLE)
                        }
                        startActivityForResult(i, REQ_FILES)
                    } catch (e: Exception) {
                        msg(L.t("Files open කරන්න බැරි වුණා.", "Could not open files."))
                    }
                } else {
                    try {
                        val dir = File(cacheDir, "labels").apply { mkdirs() }
                        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", File(dir, "report.jpg"))
                        photoUri = uri
                        startActivityForResult(
                            Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, uri)
                                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION),
                            REQ_CAMERA
                        )
                    } catch (e: Exception) {
                        msg(L.t("Camera එක open කරන්න බැරි වුණා.", "Could not open the camera."))
                    }
                }
            }
            .setNegativeButton(L.t("අවලංගු", "Cancel"), null)
            .show()
    }

    private fun msg(m: String) {
        AlertDialog.Builder(this).setMessage(m).setPositiveButton(L.t("හරි", "OK"), null).show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uris = mutableListOf<Uri>()
        if (requestCode == REQ_CAMERA) photoUri?.let { uris += it }
        if (requestCode == REQ_FILES) {
            val clip = data?.clipData
            if (clip != null) {
                for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
            } else {
                data?.data?.let { uris.add(it) }
            }
        }
        if (uris.isNotEmpty()) readReports(uris)
    }

    /** PDF page -> picture, so scanned PDFs can be read too. */
    private fun pdfPages(uri: Uri): List<Bitmap> {
        val out = mutableListOf<Bitmap>()
        val fd = contentResolver.openFileDescriptor(uri, "r") ?: return out
        fd.use {
            PdfRenderer(it).use { pdf ->
                for (i in 0 until minOf(pdf.pageCount, 6)) {
                    pdf.openPage(i).use { page ->
                        val scale = 1800f / page.width
                        val bmp = Bitmap.createBitmap((page.width * scale).toInt(), (page.height * scale).toInt(), Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        out += bmp
                    }
                }
            }
        }
        return out
    }

    private fun readReports(uris: List<Uri>) {
        val wait = AlertDialog.Builder(this)
            .setMessage(L.t("📖 වාර්තා කියවමින්... (${uris.size})", "📖 Reading reports... (${uris.size})"))
            .setCancelable(false).show()
        val tests = ReportStore.tests(this)
        Thread {
            val values = mutableMapOf<Long, String>()
            var date: LocalDate? = null
            var failed = 0
            val ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            for (u in uris) {
                try {
                    val type = contentResolver.getType(u) ?: ""
                    val images = if (type.contains("pdf") || u.toString().lowercase().endsWith(".pdf"))
                        pdfPages(u).map { InputImage.fromBitmap(it, 0) }
                    else listOf(InputImage.fromFilePath(this, u))
                    for (img in images) {
                        val text = Tasks.await(ocr.process(img))
                        if (date == null) date = ReportReader.findDate(text.text)
                        ReportReader.parse(text, tests, values)
                    }
                } catch (e: Exception) {
                    failed++
                }
            }
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                wait.dismiss()
                if (values.isEmpty()) {
                    msg(L.t("වාර්තාවේ පරීක්ෂණ අගයන් හොයාගන්න බැරි වුණා. ඡායාරූපය පැහැදිලිද බලන්න, නැත්නම් අතින් දාන්න.",
                        "Could not find test results. Check the photo is clear, or add them by hand."))
                    return@runOnUiThread
                }
                val found = ReportStore.Report(-1L, (date ?: LocalDate.now()).toString(), values)
                val groups = ReportStore.GROUPS.filter { g -> tests.any { it.group == g && values.containsKey(it.id) } }
                AlertDialog.Builder(this)
                    .setTitle(L.t("✅ අගයන් ${values.size}ක් හම්බ වුණා", "✅ Found ${values.size} results"))
                    .setMessage(L.t(
                        "දිනය: ${found.date}" + (if (date == null) " (හම්බ වුණේ නැහැ, අද දිනය දැම්මා)" else "") +
                            (if (failed > 0) "\n⚠ files $failed ක් කියවන්න බැරි වුණා." else "") +
                            "\n\nඊළඟ පිටුවේ හැම අගයක්ම කඩදාසිය එක්ක සසඳලා, වැරදි ඒවා හදලා Save කරන්න.",
                        "Date: ${found.date}" + (if (date == null) " (not found, today used)" else "") +
                            (if (failed > 0) "\n⚠ $failed file(s) could not be read." else "") +
                            "\n\nOn the next page, check every value against the paper, fix any mistakes and Save."
                    ))
                    .setPositiveButton(L.t("ඊළඟ", "Next")) { _, _ -> reportForm(found, groups) }
                    .setNegativeButton(L.t("අවලංගු", "Cancel"), null)
                    .show()
            }
        }.start()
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
