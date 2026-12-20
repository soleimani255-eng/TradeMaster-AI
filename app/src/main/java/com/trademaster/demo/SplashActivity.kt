package com.trademaster.demo

import android.app.Activity
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

class SplashActivity : Activity() {

    private val navy = Color.rgb(9, 25, 45)
    private val gold = Color.rgb(224, 183, 91)
    private val teal = Color.rgb(34, 178, 174)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = navy
        window.navigationBarColor = navy

        val root = FrameLayout(this)

        root.addView(
            SplashBackdropView(),
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
            alpha = 0f
            translationY = dp(20).toFloat()
        }

        val emblem = SplashEmblemView()
        content.addView(
            emblem,
            LinearLayout.LayoutParams(dp(184), dp(184)).apply {
                bottomMargin = dp(20)
            }
        )

        val title = TextView(this).apply {
            text = "TradeMaster AI"
            textSize = 30f
            setTextColor(gold)
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.create(
                "sans-serif",
                android.graphics.Typeface.BOLD
            )
            letterSpacing = 0.035f
        }
        content.addView(title)

        val slogan = TextView(this).apply {
            text = "هوشمندانه تحلیل کن، آگاهانه معامله کن"
            textSize = 16f
            setTextColor(Color.rgb(239, 243, 248))
            gravity = Gravity.CENTER
            setPadding(0, dp(13), 0, dp(3))
            typeface = android.graphics.Typeface.create(
                "sans-serif-medium",
                android.graphics.Typeface.NORMAL
            )
        }
        content.addView(slogan)

        val divider = View(this).apply {
            setBackgroundColor(Color.argb(150, 224, 183, 91))
        }
        content.addView(
            divider,
            LinearLayout.LayoutParams(dp(74), dp(1)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(17)
                bottomMargin = dp(14)
            }
        )

        val subtitle = TextView(this).apply {
            text = "AI POWERED TRADING ASSISTANT"
            textSize = 11f
            setTextColor(teal)
            gravity = Gravity.CENTER
            letterSpacing = 0.18f
            typeface = android.graphics.Typeface.create(
                "sans-serif-medium",
                android.graphics.Typeface.NORMAL
            )
        }
        content.addView(subtitle)

        val descriptor = TextView(this).apply {
            text = "MARKET INTELLIGENCE  •  RISK  •  PRECISION"
            textSize = 9f
            setTextColor(Color.rgb(132, 154, 177))
            gravity = Gravity.CENTER
            letterSpacing = 0.10f
            setPadding(0, dp(10), 0, 0)
        }
        content.addView(descriptor)

        root.addView(
            content,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
        )

        setContentView(root)

        content.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(100)
            .setDuration(850)
            .setInterpolator(DecelerateInterpolator())
            .start()

        emblem.scaleX = 0.88f
        emblem.scaleY = 0.88f
        emblem.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay(100)
            .setDuration(900)
            .setInterpolator(DecelerateInterpolator())
            .start()

        Handler(Looper.getMainLooper()).postDelayed({
            startActivity(Intent(this, MainActivity::class.java))
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            finish()
        }, 3000)
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private inner class SplashBackdropView : View(this@SplashActivity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()

            paint.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    Color.rgb(7, 20, 38),
                    Color.rgb(13, 39, 62),
                    Color.rgb(8, 24, 43)
                ),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null

            paint.shader = RadialGradient(
                w * 0.5f, h * 0.43f, w * 0.72f,
                intArrayOf(
                    Color.argb(48, 25, 111, 130),
                    Color.argb(12, 25, 111, 130),
                    Color.TRANSPARENT
                ),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null

            paint.color = Color.argb(18, 139, 178, 196)
            paint.strokeWidth = dp(1).toFloat()
            val step = dp(42).toFloat()
            var x = 0f
            while (x < w) {
                canvas.drawLine(x, 0f, x, h, paint)
                x += step
            }
            var y = 0f
            while (y < h) {
                canvas.drawLine(0f, y, w, y, paint)
                y += step
            }

            paint.color = Color.argb(34, 224, 183, 91)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1).toFloat()
            val radius = w * 0.43f
            canvas.drawCircle(w * 0.5f, h * 0.43f, radius, paint)
            canvas.drawCircle(w * 0.5f, h * 0.43f, radius * 1.16f, paint)

