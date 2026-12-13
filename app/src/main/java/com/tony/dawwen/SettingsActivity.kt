package com.tony.dawwen

import android.app.AlertDialog
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

class SettingsActivity : BaseActivity() {

    private lateinit var offlineBox: LinearLayout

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

        col.addView(label("الصوت بدون إنترنت", 20f, C.TEXT, true).apply {
            setPadding(dp(4), dp(4), dp(4), dp(8))
        })

        offlineBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(offlineBox)
        renderOfflineCard()

        col.addView(label("تنزيل حزمة Google بدون نت ←", 17f, C.GREEN, true).apply {
            background = roundRect(C.CARD, dp(16).toFloat(), dp(2), C.GREEN)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            isClickable = true
            setOnClickListener { openOfflineSpeechSettings() }
        }, lp(MATCH, WRAP).apply { bottomMargin = dp(12) })
        col.addView(label("دي طريقة تانية: تخلّي محرك Google الأساسي يشتغل من غير نت، من غير ما تحتاج محرك Vosk فوق.", 13f, C.SUB).apply {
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

        col.addView(label("مسح كل الملاحظات", 17f, C.DARK_RED, true).apply {
            gravity = Gravity.CENTER
            background = roundRect(C.CARD, dp(16).toFloat(), dp(2), C.DARK_RED)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            isClickable = true
            setOnClickListener {
                confirm("تمسح كل الملاحظات؟", "مش هتقدر ترجّعها تاني. الأقسام هتفضل زي ما هي.", "امسح الكل") {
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

    private fun renderOfflineCard() {
        offlineBox.removeAllViews()
        offlineBox.addView(switchCard(
            "استخدم المحرك الأوفلاين (Vosk)",
            "تحويل الصوت لنص جوّه الموبايل نفسه من غير أي نت خالص. الدقة في العامية المصرية أقل من جوجل، بس بيشتغل برّه النت تمامًا.",
            prefs.useOfflineEngine
        ) { prefs.useOfflineEngine = it })

        if (OfflineVoice.isDownloaded(this)) {
            offlineBox.addView(card().apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(
                    texts("الموديل الأوفلاين", "جاهز ✓ (حوالي ${OfflineVoice.MODEL_SIZE_MB} م.ب على مساحة التطبيق)"),
                    lp(0, WRAP, 1f).apply { marginEnd = dp(12) }
                )
                addView(button("امسح", C.SOFT, C.DARK_RED) {
                    confirm("تمسح الموديل الأوفلاين؟", "هتحتاج تنزّله تاني لو عايز تستخدم المحرك ده.", "امسح") {
                        OfflineVoice.delete(this@SettingsActivity)
                        renderOfflineCard()
                    }
                })
            })
        } else {
            offlineBox.addView(card().apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(
                    texts("الموديل الأوفلاين", "لسه مش منزّل — حوالي ${OfflineVoice.MODEL_SIZE_MB} م.ب، يتنزّل مرة واحدة بس (يفضّل على واي فاي)"),
                    lp(0, WRAP, 1f).apply { marginEnd = dp(12) }
                )
                addView(button("نزّل", C.GREEN, C.WHITE) { downloadOfflineModel() })
            })
        }
    }

    private fun downloadOfflineModel() {
        val dialog = AlertDialog.Builder(this)
            .setTitle("بينزّل الموديل…")
            .setMessage("0%")
            .setCancelable(false)
            .show()
        OfflineVoice.download(
            this,
            onProgress = { pct -> dialog.setMessage("$pct%") },
            onDone = { ok, error ->
                dialog.dismiss()
                toast(if (ok) "الموديل جاهز ✓" else "فشل التنزيل: ${error ?: "جرّب تاني"}")
                renderOfflineCard()
            }
        )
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
