package com.tony.dawwen

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** يسأل تحط الملاحظة في أنهي قسم بعد ما تتكلم */
    var askZone: Boolean
        get() = sp.getBoolean("askZone", false)
        set(v) = sp.edit().putBoolean("askZone", v).apply()

    /** يقفل التطبيق لوحده بعد الحفظ */
    var closeAfterSave: Boolean
        get() = sp.getBoolean("closeAfterSave", false)
        set(v) = sp.edit().putBoolean("closeAfterSave", v).apply()

    /** يبدأ يسمع أول ما التطبيق يفتح */
    var autoStart: Boolean
        get() = sp.getBoolean("autoStart", true)
        set(v) = sp.edit().putBoolean("autoStart", v).apply()

    /** 0 سريع، 1 عادي، 2 براحتك */
    var speed: Int
        get() = sp.getInt("speed", 1)
        set(v) = sp.edit().putInt("speed", v).apply()

    /** لغة التعرّف على الكلام: ar-EG أو en-US */
    var lang: String
        get() = sp.getString("lang", "ar-EG") ?: "ar-EG"
        set(v) = sp.edit().putString("lang", v).apply()

    /** يستخدم محرك التعرّف على الصوت المدمج (Vosk) بدل خدمة Google، عشان يشتغل من غير نت خالص */
    var useOfflineEngine: Boolean
        get() = sp.getBoolean("useOfflineEngine", false)
        set(v) = sp.edit().putBoolean("useOfflineEngine", v).apply()
}
