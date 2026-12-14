package com.joy.weather

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.Toast

class WeatherWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_WIDGET_REFRESH = "com.joy.weather.ACTION_WIDGET_REFRESH"

        fun updateAllWidgets(ctx: Context, data: WeatherData? = WeatherApi.getCachedWeather(ctx)) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, WeatherWidgetProvider::class.java))
            for (id in ids) {
                updateSingleWidget(ctx, mgr, id, data)
            }
        }

        private fun updateSingleWidget(
            ctx: Context,
            mgr: AppWidgetManager,
            appWidgetId: Int,
            data: WeatherData?
        ) {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_weather)

            val openIntent = Intent(ctx, MainActivity::class.java)
            val openPi = PendingIntent.getActivity(
                ctx, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            rv.setOnClickPendingIntent(R.id.widget_root, openPi)

            val refreshIntent = Intent(ctx, WeatherWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_REFRESH
            }
            val refreshPi = PendingIntent.getBroadcast(
                ctx, 1, refreshIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            rv.setOnClickPendingIntent(R.id.widget_refresh, refreshPi)

            if (data != null) {
                rv.setTextViewText(R.id.widget_location, data.locationName)
                rv.setTextViewText(R.id.widget_icon, WeatherApi.conditionIcon(data.weatherCode, data.isDay))
                rv.setTextViewText(R.id.widget_temp, "${data.tempC.toInt()}°C")
                rv.setTextViewText(R.id.widget_condition, WeatherApi.conditionText(data.weatherCode))
                rv.setTextViewText(
                    R.id.widget_meta,
                    "Feels ${data.feelsLikeC.toInt()}° • Rain ${data.rainProbNow}% • Hum ${data.humidityPct}%"
                )
                rv.setTextViewText(
                    R.id.widget_updated,
                    "Updated ${WeatherApi.formatUpdateTime(data.updatedMs)}"
                )
            } else {
                rv.setTextViewText(R.id.widget_location, WeatherStore.getActiveLocation(ctx).name)
                rv.setTextViewText(R.id.widget_temp, "--°")
                rv.setTextViewText(R.id.widget_condition, "Tap to update")
                rv.setTextViewText(R.id.widget_updated, "Last update: --")
            }

            mgr.updateAppWidget(appWidgetId, rv)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAllWidgets(context)
        WeatherUpdateReceiver.scheduleNext(context)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WeatherUpdateReceiver.scheduleNext(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (ACTION_WIDGET_REFRESH == intent.action) {
            if (!WeatherApi.isOnline(context)) {
                Toast.makeText(context, "No internet connection", Toast.LENGTH_SHORT).show()
                return
            }
            Toast.makeText(context, "Updating weather...", Toast.LENGTH_SHORT).show()
            val pending = goAsync()
            Thread {
                try {
                    val loc = WeatherStore.getActiveLocation(context)
                    val fresh = WeatherApi.fetchAndCache(context, loc)
                    if (fresh != null) {
                        updateAllWidgets(context, fresh)
                        WeatherUpdateReceiver.checkAndNotifySevereWeather(context, fresh)
                    }
                } finally {
                    pending.finish()
                }
            }.start()
        }
    }
}
