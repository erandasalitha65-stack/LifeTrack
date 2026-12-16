package lk.lifetrack.app

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale

/** Saves steps per day. The phone's step sensor gives a running total since the
 *  phone was switched on; we add only the difference to today's count. */
object StepStore {
    const val PREFS = "lifetrack"
    private const val KEY_LAST_RAW = "last_raw"
    private const val KEY_LAST_ELAPSED = "last_elapsed"
    const val KEY_GOAL = "goal"
    const val KEY_HEIGHT = "height_cm"
    const val KEY_WEIGHT = "weight_kg"
    const val KEY_SENSOR_MISSING = "sensor_missing"

    fun prefs(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun dayKey(d: LocalDate) = "d_$d"

    private const val KEY_LIVE = "live_today"
    private const val KEY_LIVE_DATE = "live_date"

    /** Steps saved from the step counter (exact, but may arrive in groups). */
    fun stored(c: Context, d: LocalDate): Int = prefs(c).getInt(dayKey(d), 0)

    /** Steps to show. For today this includes live steps from the step detector. */
    fun steps(c: Context, d: LocalDate): Int {
        val s = stored(c, d)
        if (d != LocalDate.now()) return s
        val p = prefs(c)
        return if (p.getString(KEY_LIVE_DATE, "") == d.toString()) maxOf(s, p.getInt(KEY_LIVE, 0)) else s
    }

    fun today(c: Context): Int = steps(c, LocalDate.now())

    fun setLive(c: Context, value: Int) {
        prefs(c).edit()
            .putInt(KEY_LIVE, value)
            .putString(KEY_LIVE_DATE, LocalDate.now().toString())
            .apply()
    }

    fun goal(c: Context): Int = prefs(c).getInt(KEY_GOAL, 7500)
    fun heightCm(c: Context): Int = prefs(c).getInt(KEY_HEIGHT, 180)
    fun weightKg(c: Context): Int = prefs(c).getInt(KEY_WEIGHT, 58)

    const val KEY_AGE = "age"
    const val KEY_MALE = "male"
    fun age(c: Context): Int = prefs(c).getInt(KEY_AGE, 33)
    fun male(c: Context): Boolean = prefs(c).getBoolean(KEY_MALE, true)

    /** Energy the body uses at complete rest per day (Mifflin-St Jeor). */
    fun bmr(c: Context): Double {
        val w = HealthStore.latestWeight(c) ?: weightKg(c).toDouble()
        return 10 * w + 6.25 * heightCm(c) - 5 * age(c) + if (male(c)) 5 else -161
    }

    /** Rough energy used in a day: resting x 1.2 (normal daily life) + walking. */
    fun burned(c: Context, steps: Int): Double = bmr(c) * 1.2 + kcal(c, steps)

    /** Step length is about 41.5% of body height. */
    fun km(c: Context, steps: Int): Double = steps * strideM(c) / 1000.0

    /** A day's distance: measured step lengths, the rest with the normal step length. */
    fun kmOn(c: Context, d: LocalDate, steps: Int): Double = StrideStore.km(c, d, steps)

    fun kcalOn(c: Context, d: LocalDate, steps: Int): Double = kmOn(c, d, steps) * weightKg(c) * 0.7

    fun burnedOn(c: Context, d: LocalDate, steps: Int): Double = bmr(c) * 1.2 + kcalOn(c, d, steps)

    /** Step length in meters: learned from GPS walks, else from height. */
    fun strideM(c: Context): Double = WalkStore.stride(c) ?: heightCm(c) * 0.415 / 100.0

    /** Rough walking energy: about 0.7 kcal per kg per km. */
    fun kcal(c: Context, steps: Int): Double = km(c, steps) * weightKg(c) * 0.7

    fun fmt(n: Int): String = NumberFormat.getIntegerInstance(Locale.US).format(n)

    @Synchronized
    fun addRaw(c: Context, raw: Long): Int {
        val p = prefs(c)
        val elapsed = SystemClock.elapsedRealtime()
        val lastRaw = p.getLong(KEY_LAST_RAW, -1L)
        val lastElapsed = p.getLong(KEY_LAST_ELAPSED, 0L)
        val rebooted = elapsed < lastElapsed || raw < lastRaw

        var delta = when {
            lastRaw < 0 -> 0L          // very first reading: just remember it
            rebooted -> raw            // phone restarted: sensor started again from 0
            else -> raw - lastRaw
        }
        if (delta < 0 || delta > 100_000) delta = 0

        val key = dayKey(LocalDate.now())
        val newToday = p.getInt(key, 0) + delta.toInt()
        val e = p.edit()
            .putLong(KEY_LAST_RAW, raw)
            .putLong(KEY_LAST_ELAPSED, elapsed)
        if (delta > 0) e.putInt(key, newToday)
        e.apply()
        return newToday
    }
}
