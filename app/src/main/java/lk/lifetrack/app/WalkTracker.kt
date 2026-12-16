package lk.lifetrack.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

/**
 * Smart GPS: steps are counted all day without GPS. When the user keeps walking
 * (about 70+ steps a minute for a minute), GPS turns on and measures the walk;
 * after 90 seconds without steps it turns off and the walk is saved.
 * Each walk also teaches the user's real step length.
 */
class WalkTracker(private val c: Context) {

    private val handler = Handler(Looper.getMainLooper())
    private val times = ArrayDeque<Long>()       // elapsed time of recent steps
    private var lastStep = 0L

    private var walking = false
    private var startWall = 0L
    private var startSteps = 0
    private var meters = 0.0
    private var lastLoc: Location? = null
    private val route = mutableListOf<DoubleArray>()
    // measured-step totals when the walk began (to fine-tune step length from GPS)
    private var s0pm = 0.0; private var s0pn = 0; private var s0bm = 0.0; private var s0bn = 0
    private var s0pr = 0.0

    private val client by lazy { LocationServices.getFusedLocationProviderClient(c) }
    private val callback = object : LocationCallback() {
        override fun onLocationResult(r: LocationResult) {
            for (loc in r.locations) onLocation(loc)
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            evaluate()
            handler.postDelayed(this, 10_000)
        }
    }

    fun begin() { handler.postDelayed(tick, 10_000) }

    fun end() {
        handler.removeCallbacks(tick)
        if (walking) stop()
    }

    fun onSteps(n: Int) {
        val now = SystemClock.elapsedRealtime()
        repeat(n.coerceAtMost(50)) { times.addLast(now) }
        lastStep = now
        while (times.isNotEmpty() && now - times.first() > 120_000) times.removeFirst()
        if (!walking && times.size >= 70) evaluate()
    }

    private fun stepsInLast(ms: Long): Int {
        val now = SystemClock.elapsedRealtime()
        return times.count { now - it <= ms }
    }

    private fun hasLocation(): Boolean =
        c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun evaluate() {
        val now = SystemClock.elapsedRealtime()
        if (!walking) {
            if (WalkStore.gpsEnabled(c) && hasLocation() && stepsInLast(60_000) >= 70) start()
        } else if (now - lastStep > 90_000) {
            stop()
        }
    }

    @SuppressLint("MissingPermission")
    private fun start() {
        val back = stepsInLast(60_000)
        walking = true
        startWall = System.currentTimeMillis() - 60_000
        startSteps = (StepStore.today(c) - back).coerceAtLeast(0)
        meters = 0.0
        lastLoc = null
        route.clear()
        s0pm = StrideStore.sessPocketM; s0pn = StrideStore.sessPocketN; s0pr = StrideStore.sessPocketRawM
        s0bm = StrideStore.sessBodyM; s0bn = StrideStore.sessBodyN
        try {
            val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 4000L)
                .setMinUpdateDistanceMeters(4f)
                .build()
            client.requestLocationUpdates(req, callback, Looper.getMainLooper())
        } catch (e: Exception) {
            walking = false
            return
        }
        Notifs.walking = L.t("🚶 ගමන සටහන් කරමින්...", "🚶 Recording your walk...")
        Notifs.update(c)
    }

    private fun onLocation(loc: Location) {
        if (!walking) return
        if (loc.hasAccuracy() && loc.accuracy > 25f) return          // too rough (indoors, start-up)
        val prev = lastLoc
        if (prev == null) {
            lastLoc = loc; route += doubleArrayOf(loc.latitude, loc.longitude); return
        }
        val d = prev.distanceTo(loc)
        val dt = (loc.time - prev.time) / 1000f
        if (dt <= 0f) return
        if (d < 3f) return                                           // standing still: GPS wobble
        if (d / dt > 3.5f) { lastLoc = loc; return }                 // faster than walking/jogging: a jump or a vehicle
        meters += d
        lastLoc = loc
        route += doubleArrayOf(loc.latitude, loc.longitude)
        Notifs.walking = L.t("🚶 ගමන: ", "🚶 Walk: ") + String.format(java.util.Locale.US, "%.2f km", meters / 1000.0)
        Notifs.update(c)
    }

    private fun stop() {
        walking = false
        try { client.removeLocationUpdates(callback) } catch (e: Exception) { }
        val end = System.currentTimeMillis() - 90_000                // the last steps were 90 s ago
        val steps = (StepStore.today(c) - startSteps).coerceAtLeast(0)
        if (end - startWall >= 3 * 60_000 && meters >= 100) {
            WalkStore.add(c, WalkStore.Walk(startWall, maxOf(end, startWall + 60_000), steps, meters, route.toList()))
            StrideStore.learnFromGps(c, meters,
                StrideStore.sessPocketM - s0pm, StrideStore.sessPocketN - s0pn,
                StrideStore.sessBodyM - s0bm, StrideStore.sessBodyN - s0bn, steps,
                StrideStore.sessPocketRawM - s0pr)
        }
        Notifs.walking = null
        Notifs.update(c)
    }
}
