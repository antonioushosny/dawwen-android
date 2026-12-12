package com.tony.dawwen

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** بيتشيك على آخر نسخة على GitHub Releases، وينزّلها ويثبّتها من غير ما نحتاج Google Play. */
object Updater {

    fun checkForUpdate(activity: Activity) {
        Thread {
            try {
                val json = JSONObject(httpGet("https://api.github.com/repos/${BuildConfig.REPO}/releases/latest"))
                val remoteCode = json.optString("tag_name").removePrefix("v").toIntOrNull() ?: return@Thread
                if (remoteCode <= BuildConfig.VERSION_CODE) return@Thread

                val assets = json.optJSONArray("assets") ?: return@Thread
                var apkUrl: String? = null
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk")) {
                        apkUrl = a.optString("browser_download_url")
                        break
                    }
                }
                val url = apkUrl ?: return@Thread
                val label = json.optString("name").ifEmpty { json.optString("tag_name") }

                Handler(Looper.getMainLooper()).post {
                    if (!activity.isFinishing) offerUpdate(activity, label, url)
                }
            } catch (e: Exception) {
                // مفيش نت أو GitHub مش راضي يرد؛ نتجاهل بهدوء ونجرّب المرة الجاية
            }
        }.start()
    }

    private fun offerUpdate(activity: Activity, label: String, apkUrl: String) {
        AlertDialog.Builder(activity)
            .setTitle("فيه تحديث جديد")
            .setMessage("$label جاهزة. تحب تحدّث التطبيق دلوقتي؟")
            .setPositiveButton("حدّث دلوقتي") { _, _ -> downloadAndInstall(activity, apkUrl) }
            .setNegativeButton("بعدين", null)
            .show()
    }

    private fun downloadAndInstall(activity: Activity, apkUrl: String) {
        val progress = AlertDialog.Builder(activity)
            .setTitle("بيتحمّل…")
            .setMessage("استنى شوية، وهيطلب منك تثبّت النسخة الجديدة")
            .setCancelable(false)
            .show()
        Thread {
            try {
                val dir = File(activity.cacheDir, "updates").apply { mkdirs() }
                val file = File(dir, "dawwen-update.apk")
                val conn = URL(apkUrl).openConnection() as HttpURLConnection
                conn.instanceFollowRedirects = true
                conn.connectTimeout = 15000
                conn.readTimeout = 15000
                conn.connect()
                conn.inputStream.use { input -> file.outputStream().use { output -> input.copyTo(output) } }

                Handler(Looper.getMainLooper()).post {
                    progress.dismiss()
                    installApk(activity, file)
                }
            } catch (e: Exception) {
                Handler(Looper.getMainLooper()).post {
                    progress.dismiss()
                    activity.toast("فشل التحميل — جرّب تاني لما يكون عندك نت أحسن")
                }
            }
        }.start()
    }

    private fun installApk(activity: Activity, file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.packageManager.canRequestPackageInstalls()) {
            activity.toast("سمح لـ «دوّن» تثبّت تطبيقات، وبعدين دوس تحديث تاني")
            activity.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}"))
            )
            return
        }
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
        activity.startActivity(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }

    private fun httpGet(urlStr: String): String {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        return conn.inputStream.bufferedReader().use { it.readText() }
    }
}
