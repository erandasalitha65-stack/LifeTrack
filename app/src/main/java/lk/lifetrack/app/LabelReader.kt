package lk.lifetrack.app

import com.google.mlkit.vision.text.Text
import java.util.Locale
import kotlin.math.abs

/** Reads a "Nutrition Facts" table from OCR text: takes the "per 100 g" column of every row. */
object LabelReader {

    class Result(
        val nutrients: MutableList<FoodStore.Nutrient>,
        val serving: Double?,
        val pack: Double?,
        val unit: String,
        val foundPer100Column: Boolean
    )

    private class Tok(val text: String, val cx: Float, val cy: Float, val h: Float)

    private val UNITS = setOf("g", "mg", "µg", "μg", "ug", "mcg", "kj", "kcal", "cal", "ml", "rae", "iu", "%", "µgrae", "μgrae", "ugrae")
    private val SKIP = listOf("serv", "pack", "phone", "contain", "liter", "litre", "ingredient", "net", "weight", "email", "batch", "exp", "mfd")
    private val NUM = Regex("^[<~]?(\\d+(?:[.,]\\d+)?)([a-zA-Zµμ%]*)$")

    private fun num(t: String): Pair<Double, String>? {
        val s = t.trim().replace("O", "0").replace("o", "0").trimEnd('*', ')', ',')
        val m = NUM.find(s) ?: return null
        val v = m.groupValues[1].replace(",", ".").toDoubleOrNull() ?: return null
        return v to m.groupValues[2].lowercase(Locale.US)
    }

    private fun isUnit(t: String) = t.lowercase(Locale.US).replace(" ", "") in UNITS

    private fun normUnit(u: String): String = when (u.lowercase(Locale.US).replace(" ", "")) {
        "mg" -> "mg"
        "µg", "μg", "ug", "mcg", "µgrae", "μgrae", "ugrae", "rae" -> "µg"
        "kj" -> "kJ"
        "kcal", "cal" -> "kcal"
        "iu" -> "IU"
        "ml" -> "ml"
        else -> "g"
    }

    /** Map a row label to a known nutrient key. */
    fun keyFor(label: String, unit: String): String? {
        val l = label.lowercase(Locale.US)
        if (SKIP.any { l.contains(it) }) return null
        if (unit == "kcal" || l.contains("kcal")) return "kcal"
        if (unit == "kJ") return "kj"
        if (l.contains("energy") || l.contains("calor")) return "kcal"
        if (l.contains("saturat")) return "sat_fat"
        if (l.contains("trans")) return "trans_fat"
        if (l.contains("mono")) return "mono_fat"
        if (l.contains("poly")) return "poly_fat"
        if (l.contains("cholest")) return "cholesterol"
        if (l.contains("sugar")) return "sugar"
        if (l.contains("fib")) return "fibre"
        if (l.contains("fat") || l.contains("lipid")) return "fat"
        if (l.contains("carb")) return "carbs"
        if (l.contains("protein")) return "protein"
        if (l.contains("sodium")) return "sodium"
        if (l.contains("salt")) return "salt"
        for (m in listOf("calcium", "iron", "potassium", "magnesium", "phosphorus", "zinc", "iodine", "selenium"))
            if (l.contains(m)) return m
        if (l.contains("b12") || l.contains("cobalamin")) return "vit_b12"
        if (l.contains("riboflavin") || l.contains("b2")) return "vit_b2"
        if (l.contains("thiamin") || l.contains("b1")) return "vit_b1"
        if (l.contains("niacin") || l.contains("b3")) return "vit_b3"
        if (l.contains("b6") || l.contains("pyridox")) return "vit_b6"
        if (l.contains("folate") || l.contains("folic") || l.contains("b9")) return "folate"
        Regex("vit[a-z]*\\.?\\s*([acdek])\\b").find(l)?.let { return "vit_" + it.groupValues[1] }
        if (l.contains("retinol")) return "vit_a"
        if (l.contains("ascorbic")) return "vit_c"
        return if (l.count { it.isLetter() } >= 3) "x:" + label.trim() else null
    }

