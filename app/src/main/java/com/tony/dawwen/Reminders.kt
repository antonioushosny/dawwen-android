package com.tony.dawwen

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import androidx.core.app.NotificationCompat

/** تنبيهات الملاحظات: بتتجدول بـ AlarmManager وبتظهر كإشعار بصوت واضح (زي المنبه) في وقتها حتى لو التطبيق مقفول. */
object Reminders {
    private const val CHANNEL_ID = "note_reminders_v2"
    private const val EXTRA_NOTE_ID = "note_id"
    private const val EXTRA_NOTE_TEXT = "note_text"

    private fun soundUri(ctx: Context): Uri {
        val saved = Prefs(ctx).reminderSoundUri
        if (saved != null) return Uri.parse(saved)
        return RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    }

    private fun buildChannel(ctx: Context): NotificationChannel =
        NotificationChannel(CHANNEL_ID, "تذكير بالملاحظات", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "تنبيه في الوقت اللي اخترته لملاحظة معينة"
            enableVibration(true)
            setSound(
                soundUri(ctx),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
        }

    fun createChannel(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        nm.createNotificationChannel(buildChannel(ctx))
    }

    /** القناة مش بتتغيّر بعد ما تتعمل، فلو المستخدم غيّر النغمة بنمسحها ونعملها تاني بالصوت الجديد. */
    fun recreateChannel(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.deleteNotificationChannel(CHANNEL_ID)
        nm.createNotificationChannel(buildChannel(ctx))
    }

    private fun pendingIntent(ctx: Context, noteId: Long, text: String): PendingIntent {
        val intent = Intent(ctx, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_NOTE_ID, noteId)
            putExtra(EXTRA_NOTE_TEXT, text)
        }
        return PendingIntent.getBroadcast(
            ctx, noteId.toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun schedule(ctx: Context, noteId: Long, text: String, atMillis: Long) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pendingIntent(ctx, noteId, text))
    }

    fun cancel(ctx: Context, noteId: Long) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pendingIntent(ctx, noteId, ""))
    }

    fun notify(ctx: Context, noteId: Long, text: String) {
        createChannel(ctx)
        val openIntent = PendingIntent.getActivity(
            ctx, noteId.toInt(),
            Intent(ctx, NotesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("تذكير")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(noteId.toInt(), notification)
    }

    class ReminderReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val noteId = intent.getLongExtra(EXTRA_NOTE_ID, -1)
            val text = intent.getStringExtra(EXTRA_NOTE_TEXT) ?: return
            if (noteId < 0) return
            notify(context, noteId, text)
        }
    }

    /** الموبايل بيشيل كل التنبيهات المجدولة لما يتقفل ويتفتح تاني، فبنعيد جدولة اللي لسه في المستقبل. */
    class BootReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
            val now = System.currentTimeMillis()
            Db.get(context).notes()
                .filter { it.reminderAt > now }
                .forEach { schedule(context, it.id, it.text, it.reminderAt) }
        }
    }
}
