package com.tony.dawwen

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** الشاشة الرئيسية: تدوس على المايك، تتكلم، والملاحظة تتحفظ. */
class MainActivity : BaseActivity() {

    private enum class Mode { IDLE, LISTENING, CHOOSE_ZONE, SAVED }

    companion object {
        const val EXTRA_LISTEN = "listen"
        private const val REQ_MIC = 7
    }

    private var mode = Mode.IDLE
    private var recognizer: SpeechRecognizer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var lastPartial = ""
    private var pendingText = ""
    private var heardSpeech = false
    private var startedAt = 0L
    private var savedVolumes: MutableMap<Int, Int>? = null

    private lateinit var micFrame: FrameLayout
    private lateinit var ring: View
    private lateinit var status: TextView
    private lateinit var transcript: TextView
    private lateinit var savedTitle: TextView
    private lateinit var zoneBox: LinearLayout
    private lateinit var actions: LinearLayout
    private lateinit var cancel: TextView
    private lateinit var writeLink: TextView

    /** لو محدش اتكلم خلال وقت الانتظار، نقفل. */
    private val noSpeechTimeout = Runnable {
        if (mode == Mode.LISTENING && !heardSpeech && lastPartial.isEmpty()) {
            recognizer?.cancel()
            setMode(Mode.IDLE, "مسمعتش حاجة — دوس على المايك وجرّب تاني")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        setMode(Mode.IDLE)
        val wantListen = prefs.autoStart || intent.getBooleanExtra(EXTRA_LISTEN, false)
        if (savedInstanceState == null && wantListen) handler.postDelayed({ startListening() }, 250)
        if (savedInstanceState == null) Updater.checkForUpdate(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_LISTEN, false)) handler.postDelayed({ startListening() }, 250)
    }

    override fun onPause() {
        super.onPause()
        if (mode == Mode.LISTENING) {
            recognizer?.cancel()
            handler.removeCallbacks(noSpeechTimeout)
            setMode(Mode.IDLE)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        unmuteBeep()
        super.onDestroy()
    }

    /**
     * خدمة التعرّف على الصوت بتدّي صفّارة بداية ونهاية، وبتختلف الستريم اللي بتطلع منه حسب
     * الموبايل — فبنكتم الميديا والنظام والإشعارات لحظة الاستماع بس (مش المنبّه)، ونرجّعهم
     * لمستواهم الأصلي أول ما نخلص، بدل ما نعتمد على علم الكتم اللي بعض الأجهزة بتتجاهله.
     */
    private val mutedStreams = intArrayOf(
        AudioManager.STREAM_MUSIC,
        AudioManager.STREAM_SYSTEM,
        AudioManager.STREAM_NOTIFICATION
    )

    private fun muteBeep() {
        if (savedVolumes != null) return
        val am = getSystemService(AUDIO_SERVICE) as? AudioManager ?: return
        val saved = HashMap<Int, Int>()
        for (s in mutedStreams) {
            runCatching {
                saved[s] = am.getStreamVolume(s)
                am.setStreamVolume(s, 0, 0)
            }
        }
        savedVolumes = saved
    }

    private fun unmuteBeep() {
        val saved = savedVolumes ?: return
        val am = getSystemService(AUDIO_SERVICE) as? AudioManager ?: return
        for ((s, v) in saved) runCatching { am.setStreamVolume(s, v, 0) }
        savedVolumes = null
    }

    // ---------------- الواجهة ----------------

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C.BG)
            setPadding(dp(20), dp(16), dp(20), dp(28))
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(label(getString(R.string.app_name), 30f, C.TEXT, true), lp(0, WRAP, 1f))
        top.addView(button("الملاحظات ←", C.CARD, C.TEXT) {
            startActivity(Intent(this, NotesActivity::class.java))
        })
        root.addView(top, lp(MATCH, WRAP))

