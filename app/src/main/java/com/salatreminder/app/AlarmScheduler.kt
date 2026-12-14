package com.salatreminder.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONObject
import java.util.Calendar

object AlarmScheduler {
    private const val PREFS_NAME = "salat_alarm_prefs"
    private const val KEY_SCHEDULE_JSON = "schedule_json"

    fun saveAndScheduleAll(context: Context, json: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SCHEDULE_JSON, json)
            .apply()
        rescheduleFromPrefs(context)
    }

    fun rescheduleFromPrefs(context: Context) {
        val json = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SCHEDULE_JSON, null) ?: return

        try {
            val root = JSONObject(json)
            val prayers = root.getJSONArray("prayers")
            val lang = root.optString("lang", "en")
            val alertMode = root.optString("alertMode", if (root.optBoolean("soundEnabled", true)) "sound" else "vibrate")
            val chimeStyle = root.optString("chimeStyle", "alarm")
            val preEnabled = root.optBoolean("preJamatEnabled", true)
            val preStart = root.optInt("preJamatStartMins", 15).coerceIn(1, 60)
            val preDuration = root.optInt("preJamatDurationMins", 5).coerceIn(1, 30)
            val postEnabled = root.optBoolean("postJamatEnabled", true)
            val postDelay = root.optInt("postJamatDelayMins", 45).coerceIn(5, 180)
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

            for (i in 0 until prayers.length()) {
                val p = prayers.getJSONObject(i)
                val id = p.getString("id")
                val nameEn = p.getString("name")
                val nameBn = p.optString("bn", nameEn)
                val displayName = if (lang == "bn") nameBn else nameEn
                val jamatTime = p.getString("jamatTime")
                val parts = jamatTime.split(":")
                if (parts.size != 2) continue
                val jamatHour = parts[0].toIntOrNull() ?: continue
                val jamatMin = parts[1].toIntOrNull() ?: continue

                cancelAlarm(context, alarmManager, (i * 20) + 1, "com.salatreminder.app.ALARM_${id}_pre")
                cancelAlarm(context, alarmManager, (i * 20) + 19, "com.salatreminder.app.ALARM_${id}_post")
                for (slot in 2..18) {
                    cancelAlarm(context, alarmManager, (i * 20) + slot, null)
                }

                val waqtPreEnabled = preEnabled && p.optBoolean("preEnabled", true)
                val waqtPreStart = p.optInt("preStartMins", preStart).coerceIn(1, 60)
                if (waqtPreEnabled) {
                    val preReqCode = (i * 20) + 1
                    scheduleDaily(
                        context, alarmManager, preReqCode,
                        jamatHour, jamatMin, -waqtPreStart,
                        id, displayName, jamatTime, "pre",
                        preDuration, waqtPreStart, postDelay, lang, alertMode, chimeStyle
                    )
                }

                if (postEnabled) {
                    val postReqCode = (i * 20) + 19
                    scheduleDaily(
                        context, alarmManager, postReqCode,
                        jamatHour, jamatMin, postDelay,
                        id, displayName, jamatTime, "post",
                        preDuration, preStart, postDelay, lang, alertMode, chimeStyle
                    )
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun cancelAlarm(context: Context, alarmManager: AlarmManager, requestCode: Int, action: String?) {
        val intent = Intent(context, SalatAlarmReceiver::class.java).apply {
            if (action != null) this.action = action
        }
        val pi = PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    private fun scheduleDaily(
        context: Context,
        alarmManager: AlarmManager,
        requestCode: Int,
        hour: Int,
        minute: Int,
        offsetMinutes: Int,
        prayerId: String,
        prayerName: String,
        jamatTime: String,
        type: String,
        preDuration: Int,
        minsLeft: Int,
        postDelay: Int,
        lang: String,
        alertMode: String,
        chimeStyle: String = "alarm"
    ) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MINUTE, offsetMinutes)
            if (timeInMillis <= System.currentTimeMillis() + 5_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        val intent = Intent(context, SalatAlarmReceiver::class.java).apply {
            action = "com.salatreminder.app.ALARM_${prayerId}_${type}"
            putExtra("prayerId", prayerId)
            putExtra("prayerName", prayerName)
            putExtra("jamatTime", jamatTime)
            putExtra("type", type)
            putExtra("preDuration", preDuration)
            putExtra("minsLeft", minsLeft)
            putExtra("postDelay", postDelay)
            putExtra("lang", lang)
            putExtra("alertMode", alertMode)
            putExtra("chimeStyle", chimeStyle)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

        try {
            if (type == "pre") {
                if (canExact) {
                    val showIntent = PendingIntent.getActivity(
                        context,
                        requestCode + 500,
                        Intent(context, MainActivity::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    alarmManager.setAlarmClock(
                        AlarmManager.AlarmClockInfo(cal.timeInMillis, showIntent),
                        pendingIntent
                    )
                } else {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pendingIntent)
                }
            } else if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pendingIntent)
            }
        } catch (_: SecurityException) {
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pendingIntent)
            } catch (_: SecurityException) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pendingIntent)
            }
        }
    }
}
