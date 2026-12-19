package lk.lifetrack.app

import android.content.Context
import java.time.LocalDate

/**
 * Real distance from measured step lengths.
 *
 *  - Phone in the trouser pocket: the thigh swing angle gives each step's length (most exact).
 *  - Phone in a bag or hand: step length is guessed from walking speed (steps a second),
 *    using what was learned while the phone was in the pocket; if that is not learned yet,
 *    from how much the body goes up and down on each step.
 *  - GPS walks fine-tune the pocket measurement.
 *
 * Per day it keeps: metres walked (measured), measured steps, pocket steps, bag/hand steps.
 * Steps that were not measured (sensor missed them) get the normal step length.
 */
object StrideStore {

    enum class Mode { POCKET, BODY }

    private const val K_POCKET = "stride_k_pocket"      // pocket fine-tune factor (learned from GPS)
    private const val K_POCKET_W = "stride_k_pocket_w"
    private const val K_BAG = "stride_k_bag"            // bounce fine-tune factor
    private const val K_BAG_W = "stride_k_bag_w"
    // speed -> step length model (weighted straight line), learned from pocket steps
    private const val CM_N = "cad_n"; private const val CM_X = "cad_x"; private const val CM_Y = "cad_y"
    private const val CM_XX = "cad_xx"; private const val CM_XY = "cad_xy"
    // pocket calibration: true step = slope × measured step + offset, learned from GPS / test walks
    private const val PW_N = "pw_n"; private const val PW_X = "pw_x"; private const val PW_Y = "pw_y"
    private const val PW_XX = "pw_xx"; private const val PW_XY = "pw_xy"; private const val PW_WALKS = "pw_walks"

    private fun mKey(d: LocalDate) = "dm_$d"   // metres
    private fun nKey(d: LocalDate) = "dn_$d"   // measured steps
    private fun pKey(d: LocalDate) = "dp_$d"   // pocket steps
    private fun bKey(d: LocalDate) = "db_$d"   // bag / hand steps

    // ---- not yet saved (saving every step would be slow) ----
    private var pendDay: LocalDate? = null
    private var pendM = 0.0
    private var pendN = 0
    private var pendP = 0
    private var pendB = 0
    private var lastSave = 0L

    // ---- model sums kept in memory, saved with the day totals ----
    private var model: DoubleArray? = null   // n, x, y, xx, xy

    /** Total measured metres since the service started (for GPS walk fine-tuning). */
    var sessPocketM = 0.0; var sessPocketN = 0
    var sessPocketRawM = 0.0                 // pocket metres before calibration
    var sessBodyM = 0.0; var sessBodyN = 0

    /** Last measured step, for the Settings screen. */
    var lastMode: Mode? = null
    var lastLenM = 0.0

    @Synchronized
    fun addStep(c: Context, meters: Double, mode: Mode, rawM: Double = meters) {
        val today = LocalDate.now()
        if (pendDay != null && pendDay != today) flush(c)
        pendDay = today
        pendM += meters; pendN++
        if (mode == Mode.POCKET) { pendP++; sessPocketM += meters; sessPocketN++; sessPocketRawM += rawM }
        else { pendB++; sessBodyM += meters; sessBodyN++ }
        lastMode = mode; lastLenM = meters
        val now = System.currentTimeMillis()
        if (pendN >= 40 || now - lastSave > 60_000) flush(c)
    }

    /** After a restore: the numbers in memory belong to the old data. */
    @Synchronized
    fun forgetMemory() {
        pendDay = null
        pendM = 0.0; pendN = 0; pendP = 0; pendB = 0
        model = null
    }

    @Synchronized
    fun flush(c: Context) {
        lastSave = System.currentTimeMillis()
        val d = pendDay
        val p = StepStore.prefs(c)
        val e = p.edit()
        if (d != null && pendN > 0) {
            e.putFloat(mKey(d), (p.getFloat(mKey(d), 0f) + pendM).toFloat())
            e.putInt(nKey(d), p.getInt(nKey(d), 0) + pendN)
            e.putInt(pKey(d), p.getInt(pKey(d), 0) + pendP)
            e.putInt(bKey(d), p.getInt(bKey(d), 0) + pendB)
        }
        model?.let {
            e.putFloat(CM_N, it[0].toFloat()); e.putFloat(CM_X, it[1].toFloat()); e.putFloat(CM_Y, it[2].toFloat())
            e.putFloat(CM_XX, it[3].toFloat()); e.putFloat(CM_XY, it[4].toFloat())
        }
        e.apply()
        pendM = 0.0; pendN = 0; pendP = 0; pendB = 0
    }

