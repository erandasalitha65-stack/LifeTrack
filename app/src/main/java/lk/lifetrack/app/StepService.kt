package lk.lifetrack.app

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock

/** Runs all the time (with a notification) and counts steps even when the app is closed. */
class StepService : Service(), SensorEventListener {

    private var sm: SensorManager? = null
    private val handler = Handler(Looper.getMainLooper())
    private var lastNotify = 0L
    private var pending = false
    private val notifyRunnable = Runnable {
        pending = false
        lastNotify = SystemClock.elapsedRealtime()
        Notifs.update(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Notifs.createChannels(this)
        val n = Notifs.progress(this, StepStore.today(this), StepStore.goal(this))
        if (!goForeground(withLocation = true) && !goForeground(withLocation = false)) {
            stopSelf()
            return
        }

        val manager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        val p = StepStore.prefs(this)
        if (sensor == null) {
            p.edit().putBoolean(StepStore.KEY_SENSOR_MISSING, true).apply()
            stopSelf()
            return
        }
        p.edit().putBoolean(StepStore.KEY_SENSOR_MISSING, false).apply()
        sm = manager
        // Step counter = exact total (sometimes arrives in groups of steps)
        manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI, 0)
        // Step detector = fires on every single step, used for the live count
        manager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)?.let {
            manager.registerListener(this, it, SensorManager.SENSOR_DELAY_FASTEST, 0)
            hasDetector = true
        }
        // measures each step's length (pocket: thigh swing, bag: walking speed / bounce)
        stride = StrideMeter(this, manager)
    }

    private var liveExtra = 0
    private var liveDay = ""
    private var hasDetector = false
    private var lastCounterToday = -1
    private val walks by lazy { WalkTracker(this) }
    private var walksStarted = false
    private var stride: StrideMeter? = null

    /** Foreground notification. With location type only when the location permission is granted. */
    private fun goForeground(withLocation: Boolean): Boolean {
        val n = Notifs.progress(this, StepStore.today(this), StepStore.goal(this))
        return try {
            if (Build.VERSION.SDK_INT >= 34) {
                var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
                if (withLocation) {
                    if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return false
                    type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                }
                startForeground(Notifs.ID_PROGRESS, n, type)
            } else {
                startForeground(Notifs.ID_PROGRESS, n)
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // started again from the app (in front): now location may be allowed
        goForeground(withLocation = true)
        if (!walksStarted && sm != null) { walks.begin(); walksStarted = true }
        return START_STICKY
    }

    override fun onDestroy() {
        if (walksStarted) walks.end()
        stride?.end()
        StrideStore.flush(this)
        sm?.unregisterListener(this)
        handler.removeCallbacks(notifyRunnable)
        super.onDestroy()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val day = java.time.LocalDate.now()
        if (day.toString() != liveDay) { liveDay = day.toString(); liveExtra = 0 }
        when (event.sensor.type) {
            Sensor.TYPE_STEP_COUNTER -> {
                val today = StepStore.addRaw(this, event.values[0].toLong())
                if (!hasDetector && lastCounterToday >= 0 && today > lastCounterToday) walks.onSteps(today - lastCounterToday)
                lastCounterToday = today
                liveExtra = 0
                StepStore.setLive(this, today)
                Notifs.checkGoal(this, today)
            }
            Sensor.TYPE_STEP_DETECTOR -> {
                liveExtra++
                walks.onSteps(1)
                stride?.onStep(event.timestamp)
                val live = StepStore.stored(this, day) + liveExtra
                StepStore.setLive(this, live)
                Notifs.checkGoal(this, live)
            }
            else -> return
        }
        LifeWidget.maybeUpdate(this)   // home screen widget, at most once a minute
        // update the notification at most every 2 seconds
        if (!pending) {
            val wait = 2000L - (SystemClock.elapsedRealtime() - lastNotify)
            pending = true
            handler.postDelayed(notifyRunnable, wait.coerceAtLeast(0L))
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    companion object {
        fun hasPermission(c: Context): Boolean =
            Build.VERSION.SDK_INT < 29 ||
                c.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

        fun start(c: Context) {
            if (!hasPermission(c)) return
            try {
                c.startForegroundService(Intent(c, StepService::class.java))
            } catch (e: Exception) {
            }
        }
    }
}
