package lk.lifetrack.app

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Measures the length of every step while walking.
 *
 * Pocket: the phone turns with the thigh. The gyroscope gives the thigh swing angle (θ)
 * over two steps, and step length = 2 × leg length × sin(θ / 2).
 * Bag / hand: step length from walking speed (learned in the pocket), else from the
 * up-and-down movement of the body (h): 2 × √(2 × leg × h − h²).
 *
 * Sensors run only while walking (they stop 10 s after the last step), to save battery.
 */
class StrideMeter(private val c: Context, private val sm: SensorManager) : SensorEventListener {

    private val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyro = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val prox = sm.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    private val light = sm.getDefaultSensor(Sensor.TYPE_LIGHT)

    val available: Boolean get() = accel != null && gyro != null

    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var wake: PowerManager.WakeLock? = null

    // recent samples
    private val gyroBuf = Buf(1024)      // rad/s, x y z
    private val vertBuf = Buf(1024)      // up-down acceleration (m/s²) in x
    private val grav = FloatArray(3)
    private var gravReady = 0

    // pocket hints
    private var near = false
    private var lux = 1000f

    // steps (sensor time, ns)
    private val stepTimes = ArrayDeque<Long>()
    private val waiting = ArrayDeque<Long>()

    private val stopper = Runnable { stop() }

    /** Called for every step from the step detector, with the step's time. */
    fun onStep(tsNanos: Long) {
        if (!available) return
        if (!running) start()
        handler.removeCallbacks(stopper)
        handler.postDelayed(stopper, 10_000)
        waiting.addLast(tsNanos)
        if (waiting.size > 20) waiting.removeFirst()
    }

