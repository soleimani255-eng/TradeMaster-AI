
package com.trademaster.demo

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.Build
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

class MainActivity : Activity() {

    private val appVersion = "1.0"
    private val prefsName = "trademaster_history"
    private val historyKey = "signals"

    private lateinit var content: LinearLayout

    private val prices = listOf(
        100.0, 101.0, 99.5, 102.0, 103.0,
        102.5, 104.0, 105.0, 103.5, 106.0,
        107.0, 106.5, 108.0, 109.0, 108.5,
        110.0, 111.0, 109.5, 112.0, 113.0,
        112.5, 114.0, 115.0, 114.0, 116.0,
        117.0, 116.5, 118.0, 119.0, 120.0,
        119.0, 121.0, 122.0, 121.5, 123.0,
        124.0, 123.5, 125.0, 126.0, 127.0
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showHome()
    }

    private fun Int.dp(): Int {
        return (this * resources.displayMetrics.density).toInt()
    }

    // این تابع فقط یک بار در فایل تعریف شده است.
    private fun setupScreen(title: String) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(245, 247, 250))
        }

        // رعایت فضای نوار پایین گوشی و بریدگی صفحه
        root.setOnApplyWindowInsetsListener { view, insets ->
            val bottomInset = if (Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(
                    WindowInsets.Type.navigationBars() or
                        WindowInsets.Type.displayCutout()
                ).bottom
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetBottom
            }

            view.setPadding(0, 0, 0, bottomInset)
            insets
        }

        val header = TextView(this).apply {
            text = "TradeMaster AI | نسخه $appVersion\n$title"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(12.dp(), 18.dp(), 12.dp(), 18.dp())
            setBackgroundColor(Color.rgb(20, 42, 75))
        }

        root.addView(header)

        val scroll = ScrollView(this).apply {
            clipToPadding = false
            isFillViewport = true
        }

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14.dp(), 14.dp(), 14.dp(), 24.dp())
        }

        scroll.addView(content)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val navigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(4.dp(), 6.dp(), 4.dp(), 6.dp())
            setBackgroundColor(Color.WHITE)
        }

        addNavButton(navigation, "خانه") { showHome() }
        addNavButton(navigation, "سیگنال‌ها") { showSignals() }
        addNavButton(navigation, "تاریخچه") { showHistory() }
        addNavButton(navigation, "ریسک") { showRisk() }
        addNavButton(navigation, "معاملات") { showTrades() }

        root.addView(navigation)
        setContentView(root)
        root.requestApplyInsets()
    }

    private fun addNavButton(
        parent: LinearLayout,
        text: String,
        action: () -> Unit
    ) {
        val button = Button(this).apply {
            this.text = text
            textSize = 10f
            setOnClickListener { action() }
        }

        parent.addView(
            button,
            LinearLayout.LayoutParams(0, 48.dp(), 1f)
        )
    }

    fun showHome() {
        setupScreen("داشبورد")

        addCard("وضعیت سامانه", "سامانه در حالت آزمایشی فعال است.")
        addCard("نسخه نرم‌افزار", "TradeMaster AI نسخه $appVersion")

        addCard(
            "قیمت نمونه",
            "آخرین قیمت آزمایشی: ${formatPrice(prices.last())}"
        )

        addCard(
            "نمودار قیمت",
            "نمودار بر اساس داده‌های نمونه رسم شده است."
        )

        content.addView(PriceChartView(prices))

        addActionButton("شروع تحلیل هوشمند") {
            showSignals()
        }

        addActionButton("مشاهده تاریخچه سیگنال‌ها") {
            showHistory()
        }

        addActionButton("مدیریت ریسک و محاسبه حجم") {
            showRisk()
        }

        addActionButton("مدیریت معاملات") {
            showTrades()
        }

        addActionButton("اندیکاتورهای تکنیکال") {
            showTechnical()
        }

        addWarning(
            "توجه: داده‌های این نسخه آزمایشی هستند و به بازار زنده متصل نیستند."
        )
    }

    private fun showTrades() {
        setupScreen("مدیریت معاملات")
        TradeScreen(this, content).show()
    }

    private fun showSignals() {
        setupScreen("تحلیل هوشمند")

        val result = try {
            SignalEngine.analyze(prices)
        } catch (e: Exception) {
            addCard("خطا در تحلیل", e.message ?: "تحلیل انجام نشد.")
            addActionButton("بازگشت به صفحه اصلی") {
                showHome()
            }
            return
        }

        val signalText = when (result.type) {
            SignalType.BUY -> "خرید"
            SignalType.SELL -> "فروش"
            SignalType.HOLD -> "انتظار"
        }

        val signalColor = when (result.type) {
            SignalType.BUY -> Color.rgb(20, 130, 75)
            SignalType.SELL -> Color.rgb(190, 55, 55)
            SignalType.HOLD -> Color.rgb(190, 130, 20)
        }

        val signalView = TextView(this).apply {
            text = "سیگنال فعلی: $signalText\nامتیاز تحلیل: ${result.score} از 100"
            textSize = 21f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(12.dp(), 24.dp(), 12.dp(), 24.dp())
            setBackgroundColor(signalColor)
        }

        content.addView(signalView)

        addCard("قیمت ورود", formatPrice(result.entryPrice))

        addCard(
            "حد ضرر",
            result.stopLoss?.let { formatPrice(it) } ?: "تعیین نشده"
        )

        addCard(
            "حد سود",
            result.takeProfit?.let { formatPrice(it) } ?: "تعیین نشده"
        )

        addCard("RSI", String.format(Locale.US, "%.2f", result.rsi))
        addCard("MACD", String.format(Locale.US, "%.4f", result.macd))

        addCard(
            "خط سیگنال MACD",
            String.format(Locale.US, "%.4f", result.signalLine)
        )

        addCard(
            "دلایل تحلیل",
            result.reasons.joinToString("\n") { "• $it" }
        )

        saveSignal(result)

        addActionButton("تحلیل مجدد") {
            showSignals()
        }

        addActionButton("مشاهده تاریخچه") {
            showHistory()
        }

        addActionButton("ثبت معامله آزمایشی") {
            showTrades()
        }

        addActionButton("بازگشت به صفحه اصلی") {
            showHome()
        }

        addWarning(
            "این نتیجه صرفاً تحلیل داده‌های ساختگی است و سفارش واقعی ارسال نمی‌شود."
        )
    }

    private fun saveSignal(result: SignalResult) {
        val history = getHistory()

        val item = JSONObject().apply {
            put("type", result.type.name)
            put("score", result.score)
            put("entry", result.entryPrice)
            put(
                "date",
                SimpleDateFormat(
                    "yyyy/MM/dd - HH:mm:ss",
                    Locale.getDefault()
                ).format(Date())
            )
        }

        history.put(item)

        while (history.length() > 100) {
            history.remove(0)
        }

        getSharedPreferences(prefsName, MODE_PRIVATE)
            .edit()
            .putString(historyKey, history.toString())
            .apply()
    }

    private fun getHistory(): JSONArray {
        val saved = getSharedPreferences(prefsName, MODE_PRIVATE)
            .getString(historyKey, "[]")

        return try {
            JSONArray(saved)
        } catch (e: Exception) {
            JSONArray()
        }
    }

    private fun showHistory() {
        setupScreen("تاریخچه سیگنال‌ها")

        val history = getHistory()

        if (history.length() == 0) {
            addCard(
                "تاریخچه خالی است",
                "هنوز هیچ سیگنالی ذخیره نشده است. ابتدا تحلیل هوشمند را اجرا کن."
            )
        } else {
            addCard(
                "تعداد سیگنال‌های ذخیره‌شده",
                history.length().toString()
            )

            for (index in history.length() - 1 downTo 0) {
                val item = history.optJSONObject(index) ?: continue

                val type = when (item.optString("type")) {
                    "BUY" -> "خرید"
                    "SELL" -> "فروش"
                    else -> "انتظار"
                }

                val score = item.optInt("score", 0)
                val entry = item.optDouble("entry", 0.0)
                val date = item.optString("date", "نامشخص")

                val details = """
                    نوع سیگنال: $type

                    امتیاز تحلیل: $score از 100

                    قیمت ورود: ${formatPrice(entry)}

                    تاریخ ثبت: $date
                """.trimIndent()

                addCard("سیگنال شماره ${index + 1}", details)
            }

            addActionButton("پاک کردن تمام تاریخچه") {
                confirmClearHistory()
            }
        }

        addActionButton("بازگشت به صفحه اصلی") {
            showHome()
        }
    }

    private fun confirmClearHistory() {
        AlertDialog.Builder(this)
            .setTitle("پاک کردن تاریخچه")
            .setMessage("آیا از حذف تمام سیگنال‌های ذخیره‌شده مطمئن هستید؟")
            .setPositiveButton("بله") { _, _ ->
                getSharedPreferences(prefsName, MODE_PRIVATE)
                    .edit()
                    .remove(historyKey)
                    .apply()
                showHistory()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }
    
    private fun showRisk() {
        setupScreen("مدیریت ریسک و محاسبه حجم")

        addCard(
            "ماشین‌حساب مدیریت ریسک",
            "سرمایه، درصد ریسک، قیمت ورود و حد ضرر را وارد کن."
        )

        val capitalInput = addNumberInput("سرمایه کل حساب", "مثلاً 10000")
        val riskInput = addNumberInput("درصد ریسک هر معامله", "مثلاً 1")
        val entryInput = addNumberInput("قیمت ورود", "مثلاً 100")
        val stopInput = addNumberInput("قیمت حد ضرر", "مثلاً 95")

        val resultContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        content.addView(resultContainer)

        addActionButton("محاسبه حجم مجاز معامله") {

            val capital = capitalInput.text.toString().toDoubleOrNull()
            val riskPercent = riskInput.text.toString().toDoubleOrNull()
            val entry = entryInput.text.toString().toDoubleOrNull()
            val stop = stopInput.text.toString().toDoubleOrNull()

            val error = when {
                capital == null || !capital.isFinite() || capital <= 0.0 ->
                    "سرمایه کل باید عددی بزرگ‌تر از صفر باشد."

                riskPercent == null || !riskPercent.isFinite() ||
                    riskPercent <= 0.0 || riskPercent > 100.0 ->
                    "درصد ریسک باید بیشتر از صفر و حداکثر ۱۰۰ باشد."

                entry == null || !entry.isFinite() || entry <= 0.0 ->
                    "قیمت ورود معتبر نیست."

                stop == null || !stop.isFinite() || stop <= 0.0 ->
                    "قیمت حد ضرر معتبر نیست."

                entry != null && stop != null &&
                    abs(entry - stop) < 0.0000001 ->
                    "قیمت ورود و حد ضرر نباید برابر باشند."

                else -> null
            }

            if (error != null) {
                AlertDialog.Builder(this)
                    .setTitle("اطلاعات نامعتبر")
                    .setMessage(error)
                    .setPositiveButton("متوجه شدم", null)
                    .show()
                return@addActionButton
            }

            val validCapital = capital ?: return@addActionButton
            val validRisk = riskPercent ?: return@addActionButton
            val validEntry = entry ?: return@addActionButton
            val validStop = stop ?: return@addActionButton

            val riskAmount = validCapital * validRisk / 100.0
            val distance = abs(validEntry - validStop)
            val quantity = riskAmount / distance
            val positionValue = quantity * validEntry
            val investedPercent = positionValue / validCapital * 100.0

            val resultText = """
                مبلغ ریسک مجاز: ${formatPrice(riskAmount)}

                فاصله قیمت ورود تا حد ضرر: ${formatPrice(distance)}

                حجم پیشنهادی معامله: ${formatQuantity(quantity)}

                ارزش کل معامله: ${formatPrice(positionValue)}

                درصد سرمایه درگیر: ${formatNumber(investedPercent)}٪
            """.trimIndent()

            resultContainer.removeAllViews()

            addCardTo(
                resultContainer,
                "نتیجه محاسبه",
                resultText
            )

            val warning = if (positionValue > validCapital) {
                "هشدار: ارزش معامله از سرمایه حساب بیشتر است. " +
                    "برای اجرای واقعی باید اهرم، وجه تضمین و محدودیت‌های بازار بررسی شوند."
            } else {
                "محاسبه انجام شد. این نتیجه صرفاً بر اساس اطلاعات واردشده است."
            }

            addCardTo(resultContainer, "وضعیت", warning)
        }

        addActionButton("پاک کردن ورودی‌ها") {
            capitalInput.setText("")
            riskInput.setText("")
            entryInput.setText("")
            stopInput.setText("")
            resultContainer.removeAllViews()
        }

        addWarning(
            "این ابزار هزینه کارمزد، لغزش قیمت، گپ بازار و اهرم را محاسبه نمی‌کند. " +
                "نتیجه آن سفارش معاملاتی نیست."
        )

        addActionButton("بازگشت به صفحه اصلی") {
            showHome()
        }
    }

    private fun addNumberInput(
        title: String,
        hintText: String
    ): EditText {
        val label = TextView(this).apply {
            text = title
            textSize = 15f
            setTextColor(Color.rgb(25, 55, 90))
            setPadding(2.dp(), 10.dp(), 2.dp(), 5.dp())
        }

        content.addView(label)

        val input = EditText(this).apply {
            hint = hintText
            textSize = 16f
            inputType =
                InputType.TYPE_CLASS_NUMBER or
                    InputType.TYPE_NUMBER_FLAG_DECIMAL or
                    InputType.TYPE_NUMBER_FLAG_SIGNED
            setSingleLine(true)
            setPadding(12.dp(), 10.dp(), 12.dp(), 10.dp())
            setBackgroundColor(Color.WHITE)
        }

        content.addView(
            input,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                54.dp()
            )
        )

        return input
    }

    private fun addCardTo(
        parent: LinearLayout,
        title: String,
        message: String
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16.dp(), 14.dp(), 16.dp(), 14.dp())
            setBackgroundColor(Color.WHITE)
        }

        val heading = TextView(this).apply {
            text = title
            textSize = 17f
            setTextColor(Color.rgb(25, 55, 90))
        }

        val body = TextView(this).apply {
            text = message
            textSize = 14f
            setTextColor(Color.rgb(55, 65, 75))
            setPadding(0, 8.dp(), 0, 0)
        }

        card.addView(heading)
        card.addView(body)

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        params.setMargins(0, 0, 0, 12.dp())
        parent.addView(card, params)
    }

    private fun formatQuantity(value: Double): String {
        return String.format(Locale.US, "%.4f", value)
    }

    private fun formatNumber(value: Double): String {
        return String.format(Locale.US, "%.2f", value)
    }

    private fun showTechnical() {
        setupScreen("اندیکاتورهای تکنیکال")

        val rsiValues =
            TechnicalIndicators.calculateRsi(prices, 14)

        val macdData =
            TechnicalIndicators.calculateMacd(prices)

        if (
            rsiValues.isEmpty() ||
            macdData.first.isEmpty() ||
            macdData.second.isEmpty()
        ) {
            addCard(
                "داده کافی نیست",
                "برای محاسبه اندیکاتورها داده بیشتری لازم است."
            )
        } else {
            addCard(
                "RSI",
                String.format(Locale.US, "%.2f", rsiValues.last())
            )

            addCard(
                "MACD",
                String.format(Locale.US, "%.4f", macdData.first.last())
            )

            addCard(
                "خط سیگنال",
                String.format(Locale.US, "%.4f", macdData.second.last())
            )

            addCard(
                "توضیح",
                "RSI برای بررسی قدرت حرکت قیمت و MACD برای بررسی روند و شتاب حرکت استفاده می‌شود."
            )

            content.addView(
                IndicatorChartView(rsiValues, "نمودار RSI")
            )

            content.addView(
                IndicatorChartView(macdData.first, "نمودار MACD")
            )
        }

        addActionButton("بازگشت به صفحه اصلی") {
            showHome()
        }
    }

    private fun addCard(title: String, message: String) {
        addCardTo(content, title, message)
    }

    private fun addWarning(message: String) {
        val warning = TextView(this).apply {
            text = message
            textSize = 13f
            setTextColor(Color.rgb(130, 75, 10))
            setPadding(12.dp(), 14.dp(), 12.dp(), 14.dp())
            setBackgroundColor(Color.rgb(255, 242, 215))
        }

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        params.setMargins(0, 8.dp(), 0, 12.dp())
        content.addView(warning, params)
    }

    private fun addActionButton(
        text: String,
        action: () -> Unit
    ) {
        val button = Button(this).apply {
            this.text = text
            setOnClickListener { action() }
        }

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        params.setMargins(0, 4.dp(), 0, 8.dp())
        content.addView(button, params)
    }

    private fun formatPrice(value: Double): String {
        return String.format(Locale.US, "%.2f", value)
    }
    
    private inner class PriceChartView(
        private val values: List<Double>
    ) : View(this@MainActivity) {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        init {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                220.dp()
            )
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            val w = width.toFloat()
            val h = height.toFloat()

            canvas.drawColor(Color.WHITE)

            if (values.size < 2) return

            val minValue = values.minOrNull() ?: return
            val maxValue = values.maxOrNull() ?: return
            val range = max(maxValue - minValue, 0.0001)

            val left = 35f
            val right = w - 20f
            val top = 25f
            val bottom = h - 30f

            paint.color = Color.LTGRAY
            paint.strokeWidth = 1f
            paint.style = Paint.Style.STROKE

            for (i in 0..4) {
                val y = top + (bottom - top) * i / 4f
                canvas.drawLine(left, y, right, y, paint)
            }

            val path = Path()

            values.forEachIndexed { index, value ->
                val x = left +
                    (right - left) * index / (values.size - 1).toFloat()

                val y = bottom -
                    ((value - minValue) / range).toFloat() *
                    (bottom - top)

                if (index == 0) {
                    path.moveTo(x, y)
                } else {
                    path.lineTo(x, y)
                }
            }

            paint.color = Color.rgb(20, 110, 190)
            paint.strokeWidth = 4f
            paint.style = Paint.Style.STROKE
            canvas.drawPath(path, paint)

            paint.style = Paint.Style.FILL
            paint.color = Color.rgb(20, 42, 75)
            paint.textSize = 11.dp().toFloat()

            canvas.drawText(
                "قیمت: ${formatPrice(maxValue)}",
                left,
                18f,
                paint
            )

            canvas.drawText(
                formatPrice(minValue),
                left,
                h - 5f,
                paint
            )
        }
    }

    private inner class IndicatorChartView(
        private val values: List<Double>,
        private val chartTitle: String
    ) : View(this@MainActivity) {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        init {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                190.dp()
            )
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            val w = width.toFloat()
            val h = height.toFloat()

            canvas.drawColor(Color.WHITE)

            if (values.size < 2) return

            val minValue = values.minOrNull() ?: return
            val maxValue = values.maxOrNull() ?: return
            val range = max(maxValue - minValue, 0.0001)

            val left = 35f
            val right = w - 15f
            val top = 35f
            val bottom = h - 25f

            paint.color = Color.LTGRAY
            paint.strokeWidth = 1f
            paint.style = Paint.Style.STROKE

            for (i in 0..3) {
                val y = top + (bottom - top) * i / 3f
                canvas.drawLine(left, y, right, y, paint)
            }

            val path = Path()

            values.forEachIndexed { index, value ->
                val x = left +
                    (right - left) * index / (values.size - 1).toFloat()

                val y = bottom -
                    ((value - minValue) / range).toFloat() *
                    (bottom - top)

                if (index == 0) {
                    path.moveTo(x, y)
                } else {
                    path.lineTo(x, y)
                }
            }

            paint.color = Color.rgb(220, 125, 35)
            paint.strokeWidth = 3f
            paint.style = Paint.Style.STROKE
            canvas.drawPath(path, paint)

            paint.style = Paint.Style.FILL
            paint.color = Color.rgb(25, 55, 90)
            paint.textSize = 13.dp().toFloat()

            canvas.drawText(
                chartTitle,
                left,
                22f,
                paint
            )

            paint.textSize = 10.dp().toFloat()

            canvas.drawText(
                String.format(Locale.US, "%.2f", maxValue),
                left,
                bottom - (bottom - top) * 0.9f,
                paint
            )

            canvas.drawText(
                String.format(Locale.US, "%.2f", minValue),
                left,
                bottom,
                paint
            )
        }
    }
}
