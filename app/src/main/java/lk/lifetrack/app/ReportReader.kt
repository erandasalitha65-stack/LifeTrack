package lk.lifetrack.app

import com.google.mlkit.vision.text.Text
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

/** Reads lab report text (OCR) and finds the result of each known test, and the report date. */
object ReportReader {

    private class Tok(val text: String, val cx: Float, val cy: Float, val h: Float, val right: Float)

    /**
     * Test name (as in ReportStore defaults) -> words that find it on a report.
     * Order matters: more specific names first (e.g. MCHC before MCH, VLDL before LDL, MPV before platelets).
     */
    private val ALIASES: List<Pair<String, List<String>>> = listOf(
        // urine report (used only when the page is a urine report)
        "Urine Pus Cells" to listOf("\\bpus\\b"),
        "Urine Red Cells" to listOf("red (blood )?cell", "\\brbc\\b", "erythrocyte"),
        "Urine Protein (Albumin)" to listOf("albumin", "protein"),
        "Urine Sugar" to listOf("sugar", "glucose"),
        // blood
        "HbA1c" to listOf("hba1c", "\\ba1c\\b", "glycated", "glycosylated"),
        "Post Prandial Blood Sugar (PPBS)" to listOf("post\\s*-?\\s*prandial", "\\bppbs\\b", "2\\s*h(ou)?rs?\\s*after"),
        "Random Blood Sugar (RBS)" to listOf("random", "\\brbs\\b"),
        "MCHC" to listOf("concentration", "\\bmchc\\b", "heamoglobin"),
        "MCH" to listOf("mean cell ha?emoglobin", "mean corpuscular ha?emoglobin", "\\bmch\\b"),
        "RDW" to listOf("distribution", "\\brdw\\b"),
        "MPV" to listOf("mean platelet", "\\bmpv\\b"),
        "MCV" to listOf("mean cell volume", "mean corpuscular volume", "\\bmcv\\b"),
        "Platelet Count" to listOf("platelet"),
        "Pack Cell Volume" to listOf("pack(ed)? cell", "\\bpcv\\b", "ha?ematocrit"),
        "Red Blood Cells" to listOf("red blood cell", "\\brbc\\b"),
        "Haemoglobin" to listOf("ha?emoglobin", "\\bhb\\b"),
        "Total White Cell Count" to listOf("white (blood )?cell", "\\bwbc\\b"),
        "Neutrophils" to listOf("neutrophil"),
        "Lymphocytes" to listOf("lymphocyte"),
        "Monocytes" to listOf("monocyte"),
        "Eosinophils" to listOf("eosinophil"),
        "Basophils" to listOf("basophil"),
        "Fasting Plasma Glucose" to listOf("glucose", "\\bfbs\\b", "fasting blood sugar"),
        "CHO/HDL Ratio" to listOf("cho\\s*/\\s*hdl", "chol?\\s*/\\s*hdl", "ratio"),
        "VLDL Cholesterol" to listOf("\\bvldl"),
        "HDL Cholesterol" to listOf("\\bhdl"),
        "LDL Cholesterol" to listOf("\\bldl"),
        "Total Cholesterol" to listOf("total cholesterol", "\\bcholesterol\\b"),
        "Triglycerides" to listOf("triglycer"),
        "SGPT (ALT)" to listOf("\\bsgpt\\b", "alanine", "\\balt\\b"),
        "SGOT (AST)" to listOf("\\bsgot\\b", "aspartate", "\\bast\\b"),
        "eGFR" to listOf("\\begfr\\b", "estimated gfr", "\\bgfr\\b"),
        "Creatinine" to listOf("creatinine"),
        "TSH" to listOf("\\btsh\\b", "thyroid stimulating"),
        "Troponin I" to listOf("troponin"),
        "Free T4 (FT4)" to listOf("free\\s*t4", "\\bft4\\b", "free thyroxine"),
        "Free T3 (FT3)" to listOf("free\\s*t3", "\\bft3\\b", "free triiodo"),
        "Blood Urea" to listOf("\\burea\\b"),
        "Uric Acid" to listOf("\\buric\\b"),
        "Sodium" to listOf("sodium"),
        "Potassium" to listOf("potassium"),
        "GGT" to listOf("\\bggt\\b", "gamma"),
        "ALP (Alkaline Phosphatase)" to listOf("alkaline", "\\balp\\b"),
        "Direct Bilirubin" to listOf("direct", "conjugated"),
        "Total Bilirubin" to listOf("bilirubin"),
        "Total Protein" to listOf("total protein"),
        "Albumin" to listOf("albumin"),
        "Vitamin D (25-OH)" to listOf("vitamin\\s*d", "25\\s*-?\\s*oh", "hydroxy"),
        "Vitamin B12" to listOf("b\\s*12", "cobalamin"),
        "Ferritin" to listOf("ferritin"),
        "Serum Iron" to listOf("\\biron\\b"),
        "Calcium" to listOf("calcium"),
        "CRP" to listOf("\\bcrp\\b", "c\\s*-?\\s*reactive"),
        "ESR" to listOf("\\besr\\b", "sedimentation"),
        "Dengue NS1 Antigen" to listOf("\\bns\\s*1\\b"),
        "Dengue IgM" to listOf("\\bigm\\b"),
        "Dengue IgG" to listOf("\\bigg\\b"),
        "PSA" to listOf("\\bpsa\\b", "prostate")
    )

