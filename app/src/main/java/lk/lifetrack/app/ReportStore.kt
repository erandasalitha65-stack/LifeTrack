package lk.lifetrack.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Medical lab reports typed in by the user, and the list of tests (editable ranges). */
object ReportStore {

    class Test(
        var id: Long, var name: String, var unit: String,
        var low: Double, var high: Double,   // NaN = no limit
        var group: String,
        var normal: String = ""              // for word results: the normal answer, e.g. "Negative", "Nil"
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
        "විටමින් සහ ඛනිජ (Vitamins & minerals)",
        "ප්‍රදාහය (Inflammation)",
        "ආසාදන (Infections)",
        "මුත්‍රා (Urine - UFR)",
        "වෙනත්"
    )

    private const val KEY_TESTS_V = "tests_v"

    private val NEGATIVE = listOf("non reactive", "non-reactive", "nonreactive", "negative", "not detected", "nil", "absent", "normal", "neg")
    private val POSITIVE = listOf("positive", "reactive", "detected", "present", "trace", "+", "pos")

    /** Reads "<0.03", ">90", "214.7", "2-4" (upper value) etc. as a number. */
    fun number(s: String): Double? {
        val c = s.replace("<", "").replace(">", "").replace(",", "").trim()
        c.toDoubleOrNull()?.let { return it }
        Regex("^(\\d+(?:\\.\\d+)?)\\s*-\\s*(\\d+(?:\\.\\d+)?)$").find(c)?.let { return it.groupValues[2].toDoubleOrNull() }
        return null
    }

    /** -1 = low, 0 = normal, 1 = high, null = cannot tell */
    fun status(t: Test, value: String): Int? {
        val v = number(value)
        if (v == null) {
            if (t.normal.isEmpty()) return null
            val l = value.lowercase().trim()
            if (NEGATIVE.any { l.contains(it) }) return 0
            if (POSITIVE.any { l.contains(it) }) return 1
            return null
        }
        if (!t.low.isNaN() && v < t.low) return -1
        if (!t.high.isNaN() && v > t.high) return 1
        return 0
    }

    fun rangeText(t: Test): String = when {
        t.normal.isNotEmpty() -> t.normal
        !t.low.isNaN() && !t.high.isNaN() -> "${n(t.low)} - ${n(t.high)}"
        !t.low.isNaN() -> "≥ ${n(t.low)}"
        !t.high.isNaN() -> "≤ ${n(t.high)}"
        else -> ""
    }

    fun n(d: Double): String = if (d == Math.floor(d) && Math.abs(d) < 1e9) d.toLong().toString() else d.toString()

    // ---------- tests ----------

    fun tests(c: Context): MutableList<Test> {
        val js = StepStore.prefs(c).getString(KEY_TESTS, null)
        val p = StepStore.prefs(c)
        if (js == null) {
            val d = defaults(); saveTests(c, d)
            p.edit().putInt(KEY_TESTS_V, 2).apply()
            return d
        }
        val arr = JSONArray(js)
        val out = mutableListOf<Test>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out += Test(
                o.getLong("id"), o.getString("n"), o.optString("u", ""),
                if (o.isNull("lo")) Double.NaN else o.getDouble("lo"),
                if (o.isNull("hi")) Double.NaN else o.getDouble("hi"),
                o.optString("g", GROUPS.last()),
                o.optString("nm", "")
            )
        }
        // version 2: more tests (HbA1c, urea, vitamins, dengue ...). Add the ones not in the list yet.
        if (p.getInt(KEY_TESTS_V, 1) < 2) {
            val have = out.map { it.name.lowercase() }.toSet()
            var id = (out.maxOfOrNull { it.id } ?: 0L) + 1L
            for (t in defaults()) if (t.name.lowercase() !in have) { t.id = id++; out += t }
            saveTests(c, out)
            p.edit().putInt(KEY_TESTS_V, 2).apply()
        }
        return out
    }

    fun saveTests(c: Context, list: List<Test>) {
        val arr = JSONArray()
        for (t in list) {
            val o = JSONObject().put("id", t.id).put("n", t.name).put("u", t.unit).put("g", t.group)
            o.put("lo", if (t.low.isNaN()) JSONObject.NULL else t.low)
            o.put("hi", if (t.high.isNaN()) JSONObject.NULL else t.high)
            if (t.normal.isNotEmpty()) o.put("nm", t.normal)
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
            Test(0, "Troponin I", "ng/mL", NA, 0.05, g[6]),

            // ----- added in version 2 (typical adult ranges; labs differ, edit in the app) -----
            Test(0, "HbA1c", "%", NA, 5.6, g[1]),
            Test(0, "Post Prandial Blood Sugar (PPBS)", "mg/dL", NA, 140.0, g[1]),
            Test(0, "Random Blood Sugar (RBS)", "mg/dL", NA, 140.0, g[1]),
            Test(0, "Blood Urea", "mg/dL", 15.0, 40.0, g[4]),
            Test(0, "Uric Acid", "mg/dL", 3.4, 7.0, g[4]),
            Test(0, "Sodium", "mmol/L", 135.0, 145.0, g[4]),
            Test(0, "Potassium", "mmol/L", 3.5, 5.1, g[4]),
            Test(0, "GGT", "U/L", NA, 60.0, g[3]),
            Test(0, "ALP (Alkaline Phosphatase)", "U/L", 40.0, 130.0, g[3]),
            Test(0, "Total Bilirubin", "mg/dL", 0.2, 1.2, g[3]),
            Test(0, "Direct Bilirubin", "mg/dL", NA, 0.3, g[3]),
            Test(0, "Albumin", "g/dL", 3.5, 5.0, g[3]),
            Test(0, "Total Protein", "g/dL", 6.0, 8.3, g[3]),
            Test(0, "Free T4 (FT4)", "ng/dL", 0.8, 1.8, g[5]),
            Test(0, "Free T3 (FT3)", "pg/mL", 2.3, 4.2, g[5]),
            Test(0, "Vitamin D (25-OH)", "ng/mL", 30.0, 100.0, g[7]),
            Test(0, "Vitamin B12", "pg/mL", 200.0, 900.0, g[7]),
            Test(0, "Ferritin", "ng/mL", 30.0, 400.0, g[7]),
            Test(0, "Serum Iron", "µg/dL", 60.0, 170.0, g[7]),
            Test(0, "Calcium", "mg/dL", 8.5, 10.5, g[7]),
            Test(0, "CRP", "mg/L", NA, 5.0, g[8]),
            Test(0, "ESR", "mm/hr", 0.0, 15.0, g[8]),
            Test(0, "Dengue NS1 Antigen", "", NA, NA, g[9], "Negative"),
            Test(0, "Dengue IgM", "", NA, NA, g[9], "Negative"),
            Test(0, "Dengue IgG", "", NA, NA, g[9], "Negative"),
            Test(0, "Urine Protein (Albumin)", "", NA, NA, g[10], "Nil"),
            Test(0, "Urine Sugar", "", NA, NA, g[10], "Nil"),
            Test(0, "Urine Pus Cells", "/HPF", 0.0, 5.0, g[10]),
            Test(0, "Urine Red Cells", "/HPF", 0.0, 2.0, g[10]),
            Test(0, "PSA", "ng/mL", NA, 4.0, g[11])
        )
        list.forEachIndexed { i, t -> t.id = (i + 1).toLong() }
        return list.toMutableList()
    }
}
