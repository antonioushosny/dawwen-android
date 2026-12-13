package com.tony.dawwen

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.SpeechService
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * محرك تعرّف على الصوت شغال بالكامل جوّه الموبايل من غير أي نت (مكتبة Vosk مفتوحة المصدر).
 * الموديل بيتنزّل مرة واحدة بس من موقع المكتبة الرسمي ويتفك جوّه مساحة التطبيق.
 */
object OfflineVoice {
    private const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-ar-mgb2-0.4.zip"
    private const val MODEL_DIR_NAME = "vosk-model-ar"
    const val MODEL_SIZE_MB = 318

    @Volatile private var cachedModel: Model? = null

    private fun modelDir(ctx: Context) = File(ctx.filesDir, MODEL_DIR_NAME)
    private fun readyMarker(ctx: Context) = File(modelDir(ctx), ".ready")

    fun isDownloaded(ctx: Context): Boolean = readyMarker(ctx).exists()

    fun delete(ctx: Context) {
        cachedModel = null
        modelDir(ctx).deleteRecursively()
    }

    /** بينزّل الموديل ويفكه على Thread منفصل، وبيبلّغ عن نسبة التقدّم (0-100) على الـ main thread. */
    fun download(ctx: Context, onProgress: (Int) -> Unit, onDone: (ok: Boolean, error: String?) -> Unit) {
        Thread {
            val main = Handler(Looper.getMainLooper())
            try {
                val dir = modelDir(ctx)
                dir.deleteRecursively()
                dir.mkdirs()
                val zipFile = File(ctx.cacheDir, "vosk-model-download.zip")

                val conn = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 15000
                    instanceFollowRedirects = true
                    connect()
                }
                val total = conn.contentLength.coerceAtLeast(1)
                var readBytes = 0L
                var lastPct = -1
                conn.inputStream.use { input ->
                    zipFile.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            readBytes += n
                            val pct = ((readBytes * 100) / total).toInt().coerceIn(0, 99)
                            if (pct != lastPct) {
                                lastPct = pct
                                main.post { onProgress(pct) }
                            }
                        }
                    }
                }

                unzipStrippingTopDir(zipFile, dir)
                zipFile.delete()
                readyMarker(ctx).writeText("ok")
                main.post { onProgress(100); onDone(true, null) }
            } catch (e: Exception) {
                modelDir(ctx).deleteRecursively()
                main.post { onDone(false, e.message) }
            }
        }.start()
    }

    /** ملفات الموديل بتبقى جوّه فولدر واحد داخل الـ zip، فبنشيل الفولدر الزيادة ده وقت الفك. */
    private fun unzipStrippingTopDir(zipFile: File, destDir: File) {
        ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val relative = entry.name.substringAfter('/', missingDelimiterValue = "")
                if (relative.isNotEmpty()) {
                    val outFile = File(destDir, relative)
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        outFile.outputStream().use { out -> zis.copyTo(out) }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    /** بيحمّل الموديل في الذاكرة (أول استخدام بياخد شوية ثواني)، وبيرجّع النتيجة على الـ main thread. */
    fun loadModel(ctx: Context, onReady: (Model?) -> Unit) {
        cachedModel?.let { onReady(it); return }
        Thread {
            val main = Handler(Looper.getMainLooper())
            val model = runCatching { Model(modelDir(ctx).absolutePath) }.getOrNull()
            cachedModel = model
            main.post { onReady(model) }
        }.start()
    }
}

/** جلسة استماع واحدة بالمحرك الأوفلاين — نفس شكل استدعاءات SpeechRecognizer عشان الدمج يبقى سهل. */
class OfflineListening(
    private val model: Model,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onError: (String) -> Unit
) {
    private var speechService: SpeechService? = null
    private var finished = false

    fun start() {
        try {
            val rec = Recognizer(model, SAMPLE_RATE)
            speechService = SpeechService(rec, SAMPLE_RATE).also { it.startListening(listener) }
        } catch (e: Exception) {
            onError(e.message ?: "تعذّر تشغيل المحرك الأوفلاين")
        }
    }

    /** المستخدم دوس تاني على المايك عشان يخلّص. */
    fun stop() {
        speechService?.stop()
    }

    /** إلغاء كامل من غير ما نرجّع نتيجة. */
    fun cancel() {
        speechService?.cancel()
        speechService?.shutdown()
        speechService = null
    }

    private fun extract(hypothesis: String?, key: String): String =
        hypothesis?.let { runCatching { JSONObject(it).optString(key) }.getOrNull() }?.trim().orEmpty()

    private val listener = object : org.vosk.android.RecognitionListener {
        override fun onPartialResult(hypothesis: String?) {
            val t = extract(hypothesis, "partial")
            if (t.isNotEmpty()) onPartial(t)
        }

        override fun onResult(hypothesis: String?) {
            val t = extract(hypothesis, "text")
            if (t.isNotEmpty() && !finished) {
                finished = true
                onFinal(t)
                speechService?.stop()
            }
        }

        override fun onFinalResult(hypothesis: String?) {
            if (!finished) {
                finished = true
                onFinal(extract(hypothesis, "text"))
            }
            speechService?.shutdown()
            speechService = null
        }

        override fun onError(exception: Exception?) {
            onError(exception?.message ?: "حصلت مشكلة في المحرك الأوفلاين")
        }

        override fun onTimeout() {
            speechService?.stop()
        }
    }

    companion object {
        private const val SAMPLE_RATE = 16000.0f
    }
}