    fun parse(text: Text): Result {
        val toks = mutableListOf<Tok>()
        for (b in text.textBlocks) for (line in b.lines) for (e in line.elements) {
            val r = e.boundingBox ?: continue
            toks += Tok(e.text, r.exactCenterX(), r.exactCenterY(), r.height().toFloat())
        }
        val all = text.text
        val unit = if (Regex("\\d\\s*ml\\b", RegexOption.IGNORE_CASE).containsMatchIn(all) &&
            !Regex("per\\s*100\\s*g\\b", RegexOption.IGNORE_CASE).containsMatchIn(all)) "ml" else "g"

        // serving size and pack size from the free text
        val serving = Regex("serv(?:ing)?\\s*size\\s*[:\\-]?\\s*(\\d+(?:[.,]\\d+)?)\\s*(g|ml)", RegexOption.IGNORE_CASE)
            .find(all)?.groupValues?.get(1)?.replace(",", ".")?.toDoubleOrNull()
        val count = Regex("servings?\\s*per\\s*(?:pack|container|package)\\s*[:\\-]?\\s*(\\d+(?:[.,]\\d+)?)", RegexOption.IGNORE_CASE)
            .find(all)?.groupValues?.get(1)?.replace(",", ".")?.toDoubleOrNull()
        var pack = if (serving != null && count != null) serving * count else null
        if (pack == null) {
            Regex("ne[t]+\\s*(?:weight|wt|content|vol(?:ume)?)?\\.?\\s*[:\\-]?\\s*(\\d+(?:[.,]\\d+)?)\\s*(kg|g|ml|l)\\b", RegexOption.IGNORE_CASE)
                .find(all)?.let {
                    val v = it.groupValues[1].replace(",", ".").toDoubleOrNull()
                    val u = it.groupValues[2].lowercase(Locale.US)
                    if (v != null) pack = if (u == "kg" || u == "l") v * 1000 else v
                }
        }

        if (toks.isEmpty()) return Result(mutableListOf(), serving, pack, unit, false)

        // group words into rows by their vertical position
        val medH = toks.map { it.h }.sorted()[toks.size / 2]
        val rows = mutableListOf<MutableList<Tok>>()
        for (t in toks.sortedBy { it.cy }) {
            val row = rows.lastOrNull()
            if (row != null && abs(row.map { it.cy }.average() - t.cy) < medH * 0.6) row += t else rows += mutableListOf(t)
        }
        rows.forEach { r -> r.sortBy { it.cx } }

        // find the "per 100 g" column
        var col100: Float? = null
        for ((i, r) in rows.withIndex()) {
            val near = r + (if (i > 0) rows[i - 1] else emptyList()) + (if (i + 1 < rows.size) rows[i + 1] else emptyList())
            if (near.none { it.text.lowercase(Locale.US).contains("per") }) continue
            val t = r.firstOrNull { it.text.lowercase(Locale.US).replace(" ", "").let { s -> s == "100" || s == "100g" || s == "100ml" || s.startsWith("100g") } }
            if (t != null) { col100 = t.cx; break }
        }

        val out = mutableListOf<FoodStore.Nutrient>()
        val seen = mutableSetOf<String>()
        for (r in rows) {
            val words = r.map { it.text }
            val lower = words.joinToString(" ").lowercase(Locale.US)
            if (lower.contains("per") && (lower.contains("100") || lower.contains("serv"))) continue  // header row

            val nums = r.mapNotNull { t -> num(t.text)?.let { Triple(t, it.first, it.second) } }
            if (nums.isEmpty()) continue
            val labelWords = r.filter { num(it.text) == null && !isUnit(it.text) && it.text.any { c -> c.isLetter() } }
            val label = labelWords.joinToString(" ") { it.text }.trim()
            var u = r.firstOrNull { isUnit(it.text) }?.text ?: nums.firstOrNull { it.third.isNotEmpty() }?.third ?: ""
            if (lower.contains("rae")) u = "µg"
            val unitN = normUnit(u)

            val pick = if (col100 != null) nums.minByOrNull { abs(it.first.cx - col100!!) }!! else nums.first()
            val key = keyFor(if (label.isEmpty() && (unitN == "kcal" || unitN == "kJ")) "energy" else label, unitN) ?: continue
            if (key in seen) continue
            seen += key
            out += FoodStore.Nutrient(key, FoodStore.displayName(key), pick.second, if (key == "kcal") "kcal" else unitN)
        }

        // kJ only -> kcal
        if (out.none { it.key == "kcal" }) {
            out.firstOrNull { it.key == "kj" }?.let {
                out += FoodStore.Nutrient("kcal", FoodStore.displayName("kcal"), Math.round(it.value / 4.184 * 10) / 10.0, "kcal")
            }
        }
        out.removeAll { it.key == "kj" }
        return Result(out, serving, pack, unit, col100 != null)
    }
}
