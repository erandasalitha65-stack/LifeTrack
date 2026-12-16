package lk.lifetrack.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.RemoteViews
import android.widget.Toast
import java.time.LocalDate

/**
 * Home screen widget: today's steps, water (+ glass / + bottle) and sleep
 * ("going to sleep" / "woke up"), without opening the app.
 */
class LifeWidget : AppWidgetProvider() {

    override fun onUpdate(c: Context, mgr: AppWidgetManager, ids: IntArray) {
        L.load(c)
        for (id in ids) mgr.updateAppWidget(id, views(c))
    }

    override fun onReceive(c: Context, intent: Intent) {
        super.onReceive(c, intent)
        L.load(c)
        val today = LocalDate.now()
        when (intent.action) {
            ACT_GLASS, ACT_BOTTLE -> {
                val ml = if (intent.action == ACT_GLASS) 250 else 500
                WaterStore.add(c, today, ml)
                toast(c, "💧 +$ml ml   ·   " + WaterStore.fmtL(WaterStore.total(c, today)) +
                    " / " + WaterStore.fmtL(WaterStore.goal(c)))
            }
            ACT_SLEEP -> {
                if (SleepStore.pendingStart(c) == null) {
                    SleepStore.startNow(c)
                    toast(c, L.t("😴 සුබ රාත්‍රියක්! නැගිට්ටම \"නැගිට්ටා\" ඔබන්න.", "😴 Good night! Tap \"Woke up\" when you get up."))
                } else {
                    val n = SleepStore.wakeNow(c)
                    toast(c, if (n == null) L.t("විනාඩි 10ට අඩුයි, නින්ද සටහන් කළේ නැහැ.", "Under 10 minutes, sleep not saved.")
                    else L.t("☀ සුබ උදෑසනක්! නින්ද: ", "☀ Good morning! Sleep: ") + SleepStore.duration(n.minutes))
                }
            }
            else -> return
        }
        updateAll(c)
    }

    private fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_SHORT).show()

    companion object {
        private const val ACT_GLASS = "lk.lifetrack.app.WIDGET_GLASS"
        private const val ACT_BOTTLE = "lk.lifetrack.app.WIDGET_BOTTLE"
        private const val ACT_SLEEP = "lk.lifetrack.app.WIDGET_SLEEP"
        @Volatile private var lastUpdate = 0L

        /** Redraw every LifeTrack widget on the home screen. */
        fun updateAll(c: Context) {
            try {
                val mgr = AppWidgetManager.getInstance(c)
                val ids = mgr.getAppWidgetIds(ComponentName(c, LifeWidget::class.java))
                if (ids.isEmpty()) return
                L.load(c)
                val v = views(c)
                for (id in ids) mgr.updateAppWidget(id, v)
                lastUpdate = SystemClock.elapsedRealtime()
            } catch (e: Exception) { }
        }

        /** For the step counter: redraw at most once a minute. */
        fun maybeUpdate(c: Context) {
            if (SystemClock.elapsedRealtime() - lastUpdate > 60_000L) updateAll(c)
        }

        private fun pi(c: Context, action: String, code: Int): PendingIntent =
            PendingIntent.getBroadcast(c, code, Intent(c, LifeWidget::class.java).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        private fun views(c: Context): RemoteViews {
            val v = RemoteViews(c.packageName, R.layout.widget_life)
            val today = LocalDate.now()

            // tidy columns: number on top, button under it
            v.setTextViewText(R.id.w_steps, "👣 " + StepStore.fmt(StepStore.today(c)))
            v.setTextViewText(R.id.w_steps_goal, "/ " + StepStore.fmt(StepStore.goal(c)))
            v.setTextViewText(R.id.w_water, "💧 " + WaterStore.fmtL(WaterStore.total(c, today)) + " / " + WaterStore.fmtL(WaterStore.goal(c)))
            v.setTextViewText(R.id.w_glass, "+250")
            v.setTextViewText(R.id.w_bottle, "+500")

            val start = SleepStore.pendingStart(c)
            if (start != null) {
                v.setTextViewText(R.id.w_sleep, "😴 " + SleepStore.timeOf(start))
                v.setTextViewText(R.id.w_sleep_btn, L.t("☀ නැගිට්ටා", "☀ Up"))
            } else {
                val n = SleepStore.get(c, today)
                v.setTextViewText(R.id.w_sleep, "🌙 " + (if (n != null) SleepStore.short(n.minutes) else "–"))
                v.setTextViewText(R.id.w_sleep_btn, L.t("😴 නින්ද", "😴 Sleep"))
            }

            val kcal = FoodStore.totals(FoodStore.entries(c, today))[0]
            v.setTextViewText(R.id.w_food, "🍛 " + StepStore.fmt(Math.round(kcal).toInt()))
            v.setTextViewText(R.id.w_food_btn, L.t("+ කෑම", "+ Food"))

            v.setOnClickPendingIntent(R.id.w_glass, pi(c, ACT_GLASS, 301))
            v.setOnClickPendingIntent(R.id.w_bottle, pi(c, ACT_BOTTLE, 302))
            v.setOnClickPendingIntent(R.id.w_sleep_btn, pi(c, ACT_SLEEP, 303))
            // "+ food" opens the food diary straight at "add food"
            val food = PendingIntent.getActivity(c, 304, Intent(c, FoodActivity::class.java)
                .putExtra(FoodActivity.EXTRA_ADD, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            v.setOnClickPendingIntent(R.id.w_food_btn, food)
            // the rest of the widget opens the app
            val open = PendingIntent.getActivity(c, 300, Intent(c, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
            v.setOnClickPendingIntent(R.id.w_root, open)
            return v
        }
    }
}
