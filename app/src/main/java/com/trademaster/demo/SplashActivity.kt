
package com.trademaster.demo

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.TextView

class SplashActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.rgb(16, 42, 67)
        window.navigationBarColor = Color.rgb(16, 42, 67)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(24, 24, 24, 24)
            setBackgroundResource(R.drawable.splash_background)
        }

        val logo = ImageView(this).apply {
            setImageResource(R.drawable.trademaster_icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        root.addView(
            logo,
            LinearLayout.LayoutParams(
                dp(150),
                dp(150)
            )
        )

        val title = TextView(this).apply {
            text = "TradeMaster AI"
            textSize = 29f
            setTextColor(Color.rgb(214, 168, 75))
            gravity = Gravity.CENTER
            setPadding(0, dp(22), 0, dp(12))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }

        root.addView(title)

        val slogan = TextView(this).apply {
            text = "هوشمندانه تحلیل کن، آگاهانه معامله کن"
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        root.addView(slogan)

        val subtitle = TextView(this).apply {
            text = "AI POWERED TRADING ASSISTANT"
            textSize = 11f
            setTextColor(Color.rgb(8, 126, 139))
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, 0)
        }

        root.addView(subtitle)

        setContentView(root)

        Handler(Looper.getMainLooper()).postDelayed({
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }, 3000)
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }
}
