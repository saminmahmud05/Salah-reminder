package com.salatreminder.app

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class PreJamatAlarmActivity : AppCompatActivity() {
    private val stopReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLockScreenDisplay()

        val prayerName = intent.getStringExtra("prayerName") ?: "Salah"
        val jamatTime = intent.getStringExtra("jamatTime") ?: ""
        val minsLeft = intent.getIntExtra("minsLeft", 15)
        val preDuration = intent.getIntExtra("preDuration", 5)
        val lang = intent.getStringExtra("lang") ?: "en"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(64, 96, 64, 96)
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#06231B"), Color.parseColor("#0F3F32"), Color.parseColor("#061813"))
            )
        }

        val badgeText = TextView(this).apply {
            text = if (lang == "bn") "জামাতের পূর্বের অ্যালার্ম" else "PRE-JAMAAT ALARM"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FDE68A"))
            gravity = Gravity.CENTER
            setPadding(32, 14, 32, 14)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#26F59E0B"))
                cornerRadius = 999f
                setStroke(2, Color.parseColor("#66FBBF24"))
            }
        }

        val titleText = TextView(this).apply {
            text = if (lang == "bn") "$prayerName • জামাত $jamatTime" else "$prayerName • Jamaat $jamatTime"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 40, 0, 12)
        }

        val minsText = TextView(this).apply {
            text = if (lang == "bn") "জামাতের আর $minsLeft মিনিট বাকি" else "$minsLeft minutes left until Jamaat"
            textSize = 15f
            setTextColor(Color.parseColor("#A7F3D0"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 48)
        }

        val msgCard = TextView(this).apply {
            text = if (lang == "bn") "নামাজের জন্য প্রস্তুতি নিন,\nওজু করে আসুন" else "Prepare for Salah,\nperform Wudu"
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setLineSpacing(10f, 1.15f)
            setPadding(48, 56, 48, 56)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1FFFFFFF"))
                cornerRadius = 40f
                setStroke(2, Color.parseColor("#33FFFFFF"))
            }
        }

        val cadenceText = TextView(this).apply {
            text = if (lang == "bn") "১০ সেকেন্ড অ্যালার্ম • ৫ সেকেন্ড বিরতি ($preDuration মিনিট)" else "10s Alarm • 5s Pause ($preDuration min)"
            textSize = 13f
            setTextColor(Color.parseColor("#CBD5E1"))
            gravity = Gravity.CENTER
            setPadding(0, 36, 0, 64)
        }

        val stopBtn = Button(this).apply {
            text = if (lang == "bn") "আমি যাচ্ছি" else "I'm going"
            textSize = 17f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(72, 36, 72, 36)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E11D48"))
                cornerRadius = 999f
            }
            setOnClickListener {
                stopAlarmAndClose()
            }
        }

        root.addView(badgeText, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(titleText)
        root.addView(minsText)
        root.addView(msgCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(cadenceText)
        root.addView(stopBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        setContentView(root)

        val filter = IntentFilter(PreJamatAlarmService.ACTION_ALARM_STOPPED)
        ContextCompat.registerReceiver(this, stopReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Keep alarm screen active until user taps Stop
            }
        })
    }

    @Suppress("DEPRECATION")
    private fun enableLockScreenDisplay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            km.requestDismissKeyguard(this, null)
        }
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        )
    }

    private fun stopAlarmAndClose() {
        val stopIntent = Intent(this, PreJamatAlarmService::class.java).apply {
            action = PreJamatAlarmService.ACTION_STOP_ALARM
        }
        startService(stopIntent)
        finish()
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(stopReceiver)
        } catch (_: Exception) {}
        super.onDestroy()
    }
}
