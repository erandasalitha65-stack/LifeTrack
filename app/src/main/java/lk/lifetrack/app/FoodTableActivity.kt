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
 * With a long list only the first rows are built; the search box finds the rest.
 */
class FoodTableActivity : Activity() {

    private fun dp(v: Int) = Ui.dp(this, v)
    private fun t(si: String, en: String) = L.t(si, en)

    /** One table row on screen. food == null means a new row. */
    private inner class Row(
        val food: FoodStore.Food?,
        val view: LinearLayout,       // the numbers part (scrolls sideways)
        val nameView: LinearLayout,   // the name part (stays fixed on the left)
        val name: EditText,
        val unit: TextView,
        val nums: List<EditText>   // kcal, protein, carbs, fat, sat fat, sugar, fibre, GI, g in one piece
    ) {
        var unitValue = food?.unit ?: "g"
        var changed = false
    }

    private lateinit var allFoods: MutableList<FoodStore.Food>
    private val rowsById = HashMap<Long, Row>()
    private val newRows = mutableListOf<Row>()
    private val deletedIds = HashSet<Long>()
    private lateinit var table: LinearLayout     // numbers columns, scroll sideways
    private lateinit var nameCol: LinearLayout   // name column, stays in place
    private lateinit var moreBox: LinearLayout
    private lateinit var countText: TextView
    private var query = ""
    private var limit = PAGE
    private var dirty = false

    // column widths (dp)
    private val wName = 160
    private val wUnit = 52
    private val wNum = 70
    private val wDel = 44

    companion object {
        private const val PAGE = 60
        private const val ROW_H = 62    // dp; both halves of a row use it so they line up
        private const val HEAD_H = 30
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        L.load(this)
        Ui.window(this)
        allFoods = FoodStore.foods(this)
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
        // bring back the built-in Sri Lankan foods that are missing (the user's own values stay)
        col.addView(Ui.outlineButton(this, t("⟲ මුල් කෑම ලැයිස්තුවේ නැති ඒවා ආපහු දාන්න", "⟲ Add back missing built-in foods")) {
            if (dirty && !save(false)) return@outlineButton
            val n = try { DefaultFoods.restore(this) } catch (e: Exception) { -1 }
            AlertDialog.Builder(this)
                .setMessage(if (n < 0) t("බැරි වුණා.", "Could not do it.")
                    else t("කෑම $n ක් එකතු කළා. ඔයාගේ අගයන් වෙනස් වුණේ නැහැ.", "$n foods added. Your own values were not changed."))
                .setPositiveButton(t("හරි", "OK")) { _, _ -> recreate() }
                .show()
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(6) } })

        col.addView(Ui.text(this, t(
            "හැම අගයක්ම 100g එකකට (බීම නම් 100ml එකකට). කොටුවක් ඔබලා කෙලින්ම ලියන්න. g / ml මාරු කරන්න ඒ කොටුව ඔබන්න. පේළියක් මකන්න ✕ ඔබන්න. GI = ග්ලයිසමික් දර්ශකය (නොදන්නවා නම් හිස්ව තියන්න). \"1ක g\" = බිත්තරයක්, බිස්කට් එකක් වගේ එකක බර; ඒක දාපු කෑම කනකොට ගණනින් දාන්න පුළුවන්.",
            "All values are per 100 g (drinks: per 100 ml). Tap a cell and type. Tap g / ml to switch. Tap ✕ to delete a row. GI = glycaemic index (leave empty if not known). \"1 pc g\" = weight of one egg, biscuit ...; such foods can be added by count."
        ), 12f, Ui.SUB).apply { setPadding(dp(2), dp(12), 0, dp(8)) })

