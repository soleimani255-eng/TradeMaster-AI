package com.trademaster.demo

import android.app.Activity
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray

class IranStockScreen(
    private val activity: Activity,
    private val container: LinearLayout,
    private val onBack: () -> Unit
) {
    private val prefs = activity.getSharedPreferences("trademaster_iran_stocks", Activity.MODE_PRIVATE)
    private var selected: IranStockInstrument? = null
    private var statusView: TextView? = null
    private var resultArea: LinearLayout? = null

    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).toInt()

    private fun formatHistoricalDate(value: String): String {
        if (!value.matches(Regex("[0-9]{8}"))) return value
        return try {
            val parser = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).apply {
                isLenient = false
                timeZone = java.util.TimeZone.getTimeZone("Asia/Tehran")
            }
            val position = java.text.ParsePosition(0)
            val date = parser.parse(value, position)
            if (date == null || position.index != value.length) value
            else IranDateFormatter.format(activity, date.time, includeTime = false)
        } catch (_: Exception) { value }
    }

    fun show() {
        container.removeAllViews()
        addText("بازار بورس ایران", 21f, true)
        TradeMasterHelp.add(
            activity, container,
            "جستجوی نماد، مشاهده قیمت و دریافت تاریخچه روزانه از منبع TSETMC. ممکن است داده‌ها با تأخیر منتشر شوند یا دسترسی سرور در بعضی شبکه‌ها محدود باشد. تاریخچه ممکن است تعدیل‌نشده باشد و تحلیل تکنیکال صرفاً غربالگری اولیه است؛ اثر افزایش سرمایه، سود نقدی، صف، دامنه نوسان و نقدشوندگی به‌طور کامل مدل نمی‌شود.",
            "راهنمای بورس و محدودیت داده"
        )
        addText("منبع داده: TSETMC", 12f, color = TradeMasterTheme.secondary(activity))

        val searchInput = EditText(activity).apply {
            hint = "نماد یا نام شرکت؛ مانند فولاد"
            textSize = 16f
            setSingleLine(true)
            TradeMasterTheme.styleInput(activity, this)
        }
        container.addView(searchInput, matchWrap())

        val searchButton = Button(activity).apply {
            text = "جستجوی نماد"
            TradeMasterTheme.styleButton(activity, this)
            setOnClickListener { search(searchInput.text.toString()) }
        }
        container.addView(searchButton, matchWrap())

        statusView = addText("", 14f).apply { visibility = View.GONE }
        resultArea = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        container.addView(resultArea)

        addText("فهرست پیگیری من", 17f, true).tag = "iran-watchlist-heading"
        renderWatchlist()
    }

    private fun search(query: String) {
        statusView?.visibility = View.VISIBLE
        statusView?.text = "در حال جستجوی نمادها..."
        resultArea?.removeAllViews()
        IranStockMarketData.searchSymbols(query) { items, error ->
            if (error != null || items == null) {
                statusView?.text = "جستجو ناموفق بود: ${error ?: "خطای نامشخص"}"
                return@searchSymbols
            }
            resultArea?.removeAllViews()
            if (items.isEmpty()) {
                statusView?.text = "نمادی با این عبارت پیدا نشد."
                return@searchSymbols
            }
            statusView?.text = "${items.size} نتیجه پیدا شد؛ نماد موردنظر را انتخاب کنید."
            items.take(20).forEach { instrument ->
                addButtonTo(
                    resultArea,
                    "${instrument.symbol}  |  ${instrument.name}  |  ${instrument.market}"
                ) { loadInstrument(instrument, true) }
            }
        }
    }

    private fun loadInstrument(instrument: IranStockInstrument, addToWatchlist: Boolean) {
        statusView?.visibility = View.VISIBLE
        selected = instrument
        if (addToWatchlist) saveToWatchlist(instrument)
        statusView?.text = "در حال دریافت قیمت ${instrument.symbol}..."
        resultArea?.removeAllViews()
        addTextTo(resultArea, "${instrument.symbol} — ${instrument.name}", 18f, true)
        addTextTo(resultArea, "شناسه: ${instrument.insCode} | بازار: ${instrument.market}", 12f)
        addTextTo(resultArea, "در حال دریافت اطلاعات قیمت...", 14f)

        IranStockMarketData.fetchQuote(instrument.insCode) { quote, quoteError ->
            if (quoteError != null || quote == null) {
                addTextTo(resultArea, "دریافت قیمت ناموفق بود: ${quoteError ?: "خطای نامشخص"}", 13f,
                    color = TradeMasterTheme.danger(activity))
                statusView?.text = "خطا در دریافت قیمت"
                return@fetchQuote
            }
            resultArea?.removeAllViews()
            addTextTo(resultArea, "${instrument.symbol} — ${instrument.name}", 18f, true)
            addTextTo(resultArea, "بازار: ${instrument.market} | وضعیت نماد: ${quote.state}", 13f)
            addTextTo(resultArea, "آخرین معامله: ${IranStockMarketData.formatRial(quote.lastPrice)} ریال", 16f, true)
            addTextTo(resultArea, "قیمت پایانی: ${IranStockMarketData.formatRial(quote.closingPrice)} ریال", 15f)
            val changeColor = if (quote.changePercent > 0) TradeMasterTheme.success(activity)
                else if (quote.changePercent < 0) TradeMasterTheme.danger(activity) else TradeMasterTheme.secondary(activity)
            addTextTo(
                resultArea,
                "تغییر: ${IranStockMarketData.formatRial(quote.priceChange)} ریال  |  ${String.format(java.util.Locale.US, "%.2f", quote.changePercent)}٪",
                14f,
                color = changeColor
            )
            addTextTo(resultArea, "حجم معاملات: ${String.format(java.util.Locale.US, "%,d", quote.volume)}", 14f)
            addTextTo(resultArea, "ارزش معاملات: ${IranStockMarketData.formatRial(quote.value)} ریال", 14f)
            addTextTo(resultArea, "تعداد معاملات: ${quote.tradeCount}", 14f)
            addTextTo(resultArea, "در حال بررسی تاریخچه روزانه...", 14f)

            IranStockMarketData.fetchDailyHistory(instrument.insCode, 250) { candles, historyError ->
                if (historyError != null || candles == null) {
                    addTextTo(resultArea, "تاریخچه دریافت نشد: ${historyError ?: "خطای نامشخص"}", 13f,
                        color = TradeMasterTheme.warningText(activity))
                } else {
                    addTextTo(resultArea, "تاریخچه معتبر دریافت‌شده: ${candles.size} روز معاملاتی", 14f, true)
                    addTextTo(resultArea, "آخرین تاریخ ثبت‌شده: ${formatHistoricalDate(candles.last().date)}", 13f)
                    addTextTo(resultArea, "قیمت پایانی آخرین روز در تاریخچه: ${IranStockMarketData.formatRial(candles.last().close)} ریال", 13f)
                    resultArea?.let { area ->
                        TradeMasterHelp.add(
                            activity,
                            area,
                            "تاریخچه TSETMC ممکن است تعدیل‌نشده باشد. تحلیل تکنیکال صرفاً غربالگری اولیه است و اثر افزایش سرمایه، سود نقدی، صف، دامنه نوسان و نقدشوندگی را به‌طور کامل مدل نمی‌کند.",
                            "محدودیت‌های تاریخچه و تحلیل"
                        )
                    }
                    val technical = IranStockTechnicalAnalyzer.analyze(instrument, quote, candles)
                    if (technical == null) {
                        addTextTo(resultArea, "تحلیل تکنیکال انجام نشد؛ داده‌های معتبر کافی نبود.", 13f,
                            color = TradeMasterTheme.warningText(activity))
                    } else {
                        val directionName = when (technical.direction) {
                            "bullish" -> "صعودی"
                            "bearish" -> "نزولی"
                            else -> "خنثی"
                        }
                        addTextTo(resultArea, "========== غربالگری تکنیکال روزانه ==========", 16f, true)
                        addTextTo(resultArea, "جهت: $directionName | سیگنال پایه: ${technical.baseSignal}", 14f, true)
                        addTextTo(resultArea, "امتیاز کیفی الگوریتم: ${technical.score} از ۱۰۰ (احتمال سود نیست)", 14f)
                        addTextTo(resultArea, technical.summary, 13f)
                        addTextTo(resultArea,
                            "SMA20: ${IranStockTechnicalAnalyzer.format(technical.sma20)} | SMA50: ${IranStockTechnicalAnalyzer.format(technical.sma50)}\n" +
                            "RSI14: ${IranStockTechnicalAnalyzer.format(technical.rsi)} | MACD: ${IranStockTechnicalAnalyzer.format(technical.macd)} | Signal: ${IranStockTechnicalAnalyzer.format(technical.macdSignal)}\n" +
                            "نسبت حجم به میانگین ۲۰روزه: ${IranStockTechnicalAnalyzer.format(technical.volumeRatio)}\n" +
                            "مومنتوم ۵روزه: ${IranStockTechnicalAnalyzer.format(technical.momentumPercent)}٪", 13f)
                        val aiButton = Button(activity).apply {
                            text = "بازبینی همین تحلیل با هوش مصنوعی"
                            TradeMasterTheme.styleButton(activity, this)
                            setOnClickListener {
                                isEnabled = false
                                addTextTo(resultArea, "در حال ارسال داده‌های واقعی نماد به هوش مصنوعی...", 13f)
                                val aiUrl = activity.getSharedPreferences(
                                    "trademaster_ai_settings", Activity.MODE_PRIVATE
                                ).getString("gateway_url", "")?.trim().orEmpty()
                                if (!aiUrl.startsWith("https://")) {
                                    isEnabled = true
                                    addTextTo(resultArea, "نشانی امن سرویس AI تنظیم نشده است؛ ابتدا از تنظیمات هوش مصنوعی آن را ذخیره کنید.", 13f,
                                        color = TradeMasterTheme.warningText(activity))
                                    return@setOnClickListener
                                }
                                AiOpportunityService.analyze(
                                    aiUrl,
                                    technical.snapshot,
                                    TradeMasterFirebase.tokenProvider
                                ) { review, aiError ->
                                    isEnabled = true
                                    if (review == null) {
                                        addTextTo(resultArea, "بازبینی هوش مصنوعی انجام نشد: ${aiError ?: "خطای نامشخص"}\nتحلیل الگوریتمی بالا بدون تغییر باقی مانده است.", 13f,
                                            color = TradeMasterTheme.warningText(activity))
                                    } else {
                                        val aiDirection = when (review.direction) {
                                            "bullish" -> "صعودی"
                                            "bearish" -> "نزولی"
                                            else -> "خنثی"
                                        }
                                        val priority = when (review.priority) {
                                            "high" -> "بالا"
                                            "medium" -> "متوسط"
                                            else -> "پایین"
                                        }
                                        val details = buildString {
                                            append("========== بازبینی هوش مصنوعی ==========")
                                            append("\nجهت ارزیابی: $aiDirection | اولویت: $priority")
                                            append("\nامتیاز کیفی AI: ${review.strengthScore} از ۱۰۰")
                                            append("\nجمع‌بندی: ${review.summary}")
                                            if (review.bullishFactors.isNotEmpty()) append("\nعوامل مثبت: ${review.bullishFactors.joinToString("؛ ")}")
                                            if (review.bearishFactors.isNotEmpty()) append("\nعوامل منفی: ${review.bearishFactors.joinToString("؛ ")}")
                                            if (review.riskFactors.isNotEmpty()) append("\nریسک‌ها: ${review.riskFactors.joinToString("؛ ")}")
                                            if (review.invalidationConditions.isNotEmpty()) append("\nشرایط بی‌اعتبارشدن: ${review.invalidationConditions.joinToString("؛ ")}")
                                            append("\n\nAI حق ارتقای سیگنال الگوریتمی ضعیف یا اجرای سفارش را ندارد. امتیازها احتمال سود نیستند.")
                                        }
                                        addTextTo(resultArea, details, 13f, color = TradeMasterTheme.text(activity))
                                        ReportCopy.addCopyButton(activity, resultArea ?: return@analyze, { details }, "کپی گزارش بازبینی هوش مصنوعی")
                                    }
                                }
                            }
                        }
                        resultArea?.addView(aiButton, matchWrap())
                    }

                    addTextTo(resultArea, "========== بک‌تست تاریخی ==========", 16f, true)
                    addTextTo(resultArea,
                        "شبیه‌سازی فقط برای بررسی گذشته است و تضمینی برای عملکرد آینده نیست. کارمزد و لغزش قیمت از تنظیمات حرفه‌ای خوانده می‌شوند.",
                        12f, color = TradeMasterTheme.warningText(activity))
                    val capitalInput = EditText(activity).apply {
                        hint = "سرمایه اولیه به ریال"
                        setSingleLine(true)
                        inputType = android.text.InputType.TYPE_CLASS_NUMBER
                        setText("100000000")
                        TradeMasterTheme.styleInput(activity, this)
                    }
                    resultArea?.addView(capitalInput, matchWrap())
                    val backtestButton = Button(activity).apply {
                        text = "اجرای بک‌تست روی تاریخچه دریافتی"
                        TradeMasterTheme.styleButton(activity, this)
                        setOnClickListener {
                            val capitalText = capitalInput.text.toString().trim()
                                .map { ch ->
                                    when (ch) {
                                        in '۰'..'۹' -> ('0'.code + (ch.code - '۰'.code)).toChar()
                                        in '٠'..'٩' -> ('0'.code + (ch.code - '٠'.code)).toChar()
                                        '٬', ',' -> ','
                                        else -> ch
                                    }
                                }.joinToString("").replace(",", "")
                            val capital = capitalText.toDoubleOrNull()
                            if (capital == null || capital <= 0.0) {
                                addTextTo(resultArea, "سرمایه اولیه معتبر وارد کنید.", 13f,
                                    color = TradeMasterTheme.danger(activity))
                                return@setOnClickListener
                            }
                            isEnabled = false
                            addTextTo(resultArea, "بک‌تست در حال اجراست؛ لطفاً صفحه را باز نگه دارید...", 13f)
                            Thread({
                                val settings = TradeMasterProfessionalSettings.load(activity)
                                val result = IranStockBacktester.run(
                                    instrument = instrument,
                                    sourceCandles = candles,
                                    initialCapital = capital,
                                    buyFeePercent = settings.buyFeePercent,
                                    sellFeePercent = settings.sellFeePercent,
                                    slippagePercentPerSide = settings.slippagePercent,
                                    minimumEntryScore = settings.minimumEntryScore
                                )
                                activity.runOnUiThread {
                                    isEnabled = true
                                    if (result == null) {
                                        addTextTo(resultArea, "بک‌تست اجرا نشد؛ داده یا پارامترهای ورودی معتبر نیستند.", 13f,
                                            color = TradeMasterTheme.warningText(activity))
                                    } else {
                                        val report = buildString {
                                            append("سرمایه نهایی: ${IranStockMarketData.formatRial(result.finalCapital)} ریال")
                                            append("\nسود/زیان خالص: ${IranStockMarketData.formatRial(result.netProfit)} ریال")
                                            append("\nبازده: ${String.format(java.util.Locale.US, "%.2f", result.returnPercent)}٪")
                                            append("\nتعداد معاملات: ${result.totalTrades} | برد: ${result.winningTrades} | باخت: ${result.losingTrades}")
                                            append("\nنرخ برد: ${String.format(java.util.Locale.US, "%.1f", result.winRatePercent)}٪")
                                            append("\nProfit Factor: ${result.profitFactor?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "قابل محاسبه نیست"}")
                                            append("\nحداکثر افت سرمایه: ${String.format(java.util.Locale.US, "%.2f", result.maxDrawdownPercent)}٪")
                                            append("\n\nمعاملات اخیر:")
                                            result.trades.takeLast(5).forEach { trade ->
                                                append("\n${formatHistoricalDate(trade.signalDate)} | ورود ${formatHistoricalDate(trade.entryDate)} | خروج ${formatHistoricalDate(trade.exitDate)} | ${trade.exitReason} | سود خالص ${IranStockMarketData.formatRial(trade.netProfit)} ریال")
                                            }
                                            append("\n\nمحدودیت‌ها:")
                                            result.assumptions.forEach { append("\n• $it") }
                                            append("\n\nاین نتیجه بک‌تست تاریخی است، نه توصیه خرید یا تضمین سود.")
                                        }
                                        addTextTo(resultArea, report, 13f)
                                        ReportCopy.addCopyButton(activity, resultArea ?: return@runOnUiThread,
                                            { report }, "کپی گزارش بک‌تست")
                                    }
                                }
                            }, "IranStock-Backtest").start()
                        }
                    }
                    resultArea?.addView(backtestButton, matchWrap())
                }
                statusView?.text = "اطلاعات ${instrument.symbol} دریافت شد."
            }
        }
    }

    private fun saveToWatchlist(instrument: IranStockInstrument) {
        val existing = readWatchlist()
        val updated = (listOf(instrument) + existing.filter { it.insCode != instrument.insCode }).take(30)
        val array = JSONArray()
        updated.forEach { item ->
            array.put(org.json.JSONObject().apply {
                put("insCode", item.insCode)
                put("symbol", item.symbol)
                put("name", item.name)
                put("isin", item.isin)
                put("market", item.market)
            })
        }
        prefs.edit().putString("watchlist", array.toString()).apply()
        renderWatchlist()
    }

    private fun readWatchlist(): List<IranStockInstrument> {
        val raw = prefs.getString("watchlist", null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val code = item.optString("insCode", "")
                val symbol = item.optString("symbol", "")
                if (code.isBlank() || symbol.isBlank()) null else IranStockInstrument(
                    code, symbol, item.optString("name", symbol),
                    item.optString("isin", ""), item.optString("market", "بازار سرمایه")
                )
            }
        } catch (_: Exception) { emptyList() }
    }

    private fun renderWatchlist() {
        val area = container
        val old = area.findViewWithTag<LinearLayout>("iran-watchlist")
        if (old != null) area.removeView(old)
        val list = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            tag = "iran-watchlist"
        }
        val items = readWatchlist()
        if (items.isEmpty()) {
            addTextTo(list, "هنوز نمادی به فهرست پیگیری اضافه نشده است.", 13f)
        } else {
            items.forEach { instrument ->
                addButtonTo(list, "${instrument.symbol} — ${instrument.name}") {
                    loadInstrument(instrument, false)
                }
            }
        }
        val heading = area.findViewWithTag<TextView>("iran-watchlist-heading")
        val insertAt = if (heading != null) area.indexOfChild(heading) + 1 else area.childCount
        area.addView(list, insertAt)
    }

    private fun addText(
        text: String,
        size: Float,
        bold: Boolean = false,
        color: Int = TradeMasterTheme.text(activity)
    ): TextView = TextView(activity).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(dp(8), dp(8), dp(8), dp(8))
        gravity = Gravity.RIGHT
        container.addView(this, matchWrap())
    }

    private fun addTextTo(
        parent: LinearLayout?,
        text: String,
        size: Float,
        bold: Boolean = false,
        color: Int = TradeMasterTheme.text(activity)
    ) {
        if (parent == null) return
        val view = TextView(activity).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            gravity = Gravity.RIGHT
        }
        parent.addView(view, matchWrap())
    }

    private fun addButton(text: String, action: () -> Unit) {
        val button = Button(activity).apply {
            this.text = text
            TradeMasterTheme.styleButton(activity, this)
            setOnClickListener { action() }
        }
        container.addView(button, matchWrap())
    }

    private fun addButtonTo(parent: LinearLayout?, text: String, action: () -> Unit) {
        if (parent == null) return
        val button = Button(activity).apply {
            this.text = text
            textSize = 13f
            setTextColor(TradeMasterTheme.text(activity))
            backgroundTintList = android.content.res.ColorStateList.valueOf(TradeMasterTheme.surface(activity))
            setOnClickListener { action() }
        }
        parent.addView(button, matchWrap())
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(4) }
}
