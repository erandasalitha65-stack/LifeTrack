package lk.lifetrack.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The food list as a table: one row per food, values per 100 g / 100 ml.
 * Type straight into the cells, add rows, delete rows, then Save.
 */
class FoodTableActivity : Activity() {

    private fun dp(v: Int) = Ui.dp(this, v)
    private fun t(si: String, en: String) = L.t(si, en)

    /** One table row on screen. food == null means a new row. */
    private inner class Row(
        val food: FoodStore.Food?,
        val view: LinearLayout,
        val name: EditText,
        val unit: TextView,
        val nums: List<EditText>   // kcal, protein, carbs, fat, sugar
    ) {
        var unitValue = food?.unit ?: "g"
        var deleted = false
    }

    private val rows = mutableListOf<Row>()
    private lateinit var table: LinearLayout
    private lateinit var countText: TextView
    private var dirty = false

    // column widths (dp)
    private val wName = 160
    private val wUnit = 52
    private val wNum = 70
    private val wDel = 44

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        L.load(this)
        Ui.window(this)
        setContentView(build())
    }

    private fun build(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(16), dp(14), dp(40))
        }
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(Ui.iconBox(this, R.drawable.ic_back, Ui.FG, 40).apply { setOnClickListener { leave() } })
        head.addView(Ui.text(this, t("කෑම වගුව", "Food table"), 22f, Ui.FG, true).apply {
            setPadding(dp(14), 0, 0, 0); layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        head.addView(Ui.gradButton(this, t("සුරකින්න", "Save")) { save(true) })
        col.addView(head)

        // share the table / take one from someone else
        val io = LinearLayout(this).apply { setPadding(0, dp(12), 0, 0) }
        io.addView(Ui.outlineButton(this, t("⬆ Export / Share", "⬆ Export / Share")) { exportTable() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(6) }
        })
        io.addView(Ui.outlineButton(this, t("⬇ Import", "⬇ Import")) { pickImport() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(6) }
        })
        io.addView(Ui.outlineButton(this, "📄 PDF") {
            if (dirty && !save(false)) return@outlineButton
            PdfReport.ask(this, PdfReport.Part.FOOD_TABLE)
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f) })
        col.addView(io)

        col.addView(Ui.text(this, t(
            "හැම අගයක්ම 100g එකකට (බීම නම් 100ml එකකට). කොටුවක් ඔබලා කෙලින්ම ලියන්න. g / ml මාරු කරන්න ඒ කොටුව ඔබන්න. පේළියක් මකන්න ✕ ඔබන්න.",
            "All values are per 100 g (drinks: per 100 ml). Tap a cell and type. Tap g / ml to switch. Tap ✕ to delete a row."
        ), 12f, Ui.SUB).apply { setPadding(dp(2), dp(12), 0, dp(8)) })
        countText = Ui.text(this, "", 12f, Ui.SUB).apply { setPadding(dp(2), 0, 0, dp(8)) }
        col.addView(countText)

        table = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        table.addView(headerRow())
        val hs = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            background = Ui.round(Ui.CARD, 16, this@FoodTableActivity)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            addView(table)
        }
        col.addView(hs)

        for (f in FoodStore.foods(this)) addRow(f)
        if (rows.isEmpty()) repeat(3) { addRow(null) }

        col.addView(View(this), LinearLayout.LayoutParams(-1, dp(12)))
        col.addView(Ui.outlineButton(this, t("+ අලුත් පේළියක්", "+ New row")) {
            val r = addRow(null)
            r.name.requestFocus()
            dirty = true
        })
        col.addView(View(this), LinearLayout.LayoutParams(-1, dp(10)))
        col.addView(Ui.gradButton(this, t("සුරකින්න", "Save")) { save(true) })

        countRows()
        return ScrollView(this).apply {
            setBackgroundColor(Ui.BG); isFillViewport = true
            addView(col)
        }
    }

    private fun cellBg(): GradientDrawable = Ui.round(Ui.CARD2, 8, this)

    private fun headerRow(): View {
        val r = LinearLayout(this).apply { setPadding(0, dp(2), 0, dp(6)) }
        fun h(s: String, w: Int) = r.addView(Ui.text(this, s, 11f, Ui.SUB, true).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(w), -2).apply { marginEnd = dp(4) }
        })
        h(t("කෑමේ නම", "Food name"), wName)
        h(t("ඒකකය", "Unit"), wUnit)
        h("kcal", wNum)
        h(t("ප්‍රෝටීන් g", "Protein g"), wNum)
        h(t("කාබෝ g", "Carbs g"), wNum)
        h(t("මේදය g", "Fat g"), wNum)
        h(t("සීනි g", "Sugar g"), wNum)
        h("", wDel)
        return r
    }

    private fun num(v: Double): String =
        if (v == 0.0) "" else if (v == Math.floor(v)) v.toLong().toString() else String.format(java.util.Locale.US, "%.1f", v)

    private val watcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(s: Editable?) { dirty = true }
    }

    private fun cell(text: String, w: Int, number: Boolean): EditText = EditText(this).apply {
        setText(text)
        textSize = 14f
        setTextColor(Ui.FG)
        setHintTextColor(Color.argb(90, 236, 236, 242))
        background = cellBg()
        setPadding(dp(8), dp(8), dp(8), dp(8))
        setSingleLine()
        imeOptions = EditorInfo.IME_ACTION_NEXT
        if (number) {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            gravity = Gravity.CENTER
            hint = "0"
        } else {
            inputType = InputType.TYPE_CLASS_TEXT
            hint = t("නම", "name")
        }
        layoutParams = LinearLayout.LayoutParams(dp(w), dp(42)).apply { marginEnd = dp(4) }
        addTextChangedListener(watcher)
    }

    private fun addRow(f: FoodStore.Food?): Row {
        val v = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(3), 0, dp(3))
        }
        val name = cell(f?.let { (if (it.packaged) "📦 " else "") + it.name } ?: "", wName, false)
        if (f?.packaged == true) {
            // label foods keep their name and extra nutrients; the name is changed in the food diary
            name.isEnabled = false
            name.setTextColor(Ui.SUB)
        }
        val unit = Ui.text(this, f?.unit ?: "g", 14f, Ui.PEACH, true).apply {
            gravity = Gravity.CENTER
            background = cellBg()
            layoutParams = LinearLayout.LayoutParams(dp(wUnit), dp(42)).apply { marginEnd = dp(4) }
        }
        val nums = listOf(f?.kcal, f?.protein, f?.carbs, f?.fat, f?.sugar).map { cell(it?.let { x -> num(x) } ?: "", wNum, true) }
        val del = Ui.text(this, "✕", 16f, Ui.RED, true).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(wDel), dp(42))
        }
        v.addView(name); v.addView(unit); nums.forEach { v.addView(it) }; v.addView(del)
        val row = Row(f, v, name, unit, nums)
        if (f != null && !f.per100) {
            // very old per-serving food: show it, but say so
            unit.text = t("කොටස", "srv")
            unit.isEnabled = false
        }
        unit.setOnClickListener {
            row.unitValue = if (row.unitValue == "g") "ml" else "g"
            unit.text = row.unitValue
            dirty = true
        }
        del.setOnClickListener {
            val label = row.name.text.toString().trim()
            if (label.isEmpty() && row.food == null) { removeRow(row); return@setOnClickListener }
            AlertDialog.Builder(this)
                .setMessage(t("\"$label\" පේළිය මකන්නද?", "Delete the row \"$label\"?"))
                .setPositiveButton(t("මකන්න", "Delete")) { _, _ -> removeRow(row) }
                .setNegativeButton(t("එපා", "No"), null).show()
        }
        rows += row
        table.addView(v)
        countRows()
        return row
    }

    private fun removeRow(r: Row) {
        r.deleted = true
        table.removeView(r.view)
        dirty = true
        countRows()
    }

    private fun countRows() {
        if (!::countText.isInitialized) return
        val n = rows.count { !it.deleted && (it.food != null || it.name.text.isNotBlank()) }
        countText.text = t("කෑම $n ක්", "$n foods")
    }

    private fun d(e: EditText) = e.text.toString().replace(",", "").trim().toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0

    /** Write every row back to the food list. Returns false if something needs fixing. */
    private fun save(close: Boolean): Boolean {
        // a row with numbers but no name
        val noName = rows.firstOrNull { !it.deleted && it.food?.packaged != true && it.name.text.isBlank() && it.nums.any { n -> n.text.isNotBlank() } }
        if (noName != null) {
            noName.name.error = t("නම දාන්න", "Enter a name")
            noName.name.requestFocus()
            return false
        }
        val all = FoodStore.foods(this)
        val keep = mutableListOf<FoodStore.Food>()
        var next = FoodStore.nextId(all)
        for (r in rows) {
            if (r.deleted) continue
            val f = r.food?.let { old -> all.firstOrNull { it.id == old.id } }
            val nm = r.name.text.toString().removePrefix("📦 ").trim()
            if (f == null) {
                if (nm.isEmpty()) continue   // empty new row
                keep += FoodStore.Food(next++, nm, d(r.nums[0]), d(r.nums[1]), d(r.nums[2]), d(r.nums[3]), d(r.nums[4]),
                    per100 = true, unit = r.unitValue)
            } else {
                if (!f.packaged && nm.isNotEmpty()) {
                    if (nm != f.name) f.nameEn = ""   // renamed: the old English name no longer fits
                    f.name = nm
                }
                f.kcal = d(r.nums[0]); f.protein = d(r.nums[1]); f.carbs = d(r.nums[2]); f.fat = d(r.nums[3]); f.sugar = d(r.nums[4])
                if (f.per100) f.unit = r.unitValue
                keep += f
            }
        }
        // packets of deleted label foods go too
        val ids = keep.map { it.id }.toSet()
        FoodStore.saveFoods(this, keep)
        val packs = FoodStore.packs(this)
        if (packs.any { it.foodId !in ids }) FoodStore.savePacks(this, packs.filter { it.foodId in ids })
        dirty = false
        if (close) finish()
        return true
    }

    // ---------- export / import (CSV: opens in Excel too) ----------

    private val REQ_IMPORT = 61
    private val HEADER = listOf("name", "unit", "kcal", "protein", "carbs", "fat", "sugar", "name_en")

    private fun csv(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    private fun n(v: Double): String = if (v == Math.floor(v)) v.toLong().toString() else String.format(java.util.Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')

    private fun exportTable() {
        if (dirty && !save(false)) return
        val foods = FoodStore.foods(this).filter { it.per100 }
        if (foods.isEmpty()) {
            AlertDialog.Builder(this).setMessage(t("වගුවේ කෑම නැහැ.", "The table is empty.")).setPositiveButton(t("හරි", "OK"), null).show()
            return
        }
        val sb = StringBuilder("\uFEFF")   // so Excel reads Sinhala letters right
        sb.append(HEADER.joinToString(",")).append("\r\n")
        for (f in foods) {
            sb.append(listOf(csv(f.name), f.unit, n(f.kcal), n(f.protein), n(f.carbs), n(f.fat), n(f.sugar), csv(f.nameEn)).joinToString(","))
                .append("\r\n")
        }
        try {
            val dir = java.io.File(cacheDir, "exports").apply { mkdirs() }
            val file = java.io.File(dir, "LifeTrack-foods-${java.time.LocalDate.now()}.csv")
            file.writeText(sb.toString(), Charsets.UTF_8)
            val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                putExtra(android.content.Intent.EXTRA_SUBJECT, "LifeTrack food table")
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(android.content.Intent.createChooser(send, t("කෑම වගුව යවන්න", "Share the food table")))
        } catch (e: Exception) {
            AlertDialog.Builder(this).setMessage(t("Export කරන්න බැරි වුණා.", "Could not export.") + "\n" + e.message)
                .setPositiveButton(t("හරි", "OK"), null).show()
        }
    }

    private fun pickImport() {
        if (dirty && !save(false)) return
        val i = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "*/*"   // WhatsApp and Drive often send CSV files without a proper type
            putExtra(android.content.Intent.EXTRA_MIME_TYPES, arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/octet-stream", "application/vnd.ms-excel"))
        }
        try { startActivityForResult(i, REQ_IMPORT) } catch (e: Exception) { }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != REQ_IMPORT || resultCode != RESULT_OK || uri == null) return
        val text = try {
            contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
        } catch (e: Exception) { "" }
        importCsv(text.removePrefix("\uFEFF"))
    }

    /** Split one CSV line, with "quoted, values". */
    private fun splitCsv(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var q = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (q) {
                if (ch == '"' && i + 1 < line.length && line[i + 1] == '"') { cur.append('"'); i++ }
                else if (ch == '"') q = false
                else cur.append(ch)
            } else when (ch) {
                '"' -> q = true
                ',', ';', '\t' -> { out += cur.toString().trim(); cur.clear() }
                else -> cur.append(ch)
            }
            i++
        }
        out += cur.toString().trim()
        return out
    }

    /** Same name (or same English name) = replace its values. New name = add. Nothing is deleted. */
    private fun importCsv(text: String) {
        val all = FoodStore.foods(this)
        var next = FoodStore.nextId(all)
        var replaced = 0; var added = 0; var skipped = 0
        fun key(s: String) = s.trim().lowercase().replace(Regex("\\s+"), " ")
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val c = splitCsv(line)
            val name = c.getOrNull(0)?.removePrefix("📦 ")?.trim() ?: ""
            val kcal = c.getOrNull(2)?.replace(",", "")?.toDoubleOrNull()
            if (name.isEmpty() || kcal == null) { if (name.lowercase() != "name") skipped++; continue }   // header or broken row
            fun v(i: Int) = c.getOrNull(i)?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
            val unit = if (c.getOrNull(1)?.trim()?.lowercase() == "ml") "ml" else "g"
            val en = c.getOrNull(7)?.trim() ?: ""
            val same = all.firstOrNull { key(it.name) == key(name) || (en.isNotEmpty() && key(it.nameEn) == key(en)) }
            if (same != null) {
                same.kcal = kcal.coerceAtLeast(0.0); same.protein = v(3); same.carbs = v(4); same.fat = v(5); same.sugar = v(6)
                if (same.per100) same.unit = unit
                if (en.isNotEmpty()) same.nameEn = en
                same.per100 = true
                replaced++
            } else {
                all += FoodStore.Food(next++, name, kcal.coerceAtLeast(0.0), v(3), v(4), v(5), v(6), per100 = true, unit = unit, nameEn = en)
                added++
            }
        }
        if (replaced + added > 0) FoodStore.saveFoods(this, all)
        AlertDialog.Builder(this)
            .setTitle(t("Import කළා", "Imported"))
            .setMessage(
                if (replaced + added == 0) t("මේ file එකේ කෑම හම්බවුණේ නැහැ. LifeTrack එකෙන් export කරපු CSV file එකක් තෝරන්න.",
                    "No foods found in this file. Choose a CSV file exported from LifeTrack.")
                else t("අලුතින් එකතු වුණා: $added\nඑකම නමින් තිබුණු නිසා අගයන් මාරු වුණා: $replaced", "Added: $added\nReplaced (same name): $replaced") +
                    (if (skipped > 0) t("\nකියවන්න බැරි වුණු පේළි: $skipped", "\nRows that could not be read: $skipped") else "")
            )
            .setPositiveButton(t("හරි", "OK")) { _, _ -> recreate() }
            .setCancelable(false)
            .show()
    }

    private fun leave() {
        if (!dirty) { finish(); return }
        AlertDialog.Builder(this)
            .setMessage(t("වෙනස් කරපු දේවල් සුරකින්නද?", "Save your changes?"))
            .setPositiveButton(t("සුරකින්න", "Save")) { _, _ -> save(true) }
            .setNegativeButton(t("එපා", "Don't save")) { _, _ -> finish() }
            .setNeutralButton(t("අවලංගු", "Cancel"), null)
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = leave()
}
