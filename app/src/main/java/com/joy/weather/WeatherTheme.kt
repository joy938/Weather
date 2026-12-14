package com.joy.weather

import android.graphics.Color
import android.graphics.drawable.GradientDrawable

data class WeatherPalette(
    val topColor: Int,
    val bottomColor: Int,
    val cardBg: Int,
    val cardStroke: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val accent: Int
)

object WeatherTheme {
    fun forCondition(code: Int, isDay: Boolean): WeatherPalette {
        return when {
            code in listOf(95, 96, 99) -> WeatherPalette(
                topColor = Color.parseColor("#1E1B4B"),
                bottomColor = Color.parseColor("#312E81"),
                cardBg = Color.parseColor("#2BFFFFFF"),
                cardStroke = Color.parseColor("#38FFFFFF"),
                textPrimary = Color.WHITE,
                textSecondary = Color.parseColor("#CBD5E1"),
                accent = Color.parseColor("#FBBF24")
            )
            code in listOf(51, 53, 55, 61, 63, 65, 80, 81, 82) -> WeatherPalette(
                topColor = Color.parseColor("#0F2942"),
                bottomColor = Color.parseColor("#1E3A5F"),
                cardBg = Color.parseColor("#26FFFFFF"),
                cardStroke = Color.parseColor("#33FFFFFF"),
                textPrimary = Color.WHITE,
                textSecondary = Color.parseColor("#CBD5E1"),
                accent = Color.parseColor("#38BDF8")
            )
            !isDay -> WeatherPalette(
                topColor = Color.parseColor("#090D16"),
                bottomColor = Color.parseColor("#162038"),
                cardBg = Color.parseColor("#22FFFFFF"),
                cardStroke = Color.parseColor("#30FFFFFF"),
                textPrimary = Color.WHITE,
                textSecondary = Color.parseColor("#94A3B8"),
                accent = Color.parseColor("#818CF8")
            )
            code in listOf(3, 45, 48) -> WeatherPalette(
                topColor = Color.parseColor("#334155"),
                bottomColor = Color.parseColor("#64748B"),
                cardBg = Color.parseColor("#2BFFFFFF"),
                cardStroke = Color.parseColor("#3DFFFFFF"),
                textPrimary = Color.WHITE,
                textSecondary = Color.parseColor("#E2E8F0"),
                accent = Color.parseColor("#FDE047")
            )
            else -> WeatherPalette(
                topColor = Color.parseColor("#0284C7"),
                bottomColor = Color.parseColor("#38BDF8"),
                cardBg = Color.parseColor("#2BFFFFFF"),
                cardStroke = Color.parseColor("#44FFFFFF"),
                textPrimary = Color.WHITE,
                textSecondary = Color.parseColor("#E0F2FE"),
                accent = Color.parseColor("#FEF08A")
            )
        }
    }

    fun bgGradient(p: WeatherPalette): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(p.topColor, p.bottomColor)
        )
    }

    fun roundCard(fill: Int, radiusPx: Float, stroke: Int = 0, strokeWidth: Int = 0): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(fill)
            if (strokeWidth > 0) setStroke(strokeWidth, stroke)
        }
    }
}
