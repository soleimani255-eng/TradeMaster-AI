
package com.trademaster.demo

import android.app.Activity
import android.os.Bundle
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.Gravity
import android.view.View
import android.widget.*
import kotlin.math.max
import kotlin.math.sin

class MainActivity : Activity() {

    private val navy = Color.rgb(16, 42, 67)
    private val teal = Color.rgb(8, 126, 139)
    private val bg = Color.rgb(245, 248, 250)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showHome()
    }

    private fun showHome() {
        val page = layout()

        page.addView(label("TradeMaster AI", 28f, navy, true))
        page.addView(label("نسخه آزمایشی ۰٫۵ | موتور هوشمند سیگنال", 15f, Color.DKGRAY))
        page.addView(gap())

        addCard(page, "وضعیت سامانه",
            "مشاهده وضعیت و امکانات برنامه", teal) {
            showDetail(
                "وضعیت سامانه",
                "وضعیت برنامه: فعال\n" +
                "حالت اجرا: آزمایشی\n" +
                "اتصال به کارگزاری: برقرار نیست\n" +
                "داده‌های بازار: نمایشی"
            )
        }

        addCard(page, "بورس ایران",
            "نمادها و اطلاعات آزمایشی بورس", navy) {
            showDetail(
                "بورس ایران",
                "شاخص کل: ۲٬۱۸۵٬۴۲۰\n\n" +
                "فولاد: ۳٬۲۴۰\n" +
                "فملی: ۷٬۸۵۰\n" +
                "شپنا: ۲٬۹۸۰\n\n" +
                "توجه: قیمت‌ها ساختگی هستند."
            )
        }

        addCard(page, "بازار فارکس",
            "مشاهده جفت‌ارزهای نمونه", navy) {
            showDetail(
                "بازار فارکس",
                "EUR/USD: 1.0842\n" +
                "GBP/USD: 1.2710\n" +
                "USD/JPY: 149.50\n\n" +
                "این نرخ‌ها واقعی نیستند."
            )
        }

        addCard(page, "سیگنال‌های هوشمند",
            "تحلیل خودکار و تولید سیگنال آزمایشی", teal) {
            showSignals()
        }

        addCard(page, "تحلیل تکنیکال",
            "نمودار قیمت، اندیکاتور RSI و MACD", teal) {
            showTechnical()
        }

        addCard(page, "مدیریت ریسک",
            "محاسبه سرمایه در معرض ریسک",
            Color.rgb(160, 90, 20)) {
            showRisk()
        }

        page.addView(gap())

        page.addView(label(
            "تمام اطلاعات این نسخه آزمایشی هستند. " +
            "اتصال زنده و معامله واقعی غیرفعال است.",
            13f,
            Color.DKGRAY
        ))

        setContentView(ScrollView(this).apply {
            addView(page)
        })
    }

    private fun showDetail(title: String, description: String) {
        val page = layout()

        page.addView(label(title, 25f, navy, true))
        page.addView(gap())
        page.addView(label(description, 18f, Color.DKGRAY))
        page.addView(gap())

        addButton(page, "بازگشت به صفحه اصلی") {
            showHome()
        }

        setContentView(ScrollView(this).apply {
            addView(page)
        })
    }

    // موتور تولید سیگنال
    private fun showSignals() {
        val page = layout()

        page.addView(label(
            "سیگنال‌های هوشمند",
            25f,
            navy,
            true
        ))

        page.addView(label(
            "تحلیل آزمایشی نماد EUR/USD",
            15f,
            Color.DKGRAY
        ))

        page.addView(gap())

        val prices = demoPrices()
        val result = SignalEngine.analyze(prices)

        val signalTitle = when (result.type) {
            SignalType.BUY -> "سیگنال خرید"
            SignalType.SELL -> "سیگنال فروش"
            SignalType.HOLD -> "انتظار برای فرصت مناسب"
        }

        val signalColor = when (result.type) {
            SignalType.BUY -> Color.rgb(20, 130, 75)
            SignalType.SELL -> Color.rgb(190, 55, 55)
            SignalType.HOLD -> Color.rgb(180, 120, 20)
        }

        page.addView(label(
            signalTitle,
            24f,
            signalColor,
            true
        ))

        page.addView(label(
            "امتیاز سیگنال: ${result.score} از ۱۰۰",
            18f,
            navy,
            true
        ))

        page.addView(label(
            "این امتیاز، امتیاز قواعد تحلیلی است و احتمال موفقیت معامله نیست.",
            13f,
            Color.DKGRAY
        ))

        page.addView(gap())

        page.addView(label(
            "اطلاعات تحلیل",
            20f,
            teal,
            true
        ))

        page.addView(label(
            "قیمت ورود پیشنهادی: %.5f".format(result.entryPrice),
            16f,
            Color.DKGRAY
        ))

        page.addView(label(
            "RSI: %.2f".format(result.rsi),
            16f,
            Color.DKGRAY
        ))

        page.addView(label(
            "MACD: %.5f".format(result.macd),
            16f,
            Color.DKGRAY
        ))

        page.addView(label(
            "خط سیگنال MACD: %.5f".format(result.signalLine),
            16f,
            Color.DKGRAY
        ))

        page.addView(gap())

        page.addView(label(
            "مدیریت معامله پیشنهادی",
            20f,
            teal,
            true
        ))

        if (result.stopLoss != null &&
            result.takeProfit != null) {

            page.addView(label(
                "حد ضرر نمونه: %.5f".format(result.stopLoss),
                16f,
                Color.rgb(190, 55, 55)
            ))

            page.addView(label(
                "حد سود نمونه: %.5f".format(result.takeProfit),
                16f,
                Color.rgb(20, 130, 75)
            ))

        } else {
            page.addView(label(
                "به دلیل تأیید نشدن شرایط ورود، حد ضرر و حد سود تعیین نشده است.",
                15f,
                Color.DKGRAY
            ))
        }

        page.addView(gap())

        page.addView(label(
            "دلایل تحلیل",
            20f,
            teal,
            true
        ))

        result.reasons.forEachIndexed { index, reason ->
            page.addView(label(
                "${index + 1}. $reason",
                15f,
                Color.DKGRAY
            ))
        }

        page.addView(gap())

        page.addView(label(
            "توجه: این تحلیل با داده‌های ساختگی انجام شده است. " +
            "امتیاز سیگنال تضمین سود یا احتمال موفقیت نیست. " +
            "هیچ سفارش واقعی ارسال نمی‌شود.",
            13f,
            Color.rgb(160, 90, 20)
        ))

        page.addView(gap())

        addButton(page, "تحلیل مجدد") {
            showSignals()
        }

        addButton(page, "بازگشت به صفحه اصلی") {
            showHome()
        }

        setContentView(ScrollView(this).apply {
            addView(page)
        })
    }

    private fun showRisk() {
        val page = layout()

        page.addView(label("محاسبه‌گر مدیریت ریسک", 24f, navy, true))
        page.addView(label("سرمایه حساب را وارد کن:", 16f, Color.DKGRAY))

        val capital = editField("مثلاً 100000")
        page.addView(capital)

        page.addView(label("درصد ریسک:", 16f, Color.DKGRAY))
        val percent = editField("مثلاً 2")
        page.addView(percent)

        page.addView(label("فاصله حد ضرر:", 16f, Color.DKGRAY))
        val stop = editField("مثلاً 500")
        page.addView(stop)

        val result = label(
            "نتیجه محاسبه اینجا نمایش داده می‌شود.",
            16f,
            teal,
            true
        )

        page.addView(gap())

        addButton(page, "محاسبه ریسک") {
            val c = capital.text.toString().toDoubleOrNull()
            val p = percent.text.toString().toDoubleOrNull()
            val s = stop.text.toString().toDoubleOrNull()

            if (c == null || p == null || s == null ||
                c <= 0 || p <= 0 || p > 100 || s <= 0) {

                result.text = "لطفاً مقادیر معتبر وارد کن."

            } else {
                val riskAmount = c * p / 100
                val position = riskAmount / s

                result.text =
                    "مبلغ ریسک: %.2f\nحجم محاسباتی: %.4f".format(
                        riskAmount,
                        position
                    )
            }
        }

        page.addView(result)
        page.addView(gap())

        page.addView(label(
            "این محاسبه صرفاً آموزشی است و برای معامله واقعی طراحی نشده است.",
            13f,
            Color.DKGRAY
        ))

        addButton(page, "بازگشت به صفحه اصلی") {
            showHome()
        }

        setContentView(ScrollView(this).apply {
            addView(page)
        })
    }

    private fun showTechnical() {
        val page = layout()

        page.addView(label("تحلیل تکنیکال", 25f, navy, true))

        page.addView(label(
            "نماد آزمایشی: EUR/USD  |  بازه: نمونه",
            14f,
            Color.DKGRAY
        ))

        val prices = demoPrices()

        page.addView(label("نمودار قیمت", 19f, teal, true))
        page.addView(LineChartView(prices, teal, 190))

        val rsiValues =
            TechnicalIndicators.calculateRsi(prices, 14)

        val latestRsi = rsiValues.lastOrNull() ?: 50.0

        page.addView(gap())

        page.addView(label(
            "شاخص قدرت نسبی (RSI)",
            19f,
            teal,
            true
        ))

        page.addView(label(
            "مقدار آخر: %.2f  |  محدوده محاسبه: ۰ تا ۱۰۰".format(latestRsi),
            14f,
            Color.DKGRAY
        ))

        page.addView(
            IndicatorChartView(
                rsiValues,
                0.0,
                100.0,
                Color.rgb(160, 90, 20),
                135,
                true
            )
        )

        val macd =
            TechnicalIndicators.calculateMacd(prices)

        val latestMacd = macd.first.lastOrNull() ?: 0.0
        val latestSignal = macd.second.lastOrNull() ?: 0.0

        page.addView(gap())

        page.addView(label(
            "اندیکاتور MACD",
            19f,
            teal,
            true
        ))

        page.addView(label(
            "MACD: %.5f  |  Signal: %.5f".format(
                latestMacd,
                latestSignal
            ),
            14f,
            Color.DKGRAY
        ))

        page.addView(
            IndicatorChartView(
                macd.first,
                null,
                null,
                teal,
                135,
                false
            )
        )

        page.addView(label(
            "توضیح: RSI از تغییرات قیمت و MACD از میانگین‌های نمایی محاسبه شده‌اند.",
            13f,
            Color.DKGRAY
        ))

        page.addView(label(
            "تمام داده‌ها ساختگی و صرفاً برای آزمایش رابط کاربری هستند.",
            13f,
            Color.rgb(160, 90, 20)
        ))

        addButton(page, "بازگشت به صفحه اصلی") {
            showHome()
        }

        setContentView(ScrollView(this).apply {
            addView(page)
        })
    }

    private fun demoPrices(): List<Double> {
        val values = mutableListOf<Double>()

        for (i in 0 until 60) {
            values.add(
                1.0800 +
                i * 0.00022 +
                sin(i * 0.48) * 0.0011 +
                sin(i * 0.17) * 0.0007
            )
        }

        return values
    }

    private inner class LineChartView(
        private val values: List<Double>,
        private val lineColor: Int,
        heightDp: Int
    ) : View(this@MainActivity) {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val chartHeight = heightDp

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            val w = width.toFloat()
            val h = height.toFloat()

            paint.color = Color.WHITE
            canvas.drawRoundRect(
                0f, 0f, w, h, 14f, 14f, paint
            )

            val left = 18f
            val right = w - 18f
            val top = 18f
            val bottom = h - 18f

            paint.color = Color.LTGRAY
            paint.strokeWidth = 1f

            for (i in 0..4) {
                val y = top + (bottom - top) * i / 4f
                canvas.drawLine(left, y, right, y, paint)
            }

            val minV = values.minOrNull() ?: 0.0
            val maxV = values.maxOrNull() ?: 1.0

            val range = (maxV - minV).takeIf {
                it > 0
            } ?: 1.0

            val path = Path()

            values.forEachIndexed { index, value ->
                val x = left +
                    (right - left) * index /
                    max(1, values.size - 1)

                val y = bottom -
                    ((value - minV) / range *
                    (bottom - top)).toFloat()

                if (index == 0) {
                    path.moveTo(x, y)
                } else {
                    path.lineTo(x, y)
                }
            }

            paint.color = lineColor
            paint.strokeWidth = 4f
            paint.style = Paint.Style.STROKE

            canvas.drawPath(path, paint)

            paint.style = Paint.Style.FILL
        }

        override fun onMeasure(
            widthMeasureSpec: Int,
            heightMeasureSpec: Int
        ) {
            val h = (
                chartHeight *
                resources.displayMetrics.density
            ).toInt()

            setMeasuredDimension(
                MeasureSpec.getSize(widthMeasureSpec),
                h
            )
        }
    }

    private inner class IndicatorChartView(
        private val values: List<Double>,
        private val fixedMin: Double?,
        private val fixedMax: Double?,
        private val lineColor: Int,
        heightDp: Int,
        private val showRsiGuides: Boolean
    ) : View(this@MainActivity) {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val chartHeight = heightDp

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            val w = width.toFloat()
            val h = height.toFloat()

            paint.color = Color.WHITE

            canvas.drawRoundRect(
                0f, 0f, w, h, 12f, 12f, paint
            )

            val left = 18f
            val right = w - 18f
            val top = 14f
            val bottom = h - 14f

            val minV = fixedMin ?: (
                values.minOrNull() ?: -1.0
            )

            val maxV = fixedMax ?: (
                values.maxOrNull() ?: 1.0
            )

            val range = (maxV - minV).takeIf {
                it > 0
            } ?: 1.0

            paint.color = Color.LTGRAY
            paint.strokeWidth = 1f

            for (i in 0..2) {
                val y = top +
                    (bottom - top) * i / 2f

                canvas.drawLine(
                    left, y, right, y, paint
                )
            }

            if (showRsiGuides) {
                paint.color = Color.rgb(220, 150, 100)

                val y30 = bottom -
                    ((30.0 - minV) / range *
                    (bottom - top)).toFloat()

                val y70 = bottom -
                    ((70.0 - minV) / range *
                    (bottom - top)).toFloat()

                canvas.drawLine(
                    left, y30, right, y30, paint
                )

                canvas.drawLine(
                    left, y70, right, y70, paint
                )
            }

            val path = Path()

            values.forEachIndexed { index, value ->
                val x = left +
                    (right - left) * index /
                    max(1, values.size - 1)

                val y = bottom -
                    ((value - minV) / range *
                    (bottom - top)).toFloat()

                if (index == 0) {
                    path.moveTo(x, y)
                } else {
                    path.lineTo(x, y)
                }
            }

            paint.color = lineColor
            paint.strokeWidth = 3.5f
            paint.style = Paint.Style.STROKE

            canvas.drawPath(path, paint)

            paint.style = Paint.Style.FILL
        }

        override fun onMeasure(
            widthMeasureSpec: Int,
            heightMeasureSpec: Int
        ) {
            val h = (
                chartHeight *
                resources.displayMetrics.density
            ).toInt()

            setMeasuredDimension(
                MeasureSpec.getSize(widthMeasureSpec),
                h
            )
        }
    }

    private fun layout(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 28, 22, 24)
            setBackgroundColor(bg)
        }
    }

    private fun label(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.RIGHT
            textDirection = View.TEXT_DIRECTION_RTL
            setPadding(0, 9, 0, 9)

            if (bold) {
                setTypeface(
                    typeface,
                    android.graphics.Typeface.BOLD
                )
            }
        }
    }

    private fun gap(): View {
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                1,
                16
            )
        }
    }

    private fun addCard(
        parent: LinearLayout,
        title: String,
        subtitle: String,
        accent: Int,
        action: () -> Unit
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 14, 18, 14)
            setBackgroundColor(Color.WHITE)
            elevation = 3f
            isClickable = true
            isFocusable = true

            addView(label(title, 19f, accent, true))
            addView(label(subtitle, 14f, Color.DKGRAY))

            setOnClickListener {
                action()
            }
        }

        val lp = LinearLayout.LayoutParams(
            -1,
            -2
        )

        lp.bottomMargin = 13

        parent.addView(card, lp)
    }

    private fun editField(hintText: String): EditText {
        return EditText(this).apply {
            hint = hintText
            textSize = 16f

            inputType =
                android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL

            setSingleLine(true)
            gravity = Gravity.RIGHT
        }
    }

    private fun addButton(
        parent: LinearLayout,
        title: String,
        action: () -> Unit
    ) {
        val button = Button(this).apply {
            text = title
            setTextColor(Color.WHITE)
            setBackgroundColor(teal)

            setOnClickListener {
                action()
            }
        }

        val lp = LinearLayout.LayoutParams(
            -1,
            -2
        )

        lp.bottomMargin = 12

        parent.addView(button, lp)
    }
}
