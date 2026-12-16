package lk.lifetrack.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.SleepSegmentEvent
import java.time.LocalDate

/** Receives sleep segments from Google Play services and asks the user to check last night. */
class SleepReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!SleepSegmentEvent.hasEvents(intent)) return
        SleepStore.markData(context)
        for (ev in SleepSegmentEvent.extractEvents(intent)) {
            if (ev.status == SleepSegmentEvent.STATUS_SUCCESSFUL) {
                SleepStore.addSegment(context, ev.startTimeMillis, ev.endTimeMillis)
            }
        }
        val today = LocalDate.now()
        val n = SleepStore.get(context, today) ?: return
        val key = "sleep_notified_$today"
        val p = StepStore.prefs(context)
        if (!n.ok && !p.getBoolean(key, false)) {
            p.edit().putBoolean(key, true).apply()
            Notifs.sleepCheck(context, n)
        }
    }
}
