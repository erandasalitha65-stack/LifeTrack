package lk.lifetrack.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Toast
import java.time.LocalDate

/**
 * Clear chosen data, like clearing browsing history: tick what to delete and from which days.
 * Everything lives in one SharedPreferences file; dated data uses keys such as "food_2026-12-15".
 */
object DataReset {

    enum class Item(val si: String, val en: String) {
        EATEN("කාපු කෑම සටහන්", "Food eaten (diary)"),
        FOODS("කෑම ලැයිස්තුව (කෑම වගුවේ ඔයා දාපු / import කරපු කෑම) සහ 🍱 වේල්", "Food list (foods you typed or imported) and 🍱 meals"),
        PACKAGED("📦 පැකට් ලේබල් photo වලින් ගත්ත කෑම සහ පැකට් (ආයෙත් ගන්න බැහැ)", "📦 Foods read from packet label photos, and packets (cannot be got back)"),
        STEPS("පියවර ඉතිහාසය", "Step history"),
        WALKS("GPS ඇවිදීම්", "GPS walks"),
        SLEEP("නින්ද", "Sleep"),
        WATER("වතුර බීපු ප්‍රමාණය", "Water drunk"),
        WEIGHT("බර සටහන්", "Weight records"),
        REPORTS("වෛද්‍ය වාර්තා", "Medical reports"),
        ALL("⚠ සියල්ල (app එක මුල් තත්ත්වයට, සැකසුම් ඇතුළුව)", "⚠ Everything (app back to new, settings too)")
    }

    enum class Range { ALL, BEFORE_TODAY, OLDER_30, OLDER_7 }

    private val DATED = mapOf(
        "food_" to Item.EATEN, "d_" to Item.STEPS, "walks_" to Item.WALKS,
        "sleep_" to Item.SLEEP, "water_" to Item.WATER, "weight_" to Item.WEIGHT,
        "dm_" to Item.STEPS, "dn_" to Item.STEPS, "dp_" to Item.STEPS, "db_" to Item.STEPS
    )
    private val DATE_KEY = Regex("^(food_|d_|dm_|dn_|dp_|db_|walks_|sleep_|water_|weight_)(\\d{4}-\\d{2}-\\d{2})$")

    private fun inRange(d: LocalDate, r: Range, today: LocalDate): Boolean = when (r) {
        Range.ALL -> true
        Range.BEFORE_TODAY -> d.isBefore(today)
        Range.OLDER_30 -> d.isBefore(today.minusDays(30))
        Range.OLDER_7 -> d.isBefore(today.minusDays(7))
    }

    /** Deletes and returns how many saved records went. */
    fun run(c: Context, items: Set<Item>, range: Range): Int {
        val p = StepStore.prefs(c)
        Backup.forgetUndo(c)   // deleted data must not stay behind in the copy kept for "undo restore"
        if (Item.ALL in items) {
            val n = p.all.size
            p.edit().clear().commit()
            try { java.io.File(c.cacheDir, "exports").deleteRecursively() } catch (e: Exception) { }
            return n
        }
        val today = LocalDate.now()
        val e = p.edit()
        var n = 0
        for (k in p.all.keys) {
            val m = DATE_KEY.matchEntire(k) ?: continue
            val item = DATED[m.groupValues[1]] ?: continue
            if (item !in items) continue
            val d = try { LocalDate.parse(m.groupValues[2]) } catch (ex: Exception) { continue }
            if (item == Item.STEPS && d == today) continue   // today's count is still being made
            if (!inRange(d, range, today)) continue
            e.remove(k); n++
        }
        if (Item.REPORTS in items && p.contains("reports_json")) { e.remove("reports_json"); n++ }
        if (Item.FOODS in items && p.contains(Meals.KEY)) { e.remove(Meals.KEY); n++ }
        e.commit()

        // food list: typed / imported foods and label-photo foods are ticked apart,
        // because label foods cannot be made again without the packet
        val delTyped = Item.FOODS in items
        val delLabel = Item.PACKAGED in items
        if (delTyped || delLabel) {
            val foods = FoodStore.foods(c)
            val keep = foods.filter { f -> !(if (f.packaged) delLabel else delTyped) }
            n += foods.size - keep.size
            FoodStore.saveFoods(c, keep)
            // favourites and packets of deleted foods go too
            val ids = keep.map { it.id }.toSet()
            FoodStore.saveFavs(c, FoodStore.favs(c).filter { it.foodId in ids })
            FoodStore.savePacks(c, FoodStore.packs(c).filter { it.foodId in ids && !delLabel })
        }
        return n
    }

