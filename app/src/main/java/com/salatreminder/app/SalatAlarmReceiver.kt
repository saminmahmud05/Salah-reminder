package com.salatreminder.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class SalatAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prayerName = intent.getStringExtra("prayerName") ?: "Salah"
        val jamatTime = intent.getStringExtra("jamatTime") ?: ""
        val type = intent.getStringExtra("type") ?: "pre"
        val preDuration = intent.getIntExtra("preDuration", 5)
        val minsLeft = intent.getIntExtra("minsLeft", 15)
        val postDelay = intent.getIntExtra("postDelay", 45)
        val lang = intent.getStringExtra("lang") ?: "en"
        val alertMode = intent.getStringExtra("alertMode") ?: "sound"
        val chimeStyle = intent.getStringExtra("chimeStyle") ?: "alarm"

        if (type == "pre") {
            try {
                val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SalatReminder:ReceiverWake")
                wl.acquire(15_000L)
            } catch (_: Exception) {}
            val svcIntent = Intent(context, PreJamatAlarmService::class.java).apply {
                action = PreJamatAlarmService.ACTION_START_ALARM
                putExtra("prayerName", prayerName)
                putExtra("jamatTime", jamatTime)
                putExtra("preDuration", preDuration)
                putExtra("minsLeft", minsLeft)
                putExtra("lang", lang)
                putExtra("alertMode", alertMode)
                putExtra("chimeStyle", chimeStyle)
            }
            ContextCompat.startForegroundService(context, svcIntent)
        } else {
            val title = if (lang == "bn") "আপনি কি $prayerName সালাহ আদায় করেছেন?" else "Did you pray $prayerName?"
            val body = if (lang == "bn") "জামাতের $postDelay মিনিট পার হয়েছে। ট্যাপ করে আজকের হিসাব পূরণ করুন।" else "$postDelay minutes passed since Jamaat ($jamatTime). Tap to log your Salah."
            showPostNotification(context, title, body, alertMode, (prayerName + type).hashCode())
        }

        AlarmScheduler.rescheduleFromPrefs(context)
    }

    private fun showPostNotification(context: Context, title: String, body: String, alertMode: String, notifId: Int) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "salat_post_checkin_notif"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Post-Jamaat Check-in", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), null)
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val tapPending = PendingIntent.getActivity(
            context, notifId, tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(tapPending)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        builder.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
        builder.setVibrate(longArrayOf(0, 200, 100, 200))

        manager.notify(notifId, builder.build())
    }
}
