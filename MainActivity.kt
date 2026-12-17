
package com.trademaster.demo

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.sin

class MainActivity : Activity() {

    private val navy = Color.rgb(16, 42, 67)
    private val teal = Color.rgb(8, 126, 139)
    private val bg = Color.rgb(245, 248, 250)

    private val prefs by lazy {
        getSharedPreferences("trademaster_history", MODE_PRIVATE)
    }

    private val historyKey = "signals"

    data class HistoryItem(
        val timestamp: Long,
        val symbol: String,
        val type: String,
        val score: Int,
        val entry: Double,
        val stopLoss: Double?,
        val takeProfit: Double?,
        val rsi: Double,
        val macd: Double
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showHome()
    }

    private fun showHome() {
        val page = layout()

        page.addView(label("TradeMaster AI", 28f, navy, true))
        page.addView(label("نسخه آزمایشی ۰٫۶ | تاریخچه هوشمند سیگنال‌ها", 15f, Color.DKGRAY))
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

        addCard(page, "تاریخچه سیگنال‌ها",
            "مشاهده تحلیل‌های ذخیره‌شده", navy) {
            showHistory()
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

    // تولید و نمایش سیگنال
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

        val prices = demoPrices()
        val result = SignalEngine.analyze(prices)

        // ذخیره نتیجه تحلیل در تاریخچه
        saveSignal(result)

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

        page.addView(gap())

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
            "این امتیاز، احتمال موفقیت معامله نیست.",
            13f,
            Color.DKGRAY
        ))

        page.addView(gap())

        page.addView(label("اطلاعات تحلیل", 20f, teal, true))

