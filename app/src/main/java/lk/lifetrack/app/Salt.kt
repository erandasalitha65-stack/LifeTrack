package lk.lifetrack.app

import android.content.Context

/**
 * Salt added while cooking (mess / home food), as a share of the dish's weight.
 * Each cooked food has a salt factor: 1 = an ordinary curry, 1.4 = sambol, 0.15 = boiled rice ...
 * Added sodium per 100 g = level % x factor x 393 mg (1 g salt has 393 mg sodium).
 */
object Salt {
    private const val KEY = "salt_pct"
    const val LOW = 1.0
    const val NORMAL = 1.3
    const val HIGH = 1.8
    const val NA_PER_G_SALT = 393.0
    const val DAY_LIMIT_MG = 2000.0   // WHO: under 2,000 mg sodium (5 g salt) a day

    @Volatile var pct = NORMAL
        private set

    fun load(c: Context) { pct = Math.round(StepStore.prefs(c).getFloat(KEY, NORMAL.toFloat()) * 100) / 100.0 }

    fun set(c: Context, v: Double) {
        pct = v
        StepStore.prefs(c).edit().putFloat(KEY, v.toFloat()).apply()
    }

    /** Sodium (mg) added by cooking salt for an amount in 100 g units. */
    fun addedSodium(qty100: Double, factor: Double): Double =
        if (factor.isNaN() || factor <= 0) 0.0 else qty100 * 100.0 * (pct * factor / 100.0) * NA_PER_G_SALT
}
