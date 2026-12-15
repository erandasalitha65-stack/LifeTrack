package lk.lifetrack.app

import android.content.Context
import java.time.LocalDate

/** Body weight entries (one per day). */
object HealthStore {
    private const val PREFIX = "weight_"

    fun setWeight(c: Context, d: LocalDate, kg: Double) {
        StepStore.prefs(c).edit()
            .putFloat(PREFIX + d, kg.toFloat())
            .putInt(StepStore.KEY_WEIGHT, Math.round(kg).toInt())
            .apply()
    }

    fun removeWeight(c: Context, d: LocalDate) {
        StepStore.prefs(c).edit().remove(PREFIX + d).apply()
    }

    /** All weights, oldest first. */
    fun weights(c: Context): List<Pair<LocalDate, Double>> =
        StepStore.prefs(c).all.entries
            .filter { it.key.startsWith(PREFIX) && it.value is Float }
            .mapNotNull { e ->
                try { LocalDate.parse(e.key.removePrefix(PREFIX)) to (e.value as Float).toDouble() }
                catch (ex: Exception) { null }
            }
            .sortedBy { it.first }

    fun latestWeight(c: Context): Double? = weights(c).lastOrNull()?.second

    fun bmi(c: Context, kg: Double): Double {
        val m = StepStore.heightCm(c) / 100.0
        return kg / (m * m)
    }

    fun bmiLabel(b: Double): String = when {
        b < 18.5 -> L.t("සාමාන්‍යයට වඩා අඩු බර", "Below normal weight")
        b < 25.0 -> L.t("සාමාන්‍ය බර", "Normal weight")
        b < 30.0 -> L.t("සාමාන්‍යයට වඩා වැඩි බර", "Above normal weight")
        else -> L.t("ඉතා වැඩි බර", "Much above normal weight")
    }
}
