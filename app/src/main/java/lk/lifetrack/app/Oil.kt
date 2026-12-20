package lk.lifetrack.app

import android.content.Context

/**
 * Oil added in mess / shop cooking. In the food list a plain curry has about 2.4 g fat per 100 g, the same
 * curry tempered in oil about 7 g and a devilled one about 13 g. The user says how oily the place cooks, and
 * plain curries are raised towards those values. Only food added from then on changes, never past days.
 */
object Oil {
    private const val KEY = "oil_level"
    const val LIST = 0      // as in the food list
    const val TEMPERED = 1  // tempered in oil
    const val HEAVY = 2     // oil can be seen floating
    private const val KCAL_PER_G = 9.0

    @Volatile var level = LIST
        private set

    fun load(c: Context) { level = StepStore.prefs(c).getInt(KEY, LIST) }

    fun set(c: Context, v: Int) {
        level = v
        StepStore.prefs(c).edit().putInt(KEY, v).apply()
    }

    /** A cooked curry (salt factor 1). Rice, fried food, sambol, packets and raw food are left alone. */
    private fun curry(saltF: Double, packaged: Boolean) = !packaged && saltF in 0.95..1.05

    /** Extra fat, g per 100 g. Dishes that are already oily get less or nothing. */
    fun extraFat(fat: Double, saltF: Double, packaged: Boolean, lv: Int = level): Double {
        if (!curry(saltF, packaged)) return 0.0
        val (add, upTo) = when (lv) {
            TEMPERED -> 4.5 to 7.5
            HEAVY -> 8.0 to 11.0
            else -> return 0.0
        }
        return minOf(add, upTo - fat).coerceAtLeast(0.0)
    }

    private fun extra(f: FoodStore.Food) = if (f.per100) extraFat(f.fat, f.saltF, f.packaged) else 0.0
    fun fat(f: FoodStore.Food) = f.fat + extra(f)
    fun kcal(f: FoodStore.Food) = f.kcal + extra(f) * KCAL_PER_G

    /** How far off the calories may be: labels are close, food cooked by others is not. A rough guess. */
    fun doubt(saltF: Double, fromPacket: Boolean): Double = when {
        fromPacket -> 0.05
        !saltF.isNaN() && saltF >= 0.5 -> 0.20
        else -> 0.10
    }

    /** "from - to" calories for a day, to the nearest 50. */
    fun range(list: List<FoodStore.Entry>): Pair<Int, Int> {
        val total = list.sumOf { it.kcal * it.qty }
        val off = list.sumOf { it.kcal * it.qty * doubt(it.saltF, it.packId >= 0) }
        fun r(v: Double) = (Math.round(v / 50) * 50).toInt()
        return r(total - off) to r(total + off)
    }
}
