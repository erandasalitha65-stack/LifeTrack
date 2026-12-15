package lk.lifetrack.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Walks measured with GPS, and the user's own step length learned from them. */
object WalkStore {

    class Walk(
        val start: Long, val end: Long, val steps: Int, val meters: Double,
        val route: List<DoubleArray>   // [lat, lng]
    ) {
        val minutes: Int get() = ((end - start) / 60000L).toInt()
        val kmh: Double get() = if (end > start) meters / 1000.0 / ((end - start) / 3_600_000.0) else 0.0
    }

    private const val KEY_STRIDE = "stride_m"
    private const val KEY_STRIDE_W = "stride_weight"
    const val KEY_GPS_ON = "gps_walks"
    private fun dayKey(d: LocalDate) = "walks_$d"

    fun gpsEnabled(c: Context): Boolean = StepStore.prefs(c).getBoolean(KEY_GPS_ON, true)
    fun setGps(c: Context, on: Boolean) = StepStore.prefs(c).edit().putBoolean(KEY_GPS_ON, on).apply()

    /** Learned step length in meters, or null if no walk has taught it yet. */
    fun stride(c: Context): Double? {
        val v = StepStore.prefs(c).getFloat(KEY_STRIDE, 0f)
        return if (v > 0f) v.toDouble() else null
    }

    fun strideWalks(c: Context): Int = StepStore.prefs(c).getInt("stride_walks", 0)

    fun resetStride(c: Context) {
        StepStore.prefs(c).edit().remove(KEY_STRIDE).remove(KEY_STRIDE_W).remove("stride_walks").apply()
    }

    /** Learn from one walk: weighted by distance, so long walks count more. */
    private fun learn(c: Context, meters: Double, steps: Int) {
        if (meters < 300 || steps < 300) return
        val s = (meters / steps).coerceIn(0.40, 1.10)
        val p = StepStore.prefs(c)
        val old = p.getFloat(KEY_STRIDE, 0f).toDouble()
        val w = p.getFloat(KEY_STRIDE_W, 0f).toDouble().coerceAtMost(5000.0)   // older walks fade slowly
        val nw = w + meters
        val v = if (old > 0) (old * w + s * meters) / nw else s
        p.edit().putFloat(KEY_STRIDE, v.toFloat()).putFloat(KEY_STRIDE_W, nw.toFloat())
            .putInt("stride_walks", p.getInt("stride_walks", 0) + 1).apply()
    }

    fun walks(c: Context, d: LocalDate): List<Walk> {
        val js = StepStore.prefs(c).getString(dayKey(d), null) ?: return emptyList()
        val arr = JSONArray(js)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val r = o.optJSONArray("r") ?: JSONArray()
            val route = (0 until r.length()).map { j -> r.getJSONArray(j).let { doubleArrayOf(it.getDouble(0), it.getDouble(1)) } }
            Walk(o.getLong("s"), o.getLong("e"), o.getInt("n"), o.getDouble("m"), route)
        }
    }

    fun add(c: Context, w: Walk) {
        learn(c, w.meters, w.steps)
        val d = SleepStore.dateOf(w.start)
        val arr = StepStore.prefs(c).getString(dayKey(d), null)?.let { JSONArray(it) } ?: JSONArray()
        val r = JSONArray()
        // keep the route small: at most ~300 points
        val stepN = maxOf(1, w.route.size / 300)
        w.route.forEachIndexed { i, p -> if (i % stepN == 0 || i == w.route.size - 1) r.put(JSONArray().put(p[0]).put(p[1])) }
        arr.put(JSONObject().put("s", w.start).put("e", w.end).put("n", w.steps).put("m", w.meters).put("r", r))
        StepStore.prefs(c).edit().putString(dayKey(d), arr.toString()).apply()
    }

    fun delete(c: Context, d: LocalDate, start: Long) {
        val js = StepStore.prefs(c).getString(dayKey(d), null) ?: return
        val arr = JSONArray(js)
        val out = JSONArray()
        for (i in 0 until arr.length()) if (arr.getJSONObject(i).getLong("s") != start) out.put(arr.getJSONObject(i))
        StepStore.prefs(c).edit().putString(dayKey(d), out.toString()).apply()
    }
}
