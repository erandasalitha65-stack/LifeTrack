package lk.lifetrack.app

import android.app.Activity
import android.app.AlertDialog

/** The "Important" notice: shown once when the app is first opened, and from Settings any time. */
object Notice {
    private const val KEY_OK = "notice_ok_v1"

    fun accepted(a: Activity): Boolean = StepStore.prefs(a).getBoolean(KEY_OK, false)

    private fun text(): String = L.t(
        "LifeTrack යනු ඔබේ කෑම, ඇවිදීම සහ නින්ද සටහන් කරගැනීමට උදව් වන මෙවලමක් පමණි.\n\n" +
            "• කෑම වල පෝෂණ අගයන්, කැලරි ගණන් සහ පරාස ආසන්න ඇස්තමේන්තු ය. උයන විදිහ සහ ප්‍රමාණය අනුව ඇත්ත අගයන් වෙනස් විය හැක.\n\n" +
            "• මෙම app එක රෝග හඳුනාගැනීමට, ප්‍රතිකාර තීරණ ගැනීමට, හෝ බෙහෙත් (insulin ඇතුළුව) වෙනස් කිරීමට පාවිච්චි නොකරන්න.\n\n" +
            "• දියවැඩියාව, වකුගඩු රෝග, ගැබිනි බව වැනි තත්ත්වයක් ඇත්නම් ආහාර වෙනස් කිරීමට පෙර වෛද්‍යවරයාගෙන් අහන්න.\n\n" +
            "• හදිසි රෝගී තත්ත්වයකදී වහාම 1990 (සුව සැරිය) අමතන්න, නැත්නම් ළඟම රෝහලට යන්න.",
        "LifeTrack is only a tool to help you record your food, walking and sleep.\n\n" +
            "• Nutrition values, calories and ranges are estimates. Real values change with cooking and portion size.\n\n" +
            "• Do not use this app to diagnose illness, make treatment decisions or change any medicine (including insulin).\n\n" +
            "• If you have a condition such as diabetes, kidney disease or pregnancy, ask your doctor before changing your diet.\n\n" +
            "• In an emergency, call 1990 (Suwa Seriya) or go to the nearest hospital."
    )

    /** firstTime = the user must tap "I understand" before using the app. */
    fun show(a: Activity, firstTime: Boolean, onOk: () -> Unit = {}) {
        val b = AlertDialog.Builder(a)
            .setTitle(L.t("⚠ වැදගත් දැනුම්දීමක්", "⚠ Important"))
            .setMessage(text())
            .setPositiveButton(L.t("මට තේරුණා", "I understand")) { _, _ ->
                StepStore.prefs(a).edit().putBoolean(KEY_OK, true).apply()
                onOk()
            }
        if (firstTime) b.setCancelable(false)
        b.show()
    }
}
