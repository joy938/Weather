package com.joy.weather

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity() {

    private companion object {
        const val REQ_LOC = 101
        const val REQ_NOTIF = 102
    }

    private lateinit var rootScroll: ScrollView
    private lateinit var contentCol: LinearLayout
    private lateinit var palette: WeatherPalette

    private lateinit var locationTitleView: TextView
    private lateinit var locationSubView: TextView
    private lateinit var updatedView: TextView
    private lateinit var heroIconView: TextView
    private lateinit var heroTempView: TextView
    private lateinit var heroCondView: TextView
    private lateinit var heroFeelsView: TextView
    private lateinit var metricsContainer: LinearLayout
    private lateinit var hourlyRow: LinearLayout
    private lateinit var dailyContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = WeatherTheme.forCondition(0, true)
        buildUi()
        WeatherUpdateReceiver.scheduleNext(this)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
        }

        val cached = WeatherApi.getCachedWeather(this)
        if (cached != null) {
            renderWeather(cached)
        }
        refreshActiveWeather()
    }

    private fun d(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun buildUi() {
        rootScroll = ScrollView(this).apply {
            isFillViewport = true
            background = WeatherTheme.bgGradient(palette)
        }

        contentCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(16), d(18), d(16), d(24))
        }

        // Top Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, d(12))
        }

        val locCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { showSavedLocationsDialog() }
        }
        locationTitleView = TextView(this).apply {
            text = WeatherStore.getActiveLocation(this@MainActivity).name
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        locationSubView = TextView(this).apply {
            text = "Tap to switch Upazila / City"
            textSize = 12f
            setTextColor(Color.parseColor("#E2E8F0"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        locCol.addView(locationTitleView)
        locCol.addView(locationSubView)
        topBar.addView(locCol)

        fun topBtn(label: String, onClick: () -> Unit): TextView {
            return TextView(this).apply {
                text = label
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = WeatherTheme.roundCard(Color.parseColor("#2BFFFFFF"), d(12).toFloat(), Color.parseColor("#38FFFFFF"), d(1))
                val lp = LinearLayout.LayoutParams(d(40), d(40))
                lp.setMargins(d(6), 0, 0, 0)
                layoutParams = lp
                setOnClickListener { onClick() }
            }
        }

        topBar.addView(topBtn("📍") { detectGpsLocation() })
        topBar.addView(topBtn("🔍") { showSearchUpazilaDialog() })
        topBar.addView(topBtn("↻") { refreshActiveWeather(showToast = true) })
        contentCol.addView(topBar)

        updatedView = TextView(this).apply {
            text = "Updating..."
            textSize = 11.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, 0, 0, d(10))
        }
        contentCol.addView(updatedView)

        // Hero Section
        val heroBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(d(16), d(18), d(16), d(18))
            background = WeatherTheme.roundCard(palette.cardBg, d(24).toFloat(), palette.cardStroke, d(1))
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.setMargins(0, 0, 0, d(14))
            layoutParams = lp
        }
        heroIconView = TextView(this).apply {
            text = "⛅"
            textSize = 54f
        }
        heroTempView = TextView(this).apply {
            text = "--°C"
            textSize = 52f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        heroCondView = TextView(this).apply {
            text = "Loading..."
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        heroFeelsView = TextView(this).apply {
            text = "Feels like --°C"
            textSize = 13f
            setTextColor(Color.parseColor("#E2E8F0"))
            setPadding(0, d(4), 0, 0)
        }
        heroBox.addView(heroIconView)
        heroBox.addView(heroTempView)
        heroBox.addView(heroCondView)
        heroBox.addView(heroFeelsView)
        contentCol.addView(heroBox)

        // 24-Hour Forecast
        contentCol.addView(sectionHeader("Next 24 Hours"))
        val hScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.setMargins(0, 0, 0, d(14))
            layoutParams = lp
        }
        hourlyRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        hScroll.addView(hourlyRow)
        contentCol.addView(hScroll)

        // Detail Metrics Grid
        contentCol.addView(sectionHeader("Weather Details"))
        metricsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.setMargins(0, 0, 0, d(14))
            layoutParams = lp
        }
        contentCol.addView(metricsContainer)

        // 7-Day Forecast
        contentCol.addView(sectionHeader("7-Day Forecast"))
        dailyContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        contentCol.addView(dailyContainer)

        rootScroll.addView(contentCol)
        setContentView(rootScroll)
    }

    private fun sectionHeader(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(d(2), 0, 0, d(8))
        }
    }

    private fun refreshActiveWeather(showToast: Boolean = false) {
        if (!WeatherApi.isOnline(this)) {
            if (showToast) Toast.makeText(this, "No internet connection", Toast.LENGTH_SHORT).show()
            updatedView.text = "Offline • Last update: ${WeatherApi.formatUpdateTime(WeatherStore.getLastUpdateMs(this))}"
            return
        }
        val loc = WeatherStore.getActiveLocation(this)
        if (showToast) Toast.makeText(this, "Updating ${loc.name}...", Toast.LENGTH_SHORT).show()

        Thread {
            val fresh = WeatherApi.fetchAndCache(this, loc)
            runOnUiThread {
                if (fresh != null) {
                    renderWeather(fresh)
                    WeatherWidgetProvider.updateAllWidgets(this, fresh)
                    WeatherUpdateReceiver.checkAndNotifySevereWeather(this, fresh)
                } else if (showToast) {
                    Toast.makeText(this, "Update failed", Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    private fun renderWeather(data: WeatherData) {
        palette = WeatherTheme.forCondition(data.weatherCode, data.isDay)
        rootScroll.background = WeatherTheme.bgGradient(palette)
        window.statusBarColor = palette.topColor
        window.navigationBarColor = palette.bottomColor

        locationTitleView.text = data.locationName
        locationSubView.text = data.subtitle.ifBlank { "Tap to switch location" }
        updatedView.text = "Last updated: ${WeatherApi.formatUpdateTime(data.updatedMs)}"

        heroIconView.text = WeatherApi.conditionIcon(data.weatherCode, data.isDay)
        heroTempView.text = "${data.tempC.toInt()}°C"
        heroCondView.text = WeatherApi.conditionText(data.weatherCode)
        heroFeelsView.text = "Feels like ${data.feelsLikeC.toInt()}°C • Rain ${data.rainProbNow}%"

        // Hourly
        hourlyRow.removeAllViews()
        for (h in data.hourly24) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(d(12), d(10), d(12), d(10))
                background = WeatherTheme.roundCard(palette.cardBg, d(16).toFloat(), palette.cardStroke, d(1))
                val lp = LinearLayout.LayoutParams(d(76), ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.setMargins(0, 0, d(8), 0)
                layoutParams = lp
            }
            card.addView(TextView(this).apply {
                text = h.timeLabel
                textSize = 11f
                setTextColor(palette.textSecondary)
                gravity = Gravity.CENTER
            })
            card.addView(TextView(this).apply {
                text = WeatherApi.conditionIcon(h.code, h.isDay)
                textSize = 22f
                setPadding(0, d(4), 0, d(4))
                gravity = Gravity.CENTER
            })
            card.addView(TextView(this).apply {
                text = "${h.tempC.toInt()}°"
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
            })
            card.addView(TextView(this).apply {
                text = "💧${h.rainProb}%"
                textSize = 10.5f
                setTextColor(palette.accent)
                setPadding(0, d(2), 0, 0)
                gravity = Gravity.CENTER
            })
            hourlyRow.addView(card)
        }

        // Metrics 2-col rows
        metricsContainer.removeAllViews()
        val pairs = listOf(
            ("💧 Humidity (আর্দ্রতা)" to "${data.humidityPct}%") to ("💨 Wind (বাতাস)" to "${data.windKmh.toInt()} km/h ${WeatherApi.windDirectionLabel(data.windDirDeg)}"),
            ("🌡️ Pressure (বায়ুচাপ)" to "${data.pressureHpa.toInt()} hPa") to ("👁️ Visibility (দৃষ্টিসীমা)" to String.format("%.1f km", data.visibilityKm)),
            ("☀️ UV Index (UV সূচক)" to WeatherApi.uvLabel(data.uvIndex)) to ("☁️ Cloud Cover (মেঘ)" to "${data.cloudPct}%"),
            ("🌬️ Air Quality (বায়ুর মান)" to WeatherApi.aqiLabel(data.aqiUs)) to ("🌧️ Rain Chance" to "${data.rainProbNow}%"),
            ("🌅 Sunrise (সূর্যোদয়)" to data.sunriseTime) to ("🌇 Sunset (সূর্যাস্ত)" to data.sunsetTime)
        )
        for ((left, right) in pairs) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.setMargins(0, 0, 0, d(8))
                layoutParams = lp
            }
            fun metricCard(label: String, value: String, marginEnd: Int): LinearLayout {
                return LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(d(12), d(10), d(12), d(10))
                    background = WeatherTheme.roundCard(palette.cardBg, d(16).toFloat(), palette.cardStroke, d(1))
                    val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    lp.setMargins(0, 0, marginEnd, 0)
                    layoutParams = lp
                    addView(TextView(this@MainActivity).apply {
                        text = label
                        textSize = 11.5f
                        setTextColor(palette.textSecondary)
                    })
                    addView(TextView(this@MainActivity).apply {
                        text = value
                        textSize = 15f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(Color.WHITE)
                        setPadding(0, d(4), 0, 0)
                    })
                }
            }
            row.addView(metricCard(left.first, left.second, d(8)))
            row.addView(metricCard(right.first, right.second, 0))
            metricsContainer.addView(row)
        }

        // 7-Day Forecast
        dailyContainer.removeAllViews()
        for (day in data.daily7) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(d(14), d(11), d(14), d(11))
                background = WeatherTheme.roundCard(palette.cardBg, d(14).toFloat(), palette.cardStroke, d(1))
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.setMargins(0, 0, 0, d(7))
                layoutParams = lp
            }
            row.addView(TextView(this).apply {
                text = day.dayLabel
                textSize = 13.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f)
            })
            row.addView(TextView(this).apply {
                text = "${WeatherApi.conditionIcon(day.code, true)}  💧${day.rainProbMax}%"
                textSize = 13f
                setTextColor(palette.accent)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(this).apply {
                text = "${day.maxC.toInt()}° / ${day.minC.toInt()}°"
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f)
            })
            dailyContainer.addView(row)
        }
    }

    private fun detectGpsLocation() {
        val fineOk = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarseOk = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fineOk && !coarseOk) {
            requestPermissions(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                REQ_LOC
            )
            return
        }

        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        Toast.makeText(this, "Detecting your Upazila / location...", Toast.LENGTH_SHORT).show()

        val last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        if (last != null) {
            applyCoordinates(last.latitude, last.longitude)
            return
        }

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                lm.removeUpdates(this)
                applyCoordinates(location.latitude, location.longitude)
            }
        }
        try {
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, listener, Looper.getMainLooper())
            } else if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestSingleUpdate(LocationManager.GPS_PROVIDER, listener, Looper.getMainLooper())
            } else {
                Toast.makeText(this, "Please turn on GPS / Location", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            Toast.makeText(this, "Could not access GPS", Toast.LENGTH_SHORT).show()
        }
    }

    private fun applyCoordinates(lat: Double, lon: Double) {
        Thread {
            var areaName = "My Location"
            var subName = String.format(Locale.US, "%.3f, %.3f", lat, lon)
            try {
                val geo = Geocoder(this, Locale.getDefault())
                @Suppress("DEPRECATION")
                val addrs = geo.getFromLocation(lat, lon, 1)
                if (!addrs.isNullOrEmpty()) {
                    val a = addrs[0]
                    val upazila = a.subLocality ?: a.locality ?: a.subAdminArea ?: "My Location"
                    val district = listOfNotNull(a.locality, a.subAdminArea, a.adminArea, a.countryName)
                        .distinct()
                        .joinToString(", ")
                    areaName = upazila
                    if (district.isNotBlank()) subName = district
                }
            } catch (_: Exception) {
            }
            val loc = SavedLocation(areaName, subName, lat, lon, isGps = true)
            WeatherStore.setActiveLocation(this, loc)
            runOnUiThread {
                refreshActiveWeather(showToast = true)
            }
        }.start()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (requestCode == REQ_LOC && grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
            detectGpsLocation()
        }
    }

    private fun showSearchUpazilaDialog() {
        val input = EditText(this).apply {
            hint = "Search Upazila / City (e.g. Banshkhali, Dhaka)..."
            setSingleLine(true)
            setPadding(d(16), d(12), d(16), d(12))
        }
        AlertDialog.Builder(this)
            .setTitle("Search Upazila or City")
            .setView(input)
            .setPositiveButton("Search") { _, _ ->
                val q = input.text.toString().trim()
                if (q.isNotEmpty()) {
                    Thread {
                        val results = WeatherApi.searchPlaces(q)
                        runOnUiThread {
                            if (results.isEmpty()) {
                                Toast.makeText(this, "No place found for '$q'", Toast.LENGTH_SHORT).show()
                            } else {
                                val labels = results.map { "${it.name} (${it.subtitle})" }.toTypedArray()
                                AlertDialog.Builder(this)
                                    .setTitle("Select Location")
                                    .setItems(labels) { _, idx ->
                                        val chosen = results[idx]
                                        WeatherStore.addSavedLocation(this, chosen)
                                        WeatherStore.setActiveLocation(this, chosen)
                                        refreshActiveWeather(showToast = true)
                                    }
                                    .show()
                            }
                        }
                    }.start()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSavedLocationsDialog() {
        val saved = WeatherStore.getSavedLocations(this)
        val labels = mutableListOf("📍 Use Current GPS Location")
        saved.forEach { labels.add("${it.name} (${it.subtitle})") }

        AlertDialog.Builder(this)
            .setTitle("Switch Location")
            .setItems(labels.toTypedArray()) { _, idx ->
                if (idx == 0) {
                    detectGpsLocation()
                } else {
                    val chosen = saved[idx - 1]
                    WeatherStore.setActiveLocation(this, chosen)
                    refreshActiveWeather(showToast = true)
                }
            }
            .setNeutralButton("Search New") { _, _ -> showSearchUpazilaDialog() }
            .setNegativeButton("Close", null)
            .show()
    }
}