        val center = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }

        micFrame = FrameLayout(this)
        ring = View(this).apply { background = oval(withAlpha(C.RED, 0x26)) }
        micFrame.addView(ring, FrameLayout.LayoutParams(dp(230), dp(230), Gravity.CENTER))
        val mic = FrameLayout(this).apply {
            background = oval(C.RED)
            elevation = dp(6).toFloat()
            isClickable = true
            isSoundEffectsEnabled = false
            setOnClickListener { onMicTap() }
        }
        mic.addView(ImageView(this).apply { setImageResource(R.drawable.ic_mic) },
            FrameLayout.LayoutParams(dp(72), dp(72), Gravity.CENTER))
        micFrame.addView(mic, FrameLayout.LayoutParams(dp(170), dp(170), Gravity.CENTER))
        center.addView(micFrame, lp(dp(270), dp(270)))

        savedTitle = label("اتحفظت ✓", 40f, C.GREEN, true).apply { gravity = Gravity.CENTER }
        center.addView(savedTitle, lp(MATCH, WRAP))

        status = label("", 17f, C.SUB).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, dp(6))
        }
        center.addView(status, lp(MATCH, WRAP))

        transcript = label("", 24f, C.TEXT).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(10), dp(8), dp(14))
        }
        center.addView(transcript, lp(MATCH, WRAP))

        writeLink = label("✎  اكتب الملاحظة بدل ما تتكلم", 16f, C.SUB, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(10), dp(16), dp(10))
            isClickable = true
            isSoundEffectsEnabled = false
            setOnClickListener { writeNote() }
        }
        center.addView(writeLink, lp(MATCH, WRAP))

        zoneBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        center.addView(zoneBox, lp(MATCH, WRAP))

        actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(button("واحدة كمان", C.GREEN, C.WHITE) { startListening() },
            lp(0, WRAP, 1f).apply { marginEnd = dp(12) })
        actions.addView(button("خلاص", C.SOFT, C.TEXT) { finish() }, lp(0, WRAP, 1f))
        center.addView(actions, lp(MATCH, WRAP).apply { topMargin = dp(12) })

        cancel = label("إلغاء", 17f, C.SUB, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(14), dp(24), dp(14))
            isClickable = true
            isSoundEffectsEnabled = false
            setOnClickListener { cancelAll() }
        }
        center.addView(cancel, lp(WRAP, WRAP))

        root.addView(center, lp(MATCH, 0, 1f))
        return root
    }

    private fun setMode(m: Mode, message: String? = null) {
        mode = m
        if (m != Mode.LISTENING) unmuteBeep()
        micFrame.visibility = if (m == Mode.IDLE || m == Mode.LISTENING) View.VISIBLE else View.GONE
        ring.visibility = if (m == Mode.LISTENING) View.VISIBLE else View.INVISIBLE
        ring.scaleX = 1f
        ring.scaleY = 1f
        savedTitle.visibility = if (m == Mode.SAVED) View.VISIBLE else View.GONE
        zoneBox.visibility = if (m == Mode.CHOOSE_ZONE) View.VISIBLE else View.GONE
        actions.visibility = if (m == Mode.SAVED) View.VISIBLE else View.GONE
        cancel.visibility = if (m == Mode.LISTENING || m == Mode.CHOOSE_ZONE) View.VISIBLE else View.GONE
        writeLink.visibility = if (m == Mode.IDLE) View.VISIBLE else View.GONE
        status.visibility = if (m == Mode.SAVED) View.GONE else View.VISIBLE
        status.setTextColor(C.SUB)
        status.setOnClickListener(null)
        status.isClickable = false
        transcript.setTextColor(if (m == Mode.SAVED) C.SUB else C.TEXT)
        when (m) {
            Mode.IDLE -> {
                status.text = message ?: "دوس على المايك واتكلم"
                transcript.text = ""
            }
            Mode.LISTENING -> {
                status.text = "بسمعك…"
                transcript.text = ""
            }
            Mode.CHOOSE_ZONE -> {
                status.text = "تحطها في أنهي قسم؟"
                transcript.text = pendingText
            }
            Mode.SAVED -> transcript.text = pendingText
        }
    }

    // ---------------- التسجيل ----------------

    private fun waitMs(): Long = when (prefs.speed) { 0 -> 4000L; 2 -> 10000L; else -> 6000L }
    private fun pauseMs(): Long = when (prefs.speed) { 0 -> 1000L; 2 -> 3500L; else -> 2000L }

    private fun onMicTap() {
        if (mode == Mode.LISTENING) recognizer?.stopListening() else startListening()
    }

    private fun startListening(fresh: Boolean = true) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            setMode(Mode.IDLE, "الموبايل مفيهوش خدمة تحويل الكلام لنص — فعّل تطبيق Google")
            return
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { it.setRecognitionListener(listener) }

        if (fresh) {
            lastPartial = ""
            pendingText = ""
            heardSpeech = false
            startedAt = System.currentTimeMillis()
            setMode(Mode.LISTENING)
            handler.removeCallbacks(noSpeechTimeout)
            handler.postDelayed(noSpeechTimeout, waitMs())
        }

        val lang = prefs.lang
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, pauseMs())
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, pauseMs())
        }
        muteBeep()
        recognizer?.startListening(intent)
    }

    private fun cancelAll() {
        handler.removeCallbacks(noSpeechTimeout)
        recognizer?.cancel()
        pendingText = ""
        setMode(Mode.IDLE)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (mode == Mode.LISTENING && lastPartial.isEmpty()) status.text = "بسمعك…"
        }

        override fun onBeginningOfSpeech() {
            heardSpeech = true
            if (mode == Mode.LISTENING) status.text = "دوس لما تخلص — أو اسكت بس"
        }

        override fun onRmsChanged(rmsdB: Float) {
            val s = 1f + (rmsdB.coerceIn(0f, 10f) / 10f) * 0.22f
            ring.scaleX = s
            ring.scaleY = s
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            if (mode == Mode.LISTENING) status.text = "ثانية واحدة…"
        }

        override fun onError(error: Int) = handleError(error)

        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.trim().orEmpty()
            finishWith(text.ifEmpty { lastPartial })
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.trim().orEmpty()
            if (t.isNotEmpty() && mode == Mode.LISTENING) {
                lastPartial = t
                transcript.text = t
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun handleError(error: Int) {
        if (mode != Mode.LISTENING) return
        val silent = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
        val elapsed = System.currentTimeMillis() - startedAt

        // في وضع «براحتك»: خدمة جوجل بتقفل بدري لو محدش اتكلم، فنعيد التشغيل لحد ما وقت الانتظار يخلص.
        if (silent && !heardSpeech && lastPartial.isEmpty() && elapsed < waitMs() - 500) {
            handler.postDelayed({ if (mode == Mode.LISTENING) startListening(fresh = false) }, 150)
            return
        }
        if (lastPartial.isNotEmpty()) {
            finishWith(lastPartial)
            return
        }
        handler.removeCallbacks(noSpeechTimeout)
        val msg = when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                "مسمعتش حاجة — دوس على المايك وجرّب تاني"
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                "محتاج نت، أو دوس هنا تنزّل الصوت أوفلاين"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                "لازم تسمح للتطبيق يستخدم المايك"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                "خدمة الصوت مشغولة — جرّب تاني"
            12, 13 -> "اللغة دي لسه مش منزّلة — دوس هنا تنزّلها"
            else -> "حصلت مشكلة (كود $error) — جرّب تاني"
        }
        setMode(Mode.IDLE, msg)
        val offerDownload = error == 12 || error == 13 ||
            error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT
        if (offerDownload) {
            status.setTextColor(C.GREEN)
            status.isClickable = true
            status.setOnClickListener { openOfflineSpeechSettings() }
        }
    }

    private fun finishWith(text: String) {
        handler.removeCallbacks(noSpeechTimeout)
        if (mode != Mode.LISTENING) return
        val clean = text.trim()
        if (clean.isEmpty()) {
            setMode(Mode.IDLE, "مسمعتش حاجة — جرّب تاني")
            return
        }
        submitNote(clean)
    }

    private fun submitNote(text: String) {
        pendingText = text
        if (prefs.askZone) showZoneChoice() else save(db.inbox().id)
    }

    private fun writeNote() {
        promptText("اكتب ملاحظة", "", "التالي", multiline = true) { submitNote(it) }
    }

    private fun showZoneChoice() {
        zoneBox.removeAllViews()
        for (z in db.zones()) {
            zoneBox.addView(
                button(z.name, withAlpha(z.color, 0x2A), z.color) { save(z.id) },
                lp(MATCH, WRAP).apply { bottomMargin = dp(8) }
            )
        }
        setMode(Mode.CHOOSE_ZONE)
    }

    private fun save(zoneId: Long) {
        db.addNote(pendingText, zoneId)
        setMode(Mode.SAVED)
        if (prefs.closeAfterSave) {
            handler.postDelayed({ if (mode == Mode.SAVED) finish() }, 1200)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_MIC) return
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startListening()
        } else {
            setMode(Mode.IDLE, "لازم تسمح بالمايك عشان التطبيق يسمعك")
        }
    }
}
