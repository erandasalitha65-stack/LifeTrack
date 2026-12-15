package lk.lifetrack.app

import android.content.Context

/** App language: Sinhala or English (chosen in Settings). */
object L {
    const val KEY_LANG = "lang"
    var en = false
        private set

    fun load(c: Context) {
        en = StepStore.prefs(c).getString(KEY_LANG, "si") == "en"
    }

    fun set(c: Context, english: Boolean) {
        StepStore.prefs(c).edit().putString(KEY_LANG, if (english) "en" else "si").apply()
        en = english
    }

    /** Pick the text for the current language. */
    fun t(si: String, en: String): String = if (this.en) en else si

    /** For names written as "සිංහල (English)": English part in English mode. */
    fun pick(both: String): String {
        if (!en) return both
        if (both == "වෙනත්") return "Other"
        if (both.none { it in '඀'..'෿' }) return both
        val a = both.lastIndexOf('(')
        val b = both.lastIndexOf(')')
        return if (a >= 0 && b > a) both.substring(a + 1, b).trim() else both
    }
}
