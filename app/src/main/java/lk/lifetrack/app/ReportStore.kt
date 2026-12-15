package lk.lifetrack.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Medical lab reports typed in by the user, and the list of tests (editable ranges). */
object ReportStore {

    class Test(
        var id: Long, var name: String, var unit: String,
        var low: Double, var high: Double,   // NaN = no limit
        var group: String
    )

    class Report(var id: Long, var date: String, val values: MutableMap<Long, String>)

    private const val KEY_TESTS = "tests_json"
    private const val KEY_REPORTS = "reports_json"

    val GROUPS = listOf(
        "රුධිර පරීක්ෂාව (FBC)",
        "සීනි (Glucose)",
        "කොලෙස්ටරෝල් (Lipid)",
        "අක්මාව (Liver)",
        "වකුගඩු (Kidney)",
        "තයිරොයිඩ් (Thyroid)",
        "හදවත (Heart)",
        "වෙනත්"
    )

    /** Reads "<0.03", ">90", "214.7" etc. as a number. */
    fun number(s: String): Double? =
        s.replace("<", "").replace(">", "").replace(",", "").trim().toDoubleOrNull()

    /** -1 = low, 0 = normal, 1 = high, null = cannot tell */
    fun status(t: Test, value: String): Int? {
        val v = number(value) ?: return null
        if (!t.low.isNaN() && v < t.low) return -1
        if (!t.high.isNaN() && v > t.high) return 1
        return 0
    }

    fun rangeText(t: Test): String = when {
        !t.low.isNaN() && !t.high.isNaN() -> "${n(t.low)} - ${n(t.high)}"
        !t.low.isNaN() -> "≥ ${n(t.low)}"
        !t.high.isNaN() -> "≤ ${n(t.high)}"
        else -> ""
    }

    fun n(d: Double): String = if (d == Math.floor(d) && Math.abs(d) < 1e9) d.toLong().toString() else d.toString()

    // ---------- tests ----------

    fun tests(c: Context): MutableList<Test> {
        val js = StepStore.prefs(c).getString(KEY_TESTS, null)
        if (js == null) {
            val d = defaults(); saveTests(c, d); return d
        }
        val arr = JSONArray(js)
        val out = mutableListOf<Test>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out += Test(
                o.getLong("id"), o.getString("n"), o.optString("u", ""),
                if (o.isNull("lo")) Double.NaN else o.getDouble("lo"),
                if (o.isNull("hi")) Double.NaN else o.getDouble("hi"),
                o.optString("g", GROUPS.last())
            )
        }
        return out
    }

    fun saveTests(c: Context, list: List<Test>) {
        val arr = JSONArray()
        for (t in list) {
            val o = JSONObject().put("id", t.id).put("n", t.name).put("u", t.unit).put("g", t.group)
            o.put("lo", if (t.low.isNaN()) JSONObject.NULL else t.low)
            o.put("hi", if (t.high.isNaN()) JSONObject.NULL else t.high)
            arr.put(o)
        }
        StepStore.prefs(c).edit().putString(KEY_TESTS, arr.toString()).apply()
    }

    // ---------- reports ----------

    fun reports(c: Context): MutableList<Report> {
        val js = StepStore.prefs(c).getString(KEY_REPORTS, null) ?: return mutableListOf()
        val arr = JSONArray(js)
        val out = mutableListOf<Report>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val v = o.getJSONObject("v")
            val map = mutableMapOf<Long, String>()
            val keys = v.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                k.toLongOrNull()?.let { map[it] = v.getString(k) }
            }
            out += Report(o.getLong("id"), o.getString("d"), map)
        }
        out.sortBy { it.date }
        return out
    }

    fun saveReports(c: Context, list: List<Report>) {
        val arr = JSONArray()
        for (r in list) {
            val v = JSONObject()
            for ((k, s) in r.values) v.put(k.toString(), s)
            arr.put(JSONObject().put("id", r.id).put("d", r.date).put("v", v))
        }
        StepStore.prefs(c).edit().putString(KEY_REPORTS, arr.toString()).apply()
    }

    /** All (date, value) for one test, oldest first. */
    fun history(reports: List<Report>, testId: Long): List<Pair<String, String>> =
        reports.filter { it.values.containsKey(testId) }.map { it.date to it.values.getValue(testId) }

    // ---------- starting tests (typical adult ranges; editable in the app) ----------

    private fun defaults(): MutableList<Test> {
        val NA = Double.NaN
        val g = GROUPS
        val list = listOf(
            Test(0, "Total White Cell Count", "x10^6/L", 4000.0, 11000.0, g[0]),
            Test(0, "Neutrophils", "%", 40.0, 80.0, g[0]),
            Test(0, "Lymphocytes", "%", 20.0, 40.0, g[0]),
            Test(0, "Monocytes", "%", 2.0, 10.0, g[0]),
            Test(0, "Eosinophils", "%", 1.0, 6.0, g[0]),
            Test(0, "Basophils", "%", 0.0, 2.0, g[0]),
            Test(0, "Haemoglobin", "g/dl", 13.5, 16.5, g[0]),
            Test(0, "Red Blood Cells", "x10^12/L", 4.5, 5.6, g[0]),
            Test(0, "Pack Cell Volume", "%", 40.0, 47.0, g[0]),
            Test(0, "MCV", "fl", 76.0, 96.0, g[0]),
            Test(0, "MCH", "pg", 27.0, 33.0, g[0]),
            Test(0, "MCHC", "g/dl", 32.0, 36.0, g[0]),
            Test(0, "RDW", "%", 12.0, 15.0, g[0]),
            Test(0, "MPV", "fL", 6.5, 12.0, g[0]),
            Test(0, "Platelet Count", "x10^9/L", 150.0, 400.0, g[0]),
            Test(0, "Fasting Plasma Glucose", "mg/dL", 70.0, 100.0, g[1]),
            Test(0, "Total Cholesterol", "mg/dL", NA, 200.0, g[2]),
            Test(0, "Triglycerides", "mg/dL", NA, 150.0, g[2]),
            Test(0, "HDL Cholesterol", "mg/dL", 40.0, NA, g[2]),
            Test(0, "LDL Cholesterol", "mg/dL", NA, 130.0, g[2]),
            Test(0, "VLDL Cholesterol", "mg/dL", NA, 40.0, g[2]),
            Test(0, "CHO/HDL Ratio", "", NA, 5.0, g[2]),
            Test(0, "SGPT (ALT)", "U/L", NA, 43.0, g[3]),
            Test(0, "SGOT (AST)", "U/L", NA, 37.0, g[3]),
            Test(0, "Creatinine", "mg/dl", 0.61, 1.3, g[4]),
            Test(0, "eGFR", "ml/min/1.73m2", 90.0, NA, g[4]),
            Test(0, "TSH", "µIU/mL", 0.38, 4.31, g[5]),
            Test(0, "Troponin I", "ng/mL", NA, 0.05, g[6])
        )
        list.forEachIndexed { i, t -> t.id = (i + 1).toLong() }
        return list.toMutableList()
    }
}
