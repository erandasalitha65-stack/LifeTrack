package lk.lifetrack.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Saves everything in the app to one file, and brings it back.
 * All LifeTrack data is in one SharedPreferences file, so a backup is a copy of its values.
 */
object Backup {
    private const val KEY_LAST = "backup_last"

    /** Belongs to this phone's step sensor or this moment: never copied from another phone. */
    private val LOCAL = setOf("last_raw", "last_elapsed", "live_today", "live_date", "sensor_missing",
        "sleep_pending_start", KEY_LAST)

    private fun undoFile(c: Context) = File(c.filesDir, "before-restore.bin")
    fun canUndo(c: Context) = undoFile(c).exists()
    fun forgetUndo(c: Context) { undoFile(c).delete() }

    fun last(c: Context): Long = StepStore.prefs(c).getLong(KEY_LAST, 0L)
    fun markDone(c: Context) = StepStore.prefs(c).edit().putLong(KEY_LAST, System.currentTimeMillis()).apply()

    fun make(c: Context, password: String): ByteArray {
        StrideStore.flush(c)
        return BackupFile.write(System.currentTimeMillis(), StepStore.prefs(c).all.filterKeys { it !in LOCAL }, password)
    }

    /** Replaces the app's data. The data from just before is kept, for "undo". */
    fun restore(c: Context, content: BackupFile.Content, keepUndo: Boolean) {
        if (keepUndo) undoFile(c).writeBytes(make(c, ""))
        val p = StepStore.prefs(c)
        // Hold both step stores, so a step taken now cannot be saved in the middle
        synchronized(StepStore) {
            synchronized(StrideStore) {
                StrideStore.forgetMemory()
                val today = StepStore.dayKey(LocalDate.now())
                val stepsNow = p.getInt(today, 0)
                val e = p.edit()
                for (k in p.all.keys) if (k !in LOCAL) e.remove(k)
                for ((k, v) in content.values) {
                    if (k in LOCAL) continue
                    when (v) {
                        is Int -> e.putInt(k, v)
                        is Long -> e.putLong(k, v)
                        is Float -> e.putFloat(k, v)
                        is Boolean -> e.putBoolean(k, v)
                        is String -> e.putString(k, v)
                        is Set<*> -> e.putStringSet(k, v.map { it as String }.toSet())
                    }
                }
                // Steps already walked today are not lost
                e.putInt(today, maxOf(stepsNow, content.values[today] as? Int ?: 0))
                if (!e.commit()) throw java.io.IOException("Could not save")
            }
        }
        if (!keepUndo) forgetUndo(c)
        L.load(c)
    }

    fun undoContent(c: Context) = BackupFile.read(undoFile(c).readBytes(), "")
}

/** The backup card in Settings. The activity passes its results to [onResult]. */
class BackupCard(private val a: Activity) {
    private var ready: ByteArray? = null      // made before the "where to save" screen opens
    private lateinit var info: TextView
    private lateinit var undo: View

    fun view(): View {
        val card = Ui.card(a)
        card.addView(Ui.text(a, L.t(
            "පියවර, කෑම, වතුර, නින්ද, බර, වෛද්‍ය වාර්තා, සැකසුම් ඔක්කොම එක file එකකට යනවා. Phone එක නැති වුණත් ආපහු ගන්න Google Drive එකේ තියාගන්න.",
            "Steps, food, water, sleep, weight, medical reports and settings all go into one file. Keep it in Google Drive so you can get it back even if the phone is lost."),
            13f, Ui.SUB))
        info = Ui.text(a, "", 13f, Ui.FG).apply { setPadding(0, gap(10), 0, gap(10)) }
        card.addView(info)
        card.addView(Ui.gradButton(a, L.t("⬆ සියල්ල Backup කරන්න", "⬆ Back up everything")) { askNewPassword() })
        card.addView(Ui.outlineButton(a, L.t("⬇ Backup එකකින් ආපහු ගන්න", "⬇ Restore from a backup")) { pick() }, below())
        undo = Ui.outlineButton(a, L.t("↩ අන්තිම Restore එක අවලංගු කරන්න", "↩ Undo the last restore")) { askUndo() }
        card.addView(undo, below())
        refresh()
        return card
    }

    private fun gap(v: Int) = Ui.dp(a, v)
    private fun below() = LinearLayout.LayoutParams(-1, -2).apply { topMargin = gap(8) }

    private fun date(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())