        page.addView(label(
            "نماد: EUR/USD",
            16f,
            Color.DKGRAY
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
                "شرایط ورود تأیید نشده است؛ حد ضرر و حد سود تعیین نشده‌اند.",
                15f,
                Color.DKGRAY
            ))
        }

        page.addView(gap())

        page.addView(label("دلایل تحلیل", 20f, teal, true))

        result.reasons.forEachIndexed { index, reason ->
            page.addView(label(
                "${index + 1}. $reason",
                15f,
                Color.DKGRAY
            ))
        }

        page.addView(gap())

        page.addView(label(
            "این تحلیل با داده‌های ساختگی انجام شده است. " +
            "هیچ سفارش واقعی ارسال نمی‌شود.",
            13f,
            Color.rgb(160, 90, 20)
        ))

        page.addView(gap())

        addButton(page, "تحلیل مجدد و ثبت سیگنال جدید") {
            showSignals()
        }

        addButton(page, "مشاهده تاریخچه سیگنال‌ها") {
            showHistory()
        }

        addButton(page, "بازگشت به صفحه اصلی") {
            showHome()
        }

        setContentView(ScrollView(this).apply {
            addView(page)
        })
    }

    // ذخیره دائمی سیگنال
    private fun saveSignal(result: SignalResult) {
        try {
            val history = getHistory().toMutableList()

            val item = HistoryItem(
                timestamp = System.currentTimeMillis(),
                symbol = "EUR/USD",
                type = result.type.name,
                score = result.score,
                entry = result.entryPrice,
                stopLoss = result.stopLoss,
                takeProfit = result.takeProfit,
                rsi = result.rsi,
                macd = result.macd
            )

            history.add(0, item)

            // محدودیت برای جلوگیری از رشد بیش از حد حافظه
            val limitedHistory = history.take(200)

            val array = JSONArray()

            limitedHistory.forEach { signal ->
                val obj = JSONObject()

                obj.put("timestamp", signal.timestamp)
                obj.put("symbol", signal.symbol)
                obj.put("type", signal.type)
                obj.put("score", signal.score)
                obj.put("entry", signal.entry)
                obj.put("stopLoss", signal.stopLoss ?: JSONObject.NULL)
                obj.put("takeProfit", signal.takeProfit ?: JSONObject.NULL)
                obj.put("rsi", signal.rsi)
                obj.put("macd", signal.macd)

                array.put(obj)
            }

            prefs.edit()
                .putString(historyKey, array.toString())
                .apply()

        } catch (e: Exception) {
            Toast.makeText(
                this,
                "ذخیره سیگنال انجام نشد.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // خواندن تاریخچه ذخیره شده
    private fun getHistory(): List<HistoryItem> {
        val saved = prefs.getString(historyKey, null)
            ?: return emptyList()

        return try {
            val array = JSONArray(saved)
            val items = mutableListOf<HistoryItem>()

            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)

                val stop = if (obj.isNull("stopLoss")) {
                    null
                } else {
                    obj.getDouble("stopLoss")
                }

                val target = if (obj.isNull("takeProfit")) {
                    null
                } else {
                    obj.getDouble("takeProfit")
                }

                items.add(
                    HistoryItem(
                        timestamp = obj.getLong("timestamp"),
                        symbol = obj.getString("symbol"),
                        type = obj.getString("type"),
                        score = obj.getInt("score"),
                        entry = obj.getDouble("entry"),
                        stopLoss = stop,
                        takeProfit = target,
                        rsi = obj.getDouble("rsi"),
                        macd = obj.getDouble("macd")
                    )
                )
            }

            items

        } catch (e: Exception) {
            emptyList()
        }
    }

    // صفحه تاریخچه
    private fun showHistory() {
        val page = layout()

        page.addView(label(
            "تاریخچه سیگنال‌ها",
            25f,
            navy,
            true
        ))

        val history = getHistory()

        page.addView(label(
            "تعداد سیگنال‌های ذخیره‌شده: ${history.size}",
            16f,
            teal,
            true
        ))

        page.addView(gap())

        if (history.isEmpty()) {
            page.addView(label(
                "هنوز سیگنالی ثبت نشده است.",
                17f,
                Color.DKGRAY
            ))

        } else {

            history.forEachIndexed { index, item ->

                val signalName = when (item.type) {
                    "BUY" -> "خرید"
                    "SELL" -> "فروش"
                    else -> "انتظار"
                }

                val signalColor = when (item.type) {
                    "BUY" -> Color.rgb(20, 130, 75)
                    "SELL" -> Color.rgb(190, 55, 55)
                    else -> Color.rgb(180, 120, 20)
                }

                val date = SimpleDateFormat(
                    "yyyy/MM/dd - HH:mm:ss",
                    Locale.getDefault()
                ).format(Date(item.timestamp))

                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(16, 14, 16, 14)
                    setBackgroundColor(Color.WHITE)
                    elevation = 2f

                    addView(label(
                        "سیگنال شماره ${index + 1} | $signalName",
                        18f,
                        signalColor,
                        true
                    ))

                    addView(label(
                        "نماد: ${item.symbol}",
                        15f,
                        Color.DKGRAY
                    ))

                    addView(label(
                        "زمان ثبت: $date",
                        14f,
                        Color.DKGRAY
                    ))

                    addView(label(
                        "امتیاز: ${item.score} از ۱۰۰",
                        15f,
                        navy,
                        true
                    ))

                    addView(label(
                        "قیمت ورود: %.5f".format(item.entry),
                        14f,
                        Color.DKGRAY
                    ))

                    addView(label(
                        "حد ضرر: ${item.stopLoss?.let { "%.5f".format(it) } ?: "تعیین نشده"}",
                        14f,
                        Color.DKGRAY
                    ))

                    addView(label(
                        "حد سود: ${item.takeProfit?.let { "%.5f".format(it) } ?: "تعیین نشده"}",
                        14f,
                        Color.DKGRAY
                    ))

                    addView(label(
                        "RSI: %.2f | MACD: %.5f".format(
                            item.rsi,
                            item.macd
                        ),
                        14f,
                        Color.DKGRAY
                    ))
                }

                val lp = LinearLayout.LayoutParams(
                    -1,
                    -2
                )

                lp.bottomMargin = 14

                page.addView(card, lp)
            }
        }

        page.addView(gap())

        addButton(page, "پاک کردن تمام تاریخچه") {
            confirmClearHistory()
        }

        addButton(page, "بازگشت به صفحه اصلی") {
            showHome()
        }

        setContentView(ScrollView(this).apply {
            addView(page)
        })
    }

    private fun confirmClearHistory() {
        AlertDialog.Builder(this)
            .setTitle("پاک کردن تاریخچه")
            .setMessage(
                "آیا مطمئنی که می‌خواهی تمام سیگنال‌های ذخیره‌شده پاک شوند؟"
            )
            .setPositiveButton("بله، پاک شود") { _, _ ->
                prefs.edit()
                    .remove(historyKey)
                    .apply()

                Toast.makeText(
                    this,
                    "تاریخچه پاک شد.",
                    Toast.LENGTH_SHORT
                ).show()

                showHistory()
            }
            .setNegativeButton("انصراف", null)
            .show()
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
            "این محاسبه صرفاً آموزشی است.",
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
            "نماد آزمایشی: EUR/USD | بازه: نمونه",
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
            "مقدار آخر: %.2f".format(latestRsi),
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
            "MACD: %.5f | Signal: %.5f".format(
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
            "تمام داده‌ها ساختگی و آزمایشی هستند.",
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
            val 
