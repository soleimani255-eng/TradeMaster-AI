package com.trademaster.demo

import android.app.AlertDialog
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/** Compact, consistent on-demand help for secondary explanations. */
object TradeMasterHelp {
    fun add(
        context: Context,
        parent: LinearLayout,
        message: String,
        label: String = "راهنمای این بخش"
    ) {
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val trigger = TextView(context).apply {
            text = "ⓘ  $label"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(TradeMasterTheme.accent(context))
            setPadding(dp(12), dp(6), dp(12), dp(6))
            minHeight = dp(40)
            isClickable = true
            isFocusable = true
            contentDescription = "$label؛ برای مشاهده توضیحات لمس کنید"
            background = GradientDrawable().apply {
                setColor(TradeMasterTheme.surface(context))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1).coerceAtLeast(1), TradeMasterTheme.border(context))
            }
            setOnClickListener {
                AlertDialog.Builder(context)
                    .setTitle(label)
                    .setMessage(message)
                    .setPositiveButton("متوجه شدم", null)
                    .show()
            }
        }

        parent.addView(
            trigger,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(3)
                bottomMargin = dp(8)
            }
        )
    }
}
