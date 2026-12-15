package lk.lifetrack.app

import android.content.Context
import java.time.LocalDate

/**
 * Shows, next to a lab result, what the food diary says about the days before that test.
 * Only puts the numbers side by side; it never says what caused a result.
 * Turned on with a tick in Settings (off at first).
 */
object FoodLink {
    private const val KEY_ON = "report_food_link"

    fun on(c: Context): Boolean = StepStore.prefs(c).getBoolean(KEY_ON, false)
    fun set(c: Context, v: Boolean) = StepStore.prefs(c).edit().putBoolean(KEY_ON, v).apply()

    /** index in FoodStore.totals(): 0 kcal, 1 protein, 2 carbs, 3 fat, 4 sugar */
    class Rule(val days: Int, val parts: List<Int>, val includeTestDay: Boolean)

    /** Which food numbers go with which test, found by the test's name. Null = none. */
    fun rule(t: ReportStore.Test): Rule? {
        val n = t.name.lowercase()
        return when {
            n.contains("hba1c") -> Rule(90, listOf(2, 4), false)
            n.contains("fasting") && (n.contains("glucose") || n.contains("sugar")) -> Rule(7, listOf(2, 4), false)
            n.contains("fbs") -> Rule(7, listOf(2, 4), false)
            n.contains("random blood sugar") || n.contains("rbs") -> Rule(7, listOf(2, 4), true)
            n.contains("post prandial") || n.contains("ppbs") -> Rule(7, listOf(2, 4), true)
            n.contains("triglyceride") -> Rule(30, listOf(3, 4), false)
            n.contains("cholesterol") || n.contains("ldl") || n.contains("hdl") || n.contains("cho/hdl") -> Rule(90, listOf(3), false)
            else -> null
        }
    }

    class Result(val days: Int, val logged: Int, val avg: DoubleArray)

    /** Food averages per logged day over the days before the test date. */
    fun before(c: Context, t: ReportStore.Test, date: String): Result? {
        val r = rule(t) ?: return null
        val d = try { LocalDate.parse(date) } catch (e: Exception) { return null }
        val end = if (r.includeTestDay) d else d.minusDays(1)
        val sum = DoubleArray(5)
        var logged = 0
        for (i in 0 until r.days) {
            val list = FoodStore.entries(c, end.minusDays(i.toLong()))
            if (list.isEmpty()) continue
            val tt = FoodStore.totals(list)
            for (k in 0 until 5) sum[k] += tt[k]
            logged++
        }
        val avg = DoubleArray(5) { if (logged > 0) sum[it] / logged else 0.0 }
        return Result(r.days, logged, avg)
    }

    private fun partName(i: Int) = when (i) {
        0 -> L.t("කැලරි", "Calories"); 1 -> L.t("ප්‍රෝටීන්", "Protein"); 2 -> L.t("කාබෝ", "Carbs")
        3 -> L.t("මේදය", "Fat"); else -> L.t("සීනි", "Sugar")
    }

    /** One line: "🍛 Before (90 days): Carbs 260 g · Sugar 30 g a day  (food logged 12/90 days)" */
    fun line(c: Context, t: ReportStore.Test, date: String): String? {
        val r = rule(t) ?: return null
        val res = before(c, t, date) ?: return null
        val head = "🍛 " + L.t("කලින් දවස් ${res.days}", "Before (${res.days} days)") + ": "
        if (res.logged == 0) return head + L.t("කෑම දාලා නැහැ", "no food logged")
        val nums = r.parts.joinToString("  ·  ") { "${partName(it)} ${Math.round(res.avg[it])} g" }
        return head + nums + L.t(" දවසකට", " a day") +
            L.t("  (කෑම දාපු දවස් ${res.logged}/${res.days})", "  (food logged ${res.logged}/${res.days} days)")
    }

    fun note(): String = L.t(
        "🍛 කෑම දත්ත එක ළඟ පෙන්නීමක් පමණි. ප්‍රතිඵලයට හේතුව මෙයින් කියන්න බැහැ. ප්‍රතිඵල ගැන වෛද්‍යවරයාගෙන් අහන්න.",
        "🍛 Food data shown side by side only. It cannot tell what caused a result. Ask your doctor about your results."
    )
}
