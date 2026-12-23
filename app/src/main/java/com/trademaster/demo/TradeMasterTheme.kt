package com.trademaster.demo

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.widget.EditText

/** Shared light/dark palette for the app's native Android screens. */
object TradeMasterTheme {
    private fun dark(context: Context): Boolean =
        context.getSharedPreferences("trademaster_ui_settings", Context.MODE_PRIVATE)
            .getString("theme_mode", "dark") != "light"

    fun background(context: Context): Int =
        if (dark(context)) Color.rgb(12, 19, 32) else Color.rgb(244, 247, 251)

    fun surface(context: Context): Int =
        if (dark(context)) Color.rgb(25, 36, 54) else Color.WHITE

    fun text(context: Context): Int =
        if (dark(context)) Color.rgb(239, 245, 252) else Color.rgb(20, 42, 75)

    fun secondary(context: Context): Int =
        if (dark(context)) Color.rgb(174, 190, 208) else Color.rgb(95, 105, 118)

    fun accent(context: Context): Int = Color.rgb(38, 190, 176)

    fun success(context: Context): Int =
        if (dark(context)) Color.rgb(105, 220, 160) else Color.rgb(0, 128, 64)

    fun danger(context: Context): Int =
        if (dark(context)) Color.rgb(255, 125, 125) else Color.rgb(190, 35, 45)

    fun caution(context: Context): Int =
        if (dark(context)) Color.rgb(255, 211, 125) else Color.rgb(170, 115, 0)

    fun muted(context: Context): Int =
        if (dark(context)) Color.rgb(174, 190, 208) else Color.rgb(110, 110, 110)

    fun warningSurface(context: Context): Int =
        if (dark(context)) Color.rgb(67, 52, 31) else Color.rgb(255, 242, 215)

    fun warningText(context: Context): Int =
        if (dark(context)) Color.rgb(255, 211, 145) else Color.rgb(130, 75, 10)

    fun border(context: Context): Int =
        if (dark(context)) Color.rgb(54, 75, 96) else Color.rgb(225, 233, 241)

    fun card(context: Context): GradientDrawable =
        GradientDrawable().apply {
            setColor(surface(context))
            cornerRadius = 16f * context.resources.displayMetrics.density
            setStroke(
                (context.resources.displayMetrics.density).toInt().coerceAtLeast(1),
                border(context)
            )
        }

    fun styleInput(context: Context, input: EditText) {
        input.setTextColor(text(context))
        input.setHintTextColor(secondary(context))
        input.backgroundTintList = android.content.res.ColorStateList.valueOf(accent(context))
    }
}