    private val URINE = setOf("urine pus cells", "urine red cells", "urine protein (albumin)", "urine sugar")
    private val WORDS = listOf("non", "negative", "positive", "reactive", "nil", "trace", "detected", "not", "present", "absent", "normal")

    private val NUM = Regex("^[<>]?\\d+(?:[.,]\\d+)?(?:-\\d+(?:\\.\\d+)?)?$")

    class Result(val date: LocalDate?, val values: MutableMap<Long, String>)

    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    fun findDate(all: String): LocalDate? {
        val s = all.lowercase(Locale.US)
        // prefer the collected / sample date
        val focus = Regex("(collect|sample|report)[^\\n]{0,40}").find(s)?.value ?: ""
        for (src in listOf(focus, s)) {
            Regex("(\\d{1,2})\\s*(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*[ ,.-]*(\\d{4})").find(src)?.let {
                return try { LocalDate.of(it.groupValues[3].toInt(), MONTHS.indexOf(it.groupValues[2]) + 1, it.groupValues[1].toInt()) } catch (e: Exception) { null }
            }
            Regex("(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})").find(src)?.let {
                return try { LocalDate.of(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt()) } catch (e: Exception) { null }
            }
            Regex("(\\d{1,2})[-/.](\\d{1,2})[-/.](\\d{4})").find(src)?.let {
                return try { LocalDate.of(it.groupValues[3].toInt(), it.groupValues[2].toInt(), it.groupValues[1].toInt()) } catch (e: Exception) { null }
            }
        }
        return null
    }

    fun parse(text: Text, tests: List<ReportStore.Test>, into: MutableMap<Long, String>) {
        val toks = mutableListOf<Tok>()
        for (b in text.textBlocks) for (line in b.lines) for (e in line.elements) {
            val r = e.boundingBox ?: continue
            toks += Tok(e.text, r.exactCenterX(), r.exactCenterY(), r.height().toFloat(), r.right.toFloat())
        }
        if (toks.isEmpty()) return

        // words -> rows
        val medH = toks.map { it.h }.sorted()[toks.size / 2]
        val rows = mutableListOf<MutableList<Tok>>()
        for (t in toks.sortedBy { it.cy }) {
            val row = rows.lastOrNull()
            if (row != null && abs(row.map { it.cy }.average() - t.cy) < medH * 0.6) row += t else rows += mutableListOf(t)
        }
        rows.forEach { r -> r.sortBy { it.cx } }

        // aliases for the tests the user has (default names + any test added by the user)
        val all = text.text.lowercase(Locale.US)
        val urinePage = all.contains("urine") || Regex("\\bufr\\b").containsMatchIn(all)
        val byName = tests.associateBy { it.name.lowercase(Locale.US) }
        val rules = mutableListOf<Pair<ReportStore.Test, List<Regex>>>()
        for ((name, words) in ALIASES) {
            if ((name.lowercase(Locale.US) in URINE) != urinePage) continue
            val t = byName[name.lowercase(Locale.US)] ?: continue
            rules += t to words.map { Regex(it) }
        }
        val known = ALIASES.map { it.first.lowercase(Locale.US) }.toSet()
        for (t in tests) if (t.name.lowercase(Locale.US) !in known) {
            rules += t to listOf(Regex(Regex.escape(t.name.lowercase(Locale.US))))
        }

        for (r in rows) {
            val words = r.filter { !NUM.matches(it.text.trim()) }
            val label = words.joinToString(" ") { it.text }.lowercase(Locale.US)
            if (label.isBlank()) continue
            val rule = rules.firstOrNull { (t, res) -> t.id !in into && res.any { it.containsMatchIn(label) } } ?: continue
            // the result = first number to the right of the name
            val nameEnd = words.filter { w -> rule.second.any { it.containsMatchIn(w.text.lowercase(Locale.US)) } }
                .maxOfOrNull { it.right } ?: words.first().right
            if (rule.first.normal.isNotEmpty()) {
                // word answer: "Negative", "Non Reactive", "Not detected", "Nil", "Trace" ...
                val after = r.filter { it.cx > nameEnd }
                val i = after.indexOfFirst { w -> WORDS.any { w.text.lowercase(Locale.US).startsWith(it) } }
                if (i >= 0) {
                    var v = after[i].text.trim()
                    val l = v.lowercase(Locale.US)
                    if ((l == "non" || l == "not") && i + 1 < after.size) v += " " + after[i + 1].text.trim()
                    into[rule.first.id] = v.replaceFirstChar { it.uppercase() }
                    continue
                }
            }
            val idx = r.indexOfFirst { it.cx > nameEnd && NUM.matches(it.text.trim().trimEnd('*')) }
            if (idx < 0) continue
            var v = r[idx].text.trim().trimEnd('*').replace(",", ".")
            if (idx > 0 && r[idx - 1].text.trim() in setOf("<", ">")) v = r[idx - 1].text.trim() + v
            // a range like "2 - 4" (urine cells)
            if (idx + 2 < r.size && r[idx + 1].text.trim() == "-" && NUM.matches(r[idx + 2].text.trim())) v += "-" + r[idx + 2].text.trim()
            else if (idx + 1 < r.size && r[idx + 1].text.trim().matches(Regex("^-\\d+(\\.\\d+)?$"))) v += r[idx + 1].text.trim()
            into[rule.first.id] = v
        }
    }
}