    /** The "clear data" window, opened from Settings. */
    fun show(a: Activity) {
        fun dp(v: Int) = (v * a.resources.displayMetrics.density).toInt()
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val tint = ColorStateList.valueOf(Ui.PEACH)

        box.addView(Ui.text(a, L.t("මකන්න ඕනේ ඒවා tick කරන්න:", "Tick what to delete:"), 14f, Ui.FG, true))
        val checks = Item.values().map { item ->
            CheckBox(a).apply {
                text = L.t(item.si, item.en)
                setTextColor(if (item == Item.ALL) Ui.RED else Ui.FG)
                buttonTintList = tint
                box.addView(this)
            }
        }
        // "everything" ticks and locks the rest
        val all = checks.last()
        all.setOnCheckedChangeListener { _, on ->
            for (cb in checks.dropLast(1)) { cb.isChecked = on; cb.isEnabled = !on }
        }

        box.addView(Ui.text(a, L.t("කාලය:", "From when:"), 14f, Ui.FG, true).apply { setPadding(0, dp(14), 0, 0) })
        val ranges = listOf(
            Range.ALL to L.t("සියලුම දවස්", "All days"),
            Range.BEFORE_TODAY to L.t("අද හැර කලින් දවස්", "All days before today"),
            Range.OLDER_30 to L.t("දවස් 30ට වඩා පරණ ඒවා", "Older than 30 days"),
            Range.OLDER_7 to L.t("දවස් 7ට වඩා පරණ ඒවා", "Older than 7 days")
        )
        val group = RadioGroup(a)
        ranges.forEachIndexed { i, (_, label) ->
            group.addView(RadioButton(a).apply {
                id = 1000 + i
                text = label
                setTextColor(Ui.FG)
                buttonTintList = tint
            })
        }
        group.check(1000)
        box.addView(group)
        box.addView(Ui.text(a, L.t(
            "කාලය අදාළ වෙන්නේ දවස් අනුව තියෙන දේවල් වලට. කෑම ලැයිස්තුව, 📦 පැකට් කෑම සහ වෛද්‍ය වාර්තා tick කළොත් සම්පූර්ණයෙන්ම මැකෙනවා. 📦 පැකට් කෑම tick නොකළොත් ඒවා ආරක්ෂිතව තියෙනවා. අද පියවර ගණන මැකෙන්නේ නැහැ.",
            "The time applies to day-by-day records. The food list, 📦 packet foods and medical reports are deleted in full if ticked. 📦 Packet foods stay safe unless ticked. Today's step count is kept."
        ), 12f, Ui.SUB).apply { setPadding(0, dp(8), 0, dp(8)) })

        AlertDialog.Builder(a)
            .setTitle(L.t("🗑 දත්ත මකන්න", "🗑 Clear data"))
            .setView(ScrollView(a).apply { addView(box) })
            .setNegativeButton(L.t("අවලංගු", "Cancel"), null)
            .setPositiveButton(L.t("මකන්න…", "Delete…")) { _, _ ->
                val items = Item.values().filterIndexed { i, _ -> checks[i].isChecked }.toSet()
                if (items.isEmpty()) {
                    Toast.makeText(a, L.t("කිසිවක් tick කරලා නැහැ.", "Nothing ticked."), Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val range = ranges[(group.checkedRadioButtonId - 1000).coerceIn(0, ranges.size - 1)].first
                confirm(a, items, range)
            }
            .show()
    }

    private fun confirm(a: Activity, items: Set<Item>, range: Range) {
        val list = (if (Item.ALL in items) listOf(Item.ALL) else items.toList()).joinToString("\n") { "• " + L.t(it.si, it.en) }
        AlertDialog.Builder(a)
            .setTitle(L.t("ඇත්තටම මකන්නද?", "Really delete?"))
            .setMessage(list + "\n\n" + L.t(
                "මැකුවොත් ආපහු ගන්න බැහැ. කලින් සැකසුම් වල \"⬆ සියල්ල Backup කරන්න\" ඔබලා backup එකක් ගන්න.",
                "This cannot be undone. Make a backup first: Settings > \"⬆ Back up everything\"."))
            .setNegativeButton(L.t("එපා", "No"), null)
            .setPositiveButton(L.t("ඔව්, මකන්න", "Yes, delete")) { _, _ ->
                val n = run(a, items, range)
                Toast.makeText(a, L.t("මැකුවා ($n)", "Deleted ($n)"), Toast.LENGTH_SHORT).show()
                // start the app again so every screen shows the cleared data
                val i = Intent(a, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                a.startActivity(i)
                a.finish()
            }
            .show()
    }
}
