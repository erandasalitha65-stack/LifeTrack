package lk.lifetrack.app

import android.content.Context

/**
 * The built-in Sri Lankan food list (assets/foods_lk.csv, values per 100 g / 100 ml).
 * Added once when the app first opens; the user's own foods and values are never changed,
 * only empty fields (fibre, GI, piece weight, salt, minerals) are filled in.
 * Raise VERSION when the file gets new foods: the missing ones are then added again.
 */
object DefaultFoods {
    private const val VERSION = 3   // 2: saturated fat for every food, 3: cholesterol
    private const val KEY = "builtin_foods_v"
    private const val FILE = "foods_lk.csv"

    /** Call when the app opens. Does nothing after the first time (until VERSION goes up). */
    fun ensure(c: Context) {
        val p = StepStore.prefs(c)
        val had = p.getInt(KEY, 0)
        if (had >= VERSION) return
        // first open: add every food; an update: only fill empty values (foods the user deleted stay deleted)
        try { add(c, addNew = had == 0); fillEaten(c) } catch (e: Exception) { return }   // try again next time
        p.edit().putInt(KEY, VERSION).apply()
    }

    /** Add the built-in foods that are missing (button in the food table). Returns how many were added. */
    fun restore(c: Context): Int = add(c, addNew = true)

    private fun key(s: String) = s.trim().lowercase().replace("‍", "").replace("‌", "").replace(Regex("\\s+"), " ")

    private val EXTRA_COL = Regex("^([a-z][a-z0-9_]*)_(mg|g|ug|mcg)$")

    private fun add(c: Context, addNew: Boolean): Int {
        val text = c.assets.open(FILE).bufferedReader(Charsets.UTF_8).use { it.readText() }.removePrefix("﻿")
        val lines = text.lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return 0
        val head = split(lines[0]).map { it.trim().lowercase() }
        val col = head.withIndex().associate { it.value to it.index }

        val foods = FoodStore.foods(c)
        val byName = HashMap<String, FoodStore.Food>()
        for (f in foods) {
            byName.putIfAbsent("si:" + key(f.name), f)
            if (f.nameEn.isNotEmpty()) byName.putIfAbsent("en:" + key(f.nameEn), f)
        }
        var next = FoodStore.nextId(foods)
        var added = 0

        for (line in lines.drop(1)) {
            val cells = split(line)
            fun s(k: String) = col[k]?.let { cells.getOrNull(it) }?.trim() ?: ""
            fun d(k: String) = s(k).toDoubleOrNull()
            val name = s("name")
            val kcal = d("kcal") ?: continue
            if (name.isEmpty()) continue
            val en = s("name_en")
            val extras = col.mapNotNull { (cn, i) ->
                val m = EXTRA_COL.matchEntire(cn) ?: return@mapNotNull null
                if (cn == "piece_g") return@mapNotNull null
                val v = cells.getOrNull(i)?.trim()?.toDoubleOrNull() ?: return@mapNotNull null
                val u = m.groupValues[2].let { if (it == "ug" || it == "mcg") "µg" else it }
                FoodStore.Nutrient(m.groupValues[1], "", v, u)
            }
            val fibre = d("fibre") ?: 0.0
            val gi = d("gi") ?: Double.NaN
            val piece = d("piece_g") ?: Double.NaN
            val pieceName = s("piece_name")
            val saltF = d("salt_f") ?: Double.NaN

            val old = byName["si:" + key(name)] ?: (if (en.isNotEmpty()) byName["en:" + key(en)] else null)
            if (old == null) {
                if (!addNew) continue
                val f = FoodStore.Food(next++, name, kcal, d("protein") ?: 0.0, d("carbs") ?: 0.0, d("fat") ?: 0.0,
                    d("sugar") ?: 0.0, per100 = true, unit = if (s("unit") == "ml") "ml" else "g", nameEn = en,
                    gi = gi, piece = piece, pieceName = pieceName, saltF = saltF)
                f.extras.addAll(extras)
                if (fibre > 0) f.fibre = fibre
                foods += f
                byName["si:" + key(name)] = f
                if (en.isNotEmpty()) byName["en:" + key(en)] = f
                added++
            } else {
                // the user's food: keep every value, fill only what is empty
                if (old.nameEn.isEmpty() && en.isNotEmpty()) old.nameEn = en
                if (old.fibre <= 0 && fibre > 0) old.fibre = fibre
                if (old.gi.isNaN() && !gi.isNaN()) old.gi = gi
                if (old.piece.isNaN() && !piece.isNaN()) { old.piece = piece; old.pieceName = pieceName }
                if (old.saltF.isNaN() && !saltF.isNaN() && !old.packaged) old.saltF = saltF
                for (n in extras) if (old.extras.none { it.key == n.key && it.unit == n.unit }) old.extras.add(n)
            }
        }
        FoodStore.saveFoods(c, foods)
        return added
    }

    /**
     * Foods already eaten keep the values they had then. Give them the saturated fat and
     * cholesterol of the same food in the list, so past days show them too.
     */
    private fun fillEaten(c: Context) {
        val byName = HashMap<String, FoodStore.Food>()
        for (f in FoodStore.foods(c)) byName.putIfAbsent(key(f.name), f)
        val days = StepStore.prefs(c).all.keys.mapNotNull {
            if (it.startsWith("food_")) try { java.time.LocalDate.parse(it.removePrefix("food_")) } catch (e: Exception) { null } else null
        }
        for (d in days) {
            val list = FoodStore.entries(c, d)
            var changed = false
            val out = list.map { e ->
                val f = byName[key(e.name)] ?: return@map e
                val add = mutableListOf<FoodStore.Nutrient>()
                if (e.extras.none { it.key == "sat_fat" } && f.satFat > 0 && f.fat > 0 && e.fat > 0)
                    add += FoodStore.Nutrient("sat_fat", "", Math.round(e.fat * f.satFat / f.fat * 10) / 10.0, "g")   // same share of the fat
                if (e.extras.none { it.key == "cholesterol" }) {
                    val ch = f.extras.firstOrNull { it.key == "cholesterol" && it.unit == "mg" }?.value
                    if (ch != null && ch > 0 && Math.abs(e.kcal - f.kcal) < 1) add += FoodStore.Nutrient("cholesterol", "", ch, "mg")
                }
                if (add.isEmpty()) return@map e
                changed = true
                FoodStore.Entry(e.name, e.kcal, e.protein, e.carbs, e.fat, e.sugar, e.qty, e.per100, e.unit, e.time, e.packId,
                    e.extras + add, e.nameEn, e.piece, e.pieceName, e.saltF)
            }
            if (changed) FoodStore.saveEntries(c, d, out)
        }
    }

    /** Split one CSV line; quotes may hold commas. */
    private fun split(line: String): List<String> {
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
                ',' -> { out += cur.toString(); cur.setLength(0) }
                else -> cur.append(ch)
            }
            i++
        }
        out += cur.toString()
        return out
    }
}