            val corner = dp(34).toFloat()
            val inset = dp(22).toFloat()
            val corners = Path().apply {
                moveTo(inset, inset + corner)
                lineTo(inset, inset)
                lineTo(inset + corner, inset)
                moveTo(w - inset - corner, inset)
                lineTo(w - inset, inset)
                lineTo(w - inset, inset + corner)
                moveTo(inset, h - inset - corner)
                lineTo(inset, h - inset)
                lineTo(inset + corner, h - inset)
                moveTo(w - inset - corner, h - inset)
                lineTo(w - inset, h - inset)
                lineTo(w - inset, h - inset - corner)
            }
            paint.color = Color.argb(105, 224, 183, 91)
            paint.strokeWidth = dp(1.4f).toFloat()
            canvas.drawPath(corners, paint)

            val chart = Path().apply {
                moveTo(w * 0.08f, h * 0.78f)
                cubicTo(w * 0.24f, h * 0.73f, w * 0.30f, h * 0.84f, w * 0.43f, h * 0.77f)
                cubicTo(w * 0.58f, h * 0.69f, w * 0.68f, h * 0.76f, w * 0.92f, h * 0.62f)
            }
            paint.color = Color.argb(34, 34, 178, 174)
            paint.strokeWidth = dp(2).toFloat()
            paint.style = Paint.Style.STROKE
            canvas.drawPath(chart, paint)
            paint.style = Paint.Style.FILL
            paint.shader = null
        }
    }

    private inner class SplashEmblemView : View(this@SplashActivity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val scale = minOf(width, height) / 184f
            canvas.save()
            canvas.translate(width / 2f, height / 2f)
            canvas.scale(scale, scale)

            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND

            paint.color = Color.argb(220, 224, 183, 91)
            paint.strokeWidth = 1.8f
            canvas.drawCircle(0f, 0f, 79f, paint)

            paint.color = Color.argb(115, 34, 178, 174)
            paint.strokeWidth = 1.2f
            canvas.drawCircle(0f, 0f, 68f, paint)

            paint.color = Color.argb(65, 224, 183, 91)
            canvas.drawArc(RectF(-88f, -88f, 88f, 88f), 205f, 48f, false, paint)
            canvas.drawArc(RectF(-88f, -88f, 88f, 88f), 25f, 48f, false, paint)

            paint.style = Paint.Style.FILL
            paint.color = Color.argb(24, 34, 178, 174)
            canvas.drawCircle(0f, 0f, 57f, paint)

            val candleXs = floatArrayOf(-39f, -13f, 13f, 39f)
            val tops = floatArrayOf(5f, -15f, -3f, -35f)
            val bottoms = floatArrayOf(34f, 24f, 18f, 3f)
            val colors = intArrayOf(
                Color.rgb(34, 178, 174),
                Color.rgb(34, 178, 174),
                gold,
                gold
            )
            for (i in candleXs.indices) {
                paint.color = colors[i]
                paint.strokeWidth = 2.4f
                canvas.drawLine(candleXs[i], tops[i] - 13f, candleXs[i], bottoms[i] + 8f, paint)
                paint.style = Paint.Style.FILL
                canvas.drawRoundRect(
                    RectF(candleXs[i] - 7f, tops[i], candleXs[i] + 7f, bottoms[i]),
                    3f, 3f, paint
                )
                paint.style = Paint.Style.STROKE
            }

            val trend = Path().apply {
                moveTo(-51f, 30f)
                lineTo(-25f, 10f)
                lineTo(-5f, 18f)
                lineTo(18f, -7f)
                lineTo(43f, -31f)
            }
            paint.color = Color.WHITE
            paint.strokeWidth = 3.2f
            canvas.drawPath(trend, paint)

            val arrow = Path().apply {
                moveTo(29f, -31f)
                lineTo(45f, -34f)
                lineTo(42f, -18f)
            }
            canvas.drawPath(arrow, paint)

            paint.style = Paint.Style.FILL
            paint.color = gold
            canvas.drawCircle(-51f, 30f, 3.5f, paint)
            canvas.drawCircle(18f, -7f, 3.5f, paint)
            canvas.drawCircle(43f, -31f, 4f, paint)

            paint.color = teal
            canvas.drawCircle(-61f, -43f, 3f, paint)
            canvas.drawCircle(60f, 39f, 3f, paint)

            canvas.restore()
        }
    }
}
