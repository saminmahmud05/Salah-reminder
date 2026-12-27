package com.salatreminder.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.location.LocationManager
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.ComponentName
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject

class MainActivity : AppCompatActivity() {
    private var webView: WebView? = null
    private var pendingUpdateResultJson: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableHighRefreshRate()

        requestAppPermissions()
        checkAndPromptGpsSettings()
        initWebView()
        UpdateManager.checkForUpdates(this, true) { resultJson ->
            pendingUpdateResultJson = resultJson
            webView?.evaluateJavascript(
                "window.onAndroidUpdateResult && window.onAndroidUpdateResult(" + JSONObject.quote(resultJson) + ", true);",
                null
            )
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val wv = webView
                if (wv != null && wv.canGoBack()) {
                    wv.goBack()
                } else {
                    finish()
                }
            }
        })
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun initWebView() {
        val wv = WebView(this)
        wv.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        webView = wv
        setContentView(wv)

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            setGeolocationEnabled(true)
            cacheMode = WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = false
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                callback?.invoke(origin, true, false)
            }
        }

        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val cached = pendingUpdateResultJson
                if (cached != null) {
                    view?.evaluateJavascript(
                        "window.onAndroidUpdateResult && window.onAndroidUpdateResult(" + JSONObject.quote(cached) + ", true);",
                        null
                    )
                }
            }
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    } catch (_: Exception) {
                    }
                    return true
                }
                return false
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                if (view != null) {
                    (view.parent as? ViewGroup)?.removeView(view)
                    view.destroy()
                }
                webView = null
                initWebView()
                return true
            }
        }

        wv.addJavascriptInterface(AlarmBridge(), "AndroidAlarmBridge")
        wv.loadUrl("file:///android_asset/index.html")
    }

    override fun onResume() {
        super.onResume()
        AlarmScheduler.rescheduleFromPrefs(this)
        webView?.evaluateJavascript(
            "window.refreshAndroidStabilityBanner && window.refreshAndroidStabilityBanner();",
            null
        )
    }

    override fun onDestroy() {
        webView?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.destroy()
        }
        webView = null
        super.onDestroy()
    }

    private fun enableHighRefreshRate() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    display
                } else {
                    @Suppress("DEPRECATION")
                    windowManager.defaultDisplay
                }
                val bestMode = display?.supportedModes?.maxByOrNull { it.refreshRate }
                if (bestMode != null) {
                    val attrs = window.attributes
                    attrs.preferredDisplayModeId = bestMode.modeId
                    window.attributes = attrs
                }
            }
        } catch (_: Exception) {}
    }

    private fun requestAppPermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), 101)
        }
    }

    private fun checkAndPromptGpsSettings() {
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
            val gpsOn = lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
            val netOn = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            if (!gpsOn && !netOn) {
                AlertDialog.Builder(this)
                    .setTitle("Enable GPS Location")
                    .setMessage("Turn on GPS so Salah Reminder can automatically detect your location and prayer times.")
                    .setPositiveButton("Open Settings") { _, _ ->
                        try {
                            startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                        } catch (_: Exception) {}
                    }
                    .setNegativeButton("Later", null)
                    .show()
            }
        } catch (_: Exception) {}
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101) {
            val hasLoc = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (hasLoc) {
                webView?.evaluateJavascript(
                    "window.onAndroidLocationPermissionGranted && window.onAndroidLocationPermissionGranted();",
                    null
                )
            }
        }
    }


    inner class AlarmBridge {
        @JavascriptInterface
        fun syncSchedule(json: String) {
            AlarmScheduler.saveAndScheduleAll(this@MainActivity, json)
        }

        @JavascriptInterface
        fun syncWidgetData(wheelJson: String, trackerJson: String) {
            val prefs = getSharedPreferences("salat_widget_prefs", Context.MODE_PRIVATE)
            prefs.edit()
                .putString("wheel_json", wheelJson)
                .putString("tracker_json", trackerJson)
                .apply()
            SalahWheelWidgetProvider.refreshAll(this@MainActivity)
            SalahTrackerWidgetProvider.refreshAll(this@MainActivity)
        }

        @JavascriptInterface
        fun pinWidget(widgetType: String): Boolean {
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val mgr = getSystemService(AppWidgetManager::class.java)
                    if (mgr != null && mgr.isRequestPinAppWidgetSupported) {
                        val cls = if (widgetType == "wheel") {
                            SalahWheelWidgetProvider::class.java
                        } else {
                            SalahTrackerWidgetProvider::class.java
                        }
                        mgr.requestPinAppWidget(ComponentName(this@MainActivity, cls), null, null)
                        return true
                    }
                }
                false
            } catch (_: Exception) {
                false
            }
        }


        @JavascriptInterface
        fun testPreJamatAlarm(
            prayerName: String,
            jamatTime: String,
            durationMins: Int,
            minsLeft: Int,
            lang: String,
            alertMode: String
        ) {
            testPreJamatAlarm(prayerName, jamatTime, durationMins, minsLeft, lang, alertMode, "alarm")
        }

        @JavascriptInterface
        fun testPreJamatAlarm(
            prayerName: String,
            jamatTime: String,
            durationMins: Int,
            minsLeft: Int,
            lang: String,
            alertMode: String,
            chimeStyle: String
        ) {
            val svcIntent = Intent(this@MainActivity, PreJamatAlarmService::class.java).apply {
                action = PreJamatAlarmService.ACTION_START_ALARM
                putExtra("prayerName", prayerName)
                putExtra("jamatTime", jamatTime)
                putExtra("preDuration", durationMins)
                putExtra("minsLeft", minsLeft)
                putExtra("lang", lang)
                putExtra("alertMode", alertMode)
                putExtra("chimeStyle", chimeStyle)
            }
            ContextCompat.startForegroundService(this@MainActivity, svcIntent)
        }

        @JavascriptInterface
        fun getPendingUpdateResult(): String? {
            return pendingUpdateResultJson
        }

        @JavascriptInterface
        fun getAppVersion(): String {
            return UpdateManager.getInstalledVersion(this@MainActivity)
        }

        @JavascriptInterface
        fun checkForUpdates() {
            UpdateManager.checkForUpdates(this@MainActivity, false) { resultJson ->
                webView?.evaluateJavascript(
                    "window.onAndroidUpdateResult && window.onAndroidUpdateResult(" + JSONObject.quote(resultJson) + ", false);",
                    null
                )
            }
        }

        @JavascriptInterface
        fun downloadAndInstallUpdate(apkUrl: String, versionName: String) {
            runOnUiThread {
                UpdateManager.downloadAndInstall(this@MainActivity, apkUrl, versionName)
            }
        }

        @JavascriptInterface
        fun getStabilityStatus(): String {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            val batteryIgnored = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                pm.isIgnoringBatteryOptimizations(packageName)
            } else {
                true
            }
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val exactAlarmAllowed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.canScheduleExactAlarms()
            } else {
                true
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val fullScreenAllowed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                nm.canUseFullScreenIntent()
            } else {
                true
            }
            val notificationsEnabled = NotificationManagerCompat.from(this@MainActivity).areNotificationsEnabled()

            return JSONObject().apply {
                put("batteryIgnored", batteryIgnored)
                put("exactAlarmAllowed", exactAlarmAllowed)
                put("fullScreenAllowed", fullScreenAllowed)
                put("notificationsEnabled", notificationsEnabled)
                put("sdkInt", Build.VERSION.SDK_INT)
            }.toString()
        }

        @JavascriptInterface
        fun requestIgnoreBatteryOptimizations() {
            runOnUiThread {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        val intent = Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:$packageName")
                        )
                        startActivity(intent)
                    }
                } catch (_: Exception) {
                    try {
                        startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    } catch (_: Exception) {
                    }
                }
            }
        }

        @JavascriptInterface
        fun requestExactAlarmPermission() {
            runOnUiThread {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    try {
                        val intent = Intent(
                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:$packageName")
                        )
                        startActivity(intent)
                    } catch (_: Exception) {
                        openAppDetailsSettings()
                    }
                }
            }
        }

        @JavascriptInterface
        fun requestFullScreenIntentPermission() {
            runOnUiThread {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    try {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                            Uri.parse("package:$packageName")
                        )
                        startActivity(intent)
                    } catch (_: Exception) {
                        openNotificationSettings()
                    }
                }
            }
        }

        @JavascriptInterface
        fun openNotificationSettings() {
            runOnUiThread {
                try {
                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                    }
                    startActivity(intent)
                } catch (_: Exception) {
                    openAppDetailsSettings()
                }
            }
        }

        private fun openAppDetailsSettings() {
            try {
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } catch (_: Exception) {
            }
        }
    }
}
