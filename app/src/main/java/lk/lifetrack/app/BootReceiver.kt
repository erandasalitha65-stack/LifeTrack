package lk.lifetrack.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Starts counting again after the phone restarts or the app is updated. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        StepService.start(context)
        SleepStore.register(context)
    }
}
