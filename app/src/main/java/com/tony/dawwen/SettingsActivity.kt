package com.tony.dawwen

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

class SettingsActivity : BaseActivity() {

    companion object {
        private const val REQ_PICK_RINGTONE = 31
    }

    private lateinit var reminderSoundBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        col.addView(label("الإعدادات", 30f, C.TEXT, true).apply { setPadding(dp(4), 0, dp(4), dp(16)) })

        col.addView(switchCard(
            "اسأل عن القسم بعد كل ملاحظة",
            "يظهرلك أزرار الأقسام الملونة بعد ما تتكلم. لو مقفولة: الملاحظة بتروح لأول «للفرز».",
            prefs.askZone
        ) { prefs.askZone = it })

        col.addView(segmentCard(
            "لغة الكلام",
            "اللغة اللي بيحوّل بيها صوتك لنص",
            listOf("عربي (مصر)", "English"),
            if (prefs.lang == "en-US") 1 else 0
        ) { prefs.lang = if (it == 1) "en-US" else "ar-EG" })

        col.addView(label("تنزيل حزمة الصوت بدون نت ←", 17f, C.GREEN, true).apply {
            background = roundRect(C.CARD, dp(16).toFloat(), dp(2), C.GREEN)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            isClickable = true
            setOnClickListener { openOfflineSpeechSettings() }
        }, lp(MATCH, WRAP).apply { bottomMargin = dp(12) })
        col.addView(label("لو التطبيق قالك إن اللغة مش متاحة وانت من غير نت، دوس هنا ونزّل «العربية (مصر)» أو الإنجليزي من صفحة التعرّف على الكلام بدون إنترنت.", 13f, C.SUB).apply {
            setPadding(dp(4), 0, dp(4), dp(16))
        })

        col.addView(segmentCard(
            "سرعة الاستماع",
            "قد إيه يستنى لحد ما تبدأ تتكلم، وقد إيه يستحمل سكوتك في النص",
            listOf("سريع", "عادي", "براحتك"),
            prefs.speed
        ) { prefs.speed = it })

        col.addView(switchCard(
            "ابدأ تسمع أول ما يفتح",
            "تفتح التطبيق وتتكلم على طول من غير ما تدوس",
            prefs.autoStart
        ) { prefs.autoStart = it })

        col.addView(switchCard(
            "اقفل بعد الحفظ",
            "تدوس، تتكلم، والتطبيق يقفل لوحده",
            prefs.closeAfterSave
        ) { prefs.closeAfterSave = it })

        reminderSoundBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(reminderSoundBox)
        renderReminderSoundCard()

        col.addView(label("مسح كل الملاحظات", 17f, C.DARK_RED, true).apply {
            gravity = Gravity.CENTER
            background = roundRect(C.CARD, dp(16).toFloat(), dp(2), C.DARK_RED)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            isClickable = true
            setOnClickListener {
                confirm("تمسح كل الملاحظات؟", "مش هتقدر ترجّعها تاني. الأقسام هتفضل زي ما هي.", "امسح الكل") {
                    db.notes().filter { it.reminderAt > 0 }.forEach { Reminders.cancel(this@SettingsActivity, it.id) }
                    db.clearNotes()
                    toast("اتمسحت")
                }
            }
        }, lp(MATCH, WRAP).apply { topMargin = dp(20) })

        setContentView(ScrollView(this).apply {
            setBackgroundColor(C.BG)
            addView(col)
        })
    }

    private fun renderReminderSoundCard() {
        reminderSoundBox.removeAllViews()
        val currentUri = prefs.reminderSoundUri?.let { Uri.parse(it) }
            ?: RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
        val currentName = currentUri?.let {
            runCatching { RingtoneManager.getRingtone(this, it)?.getTitle(this) }.getOrNull()
        } ?: "نغمة المنبه الافتراضية"

        reminderSoundBox.addView(card().apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                texts("صوت التنبيه", "النغمة اللي بتتشغّل لما يجيلك تذكير بملاحظة — $currentName"),
                lp(0, WRAP, 1f).apply { marginEnd = dp(12) }
            )
            addView(button("اختار", C.GREEN, C.WHITE) { pickReminderSound() })
        })
    }

    private fun pickReminderSound() {
        val current = prefs.reminderSoundUri?.let { Uri.parse(it) }
            ?: RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "اختار صوت التنبيه")
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current)
        }
        startActivityForResult(intent, REQ_PICK_RINGTONE)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK_RINGTONE || resultCode != Activity.RESULT_OK) return
        val uri = data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        prefs.reminderSoundUri = uri?.toString()
        Reminders.recreateChannel(this)
        renderReminderSoundCard()
        toast("اتحفظت نغمة التنبيه ✓")
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        background = roundRect(C.CARD, dp(18).toFloat())
        setPadding(dp(18), dp(16), dp(18), dp(16))
        layoutParams = lp(MATCH, WRAP).apply { bottomMargin = dp(12) }
    }

    private fun texts(title: String, desc: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(label(title, 17f, C.TEXT, true))
        addView(label(desc, 14f, C.SUB).apply { setPadding(0, dp(4), 0, 0) })
    }

    private fun switchCard(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val sw = Switch(this).apply {
            isChecked = checked
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(C.GREEN, 0xFF4B5563.toInt())
            )
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(withAlpha(C.GREEN, 0x88), 0xFFD1D5DB.toInt())
            )
            setOnCheckedChangeListener { _, v -> onChange(v) }
        }
        return card().apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            setOnClickListener { sw.toggle() }
            addView(texts(title, desc), lp(0, WRAP, 1f).apply { marginEnd = dp(12) })
            addView(sw)
        }
    }

    private fun segmentCard(title: String, desc: String, options: List<String>, selected: Int, onPick: (Int) -> Unit): View {
        val seg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = roundRect(C.SEG, dp(14).toFloat())
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val views = ArrayList<TextView>()
        fun paint(sel: Int) {
            views.forEachIndexed { i, v ->
                val on = i == sel
                v.background = if (on) roundRect(C.GREEN, dp(11).toFloat()) else null
                v.setTextColor(if (on) C.WHITE else C.SUB)
            }
        }
        options.forEachIndexed { i, text ->
            val v = label(text, 16f, C.SUB, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(12), dp(6), dp(12))
                isClickable = true
                setOnClickListener {
                    paint(i)
                    onPick(i)
                }
            }
            views.add(v)
            seg.addView(v, lp(0, WRAP, 1f))
        }
        paint(selected)

        return card().apply {
            orientation = LinearLayout.VERTICAL
            addView(texts(title, desc))
            addView(seg, lp(MATCH, WRAP).apply { topMargin = dp(14) })
        }
    }
}
