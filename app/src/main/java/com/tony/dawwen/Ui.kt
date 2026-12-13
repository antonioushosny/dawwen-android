package com.tony.dawwen

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

object C {
    val BG = 0xFFF3F4F6.toInt()
    val CARD = Color.WHITE
    val WHITE = Color.WHITE
    val TEXT = 0xFF111827.toInt()
    val SUB = 0xFF6B7280.toInt()
    val GREEN = 0xFF15803D.toInt()
    val RED = 0xFFDC3545.toInt()
    val DARK_RED = 0xFFB91C1C.toInt()
    val SOFT = 0xFFE5E7EB.toInt()
    val SEG = 0xFFF1F2F4.toInt()
}

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/** كل الشاشات بتورث من هنا: واجهة عربي ومن اليمين للشمال حتى لو لغة الموبايل إنجليزي. */
open class BaseActivity : Activity() {
    protected val db: Db by lazy { Db.get(this) }
    protected val prefs: Prefs by lazy { Prefs(this) }

    override fun attachBaseContext(newBase: Context) {
        val locale = Locale.forLanguageTag("ar")
        val cfg = Configuration(newBase.resources.configuration)
        cfg.setLocale(locale)
        cfg.setLayoutDirection(locale)
        super.attachBaseContext(newBase.createConfigurationContext(cfg))
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        Reminders.createChannel(this)
    }
}

fun Context.dp(v: Number): Int = (v.toFloat() * resources.displayMetrics.density + 0.5f).toInt()

fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)

fun roundRect(fill: Int, radiusPx: Float, strokePx: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    cornerRadius = radiusPx
    setColor(fill)
    if (strokePx > 0) setStroke(strokePx, strokeColor)
}

fun oval(fill: Int, strokePx: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    setColor(fill)
    if (strokePx > 0) setStroke(strokePx, strokeColor)
}

fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)

fun Context.label(text: CharSequence, sizeSp: Float = 16f, color: Int = C.TEXT, bold: Boolean = false) =
    TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

fun Context.button(text: String, bg: Int, fg: Int, radiusDp: Int = 14, onClick: () -> Unit) =
    label(text, 16f, fg, true).apply {
        gravity = Gravity.CENTER
        background = roundRect(bg, dp(radiusDp).toFloat())
        setPadding(dp(16), dp(12), dp(16), dp(12))
        isClickable = true
        isFocusable = true
        isSoundEffectsEnabled = false
        setOnClickListener { onClick() }
    }

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

/**
 * مكان تنزيل لغة التعرّف على الصوت بدون نت بيختلف من موبايل لموبايل وإصدار لإصدار،
 * فمفيش زرار واحد بيوصّلك له في كل الأجهزة. أقرب حاجة ثابتة هي البحث جوه الإعدادات نفسها.
 */
fun Context.openOfflineSpeechSettings() {
    val steps = "الإعدادات دي بتتغيّر مكانها حسب نوع الموبايل، فأسهل طريقة:\n\n" +
        "1. دلوقتي هيفتحلك تطبيق الإعدادات (Settings)\n" +
        "2. دوس على أيقونة البحث 🔍 فوق\n" +
        "3. اكتب: speech  (أو: كلام، أو: voice input)\n" +
        "4. دوس على النتيجة اللي اسمها حاجة زي «On-device speech recognition» أو «التعرّف على الكلام بدون إنترنت»\n" +
        "5. هتلاقي جنب كل لغة زرار تنزيل — نزّل «العربية (مصر)» ولو حابب «English (US)» كمان\n\n" +
        "لو البحث مطلّعش نتيجة، معناها موبايلك بيحمّل لغة الصوت من جوه تطبيق Google نفسه: افتح تطبيق Google ← صورتك الشخصية ← الإعدادات ← الصوت."
    confirm("تنزيل حزمة الصوت أوفلاين", steps, "افتح الإعدادات") {
        try {
            startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            toast("افتح تطبيق الإعدادات يدويًا وابحث عن speech")
        }
    }
}

fun Context.promptText(
    title: String,
    initial: String,
    okLabel: String = "حفظ",
    multiline: Boolean = false,
    onOk: (String) -> Unit
) {
    val input = EditText(this).apply {
        setText(initial)
        setSelection(text.length)
        if (multiline) {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
        }
    }
    val box = FrameLayout(this).apply {
        setPadding(dp(20), dp(8), dp(20), 0)
        addView(input)
    }
    AlertDialog.Builder(this)
        .setTitle(title)
        .setView(box)
        .setPositiveButton(okLabel) { _, _ ->
            val v = input.text.toString().trim()
            if (v.isNotEmpty()) onOk(v)
        }
        .setNegativeButton("إلغاء", null)
        .show()
}

fun Context.confirm(title: String, message: String?, okLabel: String, onOk: () -> Unit) {
    AlertDialog.Builder(this)
        .setTitle(title)
        .setMessage(message)
        .setPositiveButton(okLabel) { _, _ -> onOk() }
        .setNegativeButton("إلغاء", null)
        .show()
}

fun ago(time: Long): String {
    val min = (System.currentTimeMillis() - time) / 60000
    return when {
        min < 1 -> "دلوقتي"
        min < 60 -> "من $min دقيقة"
        min < 60 * 24 -> "من ${min / 60} ساعة"
        else -> "من ${min / 1440} يوم"
    }
}
