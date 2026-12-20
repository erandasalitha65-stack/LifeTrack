package lk.lifetrack.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Whole meals added with one tap: saved ones ("mess lunch") and what was eaten at this time on the last days. */
object Meals {
    const val KEY = "meals_json"

    class Meal(val name: String, val items: List<FoodStore.Entry>) {
        val kcal get() = items.sumOf { it.kcal * it.qty }
    }

    /** Part of the day: 0 = morning, 1 = midday, 2 = evening / night. */
    fun part(hour: Int): Int = when (hour) {
        in 4..10 -> 0
        in 11..15 -> 1
        else -> 2
    }

    private fun part(e: FoodStore.Entry): Int =
        e.time.substringBefore(':').toIntOrNull()?.let { part(it) } ?: -1

    fun saved(c: Context): MutableList<Meal> {
        val js = StepStore.prefs(c).getString(KEY, null) ?: return mutableListOf()
        val a = JSONArray(js)
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Meal(o.getString("n"), FoodStore.entriesFrom(o.getJSONArray("e")))
        }.toMutableList()
    }

    private fun store(c: Context, list: List<Meal>) {
        val a = JSONArray()
        for (m in list) a.put(JSONObject().put("n", m.name).put("e", FoodStore.entriesTo(m.items)))
        StepStore.prefs(c).edit().putString(KEY, a.toString()).apply()
    }

    /** A meal with the same name is replaced. */
    fun save(c: Context, m: Meal) {
        val all = saved(c)
        val i = all.indexOfFirst { it.name.equals(m.name, true) }
        if (i >= 0) all[i] = m else all += m
        store(c, all)
    }

    fun delete(c: Context, name: String) = store(c, saved(c).filter { it.name != name })

    /** Different meals of 2+ foods from this part of the day, newest first, from the 7 days before [day]. */
    fun recent(c: Context, day: LocalDate, part: Int): List<Pair<LocalDate, Meal>> {
        val out = mutableListOf<Pair<LocalDate, Meal>>()
        val seen = saved(c).map { key(it.items) }.toMutableSet()
        for (back in 1L..7L) {
            val d = day.minusDays(back)
            val items = FoodStore.entries(c, d).filter { part(it) == part }
            if (items.size >= 2 && seen.add(key(items))) out += d to Meal("", items)
            if (out.size == 3) break
        }
        return out
    }

    private fun key(items: List<FoodStore.Entry>) =
        items.map { "${it.name}|${Math.round(it.qty * 100)}" }.sorted().joinToString(";")

    /** Adds the meal to a day. The food table's values of today are used; a food deleted since keeps its old ones. */
    fun add(c: Context, day: LocalDate, m: Meal, size: Double = 1.0) {
        val foods = FoodStore.foods(c).associateBy { it.name }
        val list = FoodStore.entries(c, day)
        val now = FoodStore.nowTime()
        for (e in m.items) {
            val time = if (day == LocalDate.now() || e.time.isEmpty()) now else e.time
            val f = foods[e.name]?.takeIf { it.per100 == e.per100 && it.unit == e.unit }
            // not taken from a packet again: the packet list is changed only when the user eats from it there
            list += if (f != null) FoodStore.entryOf(f, e.qty * size, time) else e.again(e.qty * size, time)
        }
        FoodStore.saveEntries(c, day, list)
    }
}
