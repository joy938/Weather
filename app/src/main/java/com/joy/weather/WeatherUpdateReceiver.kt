package com.joy.weather

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class WeatherUpdateReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_AUTO_UPDATE = "com.joy.weather.ACTION_AUTO_UPDATE"
        private const val INTERVAL_MS = 20 * 60 * 1000L // 20 minutes
        private const val ALERT_COOLDOWN_MS = 3 * 60 * 60 * 1000L // 3 hours
        private const val CHANNEL_ALERT = "weather_alerts"

        fun scheduleNext(ctx: Context) {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(ctx, WeatherUpdateReceiver::class.java).apply {
                action = ACTION_AUTO_UPDATE
            }
            val pi = PendingIntent.getBroadcast(
                ctx, 100, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val triggerAt = System.currentTimeMillis() + INTERVAL_MS
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } catch (_: Exception) {
                am.set(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }

        fun checkAndNotifySevereWeather(ctx: Context, data: WeatherData) {
            val now = System.currentTimeMillis()
            if (now - WeatherStore.getLastAlertMs(ctx) < ALERT_COOLDOWN_MS) return

            val next3 = data.hourly24.take(4)
            val storm = next3.firstOrNull { it.code in listOf(95, 96, 99) }
            val heavyRain = next3.firstOrNull { it.rainProb >= 65 || it.rainMm >= 2.0 }

            val alertTitle: String
            val alertBody: String
            when {
                storm != null -> {
                    alertTitle = "⛈️ Thunderstorm Alert — ${data.locationName}"
                    alertBody = "Thunderstorm expected around ${storm.timeLabel} (${storm.rainProb}% chance)."
                }
                heavyRain != null -> {
                    alertTitle = "🌧️ Rain Alert — ${data.locationName}"
                    alertBody = "Rain likely around ${heavyRain.timeLabel} (${heavyRain.rainProb}% chance)."
                }
                else -> return
            }

            WeatherStore.setLastAlertMs(ctx, now)
            postDismissibleNotification(ctx, alertTitle, alertBody)
        }

        private fun postDismissibleNotification(ctx: Context, title: String, body: String) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ALERT) == null) {
                val ch = NotificationChannel(CHANNEL_ALERT, "Rain & Storm Alerts", NotificationManager.IMPORTANCE_HIGH)
                nm.createNotificationChannel(ch)
            }
            val openIntent = Intent(ctx, MainActivity::class.java)
            val openPi = PendingIntent.getActivity(
                ctx, 200, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = Notification.Builder(ctx, CHANNEL_ALERT)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(Notification.BigTextStyle().bigText(body))
                .setContentIntent(openPi)
                .setAutoCancel(true)
                .build()
            nm.notify(3001, notif)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        scheduleNext(context)
        if (!WeatherApi.isOnline(context)) return

        val pending = goAsync()
        Thread {
            try {
                val loc = WeatherStore.getActiveLocation(context)
                val fresh = WeatherApi.fetchAndCache(context, loc)
                if (fresh != null) {
                    WeatherWidgetProvider.updateAllWidgets(context, fresh)
                    checkAndNotifySevereWeather(context, fresh)
                }
            } finally {
                pending.finish()
            }
        }.start()
    }
}
