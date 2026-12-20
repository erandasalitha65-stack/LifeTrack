package lk.lifetrack.app

import android.content.Context

/** App language: Sinhala or English (chosen in Settings). */
object L {
    const val KEY_LANG = "lang"
    var en = false
        private set

    fun load(c: Context) {
        en = StepStore.prefs(c).getString(KEY_LANG, "si") == "en"
        Salt.load(c)
        Oil.load(c)
    }

    fun set(c: Context, english: Boolean) {
        StepStore.prefs(c).edit().putString(KEY_LANG, if (english) "en" else "si").apply()
        en = english
    }

    /** 12-hour time: "පෙ.ව. 6:40" / "ප.ව. 3:58", or "6:40 AM" in English. */
    fun time(h24: Int, m: Int): String {
        val h = if (h24 % 12 == 0) 12 else h24 % 12
        val mm = m.toString().padStart(2, '0')
        return if (en) "$h:$mm " + (if (h24 < 12) "AM" else "PM")
        else (if (h24 < 12) "පෙ.ව. " else "ප.ව. ") + "$h:$mm"
    }

    fun time(t: java.time.LocalTime): String = time(t.hour, t.minute)

    /** Stored times are "HH:mm"; show them as 12-hour. Anything else is shown as it is. */
    fun time(s: String): String {
        val p = s.trim().split(":")
        val h = p.getOrNull(0)?.toIntOrNull()
        val m = p.getOrNull(1)?.take(2)?.toIntOrNull()
        return if (h != null && m != null && h in 0..23 && m in 0..59) time(h, m) else s
    }

    /** The warning shown on every screen with health numbers, and in the PDF. */
    fun medNote(): String = t(
        "⚠ මේ app එකේ ගණන් ආසන්න ඇස්තමේන්තු පමණි. රෝග හඳුනාගැනීමට, ප්‍රතිකාරයට හෝ බෙහෙත් වෙනස් කිරීමට මෙය පාවිච්චි නොකරන්න. සෞඛ්‍ය ගැටලුවක් ගැන වෛද්‍යවරයෙකු හමුවන්න.",
        "⚠ All numbers in this app are estimates. Do not use them to diagnose, treat or change any medicine. See a doctor about any health concern."
    )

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