        // search: with a long list, find a food by Sinhala or English name
        val search = EditText(this).apply {
            hint = t("🔍 කෑමක් හොයන්න (සිංහල හෝ English නමින්)", "🔍 Search a food (Sinhala or English name)")
            textSize = 15f
            setTextColor(Ui.FG)
            setHintTextColor(Ui.SUB)
            background = cellBg()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString()?.trim() ?: ""
                    limit = PAGE
                    render()
                }
            })
        }
        col.addView(search, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

        countText = Ui.text(this, "", 12f, Ui.SUB).apply { setPadding(dp(2), 0, 0, dp(8)) }
        col.addView(countText)

        // the name column stays on the left; only the number columns scroll sideways
        nameCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        table = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val hs = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(table)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.round(Ui.CARD, 16, this@FoodTableActivity)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            addView(nameCol)
            addView(hs)
        }
        col.addView(grid)

        moreBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(moreBox)

        if (allFoods.isEmpty()) repeat(3) { newRows += makeRow(null) }

        col.addView(View(this), LinearLayout.LayoutParams(-1, dp(12)))
        col.addView(Ui.outlineButton(this, t("+ අලුත් පේළියක්", "+ New row")) {
            val r = makeRow(null)
            newRows += r
            nameCol.addView(r.nameView)
            table.addView(r.view)
            countRows()
            r.name.requestFocus()
            dirty = true
        })
        col.addView(View(this), LinearLayout.LayoutParams(-1, dp(10)))
        col.addView(Ui.gradButton(this, t("සුරකින්න", "Save")) { save(true) })

        render()
        return ScrollView(this).apply {
            setBackgroundColor(Ui.BG); isFillViewport = true
            addView(col)
        }
    }

    /** For search: small letters, single spaces, and no hidden joining marks (ක්‍ර / ක්ර type the same). */
    private fun key(s: String) = s.trim().lowercase().replace("\u200D", "").replace("\u200C", "").replace(Regex("\\s+"), " ")

    /** Show the rows that match the search (only the first [limit]), then the new rows. */
    private fun render() {
        table.removeAllViews()
        nameCol.removeAllViews()
        table.addView(headerRow())
        nameCol.addView(headerName())
        val q = key(query)
        val matches = allFoods.filter {
            it.id !in deletedIds && (q.isEmpty() || key(it.name).contains(q) || key(it.nameEn).contains(q) ||
                rowsById[it.id]?.name?.text?.toString()?.let { n -> key(n).contains(q) } == true)
        }
        for (f in matches.take(limit)) {
            val r = rowsById.getOrPut(f.id) { makeRow(f) }
            nameCol.addView(r.nameView)
            table.addView(r.view)
        }
        for (r in newRows) { nameCol.addView(r.nameView); table.addView(r.view) }

        moreBox.removeAllViews()
        val rest = matches.size - limit
        if (rest > 0) {
            moreBox.addView(Ui.text(this, t("තව කෑම $rest ක් තියෙනවා. උඩ search එකෙන් හොයන්න, නැත්නම්:",
                "$rest more foods. Search above, or:"), 12f, Ui.SUB).apply { setPadding(dp(2), dp(10), 0, dp(6)) })
            moreBox.addView(Ui.outlineButton(this, t("තව $PAGE ක් පෙන්වන්න", "Show $PAGE more")) {
                limit += PAGE
                render()
            })
        } else if (matches.isEmpty() && q.isNotEmpty()) {
            moreBox.addView(Ui.text(this, t("\"$query\" හම්බවුණේ නැහැ.", "No food called \"$query\"."), 12f, Ui.SUB)
                .apply { setPadding(dp(2), dp(10), 0, 0) })
        }
        countRows()
    }

    private fun cellBg(): GradientDrawable = Ui.round(Ui.CARD2, 8, this)

    private fun headerName(): View = Ui.text(this, t("කෑමේ නම", "Food name"), 11f, Ui.SUB, true).apply {
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(dp(wName), dp(HEAD_H)).apply { marginEnd = dp(4) }
    }

    private fun headerRow(): View {
        val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        r.layoutParams = LinearLayout.LayoutParams(-2, dp(HEAD_H))
        fun h(s: String, w: Int) = r.addView(Ui.text(this, s, 11f, Ui.SUB, true).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(w), -2).apply { marginEnd = dp(4) }
        })
        h(t("ඒකකය", "Unit"), wUnit)
        h("kcal", wNum)
        h(t("ප්‍රෝටීන් g", "Protein g"), wNum)
        h(t("කාබෝ g", "Carbs g"), wNum)
        h(t("මේදය g", "Fat g"), wNum)
        h(t("සං. මේදය g", "Sat fat g"), wNum)
        h(t("සීනි g", "Sugar g"), wNum)
        h(t("තන්තු g", "Fibre g"), wNum)
        h("GI", wNum)
        h(t("1ක g", "1 pc g"), wNum)
        h("", wDel)
        return r
    }

    private fun num(v: Double): String =
        if (v == 0.0 || v.isNaN()) "" else if (v == Math.floor(v)) v.toLong().toString() else String.format(java.util.Locale.US, "%.1f", v)

    private fun cell(text: String, w: Int, number: Boolean, onChange: () -> Unit): EditText = EditText(this).apply {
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
        // added after setText, so filling the row does not count as a change
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { onChange() }
        })
    }

    private fun makeRow(f: FoodStore.Food?): Row {
        val v = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-2, dp(ROW_H))
        }
        var row: Row? = null
        val changed = { row?.changed = true; dirty = true; countRows() }
        val name = cell(f?.let { (if (it.packaged) "📦 " else "") + it.name } ?: "", wName, false, changed)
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
        val values = listOf(f?.kcal, f?.protein, f?.carbs, f?.fat, f?.satFat, f?.sugar, f?.fibre, f?.gi, f?.piece)
        val nums = values.map { cell(it?.let { x -> num(x) } ?: "", wNum, true, changed) }
        nums[4].hint = "–"   // sat fat: empty = not known
        nums[7].hint = "–"   // GI: empty = not known
        nums[8].hint = "–"   // weight of one piece: empty = not counted
        val del = Ui.text(this, "✕", 16f, Ui.RED, true).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(wDel), dp(42))
        }
        v.addView(unit); nums.forEach { v.addView(it) }; v.addView(del)
        // name part: Sinhala name to type in, English name under it (helps to search and read)
        name.layoutParams = LinearLayout.LayoutParams(dp(wName), dp(38))
        val en = Ui.text(this, f?.nameEn ?: "", 11f, Ui.SUB).apply {
            setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(8), dp(1), dp(4), 0)
            layoutParams = LinearLayout.LayoutParams(dp(wName), -2)
            if (f?.nameEn.isNullOrEmpty()) visibility = View.GONE
        }
        val nv = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(dp(wName), dp(ROW_H)).apply { marginEnd = dp(4) }
            addView(name); addView(en)
        }
        val r = Row(f, v, nv, name, unit, nums)
        row = r
        if (f != null && !f.per100) {
            // very old per-serving food: show it, but say so
            unit.text = t("කොටස", "srv")
            unit.isEnabled = false
        }
        unit.setOnClickListener {
            r.unitValue = if (r.unitValue == "g") "ml" else "g"
            unit.text = r.unitValue
            r.changed = true
            dirty = true
        }
        del.setOnClickListener {
            val label = r.name.text.toString().trim()
            if (label.isEmpty() && r.food == null) { removeRow(r); return@setOnClickListener }
            AlertDialog.Builder(this)
                .setMessage(t("\"$label\" පේළිය මකන්නද?", "Delete the row \"$label\"?"))
                .setPositiveButton(t("මකන්න", "Delete")) { _, _ -> removeRow(r) }
                .setNegativeButton(t("එපා", "No"), null).show()
        }
        return r
    }

    private fun removeRow(r: Row) {
        if (r.food != null) deletedIds += r.food.id else newRows.remove(r)
        table.removeView(r.view)
        nameCol.removeView(r.nameView)
        dirty = true
        countRows()
    }

    private fun countRows() {
        if (!::countText.isInitialized) return
        val n = allFoods.count { it.id !in deletedIds } + newRows.count { it.name.text.isNotBlank() }
        countText.text = t("කෑම $n ක්", "$n foods")
    }

    private fun d(e: EditText) = e.text.toString().replace(",", "").trim().toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    private fun gi(e: EditText) = e.text.toString().replace(",", "").trim().toDoubleOrNull()?.takeIf { it > 0 } ?: Double.NaN

    /** Write the table back to the food list. Rows not built or not changed keep their values. */
    private fun save(close: Boolean): Boolean {
        val built = rowsById.values + newRows
        // a row with numbers but no name
        val noName = built.firstOrNull { it.food?.packaged != true && it.name.text.isBlank() && it.nums.any { n -> n.text.isNotBlank() } }
        if (noName != null) {
            if (noName.nameView.parent == null) { query = ""; render() }
            noName.name.error = t("නම දාන්න", "Enter a name")
            noName.name.requestFocus()
            return false
        }
        val keep = mutableListOf<FoodStore.Food>()
        var next = FoodStore.nextId(allFoods)
        for (f in allFoods) {
            if (f.id in deletedIds) continue
            val r = rowsById[f.id]
            if (r != null && r.changed) {
                val nm = r.name.text.toString().removePrefix("📦 ").trim()
                if (!f.packaged && nm.isNotEmpty()) {
                    if (nm != f.name) f.nameEn = ""   // renamed: the old English name no longer fits
                    f.name = nm
                }
                f.kcal = d(r.nums[0]); f.protein = d(r.nums[1]); f.carbs = d(r.nums[2]); f.fat = d(r.nums[3]); f.satFat = d(r.nums[4]); f.sugar = d(r.nums[5])
                f.fibre = d(r.nums[6]); f.gi = gi(r.nums[7]); f.piece = gi(r.nums[8])
                if (f.per100) f.unit = r.unitValue
                r.changed = false
            }
            keep += f
        }
        for (r in newRows) {
            val nm = r.name.text.toString().trim()
            if (nm.isEmpty()) continue   // empty new row
            keep += FoodStore.Food(next++, nm, d(r.nums[0]), d(r.nums[1]), d(r.nums[2]), d(r.nums[3]), d(r.nums[5]),
                per100 = true, unit = r.unitValue, gi = gi(r.nums[7]), piece = gi(r.nums[8])).apply { fibre = d(r.nums[6]); satFat = d(r.nums[4]) }
        }
        // packets of deleted label foods go too
        val ids = keep.map { it.id }.toSet()
        FoodStore.saveFoods(this, keep)
        val packs = FoodStore.packs(this)
        if (packs.any { it.foodId !in ids }) FoodStore.savePacks(this, packs.filter { it.foodId in ids })
        dirty = false
        if (close) { finish(); return true }
        // build the rows again from what was saved (new rows now have ids)
        allFoods = keep
        rowsById.clear(); newRows.clear(); deletedIds.clear()
        render()
        return true
    }

    // ---------- export / import (CSV: opens in Excel too) ----------

    private val REQ_IMPORT = 61
    private val HEADER = listOf("name", "unit", "kcal", "protein", "carbs", "fat", "sugar", "name_en", "fibre", "gi", "piece_g", "piece_name", "salt_f")

    /** Extra nutrients written as columns "key_unit" (from the Sri Lanka food tables). */
    private val EXTRA_COLS = listOf("sodium_mg", "potassium_mg", "calcium_mg", "iron_mg", "magnesium_mg", "zinc_mg",
        "sat_fat_g", "cholesterol_mg", "vit_a_ug", "vit_c_mg", "folate_ug")
    private val EXTRA_COL = Regex("^([a-z][a-z0-9_]*)_(mg|g|ug|mcg)$")
    private fun unitOf(u: String) = if (u == "ug" || u == "mcg") "µg" else u
    private fun colOf(n: FoodStore.Nutrient) = n.key + "_" + (if (n.unit == "µg") "ug" else n.unit)

    private fun csv(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' || it == ';' || it == '\t' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    private fun n(v: Double): String = if (v.isNaN()) "" else if (v == Math.floor(v)) v.toLong().toString() else String.format(java.util.Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')

    private fun exportTable() {
        if (dirty && !save(false)) return
        val foods = FoodStore.foods(this).filter { it.per100 }
        if (foods.isEmpty()) {
            AlertDialog.Builder(this).setMessage(t("වගුවේ කෑම නැහැ.", "The table is empty.")).setPositiveButton(t("හරි", "OK"), null).show()
            return
        }
        val sb = StringBuilder("﻿")   // so Excel reads Sinhala letters right
        sb.append((HEADER + EXTRA_COLS).joinToString(",")).append("\r\n")
        for (f in foods) {
            sb.append(listOf(csv(f.name), f.unit, n(f.kcal), n(f.protein), n(f.carbs), n(f.fat), n(f.sugar), csv(f.nameEn),
                n(f.fibre), n(f.gi), n(f.piece), csv(f.pieceName), n(f.saltF)).plus(
                    EXTRA_COLS.map { col -> f.extras.firstOrNull { colOf(it) == col }?.let { n(it.value) } ?: "" }
                ).joinToString(","))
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


    /** One food read from a CSV file. fibre / gi are null when the file has no such column. */
    private class In(
        val name: String, val unit: String, val kcal: Double, val protein: Double, val carbs: Double,
        val fat: Double, val sugar: Double, val en: String, val fibre: Double?, val gi: Double?,
        val piece: Double?, val pieceName: String,
        val extras: List<FoodStore.Nutrient>,
        val saltF: Double?
    )

    /** Read the file. Columns are found by the header line; files without one use the LifeTrack order. */
    private fun importCsv(text: String) {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        var col = HEADER.withIndex().associate { it.value to it.index }
        val items = mutableListOf<In>()
        var skipped = 0
        for (line in lines) {
            val c = splitCsv(line)
            val first = c.getOrNull(0)?.trim()?.lowercase() ?: ""
            if (first == "name") {   // header line: use its column names
                col = c.withIndex().associate { it.value.trim().lowercase().replace("fiber", "fibre") to it.index }
                continue
            }
            fun s(k: String) = col[k]?.let { c.getOrNull(it) }?.trim() ?: ""
            fun v(k: String) = s(k).replace(",", "").toDoubleOrNull()?.coerceAtLeast(0.0)
            fun has(k: String) = col[k]?.let { it < c.size } == true   // older files have no fibre / GI column
            val name = s("name").removePrefix("📦 ").trim()
            val kcal = v("kcal")
            if (name.isEmpty() || kcal == null) { skipped++; continue }   // broken row
            items += In(
                name, if (s("unit").lowercase() == "ml") "ml" else "g", kcal,
                v("protein") ?: 0.0, v("carbs") ?: 0.0, v("fat") ?: 0.0, v("sugar") ?: 0.0, s("name_en"),
                if (has("fibre")) v("fibre") ?: 0.0 else null,
                if (has("gi")) (v("gi")?.takeIf { it > 0 } ?: Double.NaN) else null,
                if (has("piece_g")) (v("piece_g")?.takeIf { it > 0 } ?: Double.NaN) else null,
                s("piece_name"),
                // every other "key_unit" column with a number: an extra nutrient (sodium_mg, vit_c_mg ...)
                col.mapNotNull { (cn, i) ->
                    val m = EXTRA_COL.matchEntire(cn) ?: return@mapNotNull null
                    if (cn == "piece_g") return@mapNotNull null
                    val value = c.getOrNull(i)?.trim()?.replace(",", "")?.toDoubleOrNull() ?: return@mapNotNull null
                    FoodStore.Nutrient(m.groupValues[1], "", value.coerceAtLeast(0.0), unitOf(m.groupValues[2]))
                },
                if (has("salt_f")) (v("salt_f")?.takeIf { it > 0 } ?: Double.NaN) else null
            )
        }
        if (items.isEmpty()) { showImported(0, 0, 0, skipped); return }

        val all = FoodStore.foods(this)
        val byName = HashMap<String, FoodStore.Food>()
        for (f in all) {
            byName.putIfAbsent("si:" + key(f.name), f)
            if (f.nameEn.isNotEmpty()) byName.putIfAbsent("en:" + key(f.nameEn), f)
        }
        fun same(x: In) = byName["si:" + key(x.name)] ?: (if (x.en.isNotEmpty()) byName["en:" + key(x.en)] else null)
        val matching = items.count { same(it) != null }

        if (matching == 0) { applyImport(items, all, ::same, true); return }
        // the user may have set his own values for some foods: ask before changing them
        AlertDialog.Builder(this)
            .setTitle(t("එකම නමින් කෑම $matching ක් දැනටමත් තියෙනවා", "$matching foods already in your table"))
            .setMessage(t(
                "ඔයා දාපු අගයන් තියාගන්නද, නැත්නම් file එකේ අගයන් දාන්නද? අලුත් කෑම දෙකේදීම එකතු වෙනවා.",
                "Keep your own values for these, or use the values in the file? New foods are added either way."))
            .setPositiveButton(t("මගේ අගයන් තියාගන්න", "Keep mine")) { _, _ -> applyImport(items, all, ::same, false) }
            .setNegativeButton(t("File එකේ අගයන් දාන්න", "Use the file")) { _, _ -> applyImport(items, all, ::same, true) }
            .setNeutralButton(t("අවලංගු", "Cancel"), null)
            .show()
    }

    private fun applyImport(items: List<In>, all: MutableList<FoodStore.Food>, same: (In) -> FoodStore.Food?, replace: Boolean) {
        var next = FoodStore.nextId(all)
        var replaced = 0; var added = 0; var kept = 0
        val addedNow = HashMap<String, FoodStore.Food>()   // the same name twice in one file: the last one wins
        for (x in items) {
            val old = same(x) ?: addedNow["si:" + key(x.name)]
            if (old != null) {
                if (!replace && addedNow["si:" + key(x.name)] !== old) { kept++; continue }
                old.kcal = x.kcal; old.protein = x.protein; old.carbs = x.carbs; old.fat = x.fat; old.sugar = x.sugar
                if (x.fibre != null) old.fibre = x.fibre
                if (x.gi != null) old.gi = x.gi
                if (x.piece != null) { old.piece = x.piece; old.pieceName = x.pieceName }
                if (x.saltF != null) old.saltF = x.saltF
                for (n in x.extras) {
                    old.extras.removeAll { it.key == n.key && it.unit == n.unit }
                    old.extras.add(n)
                }
                if (old.per100) old.unit = x.unit
                if (x.en.isNotEmpty()) old.nameEn = x.en
                old.per100 = true
                if (addedNow["si:" + key(x.name)] !== old) replaced++
            } else {
                val f = FoodStore.Food(next++, x.name, x.kcal, x.protein, x.carbs, x.fat, x.sugar,
                    per100 = true, unit = x.unit, nameEn = x.en, gi = x.gi ?: Double.NaN,
                    piece = x.piece ?: Double.NaN, pieceName = x.pieceName, saltF = x.saltF ?: Double.NaN)
                f.extras.addAll(x.extras)
                if (x.fibre != null) f.fibre = x.fibre
                all += f
                addedNow["si:" + key(x.name)] = f
                added++
            }
        }
        if (replaced + added > 0) FoodStore.saveFoods(this, all)
        showImported(added, replaced, kept, 0)
    }

    private fun showImported(added: Int, replaced: Int, kept: Int, skipped: Int) {
        AlertDialog.Builder(this)
            .setTitle(t("Import කළා", "Imported"))
            .setMessage(
                if (added + replaced + kept == 0) t("මේ file එකේ කෑම හම්බවුණේ නැහැ. LifeTrack එකෙන් export කරපු CSV file එකක් තෝරන්න.",
                    "No foods found in this file. Choose a CSV file exported from LifeTrack.")
                else t("අලුතින් එකතු වුණා: $added\nඑකම නමින් තිබුණු නිසා අගයන් මාරු වුණා: $replaced\nඔයාගේ අගයන් තියාගත්තා: $kept",
                    "Added: $added\nReplaced (same name): $replaced\nKept yours: $kept") +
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
