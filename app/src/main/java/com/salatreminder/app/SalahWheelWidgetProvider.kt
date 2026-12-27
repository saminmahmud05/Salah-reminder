package com.salatreminder.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.widget.RemoteViews
import org.json.JSONObject
import java.util.Calendar

class SalahWheelWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            updateWidget(context, appWidgetManager, id)
        }
    }

    companion object {
        fun refreshAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, SalahWheelWidgetProvider::class.java))
            for (id in ids) {
                updateWidget(context, mgr, id)
            }
        }

        private fun parseMins(hhmm: String): Int {
            val parts = hhmm.split(":")
            if (parts.size != 2) return 0
            return (parts[0].toIntOrNull() ?: 0) * 60 + (parts[1].toIntOrNull() ?: 0)
        }

        private fun format12(hhmm: String): String {
            val parts = hhmm.split(":")
            if (parts.size != 2) return hhmm
            val h = parts[0].toIntOrNull() ?: return hhmm
            val m = parts[1].toIntOrNull() ?: return hhmm
            val ap = if (h >= 12) "PM" else "AM"
            val h12 = if (h % 12 == 0) 12 else h % 12
            return String.format("%d:%02d %s", h12, m, ap)
        }

        private fun updateWidget(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_salah_wheel)
            val prefs = context.getSharedPreferences("salat_widget_prefs", Context.MODE_PRIVATE)
            val raw = prefs.getString("wheel_json", null)

            var waqtLabel = "Salah"
            var timeLeftLabel = "--:--"
            var nextJamatLabel = "Tap to open"
            var progress = 0.5f

            if (raw != null) {
                try {
                    val obj = JSONObject(raw)
                    val arr = obj.optJSONArray("prayers")
                    if (arr != null && arr.length() >= 5) {
                        val cal = Calendar.getInstance()
                        val nowM = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                        val starts = IntArray(5)
                        val names = Array(5) { "" }
                        val jamats = Array(5) { "" }
                        for (i in 0 until 5) {
                            val p = arr.getJSONObject(i)
                            names[i] = p.optString("name", "Waqt")
                            starts[i] = parseMins(p.optString("salatTime", "05:00"))
                            jamats[i] = p.optString("jamatTime", "05:30")
                        }
                        var curIdx = 4
                        if (nowM >= starts[0] && nowM < starts[1]) curIdx = 0
                        else if (nowM >= starts[1] && nowM < starts[2]) curIdx = 1
                        else if (nowM >= starts[2] && nowM < starts[3]) curIdx = 2
                        else if (nowM >= starts[3] && nowM < starts[4]) curIdx = 3
                        waqtLabel = names[curIdx]

                        val nextIdx = (curIdx + 1) % 5
                        val sM = starts[curIdx]
                        var eM = starts[nextIdx]
                        var nM = nowM
                        if (eM <= sM) eM += 1440
                        if (nM < sM) nM += 1440
                        val dur = (eM - sM).coerceAtLeast(1)
                        val left = (eM - nM).coerceAtLeast(0)
                        progress = (1f - left.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                        timeLeftLabel = String.format("%dh %02dm", left / 60, left % 60)

                        val jIdx = (0 until 5).firstOrNull { parseMins(jamats[it]) > nowM } ?: 0
                        nextJamatLabel = "${names[jIdx]} Jamaat ${format12(jamats[jIdx])}"
                    }
                } catch (_: Exception) {}
            }

            val size = 280
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val stroke = 20f
            val rect = RectF(stroke, stroke, size - stroke, size - stroke)

            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E293B")
                style = Paint.Style.STROKE
                strokeWidth = stroke
            }
            c.drawArc(rect, 0f, 360f, false, trackPaint)

            val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FBBF24")
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
            }
            c.drawArc(rect, -90f, progress * 360f, false, arcPaint)

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FBBF24")
                textAlign = Paint.Align.CENTER
                textSize = 30f
                isFakeBoldText = true
            }
            c.drawText(waqtLabel.uppercase(), size / 2f, size / 2f - 18f, titlePaint)

            val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
                textSize = 42f
                isFakeBoldText = true
            }
            c.drawText(timeLeftLabel, size / 2f, size / 2f + 24f, timePaint)

            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#94A3B8")
                textAlign = Paint.Align.CENTER
                textSize = 20f
            }
            c.drawText("left in waqt", size / 2f, size / 2f + 54f, subPaint)

            views.setImageViewBitmap(R.id.widgetWheelImage, bmp)
            views.setTextViewText(R.id.widgetWheelNextJamat, nextJamatLabel)

            val intent = Intent(context, MainActivity::class.java)
            val pi = PendingIntent.getActivity(context, 2001, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widgetWheelRoot, pi)
            mgr.updateAppWidget(widgetId, views)
        }
    }
}