    private fun pend(d: LocalDate) = pendDay == d

    @Synchronized fun meters(c: Context, d: LocalDate): Double =
        StepStore.prefs(c).getFloat(mKey(d), 0f) + if (pend(d)) pendM else 0.0
    @Synchronized fun measured(c: Context, d: LocalDate): Int =
        StepStore.prefs(c).getInt(nKey(d), 0) + if (pend(d)) pendN else 0
    @Synchronized fun pocketSteps(c: Context, d: LocalDate): Int =
        StepStore.prefs(c).getInt(pKey(d), 0) + if (pend(d)) pendP else 0
    @Synchronized fun bodySteps(c: Context, d: LocalDate): Int =
        StepStore.prefs(c).getInt(bKey(d), 0) + if (pend(d)) pendB else 0

    /** Distance in km for a day: measured metres + normal step length for steps not measured. */
    fun km(c: Context, d: LocalDate, steps: Int): Double {
        val m = meters(c, d)
        val n = measured(c, d)
        if (n <= 0) return steps * StepStore.strideM(c) / 1000.0
        if (n >= steps) return m * steps / n / 1000.0          // the detector saw a few more steps than the counter
        return (m + (steps - n) * StepStore.strideM(c)) / 1000.0
    }

    // ---------- learning ----------

    fun kPocket(c: Context): Double = StepStore.prefs(c).getFloat(K_POCKET, 1f).toDouble()
    fun kBag(c: Context): Double = StepStore.prefs(c).getFloat(K_BAG, 1.2f).toDouble()

    /** Leg length (hip to floor) is about 53% of body height. */
    fun legM(c: Context): Double = StepStore.heightCm(c) * 0.53 / 100.0

    private fun loadModel(c: Context): DoubleArray {
        model?.let { return it }
        val p = StepStore.prefs(c)
        val m = doubleArrayOf(
            p.getFloat(CM_N, 0f).toDouble(), p.getFloat(CM_X, 0f).toDouble(), p.getFloat(CM_Y, 0f).toDouble(),
            p.getFloat(CM_XX, 0f).toDouble(), p.getFloat(CM_XY, 0f).toDouble()
        )
        model = m
        return m
    }

    /** Pocket step: teach "steps a second -> step length". Old steps fade slowly. */
    @Synchronized
    fun learnCadence(c: Context, stepsPerSec: Double, lenM: Double) {
        if (stepsPerSec !in 1.0..3.2 || lenM !in 0.3..1.3) return
        val m = loadModel(c)
        val fade = 0.9995
        for (i in m.indices) m[i] *= fade
        m[0] += 1.0; m[1] += stepsPerSec; m[2] += lenM
        m[3] += stepsPerSec * stepsPerSec; m[4] += stepsPerSec * lenM
    }

    /** How many pocket steps have taught the speed model (faded count). */
    @Synchronized fun cadenceSamples(c: Context): Int = loadModel(c)[0].toInt()

    /** Step length guessed from walking speed, or null until 300+ pocket steps were learned. */
    @Synchronized
    fun lenFromCadence(c: Context, stepsPerSec: Double): Double? {
        val m = loadModel(c)
        val n = m[0]
        if (n < 300) return null
        val mx = m[1] / n; val my = m[2] / n
        val varX = m[3] / n - mx * mx
        val cov = m[4] / n - mx * my
        val x = stepsPerSec.coerceIn(1.0, 3.2)
        val len = if (varX > 0.01) {
            val slope = (cov / varX).coerceIn(0.0, 0.6)   // faster walk -> longer steps, within reason
            my + slope * (x - mx)
        } else my
        return len.coerceIn(0.35, 1.2)
    }

    // ---------- pocket calibration (slope + offset) ----------

    /**
     * True step length from the raw thigh-swing step (2 × leg × sin(θ/2)).
     * After 3+ walks at different speeds: slope × raw + offset (fixes the knee-bend error that
     * changes with speed). Before that: one factor (kPocket).
     */
    @Synchronized
    fun pocketLen(c: Context, rawM: Double): Double {
        val line = pocketLine(c)
        val len = if (line != null) line.first * rawM + line.second else rawM * kPocket(c)
        return len.coerceIn(0.3, 1.3)
    }

