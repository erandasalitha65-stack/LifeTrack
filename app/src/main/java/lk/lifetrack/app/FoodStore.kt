package lk.lifetrack.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Food list (editable), packets, and what was eaten on each day. Values are per 100 g / 100 ml. */
object FoodStore {

    /** Any other nutrient from a label (fibre, sodium, vitamins ...). Value is for the same amount as the food. */
    class Nutrient(val key: String, val label: String, var value: Double, val unit: String)

    /** A household measure the user set for a food, e.g. "spoon" = 45 g. */
    class Measure(var name: String, var amount: Double)

    private val NAMES = mapOf(
        "kcal" to "කැලරි (Energy)", "protein" to "ප්‍රෝටීන් (Protein)", "carbs" to "කාබෝහයිඩ්‍රේට් (Carbohydrate)",
        "fat" to "මේදය (Fat)", "sugar" to "සීනි (Sugar)",
        "fibre" to "ආහාරමය තන්තු (Fibre)", "sat_fat" to "සංතෘප්ත මේදය (Saturated fat)",
        "trans_fat" to "ට්‍රාන්ස් මේදය (Trans fat)", "mono_fat" to "Monounsaturated fat", "poly_fat" to "Polyunsaturated fat",
        "cholesterol" to "කොලෙස්ටරෝල් (Cholesterol)", "sodium" to "සෝඩියම් (Sodium)", "salt" to "ලුණු (Salt)",
        "calcium" to "කැල්සියම් (Calcium)", "iron" to "යකඩ (Iron)", "potassium" to "පොටෑසියම් (Potassium)",
        "magnesium" to "මැග්නීසියම් (Magnesium)", "phosphorus" to "පොස්පරස් (Phosphorus)", "zinc" to "සින්ක් (Zinc)",
        "iodine" to "අයඩින් (Iodine)", "selenium" to "සෙලීනියම් (Selenium)",
        "vit_a" to "Vitamin A", "vit_b1" to "Vitamin B1 (Thiamin)", "vit_b2" to "Vitamin B2 (Riboflavin)",
        "vit_b3" to "Vitamin B3 (Niacin)", "vit_b6" to "Vitamin B6", "vit_b12" to "Vitamin B12", "folate" to "Folate (B9)",
        "vit_c" to "Vitamin C", "vit_d" to "Vitamin D", "vit_e" to "Vitamin E", "vit_k" to "Vitamin K"
    )

    /** Order in which nutrients are listed. */
    val ORDER = listOf(
        "kcal", "protein", "carbs", "sugar", "fibre", "fat", "sat_fat", "trans_fat", "mono_fat", "poly_fat",
        "cholesterol", "sodium", "salt", "potassium", "calcium", "phosphorus", "magnesium", "iron", "zinc", "iodine", "selenium",
        "vit_a", "vit_b1", "vit_b2", "vit_b3", "vit_b6", "vit_b12", "folate", "vit_c", "vit_d", "vit_e", "vit_k"
    )

    /** Name of a nutrient in the current language. */
    fun displayName(key: String): String = L.pick(NAMES[key] ?: key.removePrefix("x:"))

    private fun extrasToJson(list: List<Nutrient>): JSONArray {
        val a = JSONArray()
        for (n in list) a.put(JSONObject().put("k", n.key).put("l", n.label).put("v", n.value).put("u", n.unit))
        return a
    }

