package lk.lifetrack.app

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.SleepSegmentRequest
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Sleep: guessed by Google's Sleep API (phone not moving, screen off, dark), confirmed or fixed by the user. */
object SleepStore {

    /** One night, stored under the day the user woke up. src = "auto" (guessed) or "manual". */
    class Night(val wake: LocalDate, var start: Long, var end: Long, var src: String, var ok: Boolean) {
        val minutes: Int get() = ((end - start) / 60000L).toInt().coerceAtLeast(0)
    }

    private const val PREFIX = "sleep_"
    private const val KEY_PENDING = "sleep_pending_start"
    private const val MIN_MINUTES = 90          // shorter rests are not counted as a night
    private const val JOIN_GAP = 90 * 60000L    // woke up briefly and slept again: same night

    private val zone: ZoneId get() = ZoneId.systemDefault()

    fun dateOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    fun timeOf(ms: Long): String = L.time(Instant.ofEpochMilli(ms).atZone(zone).toLocalTime())
    fun millis(d: LocalDate, t: LocalTime): Long = d.atTime(t).atZone(zone).toInstant().toEpochMilli()

    fun duration(min: Int): String =
        L.t("පැය ${min / 60} විනාඩි ${min % 60}", "${min / 60} h ${min % 60} min")

    fun short(min: Int): String = "${min / 60}h ${min % 60}m"

    // ---------- storage ----------

    fun get(c: Context, d: LocalDate): Night? {
        val js = StepStore.prefs(c).getString(PREFIX + d, null) ?: return null
        val o = JSONObject(js)
        return Night(d, o.getLong("s"), o.getLong("e"), o.optString("src", "auto"), o.optBoolean("ok", false))
    }

    fun save(c: Context, n: Night) {
        val o = JSONObject().put("s", n.start).put("e", n.end).put("src", n.src).put("ok", n.ok)
        StepStore.prefs(c).edit().putString(PREFIX + n.wake, o.toString()).apply()
    }

    fun delete(c: Context, d: LocalDate) {
        StepStore.prefs(c).edit().remove(PREFIX + d).apply()
    }

    /** Nights of the last [days] days, newest first. */
    fun nights(c: Context, days: Int): List<Night> {
        val today = LocalDate.now()
        return (0 until days).mapNotNull { get(c, today.minusDays(it.toLong())) }
    }

    /** A sleep segment from the Sleep API. */
    fun addSegment(c: Context, start: Long, end: Long) {
        if (end - start < MIN_MINUTES * 60000L) return
        val wake = dateOf(end)
        val old = get(c, wake)
        when {
            old == null -> save(c, Night(wake, start, end, "auto", false))
            old.src == "manual" || old.ok -> return                       // the user's own record wins
            start <= old.end + JOIN_GAP && end >= old.start - JOIN_GAP -> { // same night, join
                old.start = minOf(old.start, start); old.end = maxOf(old.end, end); save(c, old)
            }
            end - start > old.end - old.start -> save(c, Night(wake, start, end, "auto", false))
        }
    }

    // ---------- buttons "going to sleep" / "woke up" ----------

    fun pendingStart(c: Context): Long? = StepStore.prefs(c).getLong(KEY_PENDING, 0L).takeIf { it > 0 }

    fun startNow(c: Context) {
        StepStore.prefs(c).edit().putLong(KEY_PENDING, System.currentTimeMillis()).apply()
    }

    fun cancelPending(c: Context) {
        StepStore.prefs(c).edit().remove(KEY_PENDING).apply()
    }

    fun wakeNow(c: Context): Night? {
        val s = pendingStart(c) ?: return null
        val e = System.currentTimeMillis()
        cancelPending(c)
        if (e - s < 10 * 60000L) return null
        val n = Night(dateOf(e), s, e, "manual", true)
        save(c, n)
        return n
    }

    // ---------- Google Sleep API ----------

    private fun pending(c: Context): PendingIntent {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        return PendingIntent.getBroadcast(c, 7, Intent(c, SleepReceiver::class.java), flags)
    }

    private const val K_REG_AT = "sleep_reg_at"     // when Google last said yes
    private const val K_REG_ERR = "sleep_reg_err"   // why it failed ("" = no error)
    private const val K_LAST = "sleep_last_data"    // when Google last sent sleep data

    fun permissionOk(c: Context): Boolean = Build.VERSION.SDK_INT < 29 ||
        c.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    /** Ask Google Play services to send sleep segments. Needs "Physical activity" permission. */
    fun register(c: Context) {
        val p = StepStore.prefs(c)
        if (!permissionOk(c)) { p.edit().putString(K_REG_ERR, "permission").apply(); return }
        try {
            ActivityRecognition.getClient(c)
                .requestSleepSegmentUpdates(pending(c), SleepSegmentRequest.getDefaultSleepSegmentRequest())
                .addOnSuccessListener { p.edit().putLong(K_REG_AT, System.currentTimeMillis()).putString(K_REG_ERR, "").apply() }
                .addOnFailureListener { e -> p.edit().putString(K_REG_ERR, e.message ?: "error").apply() }
        } catch (e: Exception) {   // no Google Play services
            p.edit().putString(K_REG_ERR, e.message ?: "no Google Play services").apply()
        }
    }

    /** Called when Google sends any sleep data. */
    fun markData(c: Context) { StepStore.prefs(c).edit().putLong(K_LAST, System.currentTimeMillis()).apply() }

    /** Short status for the Sleep screen, so the user can see whether automatic sleep works. */
    fun status(c: Context): String {
        val p = StepStore.prefs(c)
        val err = p.getString(K_REG_ERR, "") ?: ""
        val reg = p.getLong(K_REG_AT, 0L)
        val last = p.getLong(K_LAST, 0L)
        fun whenText(ms: Long) = dateOf(ms).toString() + " " + timeOf(ms)
        return when {
            err == "permission" -> L.t("❌ ස්වයංක්‍රීය නින්ද: \"Physical activity\" අවසරය දීලා නැහැ.",
                "❌ Automatic sleep: \"Physical activity\" permission is off.")
            err.isNotEmpty() -> L.t("❌ ස්වයංක්‍රීය නින්ද: Google services වැඩ කළේ නැහැ ($err).",
                "❌ Automatic sleep: Google services did not work ($err).")
            reg == 0L -> L.t("⏳ ස්වයංක්‍රීය නින්ද: Google services වෙතින් තාම පිළිතුරක් නැහැ.",
                "⏳ Automatic sleep: no answer from Google services yet.")
            else -> L.t("✅ ස්වයංක්‍රීය නින්ද on (${whenText(reg)} සිට).", "✅ Automatic sleep is on (since ${whenText(reg)}).") + "\n" +
                (if (last == 0L) L.t("Google වෙතින් තාම නින්ද දත්ත ආවේ නැහැ.", "No sleep data from Google yet.")
                else L.t("අන්තිමට දත්ත ආවේ: ${whenText(last)}", "Last data from Google: ${whenText(last)}"))
        }
    }
}