    private fun refresh() {
        val last = Backup.last(a)
        val days = if (last > 0) ChronoUnit.DAYS.between(date(last).toLocalDate(), LocalDate.now()) else -1L
        info.text = when {
            last <= 0L -> L.t("⚠️ තාම backup එකක් අරන් නෑ.", "⚠️ No backup made yet.")
            days <= 0L -> L.t("✅ අන්තිම backup එක: අද", "✅ Last backup: today")
            else -> (if (days >= 14) "⚠️ " else "✅ ") +
                L.t("අන්තිම backup එක: ${date(last).toLocalDate()} (දවස් ${days}කට කලින්)",
                    "Last backup: ${date(last).toLocalDate()} ($days days ago)")
        }
        info.setTextColor(if (last <= 0L || days >= 14) Ui.ORANGE else Ui.GREEN)
        undo.visibility = if (Backup.canUndo(a)) View.VISIBLE else View.GONE
    }

    private fun passwordField(hintText: String) = EditText(a).apply {
        hint = hintText
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        setTextColor(Ui.FG)
        setHintTextColor(Ui.SUB)
    }

    private fun box(vararg views: View) = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(gap(20), gap(8), gap(20), 0)
        views.forEach { addView(it) }
    }

    private fun say(si: String, en: String) {
        if (a.isFinishing || a.isDestroyed) return
        AlertDialog.Builder(a).setMessage(L.t(si, en)).setPositiveButton(L.t("හරි", "OK"), null).show()
    }

    /** Slow work away from the screen, then [then] back on it. */
    private fun <T> work(job: () -> T, then: (Result<T>) -> Unit) {
        val wait = AlertDialog.Builder(a).setMessage(L.t("⏳ ටිකක් ඉන්න…", "⏳ One moment…")).setCancelable(false).show()
        Thread {
            val r = runCatching(job)
            a.runOnUiThread {
                if (a.isDestroyed) return@runOnUiThread
                wait.dismiss()
                then(r)
            }
        }.start()
    }

    // ---------- backup ----------

    private fun askNewPassword() {
        val one = passwordField(L.t("Password (අකුරු 4+)", "Password (4+ letters)"))
        val two = passwordField(L.t("Password එක ආයෙත්", "Password again"))
        val d = AlertDialog.Builder(a)
            .setTitle(L.t("🔒 Password එකක් දානවද?", "🔒 Add a password?"))
            .setView(box(Ui.text(a, L.t(
                "File එකේ වෛද්‍ය වාර්තාත් තියෙනවා. Password එකක් දැම්මොත් වෙන කාටවත් අරින්න බෑ.\n\n⚠️ Password එක අමතක වුණොත් කාටවත් ඒ file එක අරින්න බෑ.",
                "The file includes your medical reports. With a password, nobody else can open it.\n\n⚠️ If you forget the password, nobody can open the file."),
                13f, Ui.FG), one, two))
            .setPositiveButton(L.t("ඊළඟට", "Next"), null)
            .setNeutralButton(L.t("Password නැතුව", "No password")) { _, _ -> prepare("") }
            .setNegativeButton(L.t("එපා", "Cancel"), null)
            .create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val p = one.text.toString()
                when {
                    p.length < 4 -> one.error = L.t("අකුරු 4ක්වත් දාන්න", "At least 4 letters")
                    p != two.text.toString() -> two.error = L.t("දෙක සමාන නෑ", "They don't match")
                    else -> { d.dismiss(); prepare(p) }
                }
            }
        }
        d.show()
    }

    private fun prepare(password: String) = work({
        val bytes = Backup.make(a, password)
        // Read it back before trusting it
        BackupFile.read(bytes, password)
        bytes
    }) { r ->
        ready = r.getOrNull()
        if (ready == null) {
            say("Backup එක හදන්න බැරි වුණා.", "Could not make the backup.")
            return@work
        }
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_TITLE, "LifeTrack-${LocalDate.now()}.ltbackup")
        }
        open(i, REQ_SAVE)
    }

    private fun save(uri: Uri) {
        val bytes = ready
        ready = null
        work({
            // The phone closed the app while the file screen was open: nothing to write
            if (bytes == null) throw IllegalStateException()
            a.contentResolver.openOutputStream(uri, "w")!!.use { it.write(bytes) }
        }) { r ->
            if (r.isSuccess) {
                Backup.markDone(a)
                refresh()
                say("✅ Backup එක save වුණා.", "✅ Backup saved.")
            } else {
                try { DocumentsContract.deleteDocument(a.contentResolver, uri) } catch (e: Exception) { }
                say("Save කරන්න බැරි වුණා. ආයෙත් උත්සාහ කරන්න.", "Could not save. Please try again.")
            }
        }
    }

    // ---------- restore ----------

    private fun pick() = open(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "*/*"
    }, REQ_OPEN)

    private fun open(i: Intent, req: Int) {
        try {
            a.startActivityForResult(i, req)
        } catch (e: Exception) {
            say("මේ phone එකේ file තෝරන තිරය අරින්න බෑ.", "This phone cannot open the file screen.")
        }
    }

    fun onResult(req: Int, ok: Boolean, uri: Uri?) {
        if (!ok || uri == null) {
            if (req == REQ_SAVE) ready = null
            return
        }
        if (req == REQ_SAVE) save(uri)
        if (req == REQ_OPEN) work({
            val bytes = a.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            bytes to BackupFile.locked(bytes)
        }) { r ->
            val (bytes, locked) = r.getOrElse { problem(it); return@work }
            if (locked) askPassword(bytes) else read(bytes, "")
        }
    }

    private fun askPassword(bytes: ByteArray) {
        val f = passwordField("Password")
        AlertDialog.Builder(a)
            .setTitle(L.t("🔒 Backup එකේ password එක", "🔒 Backup password"))
            .setView(box(f))
            .setPositiveButton(L.t("අරින්න", "Open")) { _, _ -> read(bytes, f.text.toString()) }
            .setNegativeButton(L.t("එපා", "Cancel"), null).show()
    }

    private fun read(bytes: ByteArray, password: String) = work({ BackupFile.read(bytes, password) }) { r ->
        val c = r.getOrElse {
            problem(it)
            return@work
        }
        val days = c.values.keys.count { DAY.matches(it) }
        AlertDialog.Builder(a)
            .setTitle(L.t("මේ backup එක ගන්නද?", "Use this backup?"))
            .setMessage(L.t(
                "හදපු දවස: ${date(c.time).toLocalDate()}\nපියවර තියෙන දවස්: $days\n\nදැන් app එකේ තියෙන දත්ත වෙනුවට මේවා එනවා. වැරදුණොත් \"අවලංගු කරන්න\" බොත්තමෙන් ආපහු යන්න පුළුවන්.",
                "Made on: ${date(c.time).toLocalDate()}\nDays with steps: $days\n\nThis replaces the data now in the app. If it was a mistake, you can go back with the Undo button."))
            .setPositiveButton(L.t("ඔව්, ගන්න", "Yes, restore")) { _, _ -> run(c, true) }
            .setNegativeButton(L.t("එපා", "No"), null).show()
    }

    private fun askUndo() {
        AlertDialog.Builder(a)
            .setMessage(L.t("Restore එකට කලින් තිබුණු දත්ත ආපහු ගන්නද? Restore එකෙන් පස්සේ දාපු දේවල් නැති වෙනවා.",
                "Go back to the data from before the restore? Anything added since then is lost."))
            .setPositiveButton(L.t("ඔව්", "Yes")) { _, _ ->
                work({ Backup.undoContent(a) }) { r ->
                    r.onSuccess { run(it, false) }.onFailure { problem(it) }
                }
            }
            .setNegativeButton(L.t("නෑ", "No"), null).show()
    }

    private fun run(c: BackupFile.Content, keepUndo: Boolean) = work({ Backup.restore(a, c, keepUndo) }) { r ->
        if (r.isFailure) {
            say("ආපහු ගන්න බැරි වුණා. පරණ දත්ත වෙනස් වෙලා නෑ.", "Could not restore. Your data has not changed.")
            return@work
        }
        Toast.makeText(a, L.t("✅ දත්ත ආපහු ගත්තා", "✅ Data restored"), Toast.LENGTH_LONG).show()
        // Start again so every screen shows the restored data
        a.startActivity(Intent(a, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        a.finish()
    }

    private fun problem(e: Throwable) = when (e) {
        is BackupFile.WrongPassword -> say("Password එක වැරදියි (නැත්නම් file එක කැඩිලා).", "Wrong password (or the file is damaged).")
        is BackupFile.TooNew -> say("මේක අලුත් LifeTrack එකකින් හදපු backup එකක්. මුලින් app එක update කරන්න.",
            "This backup is from a newer LifeTrack. Update the app first.")
        is BackupFile.NotABackup -> say("මේක LifeTrack backup එකක් නෙවෙයි, නැත්නම් file එක කැඩිලා.", "Not a LifeTrack backup, or the file is damaged.")
        else -> say("File එක කියවන්න බැරි වුණා.", "Could not read the file.")
    }

    companion object {
        const val REQ_SAVE = 71
        const val REQ_OPEN = 72
        private val DAY = Regex("""d_\d{4}-\d{2}-\d{2}""")
    }
}
