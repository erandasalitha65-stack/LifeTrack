package lk.lifetrack.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.time.LocalDate
import java.util.Locale

/** Food diary: every food in grams / ml, own measures (spoon, cup ...), packets with what is left, label photo. */
class FoodActivity : Activity() {

    private val bg = Ui.BG
    private val card = Ui.CARD
    private val fg = Ui.FG
    private val sub = Ui.SUB
    private val accent = Ui.PEACH
    private val orange = Ui.ORANGE

    private var day: LocalDate = LocalDate.now()

    private lateinit var dateText: TextView
    private lateinit var kcalText: TextView
    private lateinit var rangeText: TextView
    private lateinit var mealBox: LinearLayout
    private lateinit var macroTexts: Array<TextView>
    private lateinit var listBox: LinearLayout
    private lateinit var packsCard: LinearLayout
    private lateinit var packsBox: LinearLayout

    // label photo in progress
    private var photoUri: Uri? = null
    private var pendingName: String = ""
    private val REQ_CAMERA = 41
    private val REQ_GALLERY = 42

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun t(si: String, en: String) = L.t(si, en)

    /** Low / medium / high glycaemic index, the usual 55 and 70 limits. */
    private fun giWord(gi: Double): String = when {
        gi < 56 -> t("(අඩු)", "(low)")
        gi < 70 -> t("(මධ්‍යම)", "(medium)")
        else -> t("(ඉහළ)", "(high)")
    }

    private fun num(v: Double): String =
        if (v == Math.floor(v)) String.format(Locale.US, "%,.0f", v) else String.format(Locale.US, "%.1f", v)

    private fun r1(v: Double) = Math.round(v * 10) / 10.0

