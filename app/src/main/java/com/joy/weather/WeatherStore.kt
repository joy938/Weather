package com.joy.weather

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class SavedLocation(
    val name: String,
    val subtitle: String,
    val lat: Double,
    val lon: Double,
    val isGps: Boolean = false
)

object WeatherStore {
    private const val PREF_NAME = "weather_app_prefs"
    private const val KEY_ACTIVE_LOC = "active_loc"
    private const val KEY_SAVED_LOCS = "saved_locs"
    private const val KEY_CACHE_JSON = "cache_weather_json"
    private const val KEY_LAST_UPDATE_MS = "last_update_ms"
    private const val KEY_LAST_ALERT_MS = "last_alert_ms"

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getActiveLocation(ctx: Context): SavedLocation {
        val raw = prefs(ctx).getString(KEY_ACTIVE_LOC, null)
        if (!raw.isNullOrEmpty()) {
            try {
                val o = JSONObject(raw)
                return SavedLocation(
                    name = o.optString("name", "My Location"),
                    subtitle = o.optString("subtitle", "Bangladesh"),
                    lat = o.optDouble("lat", 22.3569),
                    lon = o.optDouble("lon", 91.7832),
                    isGps = o.optBoolean("isGps", true)
                )
            } catch (_: Exception) {
            }
        }
        return SavedLocation("My Location", "Tap GPS to detect", 22.3569, 91.7832, true)
    }

    fun setActiveLocation(ctx: Context, loc: SavedLocation) {
        val o = JSONObject().apply {
            put("name", loc.name)
            put("subtitle", loc.subtitle)
            put("lat", loc.lat)
            put("lon", loc.lon)
            put("isGps", loc.isGps)
        }
        prefs(ctx).edit().putString(KEY_ACTIVE_LOC, o.toString()).apply()
    }

    fun getSavedLocations(ctx: Context): List<SavedLocation> {
        val raw = prefs(ctx).getString(KEY_SAVED_LOCS, "[]") ?: "[]"
        val list = mutableListOf<SavedLocation>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    SavedLocation(
                        name = o.getString("name"),
                        subtitle = o.optString("subtitle", ""),
                        lat = o.getDouble("lat"),
                        lon = o.getDouble("lon"),
                        isGps = false
                    )
                )
            }
        } catch (_: Exception) {
        }
        return list
    }

    fun addSavedLocation(ctx: Context, loc: SavedLocation) {
        val list = getSavedLocations(ctx).toMutableList()
        if (list.none { it.name.equals(loc.name, ignoreCase = true) }) {
            list.add(0, loc.copy(isGps = false))
            saveList(ctx, list)
        }
    }

    fun removeSavedLocation(ctx: Context, name: String) {
        val list = getSavedLocations(ctx).filterNot { it.name.equals(name, ignoreCase = true) }
        saveList(ctx, list)
    }

    private fun saveList(ctx: Context, list: List<SavedLocation>) {
        val arr = JSONArray()
        for (l in list) {
            arr.put(JSONObject().apply {
                put("name", l.name)
                put("subtitle", l.subtitle)
                put("lat", l.lat)
                put("lon", l.lon)
            })
        }
        prefs(ctx).edit().putString(KEY_SAVED_LOCS, arr.toString()).apply()
    }

    fun saveWeatherCache(ctx: Context, jsonStr: String, timestampMs: Long) {
        prefs(ctx).edit()
            .putString(KEY_CACHE_JSON, jsonStr)
            .putLong(KEY_LAST_UPDATE_MS, timestampMs)
            .apply()
    }

    fun getCachedWeatherJson(ctx: Context): String? = prefs(ctx).getString(KEY_CACHE_JSON, null)

    fun getLastUpdateMs(ctx: Context): Long = prefs(ctx).getLong(KEY_LAST_UPDATE_MS, 0L)

    fun getLastAlertMs(ctx: Context): Long = prefs(ctx).getLong(KEY_LAST_ALERT_MS, 0L)

    fun setLastAlertMs(ctx: Context, ms: Long) {
        prefs(ctx).edit().putLong(KEY_LAST_ALERT_MS, ms).apply()
    }
}
