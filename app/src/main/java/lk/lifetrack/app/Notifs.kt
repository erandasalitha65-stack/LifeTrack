package lk.lifetrack.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.LocalDate
import java.util.Locale

object Notifs {
    const val CH_PROGRESS = "live_steps"
    const val CH_GOAL = "goal_reached"
    const val ID_PROGRESS = 1
    const val ID_GOAL = 2

    /** Set while a GPS walk is being recorded. */
    @Volatile var walking: String? = null
    const val CH_SLEEP = "sleep_check"
    const val ID_SLEEP = 3

    fun createChannels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        val live = NotificationChannel(CH_PROGRESS, L.t("Live පියවර", "Live steps"), NotificationManager.IMPORTANCE_LOW)
        live.setShowBadge(false)
        nm.createNotificationChannel(live)
        nm.createNotificationChannel(
            NotificationChannel(CH_GOAL, L.t("ඉලක්කයට ආවා", "Goal reached"), NotificationManager.IMPORTANCE_DEFAULT)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_SLEEP, L.t("නින්ද", "Sleep"), NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    private fun openApp(c: Context): PendingIntent = PendingIntent.getActivity(
        c, 0, Intent(c, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun progress(c: Context, steps: Int, goal: Int): Notification {
        L.load(c)
        val pct = if (goal > 0) steps * 100 / goal else 0
        val km = String.format(Locale.US, "%.2f", StepStore.kmOn(c, java.time.LocalDate.now(), steps))
        val b = Notification.Builder(c, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_steps)
            .setContentTitle(L.t("අද පියවර ${StepStore.fmt(steps)}", "${StepStore.fmt(steps)} steps today"))
            .setContentText(walking ?: L.t("ඉලක්කය ${StepStore.fmt(goal)} න් $pct%  ·  $km km", "$pct% of ${StepStore.fmt(goal)}  ·  $km km"))
            .setProgress(goal, steps.coerceAtMost(goal), false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_STATUS)
            .setContentIntent(openApp(c))
        if (Build.VERSION.SDK_INT >= 31) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return b.build()
    }

    fun update(c: Context) {
        try {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.notify(ID_PROGRESS, progress(c, StepStore.today(c), StepStore.goal(c)))
        } catch (e: Exception) {
        }
    }

    fun checkGoal(c: Context, steps: Int) {
        L.load(c)
        val goal = StepStore.goal(c)
        val key = "goal_done_${LocalDate.now()}"
        val p = StepStore.prefs(c)
        if (steps >= goal && !p.getBoolean(key, false)) {
            p.edit().putBoolean(key, true).apply()
            try {
                val n = Notification.Builder(c, CH_GOAL)
                    .setSmallIcon(R.drawable.ic_stat_steps)
                    .setContentTitle(L.t("ඉලක්කයට ආවා! 🎉", "Goal reached! 🎉"))
                    .setContentText(L.t("අද පියවර ${StepStore.fmt(steps)}. ශාබාශ්!", "${StepStore.fmt(steps)} steps today. Well done!"))
                    .setAutoCancel(true)
                    .setContentIntent(openApp(c))
                    .build()
                c.getSystemService(NotificationManager::class.java).notify(ID_GOAL, n)
            } catch (e: Exception) {
            }
        }
    }

    /** Morning: "last night 22:40 - 05:50, is that right?" */
    fun sleepCheck(c: Context, n: SleepStore.Night) {
        L.load(c)
        try {
            createChannels(c)
            val pi = PendingIntent.getActivity(
                c, 3, Intent(c, SleepActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val b = Notification.Builder(c, CH_SLEEP)
                .setSmallIcon(R.drawable.ic_stat_steps)
                .setContentTitle(L.t("🌙 ඊයේ රෑ නින්ද: ", "🌙 Last night: ") + SleepStore.duration(n.minutes))
                .setContentText("${SleepStore.timeOf(n.start)} - ${SleepStore.timeOf(n.end)}  ·  " + L.t("හරිද බලන්න", "Tap to check"))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            c.getSystemService(NotificationManager::class.java).notify(ID_SLEEP, b)
        } catch (e: Exception) {
        }
    }
}