    /** Measure names are stored as "සිංහල / English". */
    private fun mName(m: FoodStore.Measure): String {
        val parts = m.name.split(" / ")
        return if (parts.size == 2) (if (L.en) parts[1] else parts[0]) else m.name
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        L.load(this)
        builtEn = L.en
        savedInstanceState?.let {
            photoUri = it.getString("photo")?.let { u -> Uri.parse(u) }
            pendingName = it.getString("name") ?: ""
        }
        Ui.window(this)
        setContentView(buildUi())
        // opened from the home screen widget's "+ food" button: go straight to adding food
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_ADD, false)) window.decorView.post { addSheet(false) }
    }

    companion object { const val EXTRA_ADD = "add_food" }

    override fun onPause() {
        LifeWidget.updateAll(this)   // calories on the home screen widget
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        photoUri?.let { outState.putString("photo", it.toString()) }
        outState.putString("name", pendingName)
    }

    private var builtEn = false

    override fun onResume() {
        super.onResume()
        if (builtEn != L.en) { recreate(); return }
        refresh()
    }

    // ---------- UI helpers ----------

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

    private fun bigButton(text: String, filled: Boolean, onClick: () -> Unit) = label(text, if (filled) 18f else 16f,
        if (filled) Color.WHITE else fg, true).apply {
        gravity = Gravity.CENTER
        setPadding(0, dp(if (filled) 16 else 14), 0, dp(if (filled) 16 else 14))
        background = if (filled) Ui.gradient(this@FoodActivity, 16) else GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadius = dp(16).toFloat(); setStroke(dp(1), Ui.CARD2) }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(if (filled) 14 else 10) }
        setOnClickListener { onClick() }
    }

    private fun numberEdit(value: String = "", hint: String = "") = EditText(this).apply {
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        setTextColor(fg); setText(value); this.hint = hint
    }

    private fun info(msg: String) {
        AlertDialog.Builder(this).setMessage(msg).setPositiveButton(t("හරි", "OK"), null).show()
    }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }

        // header
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(Ui.back(this))
        header.addView(label(t("ආහාර සටහන", "Food diary"), 22f, fg, true).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        root.addView(header)

        // date row
        val dateRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        }
        dateRow.addView(label("◀", 20f, accent).apply {
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener { day = day.minusDays(1); refresh() }
        })
        dateText = label("", 16f, fg, true).apply {
            gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        dateRow.addView(dateText)
        dateRow.addView(label("▶", 20f, accent).apply {
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener { if (day < LocalDate.now()) { day = day.plusDays(1); refresh() } }
        })
        root.addView(dateRow)

        // totals
        val totals = cardBox().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.gradient(this@FoodActivity, 24)
            setPadding(dp(16), dp(18), dp(16), dp(16))
        }
        val soft = Color.argb(215, 255, 255, 255)
        totals.addView(label(t("කාපු කැලරි", "Calories eaten"), 13f, soft).apply { gravity = Gravity.CENTER })
        kcalText = label("0 kcal", 36f, Color.WHITE, true).apply { gravity = Gravity.CENTER }
        totals.addView(kcalText)
        rangeText = label("", 13f, soft).apply { gravity = Gravity.CENTER }
        totals.addView(rangeText)
        val macroRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        }
        val names = arrayOf(t("ප්‍රෝටීන්", "Protein"), t("කාබෝහයිඩ්‍රේට්", "Carbs"), t("මේදය", "Fat"), t("සීනි", "Sugar"))
        macroTexts = Array(4) { i ->
            val v = label("0 g", 17f, Color.WHITE, true).apply { gravity = Gravity.CENTER }
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                addView(v)
                addView(label(names[i], 11f, soft).apply { gravity = Gravity.CENTER })
            }
            macroRow.addView(box)
            v
        }
        totals.addView(macroRow)
        totals.addView(label(t("සියලු පෝෂක බලන්න  ›", "See all nutrients  ›"), 13f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0)
            setOnClickListener { allNutrientsDialog() }
        })
        root.addView(totals)

        // whole meals with one tap
        val mealCard = cardBox()
        val mh = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        mh.addView(label(t("🍱 එක ඔබීමෙන් වේලක්", "🍱 A meal in one tap"), 16f, fg, true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        mh.addView(label(t("+ වේලක් හදන්න", "+ Make one"), 13f, accent, true).apply {
            setPadding(dp(8), dp(6), 0, dp(6)); setOnClickListener { makeMeal(FoodStore.entries(this@FoodActivity, day)) }
        })
        mealCard.addView(mh)
        mealBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        mealCard.addView(mealBox)
        root.addView(mealCard)

        // favourites
        val favCard = cardBox()
        val fh = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        fh.addView(label(t("⭐ ප්‍රියතම කෑම", "⭐ Favourites"), 16f, fg, true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        fh.addView(label(t("+ එකතු කරන්න", "+ Add"), 13f, accent, true).apply {
            setPadding(dp(8), dp(6), 0, dp(6)); setOnClickListener { newFav() }
        })
        favCard.addView(fh)
        favBox = FlowLayout(this).apply { setPadding(0, dp(8), 0, 0) }
        favCard.addView(favBox)
        root.addView(favCard)

        root.addView(bigButton(t("+  කෑමක් එකතු කරන්න", "+  Add food"), true) { addSheet(false) })

        // my packets
        packsCard = cardBox()
        packsCard.addView(label(t("📦 මගේ පැකට්", "📦 My packets"), 16f, fg, true))
        packsCard.addView(label(t("කෑවම පැකට් එක ඔබලා ප්‍රමාණය දාන්න. ඔබාගෙන ඉඳලා වෙනස් කරන්න.",
            "Tap a packet when you eat from it. Long-press to change it."), 12f, sub).apply { setPadding(0, dp(2), 0, 0) })
        packsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        packsCard.addView(packsBox)
        root.addView(packsCard)

        // eaten list
        val eaten = cardBox()
        eaten.addView(label(t("කාපු කෑම", "Eaten"), 16f, fg, true))
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        eaten.addView(listBox)
        root.addView(eaten)

        root.addView(label(L.medNote(), 12f, Ui.ORANGE).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) }
        })
        root.addView(label("Eranda Salitha · Sri Lanka", 12f, Ui.SUB).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        })

        return Ui.page(this, ScrollView(this).apply { addView(root) }, Ui.Tab.FOOD)
    }

    private fun amountText(e: FoodStore.Entry): String =
        if (e.per100) (FoodStore.countText(e)?.let { "$it  ·  " } ?: "") + "${num(r1(e.qty * 100))} ${e.unit}" else "× ${num(e.qty)}"

    private var waterUpdate: () -> Unit = {}
    private lateinit var favBox: FlowLayout

    private fun refresh() {
        val today = LocalDate.now()
        waterUpdate()
        dateText.text = when (day) {
            today -> t("අද", "Today")
            today.minusDays(1) -> t("ඊයේ", "Yesterday")
            else -> day.toString()
        }
        val list = FoodStore.entries(this, day)
        val tt = FoodStore.totals(list)
        kcalText.text = "${num(Math.round(tt[0]).toDouble())} kcal"
        for (i in 0 until 4) macroTexts[i].text = "${Math.round(tt[i + 1])} g"

        rangeText.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        val (from, to) = Oil.range(list)
        rangeText.text = t("ඇත්ත ගණන දළ වශයෙන් ${num(from.toDouble())} – ${num(to.toDouble())} අතර",
            "Really about ${num(from.toDouble())} – ${num(to.toDouble())}")

        showPacks()
        showMeals(list)
        showFavs()

        listBox.removeAllViews()
        if (list.isEmpty()) {
            listBox.addView(label(t("තාම කිසිම දෙයක් නැහැ.", "Nothing yet."), 14f, sub).apply { setPadding(0, dp(10), 0, 0) })
        }
        list.forEachIndexed { i, e ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(10), 0, dp(10))
                setOnClickListener { entryDialog(i) }
            }
            val left = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            left.addView(label(e.show(), 15f, fg))
            left.addView(label(
                (if (e.time.isNotEmpty()) "🕐 ${L.time(e.time)}   ·   " else "") + amountText(e) +
                    "   ·   ${t("ප්‍රෝටීන්", "Protein")} ${Math.round(e.protein * e.qty)}g" +
                    "   ·   ${t("සීනි", "Sugar")} ${Math.round(e.sugar * e.qty)}g",
                12f, sub
            ))
            row.addView(left)
            row.addView(label("${Math.round(e.kcal * e.qty)} kcal", 15f, orange, true))
            listBox.addView(row)
        }
    }

    // ---------- choosing an amount (grams / own measures) ----------

    /** Ask how much was eaten: own measures (spoon, cup ...) or grams typed. Calls onAmount with g / ml. */
    private fun chooseAmount(f: FoodStore.Food, note: String?, onAmount: (Double) -> Unit) {
        val u = f.unit
        val labels = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()

        for (m in f.measures) {
            labels += "🥄 ${mName(m)}  ·  ${num(m.amount)} $u  (${Math.round(f.kcal * m.amount / 100)} kcal)"
            actions += { chooseCount(f, m, onAmount) }
        }
        labels += t("✏️ ග්‍රෑම් / ml ගණන type කරන්න", "✏️ Type grams / ml")
        actions += { typeAmount(f.show(), u, null, note, onAmount) }
        labels += t("➕ අලුත් මිනුමක් හදන්න (හැන්ද, කෝප්පය ...)", "➕ New measure (spoon, cup ...)")
        actions += { newMeasure(f) { chooseAmount(f, note, onAmount) } }
        if (f.measures.isNotEmpty()) {
            labels += t("⚙ මිනුම් වෙනස් කරන්න", "⚙ Edit measures")
            actions += { editMeasures(f) { chooseAmount(f, note, onAmount) } }
        }

        AlertDialog.Builder(this)
            .setTitle(f.show() + (note?.let { "\n$it" } ?: ""))
            .setItems(labels.toTypedArray()) { _, i -> actions[i]() }
            .setNegativeButton(t("අවලංගු", "Cancel"), null)
            .show()
    }

    private fun chooseCount(f: FoodStore.Food, m: FoodStore.Measure, onAmount: (Double) -> Unit) {
        val counts = doubleArrayOf(0.5, 1.0, 1.5, 2.0, 3.0, 4.0, 5.0)
        val items = counts.map { c ->
            val g = c * m.amount
            "${if (c == 0.5) "½" else if (c == 1.5) "1½" else num(c)}  ×  ${mName(m)}   =  ${num(r1(g))} ${f.unit}  (${Math.round(f.kcal * g / 100)} kcal)"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(t("කීයක්ද?", "How many?"))
            .setItems(items) { _, i -> onAmount(counts[i] * m.amount) }
            .setNegativeButton(t("අවලංගු", "Cancel"), null)
            .show()
    }

    private fun typeAmount(title: String, unit: String, current: Double?, note: String?, onOk: (Double) -> Unit) {
        val e = numberEdit(current?.let { num(r1(it)) } ?: "", unit)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(8), dp(22), 0)
            if (note != null) addView(label(note, 13f, sub))
            addView(label(t("ප්‍රමාණය ($unit)", "Amount ($unit)"), 12f, sub).apply { setPadding(0, dp(8), 0, 0) })
            addView(e)
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(box)
            .setPositiveButton(t("හරි", "OK")) { _, _ ->
                e.text.toString().toDoubleOrNull()?.takeIf { it > 0 }?.let(onOk)
            }
            .setNegativeButton(t("අවලංගු", "Cancel"), null)
            .show()
    }

    /** User's own measure: e.g. "dhal - my spoon = 45 g" (weigh it once). */
    private fun newMeasure(f: FoodStore.Food, then: () -> Unit) {
        val nameE = EditText(this).apply { setTextColor(fg); hint = t("උදා: හැන්දක්", "e.g. spoon") }
        val amtE = numberEdit("", f.unit)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(8), dp(22), 0)
            addView(label(t("එක පාරක් කිරලා බලලා දාන්න. ඊට පස්සේ හැම පාරම ඒකම පාවිච්චි වෙනවා.",
                "Weigh it once, then it is used every time."), 12f, accent))
            addView(label(t("මිනුමේ නම", "Measure name"), 12f, sub).apply { setPadding(0, dp(10), 0, 0) })
            addView(nameE)
            addView(label(t("එකකට ප්‍රමාණය (${f.unit})", "Amount for one (${f.unit})"), 12f, sub).apply { setPadding(0, dp(8), 0, 0) })
            addView(amtE)
        }
        AlertDialog.Builder(this)
            .setTitle(t("අලුත් මිනුමක් - ${f.show()}", "New measure - ${f.show()}"))
            .setView(box)
            .setPositiveButton(t("Save", "Save")) { _, _ ->
                val n = nameE.text.toString().trim()
                val a = amtE.text.toString().toDoubleOrNull()
                if (n.isNotEmpty() && a != null && a > 0) {
                    f.measures.add(FoodStore.Measure(n, a))
                    FoodStore.updateFood(this, f)
                }
                then()
            }
            .setNegativeButton(t("අවලංගු", "Cancel")) { _, _ -> then() }
            .show()
    }

    private fun editMeasures(f: FoodStore.Food, then: () -> Unit) {
        val items = f.measures.map { "${mName(it)}  =  ${num(it.amount)} ${f.unit}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(t("මිනුම් - ${f.show()}", "Measures - ${f.show()}"))
            .setItems(items) { _, i ->
                val m = f.measures[i]
                AlertDialog.Builder(this)
                    .setTitle(mName(m))
                    .setItems(arrayOf(t("ප්‍රමාණය වෙනස් කරන්න", "Change amount"), t("මකන්න", "Delete"))) { _, w ->
                        if (w == 0) {
                            typeAmount(mName(m), f.unit, m.amount, null) { a ->
                                m.amount = a; FoodStore.updateFood(this, f); editMeasures(f, then)
                            }
                        } else {
                            f.measures.removeAt(i); FoodStore.updateFood(this, f); editMeasures(f, then)
                        }
                    }.show()
            }
            .setNegativeButton(t("ආපහු", "Back")) { _, _ -> then() }
            .show()
    }

    // ---------- adding food ----------

    private fun pickFood(onPicked: ((FoodStore.Food) -> Unit)? = null) {
        val foods = FoodStore.foods(this).filter { !it.packaged }
        val shown = mutableListOf<FoodStore.Food>()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), 0) }
        val search = EditText(this).apply { hint = t("🔍 සොයන්න", "🔍 Search"); setTextColor(fg); setSingleLine() }
        val lv = ListView(this).apply { layoutParams = LinearLayout.LayoutParams(-1, dp(380)) }
        box.addView(search); box.addView(lv)

        fun line(f: FoodStore.Food) =
            if (f.per100) "${f.show()}   (100${f.unit} ${t("ට", "=")} ${Math.round(f.kcal)} kcal)"
            else "${f.show()}   (${Math.round(f.kcal)} kcal)"

        fun fill(q: String) {
            shown.clear()
            val s = q.trim()
            shown += foods.filter { s.isEmpty() || it.name.contains(s, true) || it.nameEn.contains(s, true) }
            val names = mutableListOf(t("➕  අලුත් කෑමක් හදන්න", "➕  Create a new food"), t("📋  කෑම වගුව (ලැයිස්තුව හදන්න)", "📋  Food table (edit the list)"))
            names += shown.map { line(it) }
            lv.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, names)
        }
        fill("")
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { fill(s?.toString() ?: "") }
        })

        val dlg = AlertDialog.Builder(this)
            .setTitle(t("කෑම තෝරන්න", "Choose food"))
            .setView(box)
            .setNegativeButton(t("අවලංගු", "Cancel"), null)
            .create()
        lv.setOnItemClickListener { _, _, pos, _ ->
            dlg.dismiss()
            when (pos) {
                0 -> editFood(null, false) { if (onPicked != null) onPicked(it) else eat(it) }
                1 -> openTable()
                else -> if (onPicked != null) onPicked(shown[pos - 2]) else eat(shown[pos - 2])
            }
        }
        dlg.show()
    }

    private fun eat(f: FoodStore.Food) {
        if (!f.per100) {   // an old per-serving food
            val q = doubleArrayOf(0.5, 1.0, 1.5, 2.0, 3.0)
            AlertDialog.Builder(this)
                .setTitle(f.show())
                .setItems(arrayOf("½", "1", "1½", "2", "3")) { _, i -> FoodStore.add(this, day, f, q[i]); refresh() }
                .setNegativeButton(t("අවලංගු", "Cancel"), null)
                .show()
            return
        }
        chooseAmount(f, null) { g ->
            FoodStore.add(this, day, f, g / 100.0)
            refresh()
        }
    }

    private fun entryDialog(index: Int) {
        val list = FoodStore.entries(this, day)
        if (index !in list.indices) return
        val e = list[index]
        AlertDialog.Builder(this)
            .setTitle(e.show())
            .setItems(arrayOf(t("ප්‍රමාණය වෙනස් කරන්න", "Change amount"), t("මකන්න", "Delete"),
                t("⭐ මේ ප්‍රමාණයෙන් ප්‍රියතම වලට දාන්න", "⭐ Add to favourites with this amount"))) { _, w ->
                if (w == 2) {
                    val f = FoodStore.foods(this).firstOrNull { it.name == e.name }
                    if (f == null) info(t("මේ කෑම දැන් කෑම ලැයිස්තුවේ නැහැ.", "This food is no longer in your food list."))
                    else {
                        FoodStore.addFav(this, f.id, if (e.per100) r1(e.qty * 100) else e.qty)
                        refresh()
                    }
                } else if (w == 0) {
                    if (e.per100) {
                        typeAmount(e.show(), e.unit, e.qty * 100, null) { a ->
                            if (e.packId >= 0) FoodStore.changeLeft(this, e.packId, e.qty * 100 - a)
                            e.qty = a / 100.0
                            FoodStore.saveEntries(this, day, list)
                            refresh()
                        }
                    } else {
                        typeAmount(e.show(), t("කොටස්", "servings"), e.qty, null) { a ->
                            e.qty = a; FoodStore.saveEntries(this, day, list); refresh()
                        }
                    }
                } else {
                    if (e.per100 && e.packId >= 0) FoodStore.changeLeft(this, e.packId, e.qty * 100)
                    list.removeAt(index)
                    FoodStore.saveEntries(this, day, list)
                    refresh()
                }
            }
            .setNegativeButton(t("අවලංගු", "Cancel"), null)
            .show()
    }

    // ---------- whole meals ----------

    /** The last meal added with one tap, so it can be taken back: day, its foods, and the list size after it. */
    private var lastMeal: Triple<LocalDate, Int, Int>? = null

    private fun showMeals(today: List<FoodStore.Entry>) {
        mealBox.removeAllViews()
        lastMeal?.let { (d, count, size) ->
            if (d != day || today.size != size) { lastMeal = null; return@let }
            mealBox.addView(label(t("✓ කෑම $count ක් එකතු කළා   ·   ↩ අවලංගු කරන්න", "✓ Added $count foods   ·   ↩ Undo"), 14f, accent, true).apply {
                setPadding(0, dp(12), 0, dp(6))
                setOnClickListener {
                    FoodStore.saveEntries(this@FoodActivity, day, FoodStore.entries(this@FoodActivity, day).dropLast(count))
                    lastMeal = null
                    refresh()
                }
            })
        }
        val saved = Meals.saved(this)
        for (m in saved) mealBox.addView(mealRow("🍱 " + m.name, m, true))

        // the same time of day on the last days, until something is added for this time today
        val part = Meals.part(java.time.LocalTime.now().hour)
        val eaten = today.any { e -> e.time.substringBefore(':').toIntOrNull()?.let { Meals.part(it) } == part }
        val recent = if (day == LocalDate.now() && !eaten) Meals.recent(this, day, part) else emptyList()
        val word = arrayOf(t("උදේ", "morning"), t("දවල්", "midday"), t("රෑ", "evening"))[part]
        for ((d, m) in recent) {
            val ago = java.time.temporal.ChronoUnit.DAYS.between(d, day)
            mealBox.addView(mealRow("🕘 " + (if (ago == 1L) t("ඊයේ $word", "Yesterday $word") else t("දවස් ${ago}කට කලින් $word", "$ago days ago, $word")), m, false))
        }
        if (saved.isEmpty() && recent.isEmpty()) mealBox.addView(label(t(
            "වේලක් එක පාරක් ලියන්න. ඊළඟ දවසේ ඒ වෙලාවටම ඒක මෙතන පේනවා, එක ඔබීමෙන් ඔක්කොම වැටෙනවා. නිතර කන වේලක් නම් \"+ වේලක් හදන්න\" ඔබන්න.",
            "Write a meal once. At the same time the next day it shows up here, and one tap adds all of it. For a usual meal, tap \"+ Make one\"."),
            13f, sub).apply { setPadding(0, dp(8), 0, 0) })
        else mealBox.addView(label(t("ඔබාගෙන ඉඳලා: අඩුවෙන් / වැඩියෙන් දාන්න, තියාගන්න, මකන්න.", "Long-press: less or more, save, delete."), 11f, sub).apply { setPadding(0, dp(8), 0, 0) })
    }

    private fun mealRow(title: String, m: Meals.Meal, isSaved: Boolean) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply { setColor(Ui.CARD2); cornerRadius = dp(14).toFloat() }
        setPadding(dp(14), dp(10), dp(14), dp(10))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        val top = LinearLayout(this@FoodActivity)
        top.addView(label(title, 15f, fg, true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        top.addView(label("≈ ${Math.round(m.kcal)} kcal", 13f, orange, true))
        addView(top)
        addView(label(m.items.joinToString(", ") { "${it.show()} ${amountText(it).substringBefore("  ·")}" }, 12f, sub).apply {
            maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(0, dp(3), 0, 0)
        })
        setOnClickListener { eatMeal(m, 1.0) }
        setOnLongClickListener { mealOptions(m, isSaved); true }
    }

    private fun eatMeal(m: Meals.Meal, size: Double) {
        Meals.add(this, day, m, size)
        lastMeal = Triple(day, m.items.size, FoodStore.entries(this, day).size)
        refresh()
    }

    private fun mealOptions(m: Meals.Meal, isSaved: Boolean) {
        AlertDialog.Builder(this)
            .setTitle(if (isSaved) m.name else t("මේ වේල", "This meal"))
            .setItems(arrayOf(
                t("අඩුවෙන් කෑවා (¾)", "Ate less (¾)"),
                t("වැඩියෙන් කෑවා (1¼)", "Ate more (1¼)"),
                if (isSaved) t("නම / කෑම වෙනස් කරන්න", "Change name / foods") else t("🍱 නමක් දාලා තියාගන්න", "🍱 Save with a name")
            ) + (if (isSaved) arrayOf(t("මේ වේල මකන්න", "Delete this meal")) else emptyArray())) { _, w ->
                when (w) {
                    0 -> eatMeal(m, 0.75)
                    1 -> eatMeal(m, 1.25)
                    2 -> makeMeal(m.items, if (isSaved) m.name else "")
                    else -> { Meals.delete(this, m.name); refresh() }
                }
            }
            .setNegativeButton(t("අවලංගු", "Cancel"), null)
            .show()
    }

    /** Tick the foods that belong together and give the meal a name. */
    private fun makeMeal(from: List<FoodStore.Entry>, oldName: String = "") {
        if (from.isEmpty()) {
            info(t("මුලින් වේලක කෑම ටික සාමාන්‍ය විදිහට එකතු කරන්න. ඊට පස්සේ මේක ඔබලා ඒ ටික වේලක් විදිහට තියාගන්න.",
                "First add the foods of a meal the normal way. Then tap this to keep them together as a meal."))
            return
        }
        val nameE = EditText(this).apply { setTextColor(fg); setSingleLine(); setText(oldName); hint = t("උදා: වැඩ තැන දවල් කෑම", "e.g. Work lunch") }
        val part = Meals.part(java.time.LocalTime.now().hour)
        // for a new meal, tick what was eaten in this part of the day
        val same = from.map { e -> e.time.substringBefore(':').toIntOrNull()?.let { Meals.part(it) } == part }
        val all = oldName.isNotEmpty() || same.none { it }
        val checks = from.mapIndexed { i, e ->
            CheckBox(this).apply {
                text = "${e.show()}  ·  ${amountText(e)}"; setTextColor(fg); isChecked = all || same[i]
            }
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(8), dp(22), 0)
            addView(label(t("වේලේ නම", "Meal name"), 12f, sub)); addView(nameE)
            addView(label(t("වේලට අයිති කෑම", "Foods in this meal"), 12f, sub).apply { setPadding(0, dp(10), 0, 0) })
            checks.forEach { addView(it) }
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle(t("🍱 වේලක්", "🍱 Meal"))
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Save", null)
            .setNegativeButton(t("අවලංගු", "Cancel"), null)
            .create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = nameE.text.toString().trim()
                val items = from.filterIndexed { i, _ -> checks[i].isChecked }
                if (name.isEmpty()) { nameE.error = t("නමක් දාන්න", "Enter a name"); return@setOnClickListener }
                if (items.isEmpty()) { nameE.error = t("කෑමක්වත් තෝරන්න", "Tick at least one food"); return@setOnClickListener }
                if (oldName.isNotEmpty() && oldName != name) Meals.delete(this, oldName)
                Meals.save(this, Meals.Meal(name, items))
                dlg.dismiss()
                refresh()
            }
        }
        dlg.show()
    }

    // ---------- favourites ----------

    private fun favText(f: FoodStore.Food, amount: Double): String =
        if (f.per100) "${num(amount)} ${f.unit}  ·  ${Math.round(Oil.kcal(f) * amount / 100)} kcal"
        else "× ${num(amount)}  ·  ${Math.round(f.kcal * amount)} kcal"

    private fun showFavs() {
        favBox.removeAllViews()
        val foods = FoodStore.foods(this).associateBy { it.id }
        val favs = FoodStore.favs(this).filter { foods.containsKey(it.foodId) }
        if (favs.isEmpty()) {
            favBox.addView(label(t("නිතර කන කෑම මෙතනට දාගන්න. එතකොට එක ඔබීමෙන් කාපු ලැයිස්තුවට වැටෙනවා.",
                "Keep foods you often eat here. Then one tap adds them to what you ate."), 13f, sub))
            return
        }
        for (fv in favs) {
            val f = foods.getValue(fv.foodId)
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply { setColor(Ui.CARD2); cornerRadius = dp(14).toFloat() }
                setPadding(dp(12), dp(8), dp(12), dp(8))
                addView(label(f.show(), 14f, fg, true))
                addView(label(favText(f, fv.amount), 11f, sub))
                isClickable = true
                setOnClickListener { v ->
                    FoodStore.add(this@FoodActivity, day, f, if (f.per100) fv.amount / 100.0 else fv.amount)
                    // small "pressed" flash so the tap is felt
                    v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90).withEndAction {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                    }.start()
                    android.widget.Toast.makeText(this@FoodActivity,
                        t("✓ ${f.show()} එකතු කළා", "✓ Added ${f.show()}"), android.widget.Toast.LENGTH_SHORT).show()
                    refresh()
                }
                setOnLongClickListener { favOptions(fv, f); true }
            }
            favBox.addView(chip)
        }
    }

    private fun favOptions(fv: FoodStore.Fav, f: FoodStore.Food) {
        AlertDialog.Builder(this)
            .setTitle(f.show())
            .setItems(arrayOf(t("ප්‍රමාණය වෙනස් කරන්න", "Change amount"), t("ප්‍රියතම වලින් අයින් කරන්න", "Remove from favourites"))) { _, w ->
                val all = FoodStore.favs(this)
                val i = all.indexOfFirst { it.foodId == fv.foodId && Math.abs(it.amount - fv.amount) < 0.01 }
                if (i < 0) return@setItems
                if (w == 0) {
                    typeAmount(f.show(), if (f.per100) f.unit else t("කොටස්", "servings"), fv.amount, null) { a ->
                        all[i].amount = a; FoodStore.saveFavs(this, all); refresh()
                    }
                } else {
                    all.removeAt(i); FoodStore.saveFavs(this, all); refresh()
                }
            }
            .setNegativeButton(t("අවලංගු", "Cancel"), null)
            .show()
    }

    private fun newFav() = addSheet(true)

    // ---------- one window to add food: search → tap food → amount → add ----------

    private fun pill(text: String, on: Boolean = false, click: () -> Unit) = label(text, 13f, if (on) Color.WHITE else fg, true).apply {
        gravity = Gravity.CENTER
        background = if (on) Ui.gradient(this@FoodActivity, 12) else GradientDrawable().apply { setColor(Ui.CARD2); cornerRadius = dp(12).toFloat() }
        setPadding(dp(12), dp(8), dp(12), dp(8))
        setOnClickListener { click() }
    }

    /** favMode = choose a usual amount for a favourite (nothing is eaten). */
    private fun addSheet(favMode: Boolean) {
        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(6), dp(18), dp(4)) }
        val dlg = AlertDialog.Builder(this)
            .setTitle(if (favMode) t("⭐ ප්‍රියතම කෑමක්", "⭐ New favourite") else t("කෑමක් එකතු කරන්න", "Add food"))
            .setView(holder)
            .setNegativeButton(t("වසන්න", "Close"), null)
            .create()
        lateinit var list: (String) -> Unit
        lateinit var amount: (FoodStore.Food) -> Unit

        list = { query ->
            holder.removeAllViews()
            val search = EditText(this).apply {
                hint = t("🔍 කෑම සොයන්න", "🔍 Search food"); setTextColor(fg); setSingleLine(); setText(query)
            }
            holder.addView(search)
            val tools = FlowLayout(this).apply { setPadding(0, dp(8), 0, dp(8)) }
            tools.addView(pill(t("➕ අලුත් කෑමක්", "➕ New food")) {
                editFood(null, false) { f -> amount(f) }
            })
            if (!favMode) tools.addView(pill(t("🏷 පැකට් ලේබලයෙන්", "🏷 From a label")) { dlg.dismiss(); startLabelPhoto("") })
            tools.addView(pill(t("📋 කෑම වගුව", "📋 Food table")) { dlg.dismiss(); openTable() })
            holder.addView(tools)
            val foods = FoodStore.foods(this).filter { !it.packaged }
            val lv = ListView(this).apply { layoutParams = LinearLayout.LayoutParams(-1, dp(340)); divider = null }
            val empty = label(t("කෑම ලැයිස්තුව හිස්. \"📋 කෑම වගුව\" ඔබලා ඔයා කන කෑම සහ ඒවයේ ගණන් දාන්න.",
                "Your food list is empty. Tap \"📋 Food table\" and add the foods you eat."), 13f, sub).apply { setPadding(0, dp(12), 0, dp(12)) }
            holder.addView(if (foods.isEmpty()) empty else lv)
            val shown = mutableListOf<FoodStore.Food>()
            fun fill(q: String) {
                shown.clear()
                // hidden joining marks (ක්‍ර / ක්ර) are ignored so a word is found however it is typed
                fun plain(s: String) = s.replace("\u200D", "").replace("\u200C", "")
                val k = plain(q.trim())
                shown += foods.filter { k.isEmpty() || plain(it.name).contains(k, true) || plain(it.nameEn).contains(k, true) }
                lv.adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_list_item_2, android.R.id.text1,
                    shown.map { it.show() }) {
                    override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                        val v = super.getView(position, convertView, parent)
                        val f = shown[position]
                        v.findViewById<TextView>(android.R.id.text1).apply { setTextColor(fg); textSize = 16f }
                        v.findViewById<TextView>(android.R.id.text2).apply {
                            setTextColor(sub)
                            // the other language's name too, so a food is easy to recognise
                            val other = if (L.en) f.name else f.nameEn
                            text = (if (other.isNotEmpty() && other != f.show()) "$other\n" else "") +
                                (if (f.per100) "100${f.unit} = ${Math.round(f.kcal)} kcal" else "${Math.round(f.kcal)} kcal") +
                                (if (f.gi.isNaN()) "" else "  ·  GI ${Math.round(f.gi)}")
                        }
                        return v
                    }
                }
            }
            fill(query)
            search.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { fill(s?.toString() ?: "") }
            })
            lv.setOnItemClickListener { _, _, pos, _ -> amount(shown[pos]) }
        }

        amount = { f ->
            holder.removeAllViews()
            val per = f.per100
            val unit = if (per) f.unit else t("කොටස්", "servings")
            holder.addView(label(t("‹ ආපහු", "‹ Back"), 14f, accent, true).apply {
                setPadding(0, dp(6), 0, dp(10)); setOnClickListener { list("") }
            })
            holder.addView(label(f.show(), 18f, fg, true))
            holder.addView(label((if (per) "100${f.unit} = ${Math.round(Oil.kcal(f))} kcal" else "1 = ${Math.round(f.kcal)} kcal") +
                (if (f.gi.isNaN()) "" else "  ·  GI ${Math.round(f.gi)} " + giWord(f.gi)), 12f, sub))

            // countable foods (egg, biscuit, bun ...): type how many, the app works out the grams
            val pc = if (per && !f.piece.isNaN() && f.piece > 0) f.piece else 0.0
            var byCount = pc > 0
            val pcName = FoodStore.pieceWord(f.pieceName)
            fun unitNow() = if (byCount) pcName else unit

            val amt = numberEdit("", unitNow()).apply { textSize = 20f }
            val unitLabel = label(unitNow(), 16f, sub).apply { setPadding(dp(8), 0, 0, 0) }
            val live = label("", 13f, orange, true)
            fun typed() = amt.text.toString().toDoubleOrNull() ?: 0.0
            /** grams / ml (per-100 foods) or servings (old foods) for what is typed now. */
            fun amountNow() = if (byCount) typed() * pc else typed()
            fun update() {
                val a = amountNow()
                val q = if (per) a / 100.0 else a
                live.text = if (a > 0) (if (byCount) "= ${num(r1(a))} ${f.unit}   ·   " else "") +
                    "≈ ${Math.round((if (per) Oil.kcal(f) else f.kcal) * q)} kcal   ·   ${t("ප්‍රෝටීන්", "Protein")} ${Math.round(f.protein * q)}g   ·   ${t("සීනි", "Sugar")} ${Math.round(f.sugar * q)}g" +
                    (if (f.fibre > 0) "   ·   ${t("තන්තු", "Fibre")} ${Math.round(f.fibre * q)}g" else "") else ""
            }
            fun setAmount(grams: Double) {
                amt.setText(num(r1(if (byCount) grams / pc else grams)))
                amt.setSelection(amt.text.length)
            }

            var buildChips: () -> Unit = {}
            var afterMode: (Double) -> Unit = {}

            // switch between "how many" and grams
            if (pc > 0) {
                val modeRow = FlowLayout(this).apply { setPadding(0, dp(10), 0, 0) }
                holder.addView(modeRow)
                fun drawModes() {
                    modeRow.removeAllViews()
                    modeRow.addView(pill(t("🔢 ගණනින්", "🔢 By count"), byCount) {
                        if (!byCount) { val g = amountNow(); byCount = true; afterMode(g) }
                    })
                    modeRow.addView(pill(t("⚖ ${f.unit} වලින්", "⚖ In ${f.unit}"), !byCount) {
                        if (byCount) { val g = amountNow(); byCount = false; afterMode(g) }
                    })
                    modeRow.addView(label(t("  1ක් = ${num(pc)} ${f.unit}", "  1 = ${num(pc)} ${f.unit}"), 12f, sub))
                }
                afterMode = { g -> drawModes(); unitLabel.text = unitNow(); amt.hint = unitNow(); buildChips(); if (g > 0) setAmount(g) else amt.setText(""); update() }
                drawModes()
            }

            // quick choices: own measures (tap again = one more), then round amounts
            val chips = FlowLayout(this).apply { setPadding(0, dp(12), 0, dp(4)) }
            var lastKey = ""; var count = 0
            fun choose(key: String, one: Double) {
                count = if (key == lastKey) count + 1 else 1
                lastKey = key
                setAmount(one * count)
            }
            buildChips = {
                chips.removeAllViews()
                if (byCount) {
                    for (c in listOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0))
                        chips.addView(pill("${num(c)} $pcName") { lastKey = ""; setAmount(c * pc) })
                } else {
                    for (m in f.measures) {
                        chips.addView(pill("🥄 ${mName(m)} · ${num(m.amount)}${f.unit}") { choose("m" + m.name, m.amount) })
                    }
                    val presets = if (per) listOf(50.0, 100.0, 150.0, 200.0, 250.0) else listOf(0.5, 1.0, 1.5, 2.0)
                    for (v in presets) chips.addView(pill(if (per) "${num(v)}${f.unit}" else "× ${num(v)}") { lastKey = ""; amt.setText(num(v)); amt.setSelection(amt.text.length) })
                }
                Unit
            }
            buildChips()
            holder.addView(chips)
            if (per && !byCount && f.measures.isNotEmpty()) holder.addView(label(t("🥄 මිනුම දෙපාරක් ඔබුවොත් දෙගුණයක් වෙනවා.", "🥄 Tap a measure twice for two."), 11f, sub))

            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, 0) }
            row.addView(amt, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(unitLabel)
            holder.addView(row)
            holder.addView(live)
            amt.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { amt.error = null; update() }
            })
            // start with the usual amount if there is one
            val usual = FoodStore.favs(this).firstOrNull { it.foodId == f.id }
            if (usual != null) setAmount(usual.amount)
            else if (byCount) amt.setText("1")
            else f.measures.firstOrNull()?.let { amt.setText(num(it.amount)); lastKey = "m" + it.name; count = 1 }
            update()

            if (per) holder.addView(label(t("+ මගේ මිනුමක් හදන්න (හැන්ද, කෝප්පය ...)", "+ Make my own measure (spoon, cup ...)"), 13f, accent).apply {
                setPadding(0, dp(12), 0, 0); setOnClickListener { newMeasure(f) { amount(f) } }
            })
            val favBoxCheck = CheckBox(this).apply {
                text = t("⭐ ප්‍රියතම වලටත් දාන්න", "⭐ Also keep as a favourite"); setTextColor(fg)
            }
            if (!favMode) holder.addView(favBoxCheck)
            holder.addView(bigButton(if (favMode) t("⭐ ප්‍රියතම වලට දාන්න", "⭐ Keep as favourite") else t("එකතු කරන්න", "Add"), true) {
                if (amt.text.toString().toDoubleOrNull() == null || amountNow() <= 0) { amt.error = t("ප්‍රමාණය දාන්න", "Enter an amount"); return@bigButton }
                val a = amountNow()   // grams / ml, or servings for old foods
                if (favMode || favBoxCheck.isChecked) FoodStore.addFav(this, f.id, r1(a))
                if (!favMode) FoodStore.add(this, day, f, if (per) a / 100.0 else a)
                dlg.dismiss()
                refresh()
                if (!favMode) android.widget.Toast.makeText(this, t("✓ ${f.show()} එකතු කළා", "✓ Added ${f.show()}"), android.widget.Toast.LENGTH_SHORT).show()
            })
        }

        list("")
        dlg.show()
    }

    // ---------- packets ----------

    private fun showPacks() {
        packsBox.removeAllViews()
        val packs = FoodStore.packs(this)
        val foods = FoodStore.foods(this)
        packsCard.visibility = if (packs.isEmpty()) View.GONE else View.VISIBLE
        for (p in packs) {
            val f = foods.firstOrNull { it.id == p.foodId } ?: continue
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(10), 0, dp(10))
                setOnClickListener { eatFromPack(p, f) }
                setOnLongClickListener { packOptions(p, f); true }
            }
            val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            top.addView(label(f.show(), 15f, fg).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            top.addView(label("${t("ඉතුරු", "Left")} ${num(r1(p.left))} / ${num(p.size)} ${f.unit}", 13f, accent, true))
            row.addView(top)
            val frac = if (p.size > 0) p.left / p.size else 0.0
            val track = LinearLayout(this).apply {
                background = GradientDrawable().apply { setColor(Ui.CARD2); cornerRadius = dp(4).toFloat() }
                layoutParams = LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(6) }
            }
            track.addView(View(this).apply {
                background = GradientDrawable().apply {
                    setColor(if (frac > 0.25) accent else orange); cornerRadius = dp(4).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(0, -1, frac.toFloat().coerceIn(0.001f, 1f))
            })
            track.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, -1, (1 - frac).toFloat().coerceIn(0.001f, 1f))
            })
            row.addView(track)
            packsBox.addView(row)
        }
    }

    /** Eat from a packet: the amount goes to the day (with the time) and comes off the packet. */
    private fun eatFromPack(p: FoodStore.Pack, f: FoodStore.Food) {
        val note = t("පැකට් එකේ ඉතුරු: ${num(r1(p.left))} ${f.unit}", "Left in packet: ${num(r1(p.left))} ${f.unit}")
        chooseAmount(f, note) { g ->
            FoodStore.add(this, day, f, g / 100.0, p.id)
            val after = FoodStore.changeLeft(this, p.id, -g)
            refresh()
            if (after != null && after.left <= 0.0) {
                AlertDialog.Builder(this)
                    .setTitle(t("📦 පැකට් එක ඉවරයි", "📦 Packet finished"))
                    .setMessage(t("${f.show()} ලැයිස්තුවෙන් අයින් කරන්නද?", "Remove ${f.show()} from the list?"))
                    .setPositiveButton(t("අයින් කරන්න", "Remove")) { _, _ -> FoodStore.removePack(this, p.id); refresh() }
                    .setNegativeButton(t("තියන්න", "Keep"), null)
                    .show()
            }
        }
    }

    private fun packOptions(p: FoodStore.Pack, f: FoodStore.Food) {
        AlertDialog.Builder(this)
            .setTitle(f.show())
            .setItems(arrayOf(
                t("මුළු ඉතුරු ටිකම කෑවා", "Ate all that is left"),
                t("ඉතුරු ප්‍රමාණය වෙනස් කරන්න", "Change amount left"),
                t("පැකට් එක ලැයිස්තුවෙන් අයින් කරන්න", "Remove packet from list")
            )) { _, w ->
                when (w) {
                    0 -> {
                        if (p.left > 0) FoodStore.add(this, day, f, p.left / 100.0, p.id)
                        FoodStore.removePack(this, p.id); refresh()
                    }
                    1 -> typeAmount(t("ඉතුරු ප්‍රමාණය", "Amount left"), f.unit, p.left, null) { a ->
                        FoodStore.changeLeft(this, p.id, a - p.left); refresh()
                    }
                    else -> { FoodStore.removePack(this, p.id); refresh() }
                }
            }
            .setNegativeButton(t("අවලංගු", "Cancel"), null)
            .show()
    }

    /** New packet of a packaged food. Asks the size if it is not known. */
    private fun addPack(f: FoodStore.Food) {
        fun create(size: Double) {
            val p = FoodStore.newPack(this, f.id, size)
            refresh()
            AlertDialog.Builder(this)
                .setTitle(t("📦 ලැයිස්තුවට එකතු වුණා", "📦 Added to my packets"))
                .setMessage("${f.show()} (${num(size)} ${f.unit})\n\n" + t("දැන්ම කෑවද / බිව්වද?", "Did you eat / drink some now?"))
                .setPositiveButton(t("ඔව්", "Yes")) { _, _ -> eatFromPack(p, f) }
                .setNegativeButton(t("පස්සේ", "Later"), null)
                .show()
        }
        if (!f.pack.isNaN() && f.pack > 0) create(f.pack)
        else typeAmount(t("මුළු පැකට් එකේ බර / පරිමාව", "Full packet weight / volume"), f.unit, null, null) { a -> create(a) }
    }

    // ---------- label photo (OCR) ----------

    private fun startLabelPhoto(name: String) {
        pendingName = name
        AlertDialog.Builder(this)
            .setTitle(t("පෝෂණ වගුවේ ඡායාරූපය\n(වගුව විතරක් පේන්න, කෙලින් අල්ලලා, හොඳ එළියෙන්)",
                "Photo of the nutrition table\n(only the table, straight, good light)"))
            .setItems(arrayOf(
                t("📷 Camera එකෙන් ගන්න", "📷 Take a photo"),
                t("🖼 Gallery එකෙන් තෝරන්න", "🖼 Choose from gallery"),
                t("✏️ ඡායාරූපය නැතුව අතින් දාන්න", "✏️ Type the values by hand")
            )) { _, w ->
                when (w) {
                    0 -> try {
                        val dir = File(cacheDir, "labels").apply { mkdirs() }
                        val file = File(dir, "label.jpg")
                        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
                        photoUri = uri
                        val i = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                            .putExtra(MediaStore.EXTRA_OUTPUT, uri)
                            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        startActivityForResult(i, REQ_CAMERA)
                    } catch (e: Exception) {
                        info(t("Camera එක open කරන්න බැරි වුණා. Gallery එකෙන් තෝරන්න.", "Could not open the camera. Choose from gallery."))
                    }
                    1 -> try {
                        startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), REQ_GALLERY)
                    } catch (e: Exception) {
                        info(t("Gallery එක open කරන්න බැරි වුණා.", "Could not open the gallery."))
                    }
                    else -> manualPacket(name)
                }
            }
            .setNegativeButton(t("අවලංගු", "Cancel"), null)
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = when (requestCode) {
            REQ_CAMERA -> photoUri
            REQ_GALLERY -> data?.data
            else -> null
        } ?: return
        readLabel(uri)
    }

    private fun readLabel(uri: Uri) {
        val wait = AlertDialog.Builder(this).setMessage(t("📖 ලේබලය කියවමින්...", "📖 Reading the label...")).setCancelable(false).show()
        val image = try { InputImage.fromFilePath(this, uri) } catch (e: Exception) {
            wait.dismiss(); info(t("ඡායාරූපය open කරන්න බැරි වුණා.", "Could not open the photo.")); return
        }
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(image)
            .addOnSuccessListener { text ->
                wait.dismiss()
                val r = LabelReader.parse(text)
                if (r.nutrients.isEmpty()) {
                    AlertDialog.Builder(this)
                        .setTitle(t("කියවන්න බැරි වුණා", "Could not read it"))
                        .setMessage(t("ඡායාරූපයේ පෝෂණ වගුව හොයාගන්න බැරි වුණා. වගුව විතරක් පේන්න, කෙලින් අල්ලලා, හොඳ එළියෙන් ආයෙත් ගන්න.",
                            "No nutrition table found. Take it again: only the table, straight, good light."))
                        .setPositiveButton(t("ආයෙත් ගන්න", "Try again")) { _, _ -> startLabelPhoto(pendingName) }
                        .setNeutralButton(t("අතින් දාන්න", "Type by hand")) { _, _ -> manualPacket(pendingName) }
                        .setNegativeButton(t("අවලංගු", "Cancel"), null)
                        .show()
                } else {
                    reviewLabel(r)
                }
            }
            .addOnFailureListener {
                wait.dismiss()
                info(t("ලේබලය කියවන්න බැරි වුණා. ආයෙත් උත්සාහ කරන්න.", "Could not read the label. Please try again."))
            }
    }

    /** Show what was read so the user can check it against the label, then save as a packet. */
    private fun reviewLabel(r: LabelReader.Result) {
        val main = setOf("kcal", "protein", "carbs", "sugar", "fat")
        val list = r.nutrients.toMutableList()
        for (k in listOf("kcal", "protein", "carbs", "sugar", "fat")) {
            if (list.none { it.key == k }) list += FoodStore.Nutrient(k, FoodStore.displayName(k), Double.NaN, if (k == "kcal") "kcal" else "g")
        }
        list.sortBy { FoodStore.ORDER.indexOf(it.key).let { i -> if (i < 0) 999 else i } }

        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(6), dp(20), 0) }
        box.addView(label(t("ඡායාරූපයෙන් කියවපු \"100g ට\" අගයන්. ලේබලය එක්ක සසඳලා වැරදි ඒවා හදන්න.",
            "Values read for \"per 100 g\". Check them against the label and fix any mistakes."), 12f, accent))
        if (!r.foundPer100Column) {
            box.addView(label(t("⚠ \"Per 100g\" තීරුව හොයාගන්න බැරි වුණා. අගයන් 100g ටද කියලා බලන්න.",
                "⚠ Could not find the \"Per 100g\" column. Check the values are per 100 g."), 12f, orange).apply { setPadding(0, dp(6), 0, 0) })
        }
        box.addView(label(t("නම", "Name"), 12f, sub).apply { setPadding(0, dp(12), 0, 0) })
        val nameE = EditText(this).apply { setText(pendingName); setTextColor(fg); hint = t("උදා: සහිත කිරිපිටි", "e.g. Milk powder") }
        box.addView(nameE)
        box.addView(label(t("මුළු පැකට් එකේ බර / පරිමාව", "Full packet weight / volume"), 12f, sub).apply { setPadding(0, dp(8), 0, 0) })
        val packE = numberEdit(r.pack?.let { num(it) } ?: "")
        box.addView(packE)
        var unit = r.unit
        box.addView(CheckBox(this).apply {
            text = t("දියර බීමක් (ml)", "Liquid (ml)"); setTextColor(fg); isChecked = unit == "ml"
            setOnCheckedChangeListener { _, on -> unit = if (on) "ml" else "g" }
        })

        box.addView(label(t("පෝෂක (100g / 100ml ට)", "Nutrients (per 100 g / 100 ml)"), 14f, fg, true).apply { setPadding(0, dp(12), 0, dp(4)) })
        val fields = mutableListOf<Pair<FoodStore.Nutrient, EditText>>()
        for (n in list) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val shownName = if (n.key.startsWith("x:")) n.label else FoodStore.displayName(n.key)
            row.addView(label(shownName, 13f, if (n.key in main) fg else sub).apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            val e = numberEdit(if (n.value.isNaN()) "" else num(n.value)).apply {
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(dp(90), -2)
            }
            row.addView(e)
            row.addView(label(n.unit, 12f, sub).apply { setPadding(dp(6), 0, 0, 0); layoutParams = LinearLayout.LayoutParams(dp(36), -2) })
            box.addView(row)
            fields += n to e
        }

        AlertDialog.Builder(this)
            .setTitle(t("🏷 ලේබලයෙන් කියවපු දේ", "🏷 Read from the label"))
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(t("📦 පැකට් ලැයිස්තුවට", "📦 Add to my packets")) { _, _ ->
                val name = nameE.text.toString().trim().ifEmpty { t("නම නැති පැකට් එක", "Unnamed packet") }
                fun v(k: String) = fields.firstOrNull { it.first.key == k }?.second?.text?.toString()?.toDoubleOrNull() ?: 0.0
                val extras = fields.filter { it.first.key !in main }
                    .mapNotNull { (n, e) -> e.text.toString().toDoubleOrNull()?.let { FoodStore.Nutrient(n.key, n.label, it, n.unit) } }
                    .toMutableList()
                val all = FoodStore.foods(this)
                val food = FoodStore.Food(
                    FoodStore.nextId(all), name, v("kcal"), v("protein"), v("carbs"), v("fat"), v("sugar"),
                    per100 = true, unit = unit,
                    pack = packE.text.toString().toDoubleOrNull()?.takeIf { it > 0 } ?: Double.NaN,
                    serving = r.serving ?: Double.NaN, extras = extras, packaged = true
                )
                r.serving?.let { food.measures.add(FoodStore.Measure("Serving (ලේබලය) / Serving (label)", it)) }
                all += food
                FoodStore.saveFoods(this, all)
                addPack(food)
            }
            .setNegativeButton(t("අවලංගු", "Cancel"), null)
            .show()
    }

    /** Packet without a photo: type the "per 100 g" values from the label. */
    private fun manualPacket(name: String) {
        val blank = FoodStore.Food(-1L, name, 0.0, 0.0, 0.0, 0.0, 0.0, packaged = true)
        editFood(blank, true) { f -> addPack(f) }
    }

    /** Everything eaten in the day, every nutrient. */
    private fun allNutrientsDialog() {
        val list = FoodStore.allTotals(FoodStore.entries(this, day))
        val text = list.joinToString("\n") { n ->
            val v = if (n.value >= 100) Math.round(n.value).toString() else String.format(Locale.US, "%.1f", n.value)
            "${n.label}:  $v ${n.unit}"
        }
        AlertDialog.Builder(this)
            .setTitle(t("සියලු පෝෂක - ${dateText.text}", "All nutrients - ${dateText.text}"))
            .setMessage(text + "\n\n" + t(
                "(තන්තු, සෝඩියම්, විටමින් වගේ අගයන් තියෙන්නේ ලේබලයෙන් එකතු කරපු පැකට් කෑම වලට විතරයි.)",
                "(Fibre, sodium, vitamins etc. come only from packets added from a label.)"))
            .setPositiveButton(t("හරි", "OK"), null)
            .show()
    }

    // ---------- food list (edit values) ----------

    private fun field(box: LinearLayout, title: String, value: String, number: Boolean): EditText {
        box.addView(label(title, 12f, sub).apply { setPadding(0, dp(8), 0, 0) })
        val e = if (number) numberEdit(value) else EditText(this).apply { setText(value); setTextColor(fg) }
        box.addView(e)
        return e
    }

    /** Create (food == null or id < 0) or edit a food. Values are per 100 g / 100 ml. */
    private fun editFood(food: FoodStore.Food?, packaged: Boolean, onSaved: (FoodStore.Food) -> Unit) {
        val isNew = food == null || food.id < 0
        val old = food != null && !food.per100
        val per = if (old) t("එක කොටසකට", "per serving") else t("100g / 100ml ට", "per 100 g / 100 ml")
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(4), dp(22), 0) }
        if (packaged || food?.packaged == true) {
            box.addView(label(t("ඇසුරුමේ ලේබලයේ \"per 100g\" තීරුවේ අගයන් දාන්න.", "Use the \"per 100g\" column of the label."), 12f, accent))
        }
        fun v(x: Double?) = x?.let { if (isNew && it == 0.0) "" else num(it) } ?: ""
        val n = field(box, t("කෑමේ නම", "Name"), food?.name ?: "", false)
        val ne = field(box, t("ඉංග්‍රීසි නම (ඕනේ නම්)", "English name (optional)"), food?.nameEn ?: "", false)
        val k = field(box, t("කැලරි (kcal) - $per", "Calories (kcal) - $per"), v(food?.kcal), true)
        val p = field(box, t("ප්‍රෝටීන් (g)", "Protein (g)"), v(food?.protein), true)
        val c = field(box, t("කාබෝහයිඩ්‍රේට් (g)", "Carbohydrate (g)"), v(food?.carbs), true)
        val f = field(box, t("මේදය (g)", "Fat (g)"), v(food?.fat), true)
        val s = field(box, t("සීනි (g)", "Sugar (g)"), v(food?.sugar), true)
        var unit = food?.unit ?: "g"
        if (!old) {
            box.addView(CheckBox(this).apply {
                text = t("දියර බීමක් (ml)", "Liquid (ml)"); setTextColor(fg); isChecked = unit == "ml"
                setOnCheckedChangeListener { _, on -> unit = if (on) "ml" else "g" }
            })
        }
        var pk: EditText? = null
        if (packaged || food?.packaged == true) {
            pk = field(box, t("මුළු පැකට් එකේ බර / පරිමාව", "Full packet weight / volume"),
                food?.pack?.takeIf { !it.isNaN() }?.let { num(it) } ?: "", true)
        }

        fun d(e: EditText) = e.text.toString().replace(",", "").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0

        AlertDialog.Builder(this)
            .setTitle(if (isNew) t("අලුත් කෑමක්", "New food") else t("කෑම වෙනස් කරන්න", "Edit food"))
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Save") { _, _ ->
                val name = n.text.toString().trim().ifEmpty { ne.text.toString().trim() }
                if (name.isEmpty()) return@setPositiveButton
                val all = FoodStore.foods(this)
                val target = all.firstOrNull { it.id == food?.id }
                    ?: FoodStore.Food(FoodStore.nextId(all), name, 0.0, 0.0, 0.0, 0.0, 0.0,
                        packaged = packaged || food?.packaged == true,
                        measures = food?.measures ?: mutableListOf()).also { all += it }
                target.name = name; target.nameEn = ne.text.toString().trim()
                target.kcal = d(k); target.protein = d(p); target.carbs = d(c); target.fat = d(f); target.sugar = d(s)
                if (!old) target.unit = unit
                pk?.let { target.pack = it.text.toString().toDoubleOrNull()?.takeIf { x -> x > 0 } ?: Double.NaN }
                FoodStore.saveFoods(this, all)
                onSaved(target)
            }
            .setNegativeButton(t("අවලංගු", "Cancel"), null)
            .show()
    }

    private fun openTable() = startActivity(android.content.Intent(this, FoodTableActivity::class.java))

    private fun libraryDialog() {
        val foods = FoodStore.foods(this)
        val names = foods.map {
            (if (it.packaged) "📦 " else "") + "${it.show()}   (" +
                (if (it.per100) "100${it.unit} ${t("ට", "=")} " else "") + "${Math.round(it.kcal)} kcal)"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(t("මගේ කෑම ලැයිස්තුව", "My food list"))
            .setItems(names) { _, i ->
                val fd = foods[i]
                AlertDialog.Builder(this)
                    .setTitle(fd.show())
                    .setItems(arrayOf(
                        t("අගයන් වෙනස් කරන්න", "Edit values"),
                        t("මිනුම් (හැන්ද, කෝප්පය ...)", "Measures (spoon, cup ...)"),
                        t("ලැයිස්තුවෙන් මකන්න", "Delete from list")
                    )) { _, w ->
                        when (w) {
                            0 -> editFood(fd, fd.packaged) { libraryDialog() }
                            1 -> if (fd.measures.isEmpty()) newMeasure(fd) { libraryDialog() } else editMeasures(fd) { libraryDialog() }
                            else -> {
                                val all = FoodStore.foods(this)
                                all.removeAll { it.id == fd.id }
                                FoodStore.saveFoods(this, all)
                                libraryDialog()
                            }
                        }
                    }.show()
            }
            .setPositiveButton(t("+ අලුත්", "+ New")) { _, _ -> editFood(null, false) { libraryDialog() } }
            .setNegativeButton(t("වසන්න", "Close"), null)
            .show()
    }
}