    /** (slope, offset) once 3+ walks with different step lengths were learned, else null. */
    fun pocketLine(c: Context): Pair<Double, Double>? {
        val p = StepStore.prefs(c)
        if (p.getInt(PW_WALKS, 0) < 3) return null
        val n = p.getFloat(PW_N, 0f).toDouble()
        if (n <= 0) return null
        val mx = p.getFloat(PW_X, 0f) / n; val my = p.getFloat(PW_Y, 0f) / n
        val varX = p.getFloat(PW_XX, 0f) / n - mx * mx
        if (varX < 0.03 * 0.03) return null                    // all walks at one speed: a line can't be fitted
        val slope = ((p.getFloat(PW_XY, 0f) / n - mx * my) / varX).coerceIn(0.6, 1.5)
        return Pair(slope, my - slope * mx)
    }

    fun pocketWalks(c: Context): Int = StepStore.prefs(c).getInt(PW_WALKS, 0)

    /**
     * Learn from one walk of known distance: average raw pocket step vs true average step.
     * weightM = how far the walk was (longer walk counts more). Older walks fade.
     */
    @Synchronized
    fun learnPocket(c: Context, rawAvg: Double, trueAvg: Double, weightM: Double) {
        if (rawAvg !in 0.25..1.4 || trueAvg !in 0.3..1.3) return
        val ratio = trueAvg / rawAvg
        if (ratio !in 0.6..1.6) return                          // something went wrong on this walk
        val p = StepStore.prefs(c)
        val w = (weightM / 100.0).coerceIn(0.5, 30.0)
        val fade = 0.9
        fun f(k: String) = p.getFloat(k, 0f).toDouble() * fade
        // one factor (used until the line can be fitted)
        val k = kPocket(c)
        val kw = p.getFloat(K_POCKET_W, 0f).toDouble().coerceAtMost(5000.0)
        val nk = ((k * kw + ratio * weightM) / (kw + weightM)).coerceIn(0.6, 1.6)
        p.edit()
            .putFloat(K_POCKET, nk.toFloat()).putFloat(K_POCKET_W, (kw + weightM).toFloat())
            .putFloat(PW_N, (f(PW_N) + w).toFloat())
            .putFloat(PW_X, (f(PW_X) + w * rawAvg).toFloat())
            .putFloat(PW_Y, (f(PW_Y) + w * trueAvg).toFloat())
            .putFloat(PW_XX, (f(PW_XX) + w * rawAvg * rawAvg).toFloat())
            .putFloat(PW_XY, (f(PW_XY) + w * rawAvg * trueAvg).toFloat())
            .putInt(PW_WALKS, p.getInt(PW_WALKS, 0) + 1)
            .apply()
    }

    /** After a GPS walk: fine-tune the pocket calibration or the bounce factor. */
    fun learnFromGps(c: Context, gpsM: Double, pocketM: Double, pocketN: Int, bodyM: Double, bodyN: Int, steps: Int,
                     pocketRawM: Double = pocketM) {
        if (gpsM < 300 || steps < 300) return
        val p = StepStore.prefs(c)
        if (pocketN >= steps * 0.8 && pocketRawM > 200) {
            learnPocket(c, pocketRawM / pocketN, gpsM / steps, gpsM)
        } else if (bodyN >= steps * 0.8 && bodyM > 200 && cadenceSamples(c) < 300) {
            // only the bounce method uses kBag (the speed model is already pocket-exact)
            val k = kBag(c)
            val ratio = (gpsM / bodyM).coerceIn(0.7, 1.4)
            val w = p.getFloat(K_BAG_W, 0f).toDouble().coerceAtMost(5000.0)
            val nk = ((k * w + k * ratio * gpsM) / (w + gpsM)).coerceIn(0.8, 1.8)
            p.edit().putFloat(K_BAG, nk.toFloat()).putFloat(K_BAG_W, (w + gpsM).toFloat()).apply()
        }
    }

    /** Forget everything learned (Settings). Daily distances stay. */
    @Synchronized
    fun resetLearning(c: Context) {
        model = doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0)
        StepStore.prefs(c).edit().remove(K_POCKET).remove(K_POCKET_W).remove(K_BAG).remove(K_BAG_W)
            .remove(CM_N).remove(CM_X).remove(CM_Y).remove(CM_XX).remove(CM_XY)
            .remove(PW_N).remove(PW_X).remove(PW_Y).remove(PW_XX).remove(PW_XY).remove(PW_WALKS).apply()
    }

    /** Average measured step length for a day, in cm, or null if too few steps. */
    fun avgCm(c: Context, d: LocalDate): Int? {
        val n = measured(c, d)
        return if (n < 20) null else (meters(c, d) / n * 100).toInt()
    }
}
