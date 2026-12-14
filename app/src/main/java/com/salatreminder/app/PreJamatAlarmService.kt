package com.salatreminder.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat

class PreJamatAlarmService : Service() {
    companion object {
        const val ACTION_START_ALARM = "com.salatreminder.app.ACTION_START_ALARM"
        const val ACTION_STOP_ALARM = "com.salatreminder.app.ACTION_STOP_ALARM"
        const val ACTION_ALARM_STOPPED = "com.salatreminder.app.ACTION_ALARM_STOPPED"
        private const val NOTIF_ID = 7701
        private const val CHANNEL_ID = "salat_fullscreen_alarm_v1"
        private const val RING_ON_MS = 10_000L
        private const val RING_OFF_MS = 5_000L
    }

    private val handler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var toneGenerator: ToneGenerator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var stopRunnable: Runnable? = null
    private var cycleRunnable: Runnable? = null
    private var alarmEndTimeMs: Long = 0L
    private var soundOn: Boolean = true
    private var vibrateOn: Boolean = true
    private var chimeStyle: String = "alarm"

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_ALARM) {
            stopAlarmAndFinish()
            return START_NOT_STICKY
        }

        val prayerName = intent?.getStringExtra("prayerName") ?: "Salah"
        val jamatTime = intent?.getStringExtra("jamatTime") ?: ""
        val preDuration = (intent?.getIntExtra("preDuration", 5) ?: 5).coerceIn(1, 30)
        val minsLeft = intent?.getIntExtra("minsLeft", 15) ?: 15
        val lang = intent?.getStringExtra("lang") ?: "en"
        val alertMode = intent?.getStringExtra("alertMode") ?: "sound"
        chimeStyle = intent?.getStringExtra("chimeStyle") ?: "alarm"

        soundOn = alertMode == "sound" || alertMode == "both"
        vibrateOn = alertMode == "vibrate" || alertMode == "both"

        val durationMs = preDuration * 60_000L
        alarmEndTimeMs = System.currentTimeMillis() + durationMs

        acquireWakeLock(durationMs + 15_000L)
        val notif = buildAlarmNotification(prayerName, jamatTime, minsLeft, lang)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        val activityIntent = Intent(this, PreJamatAlarmActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("prayerName", prayerName)
            putExtra("jamatTime", jamatTime)
            putExtra("minsLeft", minsLeft)
            putExtra("preDuration", preDuration)
            putExtra("lang", lang)
        }
        try {
            startActivity(activityIntent)
        } catch (_: Exception) {
            try {
                toneGenerator = ToneGenerator(AudioManager.STREAM_ALARM, 100).apply {
                    startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 9500)
                }
            } catch (_: Exception) {}
        }

        startRingCycle()
        return START_NOT_STICKY
    }

    private fun buildAlarmNotification(prayerName: String, jamatTime: String, minsLeft: Int, lang: String): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Pre-Jamaat Full-Screen Alarm",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                setSound(null, null)
                enableVibration(false)
                setBypassDnd(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }

        val fullScreenIntent = Intent(this, PreJamatAlarmActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("prayerName", prayerName)
            putExtra("jamatTime", jamatTime)
            putExtra("minsLeft", minsLeft)
            putExtra("lang", lang)
        }
        val fullScreenPending = PendingIntent.getActivity(
            this, 7702, fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, PreJamatAlarmService::class.java).apply {
            action = ACTION_STOP_ALARM
        }
        val stopPending = PendingIntent.getService(
            this, 7703, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (lang == "bn") "$prayerName জামাতের $minsLeft মিনিট বাকি" else "$prayerName Jamaat in $minsLeft min"
        val body = if (lang == "bn") "নামাজের জন্য প্রস্তুতি নিন, ওজু করে আসুন।" else "Prepare for Salah, perform Wudu."
        val stopLbl = if (lang == "bn") "আমি যাচ্ছি" else "I'm going"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPending, true)
            .setContentIntent(fullScreenPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, stopLbl, stopPending)
            .build()
    }

    private fun startRingCycle() {
        clearCycleCallbacks()
        if (System.currentTimeMillis() >= alarmEndTimeMs) {
            stopAlarmAndFinish()
            return
        }

        if (soundOn) startMediaPlayer()
        if (vibrateOn) startVibration()

        cycleRunnable = Runnable {
            pauseRingCycle()
        }
        handler.postDelayed(cycleRunnable!!, RING_ON_MS)
    }

    private fun pauseRingCycle() {
        clearCycleCallbacks()
        stopMediaPlayer()
        stopVibration()

        if (System.currentTimeMillis() >= alarmEndTimeMs) {
            stopAlarmAndFinish()
            return
        }

        cycleRunnable = Runnable {
            startRingCycle()
        }
        handler.postDelayed(cycleRunnable!!, RING_OFF_MS)
    }

    private fun startMediaPlayer() {
        stopMediaPlayer()
        if (chimeStyle == "soft" || chimeStyle == "double" || chimeStyle == "masjid" || chimeStyle == "urgent") {
            try {
                val tone = when (chimeStyle) {
                    "soft" -> ToneGenerator.TONE_CDMA_MED_L
                    "double" -> ToneGenerator.TONE_PROP_BEEP2
                    "masjid" -> ToneGenerator.TONE_CDMA_HIGH_L
                    else -> ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD
                }
                toneGenerator = ToneGenerator(AudioManager.STREAM_ALARM, 100).apply {
                    startTone(tone, 9500)
                }
                return
            } catch (_: Exception) {}
        }
        try {
            val preferredType = if (chimeStyle == "bell") RingtoneManager.TYPE_RINGTONE else RingtoneManager.TYPE_ALARM
            val uri = RingtoneManager.getDefaultUri(preferredType)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@PreJamatAlarmService, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (_: Exception) {}
    }

    private fun stopMediaPlayer() {
        try {
            mediaPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        } catch (_: Exception) {}
        mediaPlayer = null
        try {
            toneGenerator?.stopTone()
            toneGenerator?.release()
        } catch (_: Exception) {}
        toneGenerator = null
    }

    @Suppress("DEPRECATION")
    private fun startVibration() {
        try {
            val pattern = longArrayOf(0, 600, 400)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    v.vibrate(pattern, 0)
                }
            }
        } catch (_: Exception) {}
    }

    @Suppress("DEPRECATION")
    private fun stopVibration() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.cancel()
            } else {
                val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                v.cancel()
            }
        } catch (_: Exception) {}
    }

    @Suppress("DEPRECATION")
    private fun acquireWakeLock(timeoutMs: Long) {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SalatReminder::PreJamatAlarm").apply {
                acquire(timeoutMs)
            }
            val screenWl = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "SalatReminder::ScreenWake"
            )
            screenWl.acquire(5_000L)
        } catch (_: Exception) {}
    }

    private fun clearCycleCallbacks() {
        cycleRunnable?.let { handler.removeCallbacks(it) }
        cycleRunnable = null
        stopRunnable?.let { handler.removeCallbacks(it) }
        stopRunnable = null
    }

    private fun stopAlarmAndFinish() {
        clearCycleCallbacks()
        stopMediaPlayer()
        stopVibration()
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {}
        wakeLock = null

        sendBroadcast(Intent(ACTION_ALARM_STOPPED).setPackage(packageName))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onDestroy() {
        clearCycleCallbacks()
        stopMediaPlayer()
        stopVibration()
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {}
        super.onDestroy()
    }
}
