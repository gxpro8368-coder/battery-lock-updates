package com.example.batterylockpro

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.GradientDrawable

data class ThemeOption(
    val accent: Int,
    val secondary: Int = 0,
    val isDual: Boolean = false,
    val isBlack: Boolean = false,
    val swatchColor: Int = accent
)

object Constants {
    const val PREFS = "battery_lock_prefs"
    const val DEFAULT_ACCENT = 0xFFC9A96E.toInt()

    const val UPDATE_APK_URL = "https://github.com/gxpro8368-coder/battery-lock-updates/releases/latest/download/BatteryLockPro.apk"
    const val UPDATE_RELEASE_API = "https://api.github.com/repos/gxpro8368-coder/battery-lock-updates/releases/latest"

    val THEMES = listOf(
        ThemeOption(accent = 0xFFC9A96E.toInt()),                                      // Champagne Gold
        ThemeOption(accent = 0xFFE8E8E8.toInt()),                                      // Pearl White
        ThemeOption(accent = 0xFFE8C4A0.toInt()),                                      // Rose Gold
        ThemeOption(accent = 0xFF8B9DC3.toInt()),                                      // Silver Blue
        ThemeOption(accent = 0xFFA78BFA.toInt()),                                      // Soft Purple
        ThemeOption(accent = 0xFF6EE7B7.toInt()),                                      // Soft Mint
        ThemeOption(accent = 0xFFFF6B9D.toInt()),                                      // Rose
        ThemeOption(accent = 0xFF00E5FF.toInt()),                                      // Cyan
        ThemeOption(accent = 0xFFFF2D2D.toInt()),                                      // Red
        ThemeOption(accent = 0xFFFF2D2D.toInt(), secondary = 0xFF000000.toInt(), isDual = true), // Red & Black
        ThemeOption(accent = 0xFFFFD700.toInt()),                                      // Royal Gold
        ThemeOption(accent = 0xFFFFD700.toInt(), secondary = 0xFF000000.toInt(), isDual = true), // Gold & Black
        ThemeOption(accent = 0xFFE8E8E8.toInt(), isBlack = true, swatchColor = 0xFF101014.toInt()) // Onyx Black
    )

    val COLORS = THEMES.map { it.accent }.toIntArray()

    val FONTS = arrayOf("Oswald", "Cairo", "Bebas Neue", "Roboto Mono")

    fun getPrefs(c: Context): SharedPreferences =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun formatDigits(input: String, useArabic: Boolean): String {
        if (!useArabic) return input
        val eng = charArrayOf('0','1','2','3','4','5','6','7','8','9')
        val ara = charArrayOf('٠','١','٢','٣','٤','٥','٦','٧','٨','٩')
        val sb = StringBuilder()
        for (ch in input) {
            val idx = eng.indexOf(ch)
            sb.append(if (idx >= 0) ara[idx] else ch)
        }
        return sb.toString()
    }

    fun themeColor(c: Context): Int =
        getPrefs(c).getInt("theme_color", DEFAULT_ACCENT)

    fun dp(c: Context, v: Int): Int =
        (v * c.resources.displayMetrics.density).toInt()

    fun blend(c1: Int, c2: Int, ratio: Float): Int {
        val r = (Color.red(c1) * (1 - ratio) + Color.red(c2) * ratio).toInt().coerceIn(0, 255)
        val g = (Color.green(c1) * (1 - ratio) + Color.green(c2) * ratio).toInt().coerceIn(0, 255)
        val b = (Color.blue(c1) * (1 - ratio) + Color.blue(c2) * ratio).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    fun glassDrawable(radiusDp: Int, fillColor: Int = 0x0DFFFFFF, strokeColor: Int = 0x1AFFFFFF, strokeWidthPx: Int = 3): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * 3f
            setColor(fillColor)
            setStroke(strokeWidthPx, strokeColor)
        }
    }
}