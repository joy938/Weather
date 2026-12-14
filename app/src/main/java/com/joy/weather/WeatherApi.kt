package com.joy.weather

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class HourlyPoint(
    val timeLabel: String,
    val tempC: Double,
    val rainProb: Int,
    val rainMm: Double,
    val code: Int,
    val isDay: Boolean
)

data class DailyPoint(
    val dayLabel: String,
    val code: Int,
    val maxC: Double,
    val minC: Double,
    val rainProbMax: Int
)

data class WeatherData(
    val locationName: String,
    val subtitle: String,
    val tempC: Double,
    val feelsLikeC: Double,
    val humidityPct: Int,
    val windKmh: Double,
    val windDirDeg: Int,
    val pressureHpa: Double,
    val visibilityKm: Double,
    val cloudPct: Int,
    val uvIndex: Double,
    val aqiUs: Int,
    val rainProbNow: Int,
    val weatherCode: Int,
    val isDay: Boolean,
    val sunriseTime: String,
    val sunsetTime: String,
    val hourly24: List<HourlyPoint>,
    val daily7: List<DailyPoint>,
    val updatedMs: Long
)

object WeatherApi {

    fun isOnline(ctx: Context): Boolean {
        return try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            false
        }
    }

    fun fetchAndCache(ctx: Context, loc: SavedLocation): WeatherData? {
        if (!isOnline(ctx)) return null
        return try {
            val forecastUrl = "https://api.open-meteo.com/v1/forecast" +
                "?latitude=${loc.lat}&longitude=${loc.lon}" +
                "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code,cloud_cover,surface_pressure,wind_speed_10m,wind_direction_10m,visibility" +
                "&hourly=temperature_2m,precipitation_probability,precipitation,weather_code,uv_index,is_day" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max,precipitation_probability_max" +
                "&timezone=auto&forecast_days=7"

            val aqiUrl = "https://air-quality-api.open-meteo.com/v1/air-quality" +
                "?latitude=${loc.lat}&longitude=${loc.lon}" +
                "&current=us_aqi,uv_index&timezone=auto"

            val forecastRaw = httpGet(forecastUrl) ?: return null
            val aqiRaw = httpGet(aqiUrl)

            val combined = JSONObject().apply {
                put("locName", loc.name)
                put("locSub", loc.subtitle)
                put("forecast", JSONObject(forecastRaw))
                if (aqiRaw != null) put("aqi", JSONObject(aqiRaw))
            }
            val now = System.currentTimeMillis()
            WeatherStore.saveWeatherCache(ctx, combined.toString(), now)
            parseCombined(combined, now)
        } catch (_: Exception) {
            null
        }
    }

    fun getCachedWeather(ctx: Context): WeatherData? {
        val raw = WeatherStore.getCachedWeatherJson(ctx) ?: return null
        val ms = WeatherStore.getLastUpdateMs(ctx)
        return try {
            parseCombined(JSONObject(raw), ms)
        } catch (_: Exception) {
            null
        }
    }

    fun searchPlaces(query: String): List<SavedLocation> {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=12&language=en&format=json"
        val raw = httpGet(url) ?: return emptyList()
        val list = mutableListOf<SavedLocation>()
        try {
            val arr = JSONObject(raw).optJSONArray("results") ?: return emptyList()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val name = o.optString("name", "")
                val admin2 = o.optString("admin2", "")
                val admin1 = o.optString("admin1", "")
                val country = o.optString("country", "")
                val sub = listOf(admin2, admin1, country).filter { it.isNotBlank() }.joinToString(", ")
                list.add(
                    SavedLocation(
                        name = name,
                        subtitle = sub,
                        lat = o.getDouble("latitude"),
                        lon = o.getDouble("longitude"),
                        isGps = false
                    )
                )
            }
        } catch (_: Exception) {
        }
        return list
    }

    private fun parseCombined(root: JSONObject, updatedMs: Long): WeatherData {
        val f = root.getJSONObject("forecast")
        val cur = f.getJSONObject("current")
        val hourly = f.getJSONObject("hourly")
        val daily = f.getJSONObject("daily")
        val aqiCur = root.optJSONObject("aqi")?.optJSONObject("current")

        val hTimes = hourly.getJSONArray("time")
        val hTemps = hourly.getJSONArray("temperature_2m")
        val hProbs = hourly.getJSONArray("precipitation_probability")
        val hPrecs = hourly.getJSONArray("precipitation")
        val hCodes = hourly.getJSONArray("weather_code")
        val hUvs = hourly.optJSONArray("uv_index")
        val hIsDays = hourly.optJSONArray("is_day")

        val curTimeIso = cur.optString("time", "")
        var startIdx = 0
        val curHourPrefix = if (curTimeIso.length >= 13) curTimeIso.substring(0, 13) else ""
        if (curHourPrefix.isNotEmpty()) {
            for (i in 0 until hTimes.length()) {
                if (hTimes.getString(i).startsWith(curHourPrefix)) {
                    startIdx = i
                    break
                }
            }
        }

        val hList = mutableListOf<HourlyPoint>()
        val endIdx = (startIdx + 24).coerceAtMost(hTimes.length())
        for (i in startIdx until endIdx) {
            val tStr = hTimes.getString(i)
            val label = if (i == startIdx) "Now" else formatHourLabel(tStr)
            hList.add(
                HourlyPoint(
                    timeLabel = label,
                    tempC = hTemps.optDouble(i, 0.0),
                    rainProb = hProbs.optInt(i, 0),
                    rainMm = hPrecs.optDouble(i, 0.0),
                    code = hCodes.optInt(i, 0),
                    isDay = hIsDays?.optInt(i, 1) == 1
                )
            )
        }

        val dTimes = daily.getJSONArray("time")
        val dCodes = daily.getJSONArray("weather_code")
        val dMax = daily.getJSONArray("temperature_2m_max")
        val dMin = daily.getJSONArray("temperature_2m_min")
        val dProb = daily.optJSONArray("precipitation_probability_max")
        val dSunrises = daily.optJSONArray("sunrise")
        val dSunsets = daily.optJSONArray("sunset")
        val dUvMax = daily.optJSONArray("uv_index_max")

        val dList = mutableListOf<DailyPoint>()
        for (i in 0 until dTimes.length().coerceAtMost(7)) {
            val dateStr = dTimes.getString(i)
            val label = if (i == 0) "Today" else formatDayLabel(dateStr)
            dList.add(
                DailyPoint(
                    dayLabel = label,
                    code = dCodes.optInt(i, 0),
                    maxC = dMax.optDouble(i, 0.0),
                    minC = dMin.optDouble(i, 0.0),
                    rainProbMax = dProb?.optInt(i, 0) ?: 0
                )
            )
        }

        val uvNow = aqiCur?.optDouble("uv_index", -1.0)?.takeIf { it >= 0.0 }
            ?: hUvs?.optDouble(startIdx, 0.0)
            ?: dUvMax?.optDouble(0, 0.0)
            ?: 0.0

        val aqiVal = aqiCur?.optInt("us_aqi", 0) ?: 0
        val sunrise = formatHourLabel(dSunrises?.optString(0, "") ?: "")
        val sunset = formatHourLabel(dSunsets?.optString(0, "") ?: "")

        return WeatherData(
            locationName = root.optString("locName", "My Location"),
            subtitle = root.optString("locSub", ""),
            tempC = cur.optDouble("temperature_2m", 0.0),
            feelsLikeC = cur.optDouble("apparent_temperature", 0.0),
            humidityPct = cur.optInt("relative_humidity_2m", 0),
            windKmh = cur.optDouble("wind_speed_10m", 0.0),
            windDirDeg = cur.optInt("wind_direction_10m", 0),
            pressureHpa = cur.optDouble("surface_pressure", 1013.0),
            visibilityKm = cur.optDouble("visibility", 10000.0) / 1000.0,
            cloudPct = cur.optInt("cloud_cover", 0),
            uvIndex = uvNow,
            aqiUs = aqiVal,
            rainProbNow = hProbs.optInt(startIdx, 0),
            weatherCode = cur.optInt("weather_code", 0),
            isDay = cur.optInt("is_day", 1) == 1,
            sunriseTime = sunrise,
            sunsetTime = sunset,
            hourly24 = hList,
            daily7 = dList,
            updatedMs = updatedMs
        )
    }

    private fun httpGet(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 9000
                readTimeout = 9000
                requestMethod = "GET"
            }
            if (conn.responseCode == 200) {
                BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun formatHourLabel(iso: String): String {
        return try {
            val inFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US)
            val outFmt = SimpleDateFormat("h:mm a", Locale.US)
            val d = inFmt.parse(iso.take(16))
            if (d != null) outFmt.format(d) else iso.takeLast(5)
        } catch (_: Exception) {
            iso.takeLast(5)
        }
    }

    private fun formatDayLabel(dateStr: String): String {
        return try {
            val inFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val outFmt = SimpleDateFormat("EEE, d MMM", Locale.US)
            val d = inFmt.parse(dateStr)
            if (d != null) outFmt.format(d) else dateStr
        } catch (_: Exception) {
            dateStr
        }
    }

    fun formatUpdateTime(ms: Long): String {
        if (ms <= 0L) return "Not updated yet"
        return SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ms))
    }

    fun windDirectionLabel(deg: Int): String {
        val dirs = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        return dirs[((deg % 360) / 45) % 8]
    }

    fun aqiLabel(aqi: Int): String = when {
        aqi <= 0 -> "N/A"
        aqi <= 50 -> "$aqi (Good)"
        aqi <= 100 -> "$aqi (Moderate)"
        aqi <= 150 -> "$aqi (Sensitive)"
        aqi <= 200 -> "$aqi (Unhealthy)"
        else -> "$aqi (Poor)"
    }

    fun uvLabel(uv: Double): String = when {
        uv < 3.0 -> String.format("%.1f (Low)", uv)
        uv < 6.0 -> String.format("%.1f (Moderate)", uv)
        uv < 8.0 -> String.format("%.1f (High)", uv)
        uv < 11.0 -> String.format("%.1f (Very High)", uv)
        else -> String.format("%.1f (Extreme)", uv)
    }

    fun conditionIcon(code: Int, isDay: Boolean): String = when (code) {
        0 -> if (isDay) "☀️" else "🌙"
        1, 2 -> if (isDay) "⛅" else "☁️"
        3 -> "☁️"
        45, 48 -> "🌫️"
        51, 53, 55, 61, 63, 65, 80, 81, 82 -> "🌧️"
        95, 96, 99 -> "⛈️"
        else -> if (isDay) "🌤️" else "🌙"
    }

    fun conditionText(code: Int): String = when (code) {
        0 -> "Clear Sky"
        1 -> "Mainly Clear"
        2 -> "Partly Cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog / Mist"
        51, 53, 55 -> "Drizzle"
        61, 63 -> "Rain"
        65 -> "Heavy Rain"
        80, 81, 82 -> "Rain Showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Cloudy"
    }
}