    private fun extrasFrom(a: JSONArray?): MutableList<Nutrient> {
        val out = mutableListOf<Nutrient>()
        if (a == null) return out
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            out += Nutrient(o.getString("k"), o.optString("l", ""), o.optDouble("v", 0.0), o.optString("u", "g"))
        }
        return out
    }

    /** per100 = values are for 100 g / 100 ml; otherwise (old foods only) for 1 serving. */
    class Food(
        var id: Long, var name: String,
        var kcal: Double, var protein: Double, var carbs: Double, var fat: Double, var sugar: Double,
        var per100: Boolean = true, var unit: String = "g",
        var pack: Double = Double.NaN, var serving: Double = Double.NaN,
        var extras: MutableList<Nutrient> = mutableListOf(),
        var nameEn: String = "",
        var measures: MutableList<Measure> = mutableListOf(),
        var packaged: Boolean = false,
        var gi: Double = Double.NaN,   // glycaemic index; NaN = not known. Not added up in day totals.
        var piece: Double = Double.NaN,   // g / ml in one piece (egg, biscuit, bun ...); NaN = not counted
        var pieceName: String = "",       // "බිත්තර / eggs"
        var saltF: Double = Double.NaN    // cooking-salt factor (see Salt); NaN = no salt added in cooking
    ) {
        fun show(): String = if (L.en && nameEn.isNotEmpty()) nameEn else name

        /** Fibre in g (kept with the other label nutrients, so day totals count it). */
        var fibre: Double
            get() = extras.firstOrNull { it.key == "fibre" && it.unit == "g" }?.value ?: 0.0
            set(v) {
                extras.removeAll { it.key == "fibre" && it.unit == "g" }
                if (v > 0) extras.add(Nutrient("fibre", "", v, "g"))
            }

        /** Saturated fat in g (also kept with the label nutrients). */
        var satFat: Double
            get() = extras.firstOrNull { it.key == "sat_fat" && it.unit == "g" }?.value ?: 0.0
            set(v) {
                extras.removeAll { it.key == "sat_fat" && it.unit == "g" }
                if (v > 0) extras.add(Nutrient("sat_fat", "", v, "g"))
            }
    }

    /** qty = number of servings, or (for per100 food) amount / 100. */
    class Entry(
        val name: String,
        val kcal: Double, val protein: Double, val carbs: Double, val fat: Double, val sugar: Double,
        var qty: Double,
        val per100: Boolean = false, val unit: String = "g",
        val time: String = "", val packId: Long = -1L,
        val extras: List<Nutrient> = emptyList(),
        val nameEn: String = "",
        val piece: Double = Double.NaN, val pieceName: String = "",
        val saltF: Double = Double.NaN
    ) {
        fun show(): String = if (L.en && nameEn.isNotEmpty()) nameEn else name

        /** The same food eaten another time. */
        fun again(q: Double, at: String) = Entry(name, kcal, protein, carbs, fat, sugar, q, per100, unit, at, -1L,
            extras, nameEn, piece, pieceName, saltF)
    }

    /** A packet the user has at home: which food, full size and what is left. */
    class Pack(val id: Long, val foodId: Long, val size: Double, var left: Double)

    private const val KEY_FOODS = "foods_json"
    private const val KEY_VERSION = "foods_v"
    private const val OLD_DEFAULTS = 25L   // ids 1..25 were the first (per serving) list
    private fun dayKey(d: LocalDate) = "food_$d"

    // ---------- food list ----------

    fun foods(c: Context): MutableList<Food> {
        val p = StepStore.prefs(c)
        val js = p.getString(KEY_FOODS, null)
        if (js == null) {
            // version 3: no ready-made foods; the user fills the food table
            val list = mutableListOf<Food>()
            saveFoods(c, list)
            p.edit().putInt(KEY_VERSION, 3).apply()
            return list
        }
        val arr = JSONArray(js)
        val out = mutableListOf<Food>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val ms = mutableListOf<Measure>()
            o.optJSONArray("m")?.let { a ->
                for (j in 0 until a.length()) {
                    val m = a.getJSONObject(j)
                    ms += Measure(m.getString("n"), m.getDouble("a"))
                }
            }
            out += Food(
                o.getLong("id"), o.getString("n"),
                o.optDouble("k", 0.0), o.optDouble("p", 0.0), o.optDouble("c", 0.0),
                o.optDouble("f", 0.0), o.optDouble("s", 0.0),
                o.optBoolean("h", false), o.optString("un", "g"),
                o.optDouble("pk", Double.NaN), o.optDouble("sv", Double.NaN),
                extrasFrom(o.optJSONArray("x")),
                o.optString("ne", ""), ms,
                o.optBoolean("pkd", o.optBoolean("h", false) && !o.has("ne") && o.optLong("id") > OLD_DEFAULTS),
                o.optDouble("gi", Double.NaN),
                o.optDouble("pc", Double.NaN), o.optString("pcn", ""),
                o.optDouble("sf", Double.NaN)
            )
        }
        // version 2: per-100 g foods. Replace the first per-serving list with the new separate foods.
        if (p.getInt(KEY_VERSION, 1) < 2) {
            out.removeAll { it.id <= OLD_DEFAULTS && !it.per100 }
            out += defaults(nextId(out).coerceAtLeast(OLD_DEFAULTS + 1))
            saveFoods(c, out)
            p.edit().putInt(KEY_VERSION, 2).apply()
        }
        // version 3: remove the ready-made estimates (the user asked to start the list from his own values).
        // Foods the user made himself and label (packet) foods stay. Days already eaten keep their numbers.
        if (p.getInt(KEY_VERSION, 1) < 3) {
            val ready = defaults(0L).map { it.name }.toSet()
            out.removeAll { !it.packaged && it.nameEn.isNotEmpty() && it.name in ready }
            saveFoods(c, out)
            p.edit().putInt(KEY_VERSION, 3).apply()
        }
        return out
    }

    fun saveFoods(c: Context, list: List<Food>) {
        val arr = JSONArray()
        for (f in list) {
            val o = JSONObject().put("id", f.id).put("n", f.name).put("k", f.kcal).put("p", f.protein)
                .put("c", f.carbs).put("f", f.fat).put("s", f.sugar)
                .put("h", f.per100).put("un", f.unit).put("pkd", f.packaged)
            if (f.nameEn.isNotEmpty()) o.put("ne", f.nameEn)
            if (!f.pack.isNaN()) o.put("pk", f.pack)
            if (!f.serving.isNaN()) o.put("sv", f.serving)
            if (f.extras.isNotEmpty()) o.put("x", extrasToJson(f.extras))
            if (!f.gi.isNaN()) o.put("gi", f.gi)
            if (!f.piece.isNaN()) o.put("pc", f.piece)
            if (f.pieceName.isNotEmpty()) o.put("pcn", f.pieceName)
            if (!f.saltF.isNaN()) o.put("sf", f.saltF)
            if (f.measures.isNotEmpty()) {
                val a = JSONArray()
                for (m in f.measures) a.put(JSONObject().put("n", m.name).put("a", m.amount))
                o.put("m", a)
            }
            arr.put(o)
        }
        StepStore.prefs(c).edit().putString(KEY_FOODS, arr.toString()).apply()
    }

    fun updateFood(c: Context, f: Food) {
        val all = foods(c)
        val i = all.indexOfFirst { it.id == f.id }
        if (i >= 0) all[i] = f else all += f
        saveFoods(c, all)
    }

    fun nextId(list: List<Food>): Long = (list.maxOfOrNull { it.id } ?: 0L) + 1L

    // ---------- daily log ----------

    fun entries(c: Context, d: LocalDate): MutableList<Entry> {
        val js = StepStore.prefs(c).getString(dayKey(d), null) ?: return mutableListOf()
        return entriesFrom(JSONArray(js))
    }

    fun entriesFrom(arr: JSONArray): MutableList<Entry> {
        val out = mutableListOf<Entry>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out += Entry(
                o.getString("n"), o.optDouble("k", 0.0), o.optDouble("p", 0.0), o.optDouble("c", 0.0),
                o.optDouble("f", 0.0), o.optDouble("s", 0.0), o.optDouble("q", 1.0),
                o.optBoolean("h", false), o.optString("un", "g"),
                o.optString("t", ""), o.optLong("pid", -1L),
                extrasFrom(o.optJSONArray("x")),
                o.optString("ne", ""),
                o.optDouble("pc", Double.NaN), o.optString("pcn", ""),
                o.optDouble("sf", Double.NaN)
            )
        }
        return out
    }

    fun saveEntries(c: Context, d: LocalDate, list: List<Entry>) {
        StepStore.prefs(c).edit().putString(dayKey(d), entriesTo(list).toString()).apply()
    }

    fun entriesTo(list: List<Entry>): JSONArray {
        val arr = JSONArray()
        for (e in list) {
            val o = JSONObject().put("n", e.name).put("k", e.kcal).put("p", e.protein).put("c", e.carbs)
                .put("f", e.fat).put("s", e.sugar).put("q", e.qty)
                .put("h", e.per100).put("un", e.unit)
                .put("t", e.time).put("pid", e.packId)
            if (e.nameEn.isNotEmpty()) o.put("ne", e.nameEn)
            if (e.extras.isNotEmpty()) o.put("x", extrasToJson(e.extras))
            if (!e.piece.isNaN()) o.put("pc", e.piece)
            if (e.pieceName.isNotEmpty()) o.put("pcn", e.pieceName)
            if (!e.saltF.isNaN()) o.put("sf", e.saltF)
            arr.put(o)
        }
        return arr
    }

    /** "බිත්තර / eggs" -> the word for the current language. Empty -> pieces. */
    fun pieceWord(both: String): String {
        if (both.isBlank()) return L.t("ගණන", "pcs")
        val p = both.split(" / ")
        return if (p.size == 2) (if (L.en) p[1].trim() else p[0].trim()) else both.trim()
    }

    /** "2 බිත්තර" for a counted food, or null. */
    fun countText(e: Entry): String? {
        if (!e.per100 || e.piece.isNaN() || e.piece <= 0) return null
        val n = e.qty * 100 / e.piece
        val r = Math.round(n * 2) / 2.0   // to the nearest half
        if (r <= 0 || Math.abs(n - r) > 0.05) return null   // not a whole / half count: grams only
        val s = if (r == Math.floor(r)) r.toLong().toString() else r.toString()
        return "$s ${pieceWord(e.pieceName)}"
    }

    fun nowTime(): String = java.time.LocalTime.now().withSecond(0).withNano(0).toString()

    /** Add an amount in grams / ml of a food (per100), or servings for old per-serving foods. */
    fun add(c: Context, d: LocalDate, f: Food, qty: Double, packId: Long = -1L) {
        val list = entries(c, d)
        list += entryOf(f, qty, nowTime(), packId)
        saveEntries(c, d, list)
    }

    /** What is written in the diary for a food, with the mess's cooking oil (Settings) counted in. */
    fun entryOf(f: Food, qty: Double, time: String, packId: Long = -1L) =
        Entry(f.name, Oil.kcal(f), f.protein, f.carbs, Oil.fat(f), f.sugar, qty, f.per100, f.unit, time, packId, f.extras, f.nameEn,
            f.piece, f.pieceName, f.saltF)

    // ---------- favourites: one tap adds the food with its usual amount ----------

    /** amount = g / ml for per-100 foods, or servings for old per-serving foods. */
    class Fav(val foodId: Long, var amount: Double)

    private const val KEY_FAVS = "favs_json"

    fun favs(c: Context): MutableList<Fav> {
        val js = StepStore.prefs(c).getString(KEY_FAVS, null) ?: return mutableListOf()
        val a = JSONArray(js)
        return (0 until a.length()).map { i -> a.getJSONObject(i).let { Fav(it.getLong("f"), it.getDouble("a")) } }.toMutableList()
    }

    fun saveFavs(c: Context, list: List<Fav>) {
        val a = JSONArray()
        for (f in list) a.put(JSONObject().put("f", f.foodId).put("a", f.amount))
        StepStore.prefs(c).edit().putString(KEY_FAVS, a.toString()).apply()
    }

    /** Add a favourite; the same food with the same amount is not added twice. */
    fun addFav(c: Context, foodId: Long, amount: Double): Boolean {
        val list = favs(c)
        if (list.any { it.foodId == foodId && Math.abs(it.amount - amount) < 0.01 }) return false
        list += Fav(foodId, amount)
        saveFavs(c, list)
        return true
    }

    // ---------- packets ----------

    private const val KEY_PACKS = "packs_json"

    fun packs(c: Context): MutableList<Pack> {
        val js = StepStore.prefs(c).getString(KEY_PACKS, null) ?: return mutableListOf()
        val arr = JSONArray(js)
        val out = mutableListOf<Pack>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out += Pack(o.getLong("id"), o.getLong("fid"), o.getDouble("sz"), o.getDouble("lf"))
        }
        return out
    }

    fun savePacks(c: Context, list: List<Pack>) {
        val arr = JSONArray()
        for (p in list) arr.put(JSONObject().put("id", p.id).put("fid", p.foodId).put("sz", p.size).put("lf", p.left))
        StepStore.prefs(c).edit().putString(KEY_PACKS, arr.toString()).apply()
    }

    fun newPack(c: Context, foodId: Long, size: Double): Pack {
        val list = packs(c)
        val p = Pack((list.maxOfOrNull { it.id } ?: 0L) + 1L, foodId, size, size)
        list += p
        savePacks(c, list)
        return p
    }

    /** Change what is left in a packet (negative = eaten). Returns the packet, or null if gone. */
    fun changeLeft(c: Context, packId: Long, delta: Double): Pack? {
        val list = packs(c)
        val p = list.firstOrNull { it.id == packId } ?: return null
        p.left = (p.left + delta).coerceIn(0.0, p.size)
        savePacks(c, list)
        return p
    }

    fun removePack(c: Context, packId: Long) {
        val list = packs(c)
        list.removeAll { it.id == packId }
        savePacks(c, list)
    }

    // ---------- totals ----------

    /** Every nutrient eaten in the day (main five + label extras), in display order. */
    fun allTotals(list: List<Entry>): List<Nutrient> {
        val t = totals(list)
        val map = linkedMapOf(
            "kcal" to Nutrient("kcal", displayName("kcal"), t[0], "kcal"),
            "protein" to Nutrient("protein", displayName("protein"), t[1], "g"),
            "carbs" to Nutrient("carbs", displayName("carbs"), t[2], "g"),
            "sugar" to Nutrient("sugar", displayName("sugar"), t[4], "g"),
            "fat" to Nutrient("fat", displayName("fat"), t[3], "g")
        )
        for (e in list) for (n in e.extras) {
            val id = n.key + "|" + n.unit
            val cur = map[id] ?: map[n.key]?.takeIf { it.unit == n.unit }
            if (cur != null) cur.value += n.value * e.qty
            else map[id] = Nutrient(
                n.key,
                if (n.key.startsWith("x:")) n.label.ifEmpty { displayName(n.key) } else displayName(n.key),
                n.value * e.qty, n.unit
            )
        }
        // salt added while cooking: an estimate from the salt level in Settings
        val cooked = list.sumOf { if (it.per100) Salt.addedSodium(it.qty, it.saltF) else 0.0 }
        if (cooked > 0) {
            val na = map["sodium|mg"] ?: map["sodium"]?.takeIf { it.unit == "mg" }
            if (na != null) na.value += cooked
            else map["sodium|mg"] = Nutrient("sodium", displayName("sodium"), cooked, "mg")
        }
        return map.values.sortedBy { ORDER.indexOf(it.key).let { i -> if (i < 0) 999 else i } }
    }

    /** Sodium (mg) for the day: from the foods' values plus the cooking-salt estimate. */
    fun sodium(list: List<Entry>): Double =
        allTotals(list).filter { it.key == "sodium" && it.unit == "mg" }.sumOf { it.value }

    /** [kcal, protein, carbs, fat, sugar] for the day. */
    fun totals(list: List<Entry>): DoubleArray {
        val t = DoubleArray(5)
        for (e in list) {
            t[0] += e.kcal * e.qty; t[1] += e.protein * e.qty; t[2] += e.carbs * e.qty
            t[3] += e.fat * e.qty; t[4] += e.sugar * e.qty
        }
        return t
    }

    // ---------- starting list: separate foods, approximate values per 100 g / 100 ml ----------
    // Curries with gravy get no ready measure: spoons differ, so the user sets their own.

    private class D(
        val si: String, val en: String, val unit: String,
        val k: Double, val p: Double, val c: Double, val f: Double, val s: Double,
        val m: List<Pair<String, Double>> = emptyList()
    )

    private fun defaults(firstId: Long): MutableList<Food> {
        val d = listOf(
            D("සුදු බත්", "White rice (cooked)", "g", 130.0, 2.7, 28.0, 0.3, 0.1, listOf("කෝප්පයක් / cup" to 180.0)),
            D("රතු බත්", "Red rice (cooked)", "g", 120.0, 2.6, 25.0, 0.9, 0.3, listOf("කෝප්පයක් / cup" to 180.0)),
            D("පරිප්පු කරි", "Dhal curry", "g", 120.0, 6.0, 13.0, 5.0, 1.0),
            D("මාළු කරි", "Fish curry", "g", 140.0, 16.0, 3.0, 7.0, 1.0),
            D("බැදපු මාළු", "Fried fish", "g", 230.0, 22.0, 4.0, 14.0, 0.0),
            D("කුකුළු මස් කරි", "Chicken curry", "g", 180.0, 17.0, 3.0, 11.0, 1.0),
            D("බැදපු කුකුළු මස්", "Fried chicken", "g", 260.0, 24.0, 8.0, 15.0, 0.0),
            D("කරවල බැදුම", "Fried dried fish", "g", 290.0, 45.0, 2.0, 11.0, 0.0),
            D("සෝයා මීට් කරි", "Soya meat curry", "g", 150.0, 14.0, 9.0, 7.0, 1.0),
            D("තම්බපු බිත්තර", "Boiled egg", "g", 155.0, 13.0, 1.1, 11.0, 1.1, listOf("බිත්තරයක් / egg" to 50.0)),
            D("බිත්තර ඔම්ලට්", "Omelette", "g", 190.0, 11.0, 1.0, 15.0, 1.0, listOf("බිත්තර 1ක ඔම්ලට් / 1-egg omelette" to 60.0)),
            D("අල කරි", "Potato curry", "g", 130.0, 2.0, 15.0, 7.0, 1.0),
            D("එළවළු කරි (බෝංචි, වට්ටක්කා ...)", "Vegetable curry", "g", 80.0, 2.0, 7.0, 5.0, 3.0),
            D("කොළ මැල්ලුම්", "Leaf mallum", "g", 110.0, 3.0, 7.0, 8.0, 1.0),
            D("පොල් සම්බෝල", "Pol sambol", "g", 300.0, 3.0, 10.0, 28.0, 3.0),
            D("ඉඳිආප්ප", "String hoppers", "g", 150.0, 2.5, 33.0, 0.5, 0.0, listOf("ඉඳිආප්පයක් / one" to 25.0)),
            D("පාන්", "Bread", "g", 265.0, 9.0, 49.0, 3.2, 5.0, listOf("පෙත්තක් / slice" to 30.0)),
            D("පොල් රොටී", "Pol roti", "g", 350.0, 6.0, 40.0, 18.0, 2.0, listOf("රොටියක් / one" to 90.0)),
            D("ආප්ප", "Hopper", "g", 200.0, 3.0, 35.0, 5.0, 2.0, listOf("ආප්පයක් / one" to 60.0)),
            D("කොත්තු", "Kottu", "g", 230.0, 9.0, 25.0, 10.0, 1.0),
            D("පරිප්පු වඩේ", "Dhal vadai", "g", 330.0, 12.0, 32.0, 17.0, 2.0, listOf("වඩේ එකක් / one" to 45.0)),
            D("කෙසෙල්", "Banana", "g", 89.0, 1.1, 23.0, 0.3, 12.0, listOf("ගෙඩියක් / one" to 100.0)),
            D("කිරි තේ (සීනි සමග)", "Milk tea (with sugar)", "ml", 60.0, 1.5, 9.0, 2.0, 8.0, listOf("කෝප්පයක් / cup" to 180.0)),
            D("ප්ලේන්ටී (සීනි සමග)", "Plain tea (with sugar)", "ml", 25.0, 0.0, 6.0, 0.0, 6.0, listOf("කෝප්පයක් / cup" to 180.0)),
            D("දියර කිරි", "Fresh milk", "ml", 62.0, 3.2, 4.8, 3.3, 4.8, listOf("වීදුරුවක් / glass" to 200.0)),
            D("සීනි", "Sugar", "g", 400.0, 0.0, 100.0, 0.0, 100.0, listOf("තේ හැන්දක් / teaspoon" to 5.0)),
            D("සිසිල් බීම", "Soft drink", "ml", 42.0, 0.0, 10.6, 0.0, 10.6, listOf("කෑන් එකක් / can" to 330.0))
        )
        val out = mutableListOf<Food>()
        d.forEachIndexed { i, x ->
            out += Food(
                firstId + i, x.si, x.k, x.p, x.c, x.f, x.s,
                per100 = true, unit = x.unit, nameEn = x.en,
                measures = x.m.map { Measure(it.first, it.second) }.toMutableList()
            )
        }
        return out
    }
}