    private fun start() {
        running = true
        gravReady = 0
        gyroBuf.clear(); vertBuf.clear(); stepTimes.clear(); waiting.clear()
        sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME)
        sm.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME)
        prox?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        light?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        try {
            // keep the phone awake only while walking, so no sensor data is lost
            val pm = c.getSystemService(Context.POWER_SERVICE) as PowerManager
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LifeTrack:stride").apply {
                setReferenceCounted(false); acquire(15 * 60_000L)
            }
        } catch (e: Exception) { }
    }

    private fun stop() {
        if (!running) return
        running = false
        sm.unregisterListener(this)
        try { wake?.release() } catch (e: Exception) { }
        wake = null
        StrideStore.flush(c)
    }

    fun end() {
        handler.removeCallbacks(stopper)
        stop()
    }

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                val a = 0.02f
                if (gravReady < 25) { // settle quickly at the start
                    for (i in 0..2) grav[i] = if (gravReady == 0) e.values[i] else grav[i] + 0.2f * (e.values[i] - grav[i])
                    gravReady++
                } else for (i in 0..2) grav[i] += a * (e.values[i] - grav[i])
                val gn = sqrt(grav[0] * grav[0] + grav[1] * grav[1] + grav[2] * grav[2])
                if (gn > 1f) {
                    val up = (e.values[0] * grav[0] + e.values[1] * grav[1] + e.values[2] * grav[2]) / gn - gn
                    vertBuf.add(e.timestamp, up, 0f, 0f)
                }
            }
            Sensor.TYPE_GYROSCOPE -> {
                gyroBuf.add(e.timestamp, e.values[0], e.values[1], e.values[2])
                // handle steps once the samples just after them have arrived
                while (waiting.isNotEmpty() && e.timestamp - waiting.first() > 80_000_000L) process(waiting.removeFirst())
            }
            Sensor.TYPE_PROXIMITY -> near = e.values[0] < minOf(prox?.maximumRange ?: 5f, 3f)
            Sensor.TYPE_LIGHT -> lux = e.values[0]
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun process(t: Long) {
        val prev = stepTimes.lastOrNull()
        stepTimes.addLast(t)
        while (stepTimes.size > 3) stepTimes.removeFirst()
        if (prev == null) return
        val dt = (t - prev) / 1e9
        if (dt < 0.3 || dt > 1.5) {          // not a steady walk: start again
            stepTimes.clear(); stepTimes.addLast(t); return
        }
        val prev2 = if (stepTimes.size >= 3) stepTimes.first() else null
        val spanSec = if (prev2 != null) (t - prev2) / 1e9 else dt * 2
        val stepsPerSec = 2.0 / spanSec

        // 1) pocket: thigh swing over the last two steps
        val dark = (prox == null && light == null) || near || lux < 10f
        if (dark && prev2 != null) {
            val theta = thighSwing(prev2, prev, t)
            if (theta != null) {
                val raw = 2 * StrideStore.legM(c) * sin(theta / 2)
                val len = StrideStore.pocketLen(c, raw)
                StrideStore.learnCadence(c, stepsPerSec, len)
                StrideStore.addStep(c, len, StrideStore.Mode.POCKET, raw)
                return
            }
        }

        // 2) bag / hand: walking speed model, else body bounce
        val len = StrideStore.lenFromCadence(c, stepsPerSec) ?: bounce(prev, t)?.let { h ->
            val leg = StrideStore.legM(c)
            (StrideStore.kBag(c) * 2 * sqrt((2 * leg * h - h * h).coerceAtLeast(0.0))).coerceIn(0.3, 1.3)
        }
        if (len != null) StrideStore.addStep(c, len, StrideStore.Mode.BODY)
        // else: not measured, the normal step length is used for it
    }

    /** Thigh swing angle (radians) between t0 and t1 (two steps), or null if it does not look like a thigh. */
    private fun thighSwing(t0: Long, tm: Long, t1: Long): Double? {
        val idx = gyroBuf.between(t0, t1)
        if (idx.size < 15) return null
        // main turning axis: largest direction of the gyro readings (power method)
        var sxx = 0.0; var sxy = 0.0; var sxz = 0.0; var syy = 0.0; var syz = 0.0; var szz = 0.0
        for (i in idx) {
            val x = gyroBuf.x[i].toDouble(); val y = gyroBuf.y[i].toDouble(); val z = gyroBuf.z[i].toDouble()
            sxx += x * x; sxy += x * y; sxz += x * z; syy += y * y; syz += y * z; szz += z * z
        }
        var ax = 1.0; var ay = 0.7; var az = 0.4
        repeat(25) {
            val nx = sxx * ax + sxy * ay + sxz * az
            val ny = sxy * ax + syy * ay + syz * az
            val nz = sxz * ax + syz * ay + szz * az
            val n = sqrt(nx * nx + ny * ny + nz * nz)
            if (n < 1e-9) return null
            ax = nx / n; ay = ny / n; az = nz / n
        }
        // turn around that axis -> angle over time
        val th = DoubleArray(idx.size)
        val ts = LongArray(idx.size)
        var ang = 0.0
        for ((k, i) in idx.withIndex()) {
            if (k > 0) {
                val h = (gyroBuf.t[i] - gyroBuf.t[idx[k - 1]]) / 1e9
                ang += (gyroBuf.x[i] * ax + gyroBuf.y[i] * ay + gyroBuf.z[i] * az) * h
            }
            th[k] = ang; ts[k] = gyroBuf.t[i]
        }
        // a full gait cycle ends where it began: remove slow drift
        val span = (ts.last() - ts.first()).toDouble()
        if (span <= 0) return null
        val endTh = th.last()
        for (k in th.indices) th[k] -= endTh * (ts[k] - ts.first()) / span
        var lo = th[0]; var hi = th[0]
        for (v in th) { if (v < lo) lo = v; if (v > hi) hi = v }
        val range = hi - lo
        if (range < Math.toRadians(20.0) || range > Math.toRadians(85.0)) return null
        // thigh: at the middle step the leg is at the other end of its swing
        var mid = 0
        for (k in ts.indices) if (abs(ts[k] - tm) < abs(ts[mid] - tm)) mid = k
        if (abs(th[mid] - th[0]) < 0.5 * range) return null
        return range
    }

    /** Up-and-down movement of the body (metres) during one step, or null. */
    private fun bounce(t0: Long, t1: Long): Double? {
        val idx = vertBuf.between(t0, t1)
        if (idx.size < 8) return null
        val n = idx.size
        val ts = DoubleArray(n) { (vertBuf.t[idx[it]] - vertBuf.t[idx[0]]) / 1e9 }
        val T = ts.last()
        if (T <= 0) return null
        val v = DoubleArray(n)
        for (k in 1 until n) v[k] = v[k - 1] + vertBuf.x[idx[k]] * (ts[k] - ts[k - 1])
        val endV = v[n - 1]
        for (k in 0 until n) v[k] -= endV * ts[k] / T          // body ends a step at the same speed
        val p = DoubleArray(n)
        for (k in 1 until n) p[k] = p[k - 1] + v[k] * (ts[k] - ts[k - 1])
        val endP = p[n - 1]
        for (k in 0 until n) p[k] -= endP * ts[k] / T          // ... and at the same height
        val h = p.max() - p.min()
        return if (h in 0.005..0.12) h else null
    }

    /** Small ring buffer of timed 3-axis samples. */
    private class Buf(val cap: Int) {
        val t = LongArray(cap); val x = FloatArray(cap); val y = FloatArray(cap); val z = FloatArray(cap)
        private var head = 0; private var size = 0
        fun clear() { head = 0; size = 0 }
        fun add(ts: Long, a: Float, b: Float, cc: Float) {
            t[head] = ts; x[head] = a; y[head] = b; z[head] = cc
            head = (head + 1) % cap
            if (size < cap) size++
        }
        /** Indexes of samples from t0 to t1, oldest first. */
        fun between(t0: Long, t1: Long): IntArray {
            val out = ArrayList<Int>()
            for (k in 0 until size) {
                val i = (head - size + k + cap) % cap
                if (t[i] in t0..t1) out += i
            }
            return out.toIntArray()
        }
    }
}
