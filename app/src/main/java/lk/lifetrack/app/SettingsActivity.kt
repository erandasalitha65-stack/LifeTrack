package lk.lifetrack.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.time.LocalDate
import java.util.Locale

/** Settings in the LifeTrack style: profile, language, smart GPS walks. */
class SettingsActivity : Activity() {

    private fun dp(v: Int) = Ui.dp(this, v)
    private lateinit var goal: EditText
    private lateinit var height: EditText
    private lateinit var weight: EditText
    private lateinit var age: EditText
    private lateinit var water: EditText
    private var male = true
    private var english = false
    private lateinit var gpsSwitch: Switch
    private lateinit var strideText: TextView
    private lateinit var alwaysBox: LinearLayout
    private val backup = BackupCard(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        L.load(this)
        Ui.window(this)
        male = StepStore.male(this)
        english = L.en
        setContentView(build())
    }

    override fun onResume() {
        super.onResume()
        if (::gpsSwitch.isInitialized) {
            gpsSwitch.isChecked = WalkStore.gpsEnabled(this) && hasLoc()
            showStride()
            showAlways()
        }
    }

    private fun hasBg() = android.os.Build.VERSION.SDK_INT < 29 ||
        checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** "Allow all the time": GPS walks work after a phone restart without opening the app. */
    private fun showAlways() {
        alwaysBox.removeAllViews()
        if (!hasLoc() || !WalkStore.gpsEnabled(this)) return
        if (hasBg()) {
            alwaysBox.addView(Ui.text(this, L.t("✅ Phone එක restart කළත් GPS ඇවිදීම් වැඩ කරනවා.",
                "✅ GPS walks work even after the phone restarts."), 13f, Ui.GREEN).apply { setPadding(0, dp(12), 0, 0) })
            return
        }
        alwaysBox.addView(Ui.text(this, L.t(
            "Phone එක restart කළාට පස්සේ app එක open නොකර GPS වැඩ කරන්න, ඊළඟ තිරයේ \"Allow all the time\" තෝරන්න.",
            "To use GPS after a restart without opening the app, choose \"Allow all the time\" on the next screen."), 12f, Ui.SUB).apply { setPadding(0, dp(12), 0, dp(8)) })
        alwaysBox.addView(Ui.gradButton(this, L.t("📍 සැමවිටම ඉඩ දෙන්න", "📍 Allow all the time")) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), 8)
        })
    }

    private fun hasLoc() = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun build(): View {
        val root = FrameLayout(this).apply { setBackgroundColor(Ui.BG) }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(40))
        }
        root.addView(ScrollView(this).apply { addView(col) })

        // header
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(Ui.iconBox(this, R.drawable.ic_back, Ui.FG, 40).apply { setOnClickListener { finish() } })
        head.addView(Ui.text(this, L.t("සැකසුම්", "Settings"), 22f, Ui.FG, true).apply { setPadding(dp(14), 0, 0, 0) })
        col.addView(head)

        // profile card
        col.addView(section(L.t("ඔබ ගැන", "About you")))
        val prof = Ui.card(this)
        goal = field(prof, L.t("දවසේ ඉලක්කය (පියවර)", "Daily goal (steps)"), StepStore.goal(this))
        val row = LinearLayout(this)
        height = field(row, L.t("උස cm", "Height cm"), StepStore.heightCm(this), half = true)
        weight = field(row, L.t("බර kg", "Weight kg"), StepStore.weightKg(this), half = true)
        prof.addView(row)
        age = field(prof, L.t("වයස", "Age"), StepStore.age(this))
        water = field(prof, L.t("💧 දවසේ වතුර ඉලක්කය (ml)", "💧 Daily water goal (ml)"), WaterStore.goal(this))
        prof.addView(Ui.text(this, L.t("ස්ත්‍රී / පුරුෂ", "Sex"), 12f, Ui.SUB).apply { setPadding(0, dp(10), 0, dp(6)) })
        prof.addView(segmented(listOf(L.t("පිරිමි", "Male"), L.t("ගැහැණු", "Female")), if (male) 0 else 1) { male = it == 0 })
        col.addView(prof)

        // language
        col.addView(section(L.t("භාෂාව / Language", "Language / භාෂාව")))
        val lang = Ui.card(this)
        lang.addView(segmented(listOf("සිංහල", "English"), if (english) 1 else 0) { english = it == 1 })
        col.addView(lang)

        // GPS walks
        col.addView(section(L.t("දුර මැනීම (GPS)", "Distance (GPS)")))
        val gps = Ui.card(this)
        val gr = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        gr.addView(Ui.iconBox(this, R.drawable.ic_map, Ui.PEACH, 40, Ui.CARD2))
        gr.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            addView(Ui.text(this@SettingsActivity, L.t("ස්මාර්ට් GPS ඇවිදීම්", "Smart GPS walks"), 15f, Ui.FG, true))
            addView(Ui.text(this@SettingsActivity, L.t(
                "විනාඩියක් දිගටම ඇවිදිනකොට විතරක් GPS ඔන් වෙලා දුර මනිනවා. බැටරිය වැඩිය යන්නෑ.",
                "GPS turns on only while you keep walking for a minute. Light on battery."), 12f, Ui.SUB))
        })
        gpsSwitch = Switch(this).apply {
            isChecked = WalkStore.gpsEnabled(this@SettingsActivity) && hasLoc()
            setOnCheckedChangeListener { _, on ->
                if (on && !hasLoc()) {
                    requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 7)
                } else {
                    WalkStore.setGps(this@SettingsActivity, on)
                    showAlways()
                }
            }
        }
        gr.addView(gpsSwitch)
        gps.addView(gr)
        strideText = Ui.text(this, "", 13f, Ui.FG).apply { setPadding(0, dp(14), 0, dp(10)) }
        gps.addView(strideText)
        gps.addView(Ui.outlineButton(this, L.t("පියවර දිග නැවත ඉගෙනගන්න", "Re-learn step length")) {
            AlertDialog.Builder(this)
                .setMessage(L.t("ඉගෙනගත්ත පියවර දිග මකලා ආයෙත් උසෙන් ගණන් කරන්නද?", "Forget the learned step length and use your height again?"))
                .setPositiveButton(L.t("ඔව්", "Yes")) { _, _ -> WalkStore.resetStride(this); StrideStore.resetLearning(this); showStride() }
                .setNegativeButton(L.t("නෑ", "No"), null).show()
        })
        gps.addView(Ui.outlineButton(this, L.t("🧪 ටෙස්ට් ඇවිදීම (දුර දන්න තැනක)", "🧪 Test walk (known distance)")) { testWalk() }
            .apply { (layoutParams as? LinearLayout.LayoutParams)?.topMargin = dp(8) })
        alwaysBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        gps.addView(alwaysBox)
        col.addView(gps)
        showStride()
        showAlways()

        // battery
        col.addView(section(L.t("බැටරිය", "Battery")))
        val bat = Ui.card(this)
        bat.addView(Ui.text(this, L.t(
            "පියවර නොනැවතී ගණන් වෙන්න LifeTrack එකට බැටරි සීමා නැතුව දුවන්න ඉඩ දෙන්න.",
            "Let LifeTrack run without battery limits so steps keep counting."), 13f, Ui.SUB).apply { setPadding(0, 0, 0, dp(10)) })
        bat.addView(Ui.outlineButton(this, L.t("බැටරි සැකසුම් විවෘත කරන්න", "Open battery settings")) {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        })
        col.addView(bat)

        // salt added while cooking (mess / home food)
        col.addView(section(L.t("උයද්දි දාන ලුණු", "Salt added in cooking")))
        val sc = Ui.card(this)
        sc.addView(Ui.text(this, L.t(
            "කරි වගේ උයපු කෑම වල ලුණු ප්‍රමාණය (කෑමේ බරින් %). ලුණු වැඩියි වගේ දැනෙනවා නම් \"වැඩි\" තෝරන්න. මේක ඇස්තමේන්තුවක් පමණි.",
            "Salt in cooked food such as curries (% of the food's weight). Choose \"High\" if the food tastes salty. An estimate only."),
            12f, Ui.SUB).apply { setPadding(0, 0, 0, dp(6)) })
        val levels = listOf(Salt.LOW to L.t("අඩු (1%)", "Low (1%)"), Salt.NORMAL to L.t("සාමාන්‍ය (1.3%)", "Normal (1.3%)"),
            Salt.HIGH to L.t("වැඩි (1.8%)", "High (1.8%)"))
        val rg = android.widget.RadioGroup(this)
        levels.forEachIndexed { i, (v, name) ->
            rg.addView(android.widget.RadioButton(this).apply {
                id = 2000 + i
                text = name
                setTextColor(Ui.FG)
                buttonTintList = android.content.res.ColorStateList.valueOf(Ui.PEACH)
            })
            if (Math.abs(Salt.pct - v) < 0.01) rg.check(2000 + i)
        }
        rg.setOnCheckedChangeListener { _, id -> levels.getOrNull(id - 2000)?.let { Salt.set(this, it.first) } }
        sc.addView(rg)
        col.addView(sc)

        // oil used where the food is cooked
        col.addView(section(L.t("කරි වල තෙල්", "Oil in curries")))
        val oc = Ui.card(this)
        oc.addView(Ui.text(this, L.t(
            "කෑම හදන තැන තෙල් දාන විදිහ තෝරන්න. එතකොට සාමාන්‍ය කරි වල කැලරි සහ මේදය ඒ අනුව වැඩි වෙනවා. බත්, බැදපු කෑම, පැකට් කෑම වෙනස් වෙන්නේ නැහැ. බලපාන්නේ මින් පස්සේ දාන කෑම වලට විතරයි. මේක ඇස්තමේන්තුවක් පමණි.",
            "Choose how the place that cooks your food uses oil. Calories and fat of plain curries go up to match. Rice, fried food and packets stay the same. Only food added from now on changes. An estimate only."),
            12f, Ui.SUB).apply { setPadding(0, 0, 0, dp(6)) })
        val og = android.widget.RadioGroup(this)
        listOf(L.t("අඩුයි (කෑම වගුවේ තියෙන විදිහටම)", "Little (as in the food table)"),
            L.t("තෙම්පරාදු කරලා (100g ට තෙල් 4.5g දක්වා වැඩියෙන්)", "Tempered in oil (up to 4.5 g more per 100 g)"),
            L.t("තෙල් පාවෙනවා පේනවා (100g ට 8g දක්වා වැඩියෙන්)", "Oil floats on top (up to 8 g more per 100 g)")
        ).forEachIndexed { i, name ->
            og.addView(android.widget.RadioButton(this).apply {
                id = 2100 + i
                text = name
                setTextColor(Ui.FG)
                buttonTintList = android.content.res.ColorStateList.valueOf(Ui.PEACH)
            })
        }
        og.check(2100 + Oil.level.coerceIn(0, 2))
        og.setOnCheckedChangeListener { _, id -> if (id in 2100..2102) Oil.set(this, id - 2100) }
        oc.addView(og)
        col.addView(oc)

        // medical reports side by side with the food diary
        col.addView(section(L.t("වෛද්‍ය වාර්තා සහ කෑම", "Medical reports and food")))
        val lk = Ui.card(this)
        lk.addView(Switch(this).apply {
            text = L.t("වෛද්‍ය වාර්තා කෑම දත්ත සමග පෙන්වන්න", "Show medical reports with food data")
            setTextColor(Ui.FG)
            textSize = 15f
            isChecked = FoodLink.on(this@SettingsActivity)
            setOnCheckedChangeListener { _, on -> FoodLink.set(this@SettingsActivity, on) }
        })
        lk.addView(Ui.text(this, L.t(
            "ලේ සීනි, HbA1c, කොලෙස්ටරෝල්, Triglycerides වාර්තා යටින් ඒ පරීක්ෂණයට කලින් දවස් වල කාපු කාබෝ, සීනි, මේදය සාමාන්‍යය පෙන්නනවා. PDF එකටත් එනවා. මෙය දත්ත එක ළඟ පෙන්නීමක් පමණි; හේතු කියන්නේ නැහැ.",
            "Under blood sugar, HbA1c, cholesterol and triglyceride results, shows the average carbs, sugar and fat eaten in the days before the test. Also in the PDF. Data side by side only; it does not say what caused a result."),
            12f, Ui.SUB).apply { setPadding(0, dp(8), 0, 0) })
        col.addView(lk)

        // important notice, to read again
        col.addView(section(L.t("වැදගත් දැනුම්දීම", "Important notice")))
        val note = Ui.card(this)
        note.addView(Ui.text(this, L.medNote(), 13f, Ui.ORANGE).apply { setPadding(0, 0, 0, dp(10)) })
        note.addView(Ui.outlineButton(this, L.t("සම්පූර්ණයෙන් කියවන්න", "Read in full")) { Notice.show(this, false) })
        col.addView(note)

        // everything in one file
        col.addView(section(L.t("දත්ත ආරක්ෂා කරන්න (Backup)", "Keep your data safe (Backup)")))
        col.addView(backup.view())

        // clear data, like clearing browsing history
        col.addView(section(L.t("දත්ත මකන්න (Reset)", "Clear data (Reset)")))
        val clr = Ui.card(this)
        clr.addView(Ui.text(this, L.t(
            "කාපු කෑම, කෑම ලැයිස්තුව, පියවර, ඇවිදීම්, නින්ද, වතුර, බර, වෛද්‍ය වාර්තා අතරින් ඕනේ ඒවා tick කරලා මකන්න.",
            "Tick and delete what you want: food eaten, food list, steps, walks, sleep, water, weight, medical reports."), 13f, Ui.SUB).apply { setPadding(0, 0, 0, dp(10)) })
        clr.addView(Ui.outlineButton(this, L.t("🗑 දත්ත මකන්න…", "🗑 Clear data…")) { DataReset.show(this) })
        col.addView(clr)

        col.addView(View(this), LinearLayout.LayoutParams(-1, dp(22)))
        col.addView(Ui.gradButton(this, L.t("සුරකින්න", "Save")) { save() })
        return root
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        backup.onResult(requestCode, resultCode == RESULT_OK, data?.data)
    }

    private fun showStride() {
        val s = WalkStore.stride(this)
        val cm = String.format(Locale.US, "%.0f", StepStore.strideM(this) * 100)
        strideText.text = if (s != null)
            L.t("✅ ඔබේ පියවර දිග: $cm cm (ඇවිදීම් ${WalkStore.strideWalks(this)} කින් ඉගෙනගත්තා)",
                "✅ Your step length: $cm cm (learned from ${WalkStore.strideWalks(this)} walks)")
        else
            L.t("📏 දැනට පියවර දිග: $cm cm (උසෙන් ගණන් කළා). මීටර් 300+ ඇවිද්දම GPS එකෙන් ඉගෙනගන්නවා.",
                "📏 Step length now: $cm cm (from your height). Learns from GPS after a 300 m+ walk.")
        strideText.append("\n\n" + measuredInfo())
    }

    // ---------- test walk: walk a known distance, see how far off the app is ----------

    private fun testWalk() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText("100")
            setSelectAllOnFocus(true)
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(Ui.text(this@SettingsActivity, L.t(
                "දුර හරියටම දන්න පාරක් තෝරන්න (උදා: ක්‍රීඩාංගණයේ මීටර් 100, නැත්නම් කණු දෙකක් අතර දුර).\n\n" +
                "1. ෆෝන් එක කලිසම් සාක්කුවේ දාන්න.\n2. \"පටන් ගන්න\" ඔබලා සාමාන්‍ය විදිහට ඇවිදින්න.\n3. ඉවර වුණාම \"නවත්තන්න\" ඔබන්න.\n\nදුර (මීටර්):",
                "Pick a path whose length you know exactly (e.g. 100 m on a sports ground).\n\n" +
                "1. Put the phone in your trouser pocket.\n2. Tap Start and walk normally.\n3. Tap Stop at the end.\n\nDistance (metres):"),
                13f, Ui.FG))
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle(L.t("ටෙස්ට් ඇවිදීම", "Test walk"))
            .setView(box)
            .setPositiveButton(L.t("පටන් ගන්න", "Start")) { _, _ ->
                val m = input.text.toString().toDoubleOrNull() ?: 0.0
                if (m < 20) {
                    AlertDialog.Builder(this).setMessage(L.t("මීටර් 20කට වඩා දුරක් දාන්න.", "Enter at least 20 metres."))
                        .setPositiveButton("OK", null).show()
                } else runTest(m)
            }
            .setNegativeButton(L.t("එපා", "Cancel"), null).show()
    }

    private fun runTest(knownM: Double) {
        StepService.start(this)
        val steps0 = StepStore.today(this)
        val pm0 = StrideStore.sessPocketM; val pn0 = StrideStore.sessPocketN; val pr0 = StrideStore.sessPocketRawM
        val bm0 = StrideStore.sessBodyM; val bn0 = StrideStore.sessBodyN
        val live = Ui.text(this, "", 15f, Ui.FG).apply { setPadding(dp(20), dp(12), dp(20), dp(4)) }
        val h = android.os.Handler(mainLooper)
        fun now(): String {
            val st = (StepStore.today(this) - steps0).coerceAtLeast(0)
            val pk = StrideStore.sessPocketN - pn0
            return L.t("🚶 ඇවිදින්න...\n\nපියවර: $st\nසාක්කුවේ මැනපු: $pk",
                "🚶 Walk...\n\nSteps: $st\nMeasured in pocket: $pk")
        }
        val tick = object : Runnable { override fun run() { live.text = now(); h.postDelayed(this, 1000) } }
        val dlg = AlertDialog.Builder(this)
            .setTitle(L.t("ටෙස්ට් ඇවිදීම: ${knownM.toInt()} m", "Test walk: ${knownM.toInt()} m"))
            .setView(live)
            .setCancelable(false)
            .setPositiveButton(L.t("නවත්තන්න", "Stop"), null)
            .setNegativeButton(L.t("අවලංගු", "Cancel")) { _, _ -> h.removeCallbacks(tick) }
            .create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                h.removeCallbacks(tick)
                live.text = L.t("⏳ අන්තිම පියවර ගණන් කරනවා...", "⏳ Counting the last steps...")
                dlg.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                h.postDelayed({           // the step meter finishes the last step a moment later
                    dlg.dismiss()
                    val steps = (StepStore.today(this) - steps0).coerceAtLeast(0)
                    showTestResult(knownM, steps,
                        StrideStore.sessPocketM - pm0, StrideStore.sessPocketN - pn0, StrideStore.sessPocketRawM - pr0,
                        StrideStore.sessBodyM - bm0, StrideStore.sessBodyN - bn0)
                }, 2500)
            }
        }
        dlg.show()
        h.post(tick)
    }

    private fun showTestResult(knownM: Double, steps: Int, pm: Double, pn: Int, pr: Double, bm: Double, bn: Int) {
        if (steps < 15) {
            AlertDialog.Builder(this).setTitle(L.t("ටෙස්ට් ඇවිදීම", "Test walk"))
                .setMessage(L.t("පියවර මදි ($steps). ආයෙත් උත්සාහ කරන්න.", "Too few steps ($steps). Please try again."))
                .setPositiveButton("OK", null).show()
            return
        }
        val measured = pn + bn
        val unmeasured = (steps - measured).coerceAtLeast(0)
        val appM = pm + bm + unmeasured * StepStore.strideM(this)
        val err = (appM - knownM) / knownM * 100
        val f = { v: Double -> String.format(Locale.US, "%.1f", v) }
        val word = when {
            kotlin.math.abs(err) <= 3 -> L.t("🟢 ඉතා හොඳයි", "🟢 Very good")
            kotlin.math.abs(err) <= 7 -> L.t("🟡 හොඳයි", "🟡 Good")
            else -> L.t("🔴 වැරැද්ද වැඩියි", "🔴 Off by a lot")
        }
        val sb = StringBuilder()
        sb.append(L.t("ඇත්ත දුර: ${f(knownM)} m\nApp එක මැනපු දුර: ${f(appM)} m\n",
            "Real distance: ${f(knownM)} m\nApp measured: ${f(appM)} m\n"))
        sb.append(L.t("වැරැද්ද: ${if (err >= 0) "+" else ""}${f(err)}%  $word\n\n",
            "Error: ${if (err >= 0) "+" else ""}${f(err)}%  $word\n\n"))
        sb.append(L.t("පියවර: $steps (සාක්කුවේ $pn, බෑග්/අතේ $bn, නොමැනපු $unmeasured)\n",
            "Steps: $steps (pocket $pn, bag/hand $bn, not measured $unmeasured)\n"))
        sb.append(L.t("ඇත්ත සාමාන්‍ය පියවර: ${f(knownM / steps * 100)} cm", "Real average step: ${f(knownM / steps * 100)} cm"))
        if (measured > 0) sb.append(L.t("\nApp එකේ සාමාන්‍ය පියවර: ${f((pm + bm) / measured * 100)} cm",
            "\nApp's average step: ${f((pm + bm) / measured * 100)} cm"))
        val canLearn = pn >= steps * 0.8 && pn >= 30 && pr > 0
        if (!canLearn) sb.append(L.t("\n\nℹ️ පියවර වැඩි හරියක් සාක්කුවේ මැනලා නැති නිසා මේකෙන් ඉගෙනගන්න බෑ.",
            "\n\nℹ️ Most steps were not measured in the pocket, so this walk can't be used to learn."))
        val b = AlertDialog.Builder(this).setTitle(L.t("ටෙස්ට් ප්‍රතිඵලය", "Test result")).setMessage(sb.toString())
        if (canLearn) {
            b.setPositiveButton(L.t("මේකෙන් ඉගෙනගන්න", "Learn from this")) { _, _ ->
                StrideStore.learnPocket(this, pr / pn, knownM / steps, knownM)
                showStride()
                AlertDialog.Builder(this).setMessage(L.t(
                    "✅ ඉගෙනගත්තා. වෙනස් වේගවලින් (හෙමින්, සාමාන්‍ය, ඉක්මනින්) ටෙස්ට් 3ක් විතර කළාම තවත් හරි වෙනවා.",
                    "✅ Learned. About 3 tests at different speeds (slow, normal, fast) make it more exact."))
                    .setPositiveButton("OK", null).show()
            }
            b.setNegativeButton(L.t("එපා", "No"), null)
        } else b.setPositiveButton("OK", null)
        b.show()
    }

    /** What the pocket / bag step measuring has done today. */
    private fun measuredInfo(): String {
        val d = java.time.LocalDate.now()
        val pk = StrideStore.pocketSteps(this, d)
        val bg = StrideStore.bodySteps(this, d)
        val avg = StrideStore.avgCm(this, d)
        val learned = StrideStore.cadenceSamples(this)
        val sb = StringBuilder()
        sb.append(L.t("👖 පියවරෙන් පියවර මැනීම (අද):\n", "👖 Step-by-step measuring (today):\n"))
        sb.append(L.t("• සාක්කුවේ මැනපු පියවර: ${StepStore.fmt(pk)}\n", "• Measured in pocket: ${StepStore.fmt(pk)} steps\n"))
        sb.append(L.t("• බෑග් / අතේ මැනපු පියවර: ${StepStore.fmt(bg)}\n", "• Measured in bag / hand: ${StepStore.fmt(bg)} steps\n"))
        if (avg != null) sb.append(L.t("• අද සාමාන්‍ය පියවර දිග: $avg cm\n", "• Today's average step: $avg cm\n"))
        val line = StrideStore.pocketLine(this)
        val walks = StrideStore.pocketWalks(this)
        sb.append(
            if (line != null) L.t("🎯 සාක්කුවේ මැනීම: ඇවිදීම් $walks කින් slope ${String.format(Locale.US, "%.2f", line.first)} + offset ${String.format(Locale.US, "%+.0f", line.second * 100)} cm ඉගෙනගත්තා\n",
                "🎯 Pocket measuring: slope ${String.format(Locale.US, "%.2f", line.first)} + offset ${String.format(Locale.US, "%+.0f", line.second * 100)} cm, from $walks walks\n")
            else L.t("🎯 සාක්කුවේ මැනීම: සාධකය ${String.format(Locale.US, "%.2f", StrideStore.kPocket(this))} (වෙනස් වේගවලින් ඇවිදීම් 3කට පස්සේ slope + offset ඉගෙනගන්නවා, දැනට $walks)\n",
                "🎯 Pocket measuring: factor ${String.format(Locale.US, "%.2f", StrideStore.kPocket(this))} (learns slope + offset after 3 walks at different speeds, now $walks)\n")
        )
        sb.append(
            if (learned >= 300) L.t("✅ බෑග් එකේ තියෙනකොට: සාක්කුවෙන් ඉගෙනගත්ත වේගය අනුව ගණන් කරනවා.",
                "✅ In a bag: uses the walking speed learned in your pocket.")
            else L.t("⏳ බෑග් එකට ඉගෙනගන්නවා: ෆෝන් එක සාක්කුවේ දාගෙන පියවර 300ක් විතර ඇවිදින්න ($learned / 300).",
                "⏳ Learning for bag use: walk about 300 steps with the phone in your pocket ($learned / 300).")
        )
        return sb.toString()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 7) {
            val ok = hasLoc()
            WalkStore.setGps(this, ok)
            gpsSwitch.isChecked = ok
            if (ok) StepService.start(this)   // restart with location allowed
            showAlways()
        }
        if (requestCode == 8) {
            if (!hasBg()) {
                // some phones only allow it from the app's settings page
                try {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                } catch (e: Exception) { }
            }
            StepService.start(this)
            showAlways()
        }
    }

    private fun section(t: String) = Ui.text(this, t, 13f, Ui.SUB, true).apply {
        setPadding(dp(4), dp(22), 0, dp(8))
    }

    private fun field(parent: LinearLayout, title: String, value: Int, half: Boolean = false): EditText {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = if (half) LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(0, 0, dp(6), 0) }
            else LinearLayout.LayoutParams(-1, -2)
            setPadding(0, dp(6), 0, dp(6))
        }
        box.addView(Ui.text(this, title, 12f, Ui.SUB).apply { setPadding(0, 0, 0, dp(6)) })
        val e = EditText(this).apply {
            setText(value.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(Ui.FG); textSize = 16f
            background = Ui.round(Ui.CARD2, 12, this@SettingsActivity)
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        box.addView(e)
        parent.addView(box)
        return e
    }

    /** Two or more choices side by side; the chosen one has the gradient. */
    private fun segmented(items: List<String>, selected: Int, onPick: (Int) -> Unit): View {
        val bar = LinearLayout(this).apply {
            background = Ui.round(Ui.CARD2, 14, this@SettingsActivity)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val cells = mutableListOf<TextView>()
        fun paint(sel: Int) = cells.forEachIndexed { i, tv ->
            tv.background = if (i == sel) Ui.gradient(this, 11) else null
            tv.setTextColor(if (i == sel) Color.WHITE else Ui.SUB)
        }
        items.forEachIndexed { i, s ->
            val tv = Ui.text(this, s, 14f, Ui.SUB, true).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f)
                setOnClickListener { paint(i); onPick(i) }
            }
            cells += tv; bar.addView(tv)
        }
        paint(selected)
        return bar
    }

    private fun save() {
        val g = goal.text.toString().toIntOrNull()?.coerceIn(500, 100_000) ?: StepStore.goal(this)
        val h = height.text.toString().toIntOrNull()?.coerceIn(80, 250) ?: StepStore.heightCm(this)
        val w = weight.text.toString().toIntOrNull()?.coerceIn(20, 250) ?: StepStore.weightKg(this)
        val a = age.text.toString().toIntOrNull()?.coerceIn(10, 110) ?: StepStore.age(this)
        val weightChanged = w != StepStore.weightKg(this)
        StepStore.prefs(this).edit()
            .putInt(StepStore.KEY_GOAL, g).putInt(StepStore.KEY_HEIGHT, h)
            .putInt(StepStore.KEY_WEIGHT, w).putInt(StepStore.KEY_AGE, a)
            .putBoolean(StepStore.KEY_MALE, male).apply()
        if (weightChanged) HealthStore.setWeight(this, LocalDate.now(), w.toDouble())
        val wml = water.text.toString().toIntOrNull()?.coerceIn(500, 6000)
        if (wml != null && wml != WaterStore.goal(this)) WaterStore.setGoal(this, wml)
        if (english != L.en) L.set(this, english)
        Notifs.update(this)
        finish()
    }
}
