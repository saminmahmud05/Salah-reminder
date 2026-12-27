package com.salatreminder.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import org.json.JSONObject

class SalahTrackerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            updateWidget(context, appWidgetManager, id)
        }
    }

    companion object {
        fun refreshAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, SalahTrackerWidgetProvider::class.java))
            for (id in ids) {
                updateWidget(context, mgr, id)
            }
        }

        private fun updateWidget(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_salah_tracker)
            val prefs = context.getSharedPreferences("salat_widget_prefs", Context.MODE_PRIVATE)
            val raw = prefs.getString("tracker_json", "{}") ?: "{}"

            val map = listOf(
                "fajr" to R.id.wtDotFajr,
                "dhuhr" to R.id.wtDotDhuhr,
                "asr" to R.id.wtDotAsr,
                "maghrib" to R.id.wtDotMaghrib,
                "isha" to R.id.wtDotIsha
            )
            var count = 0
            try {
                val obj = JSONObject(raw)
                for ((key, viewId) in map) {
                    val v = obj.optString(key, "")
                    val done = v.isNotEmpty()
                    if (done && v != "excused") count++
                    views.setInt(viewId, "setBackgroundResource", if (done) R.drawable.widget_pill_done else R.drawable.widget_pill_empty)
                }
            } catch (_: Exception) {}

            views.setTextViewText(R.id.widgetTrackerCount, "$count / 5")
            val intent = Intent(context, MainActivity::class.java)
            val pi = PendingIntent.getActivity(context, 2002, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widgetTrackerRoot, pi)
            mgr.updateAppWidget(widgetId, views)
        }
    }
}
