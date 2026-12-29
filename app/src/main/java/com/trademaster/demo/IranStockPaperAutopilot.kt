package com.trademaster.demo

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.floor

data class IranPaperCycleResult(
    val report: String,
    val analyses: List<IranStockTechnicalAnalysis>,
    val openedTrades: Int,
    val closedTrades: Int
)

/**
 * Daily Iranian-stock scanner and isolated paper-trading ledger.
 * It never calls a broker and never mutates the user's real portfolio ledger.
 */
object IranStockPaperAutopilot {
    private const val PREFS = "iran_stock_paper_autopilot_v1"
    private const val LEDGER = "ledger"
    private val main = Handler(Looper.getMainLooper())
    private val cycleAdmission = PaperCycleAdmission()
    private val paperControl = PaperControlCoordinator()
    private val ledgerLock = Any()

    fun runCycle(context: Context, callback: (IranPaperCycleResult?, String?) -> Unit) {
        val settings = IranPortfolioAutomationStore.load(context)
        if (!settings.settingsSaved) {
            callback(null, "ابتدا محدودیت‌های پرتفوی را ذخیره کنید.")
            return
        }
        val symbols = settings.allowedSymbols.split(',', '،')
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter { it.isNotBlank() }.distinct().take(20)
        if (symbols.isEmpty()) {
            callback(null, "فهرست نمادهای مجاز خالی است؛ نمادها را در تنظیمات وارد کنید.")
            return
        }

        if (!cycleAdmission.tryStart()) {
            callback(null, "یک چرخه پایش دیگر در حال اجراست؛ کمی بعد دوباره تلاش کنید.")
            return
        }
        Thread({
            try {
                val pool = Executors.newFixedThreadPool(4)
                val completion = java.util.concurrent.ExecutorCompletionService<IranStockTechnicalAnalysis?>(pool)
                symbols.forEach { symbol ->
                    completion.submit(java.util.concurrent.Callable<IranStockTechnicalAnalysis?> { analyzeSymbol(symbol) })
                }
                // Collect in completion order under one global deadline. This avoids
                // waiting behind one slow symbol while other symbols have finished.
                val deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(120)
                val collected = ArrayList<IranStockTechnicalAnalysis>()
                var completedTasks = 0
                try {
                    while (completedTasks < symbols.size && !cycleAdmission.isStopRequested()) {
                        val remaining = deadlineNanos - System.nanoTime()
                        if (remaining <= 0L) break
                        val finished = completion.poll(
                            minOf(remaining, TimeUnit.SECONDS.toNanos(1)),
                            TimeUnit.NANOSECONDS
                        ) ?: continue
                        completedTasks++
                        try {
                            finished.get()?.let { collected.add(it) }
                        } catch (_: Exception) {
                            // Skip a failed symbol without blocking the remaining scan.
                        }
                    }
                } finally {
                    pool.shutdownNow()
                    // Do not immediately start another cycle while timed-out HTTP
                    // workers are still unwinding their bounded network requests.
                    try { pool.awaitTermination(40, TimeUnit.SECONDS) }
                    catch (_: InterruptedException) { Thread.currentThread().interrupt() }
                }
                if (cycleAdmission.isStopRequested()) throw IllegalStateException("چرخه پایش توسط سیستم یا کاربر متوقف شد.")
                if (System.nanoTime() >= deadlineNanos) {
                    throw IllegalStateException("مهلت ۱۲۰ ثانیه‌ای پایش تمام شد؛ برای جلوگیری از تصمیم‌گیری با بررسی ناقص، هیچ معامله‌ای انجام نشد.")
                }
                val analyses = collected
                if (analyses.isEmpty()) {
                    throw IllegalStateException("برای هیچ‌یک از نمادها داده تازه و معتبر دریافت نشد.")
                }
                val trading = if (isPaperEnabled(context) && !IranPortfolioAutomationStore.load(context).emergencyStop) {
                    applyPaperRules(context, analyses, settings)
                } else {
                    Pair(0, 0)
                }
                val report = buildString {
                    append("چرخه پایش بورس ایران\n")
                    append("زمان گزارش: ${IranDateFormatter.format(context, System.currentTimeMillis())}\n")
                    append("نمادهای بررسی‌شده: ${analyses.size} از ${symbols.size}\n")
                    append("معاملات آزمایشی جدید: ${trading.first}\n")
                    append("معاملات آزمایشی بسته‌شده: ${trading.second}\n\n")
                    analyses.sortedByDescending { it.score }.forEach { a ->
                        val direction = when (a.baseSignal) {
                            "BUY" -> "خرید"
                            "SELL" -> "فروش"
                            else -> "انتظار"
                        }
                        append("${a.snapshot.symbol}: $direction | امتیاز ${a.score}/100 | قیمت ${IranStockMarketData.formatRial(a.latestPrice)} ریال\n")
                        append("${a.summary}\n\n")
                    }
                    append("این گزارش بر پایه داده‌های روزانه است؛ امتیاز، احتمال سود نیست. معاملات فقط شبیه‌سازی‌اند. کارمزد و لغزش قیمت با نرخ‌های فرضی مدل شده و وجوه فروش پس از T+2 روز کاری آزاد می‌شوند؛ تعطیلات رسمی در تقویم تسویه لحاظ نشده‌اند.")
                }
                main.post { callback(IranPaperCycleResult(report, analyses, trading.first, trading.second), null) }
            } catch (e: Exception) {
                main.post { callback(null, e.message ?: "اجرای پایش ناموفق بود.") }
            } finally {
                cycleAdmission.finish()
            }
        }, "IranStock-PaperAutopilot").start()
    }

    private fun <T> await(timeoutSeconds: Long = 30, start: ((T?, String?) -> Unit) -> Unit): T {
        val latch = CountDownLatch(1)
        var value: T? = null
        var error: String? = null
        start { result, message -> value = result; error = message; latch.countDown() }
        if (!latch.await(timeoutSeconds, TimeUnit.SECONDS)) {
            throw IllegalStateException("دریافت اطلاعات بازار بیش از حد طول کشید.")
        }
        return value ?: throw IllegalStateException(error ?: "داده بازار دریافت نشد.")
    }

    private fun analyzeSymbol(symbol: String): IranStockTechnicalAnalysis? {
        return try {
            val matches = await<List<IranStockInstrument>> { IranStockMarketData.searchSymbols(symbol, it) }
            // Never substitute a similar ticker: a fuzzy fallback could paper-trade
            // the wrong security when search results contain multiple instruments.
            val instrument = matches.firstOrNull { it.symbol.equals(symbol, true) }
                ?: return null
            val quote = await<IranStockQuote> { IranStockMarketData.fetchQuote(instrument.insCode, it) }
            val candles = await<List<IranStockCandle>>(40) {
                IranStockMarketData.fetchDailyHistory(instrument.insCode, 120, it)
            }
            IranStockTechnicalAnalyzer.analyze(instrument, quote, candles)
        } catch (_: Exception) { null }
    }

    fun cancelCurrentCycle() {
        cycleAdmission.requestStop()
    }

    /**
     * Raise the cooperative stop before waiting for the ledger lock. An
     * in-flight ledger transaction observes the request before another entry.
     */
    fun emergencyStop(context: Context): Boolean = paperControl.stop {
        cancelCurrentCycle()
        val saved = synchronized(ledgerLock) {
            val automationSaved = context.getSharedPreferences(
                "iran_portfolio_autopilot_v1", Context.MODE_PRIVATE
            ).edit().putBoolean("emergency_stop", true).commit()
            val paperSaved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean("enabled", false).commit()
            automationSaved && paperSaved
        }
        IranStockPaperScheduler.cancel(context)
        saved
    }

    private fun isPaperEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", false)

    fun enablePaper(context: Context): Boolean = paperControl.enable {
        val settings = IranPortfolioAutomationStore.load(context)
        if (!settings.settingsSaved) return@enable false
        val current = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val existing = current.getString(LEDGER, null)
        if (existing.isNullOrBlank()) {
            val capital = IranPortfolioManager.summary(context).totalAssets
            if (!capital.isFinite() || capital <= 0.0) return@enable false
            val ledger = JSONObject()
                .put("cash", capital)
                .put("start_equity", capital)
                .put("day", today())
                .put("trades_today", 0)
                .put("positions", JSONArray())
                .put("history", JSONArray())
                .put("pending_settlements", JSONArray())
            if (!current.edit().putString(LEDGER, ledger.toString()).commit()) return@enable false
        }
        val armed = context.getSharedPreferences("iran_portfolio_autopilot_v1", Context.MODE_PRIVATE)
            .edit().putBoolean("emergency_stop", false).commit()
        if (!armed) return@enable false
        val enabled = current.edit().putBoolean("enabled", true).commit()
        if (!enabled) return@enable false
        // The in-memory stop latch is cleared only by this explicit user re-arm,
        // never by a later scan cycle attempting to start.
        if (!cycleAdmission.resume()) {
            current.edit().putBoolean("enabled", false).commit()
            context.getSharedPreferences("iran_portfolio_autopilot_v1", Context.MODE_PRIVATE)
                .edit().putBoolean("emergency_stop", true).commit()
            cycleAdmission.requestStop()
            return@enable false
        }
        val scheduled = IranStockPaperScheduler.schedule(context)
        if (!scheduled) {
            current.edit().putBoolean("enabled", false).commit()
            context.getSharedPreferences("iran_portfolio_autopilot_v1", Context.MODE_PRIVATE)
                .edit().putBoolean("emergency_stop", true).commit()
            cycleAdmission.requestStop()
            return@enable false
        }
        true
    }

    fun disablePaper(context: Context) = paperControl.stop {
        cancelCurrentCycle()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean("enabled", false).commit()
        IranStockPaperScheduler.cancel(context)
    }

    private fun today(): String = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Tehran") }.format(Date())

    private fun applyPaperRules(
        context: Context,
        analyses: List<IranStockTechnicalAnalysis>,
        settings: IranPortfolioAutomationSettings
    ): Pair<Int, Int> = synchronized(ledgerLock) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val professional = TradeMasterProfessionalSettings.load(context)
        val ledger = JSONObject(prefs.getString(LEDGER, "{}") ?: "{}")
        var cash = ledger.optDouble("cash", 0.0)
        val positions = ledger.optJSONArray("positions") ?: JSONArray()
        val history = ledger.optJSONArray("history") ?: JSONArray()
        val pending = ledger.optJSONArray("pending_settlements") ?: JSONArray()
        val pendingRecords = (0 until pending.length()).map { index ->
            val item = pending.optJSONObject(index)
                ?: throw IllegalStateException("رکورد تسویه ناقص است؛ دفتر معاملات باید بررسی شود.")
            PaperPendingSettlement(
                netAmount = item.optDouble("net_amount", Double.NaN),
                settlesAtMillis = item.optLong("settles_at", 0L),
                symbol = item.optString("symbol", ""),
                grossAmount = if (item.has("gross_amount")) item.optDouble("gross_amount", Double.NaN) else null,
                fee = if (item.has("fee")) item.optDouble("fee", Double.NaN) else null
            )
        }
        val settlement = PaperLedgerAccounting.settle(
            availableCash = cash,
            pending = pendingRecords,
            nowMillis = System.currentTimeMillis()
        ) ?: throw IllegalStateException("دفتر تسویه دارای مبلغ یا زمان نامعتبر است؛ معامله جدید انجام نشد.")
        cash = settlement.availableCash
        val settledAmount = settlement.settledAmount
        val unsettled = JSONArray().apply {
            settlement.pending.forEach { item ->
                put(JSONObject()
                    .put("symbol", item.symbol)
                    .put("net_amount", item.netAmount)
                    .put("settles_at", item.settlesAtMillis)
                    .apply {
                        item.grossAmount?.let { put("gross_amount", it) }
                        item.fee?.let { put("fee", it) }
                    })
            }
        }
        var tradesToday = if (ledger.optString("day") == today()) ledger.optInt("trades_today", 0) else 0
        var startEquity = if (ledger.optString("day") == today()) ledger.optDouble("start_equity", cash) else cash
        var closed = 0
        var opened = 0

        // Mark-to-market and risk exits are processed before any new entry.
        val current = analyses.associateBy { it.snapshot.symbol.uppercase(Locale.ROOT) }
        val retained = JSONArray()
        for (i in 0 until positions.length()) {
            val p = positions.optJSONObject(i) ?: continue
            val symbol = p.optString("symbol")
            val analysis = current[symbol.uppercase(Locale.ROOT)]
            val price = analysis?.latestPrice ?: p.optDouble("last", p.optDouble("entry"))
            p.put("last", price)
            val qty = p.optDouble("qty")
            val entry = p.optDouble("entry")
            val stop = p.optDouble("stop")
            val target = p.optDouble("target")
            val bearish = analysis?.let { it.baseSignal == "SELL" && it.score >= 65 } == true
            val canManage = !cycleAdmission.isStopRequested() && isPaperEnabled(context) &&
                !IranPortfolioAutomationStore.load(context).emergencyStop
            val exit = canManage && (price <= stop || price >= target || bearish)
            if (exit && qty > 0.0 && price > 0.0) {
                val sellFill = IranPaperExecutionModel.sellFill(context, price)
                val grossProceeds = qty * sellFill
                val sellFee = IranPaperExecutionModel.fee(grossProceeds, IranPaperExecutionModel.sellFeeRate(context))
                val netProceeds = PaperLedgerAccounting.netSaleProceeds(grossProceeds, sellFee)
                    ?: throw IllegalStateException("محاسبه خالص وجوه فروش نامعتبر است؛ دفتر معاملات ذخیره نشد.")
                val entryGross = p.optDouble("entry_gross", entry * qty)
                val entryFee = p.optDouble("entry_fee", 0.0)
                val dueAt = IranPaperExecutionModel.settlementDueAt(System.currentTimeMillis())
                unsettled.put(JSONObject()
                    .put("symbol", symbol)
                    .put("net_amount", netProceeds)
                    .put("settles_at", dueAt)
                    .put("gross_amount", grossProceeds)
                    .put("fee", sellFee))
                history.put(JSONObject()
                    .put("symbol", symbol).put("qty", qty)
                    .put("reference_entry", p.optDouble("reference_entry", entry))
                    .put("entry", entry).put("entry_gross", entryGross)
                    .put("entry_fee", entryFee).put("exit_reference", price)
                    .put("exit", sellFill).put("exit_gross", grossProceeds)
                    .put("exit_fee", sellFee)
                    .put("pnl", PaperLedgerAccounting.netRealizedPnl(
                        entryGross = entryGross,
                        entryFee = entryFee,
                        exitGross = grossProceeds,
                        exitFee = sellFee
                    ) ?: throw IllegalStateException("محاسبه سود و زیان خالص معامله نامعتبر است."))
                    .put("settlement_due", dueAt)
                    .put("closed_at", System.currentTimeMillis()))
                tradesToday++
                closed++
            } else retained.put(p)
        }

        fun calculateEquity(): Double {
            var value = cash + (0 until unsettled.length()).sumOf { i ->
                unsettled.optJSONObject(i)?.optDouble("net_amount") ?: 0.0
            }
            for (i in 0 until retained.length()) {
                val p = retained.optJSONObject(i) ?: continue
                val markedGross = p.optDouble("qty") * IranPaperExecutionModel.sellFill(context, p.optDouble("last"))
                val markedFee = IranPaperExecutionModel.fee(markedGross, IranPaperExecutionModel.sellFeeRate(context))
                value += (markedGross - markedFee).coerceAtLeast(0.0)
            }
            return value
        }
        var equity = calculateEquity()
        if (ledger.optString("day") != today()) startEquity = equity
        var dailyDrawdown = IranBacktestMath.drawdownPercent(startEquity, equity) ?: 100.0
        var dailyLimitReached = dailyDrawdown >= settings.dailyLossLimitPercent

        if (!dailyLimitReached && tradesToday < settings.maxDailyTrades &&
            retained.length() < settings.maxConcurrentPositions) {
            for (analysis in analyses.sortedByDescending { it.score }) {
                if (cycleAdmission.isStopRequested() || !isPaperEnabled(context) ||
                    IranPortfolioAutomationStore.load(context).emergencyStop ||
                    tradesToday >= settings.maxDailyTrades ||
                    retained.length() >= settings.maxConcurrentPositions) break
                val symbol = analysis.snapshot.symbol.uppercase(Locale.ROOT)
                if (analysis.baseSignal != "BUY" || analysis.score < professional.minimumEntryScore) continue
                if ((0 until retained.length()).any { retained.optJSONObject(it)?.optString("symbol") == symbol }) continue
                val allow = settings.allowedSymbols.split(',', '،').map { it.trim().uppercase(Locale.ROOT) }
                if (symbol !in allow) continue
                val referencePrice = analysis.latestPrice
                val price = IranPaperExecutionModel.buyFill(context, referencePrice)
                val stop = price * 0.965
                val target = price * 1.07
                val feeRate = IranPaperExecutionModel.buyFeeRate(context)
                val sellFeeRate = IranPaperExecutionModel.sellFeeRate(context)
                val slippageRate = IranPaperExecutionModel.slippageRate(context)
                val openStopRisk = (0 until retained.length()).sumOf { idx ->
                    val p = retained.optJSONObject(idx) ?: return@sumOf 0.0
                    IranBacktestMath.positionStopRisk(
                        quantity = p.optDouble("qty"),
                        currentPrice = p.optDouble("last"),
                        stopPrice = p.optDouble("stop"),
                        sellFeeRate = sellFeeRate,
                        slippageRatePerSide = slippageRate
                    ) ?: Double.POSITIVE_INFINITY
                }
                val remainingRiskBudget = IranBacktestMath.remainingDailyRiskBudget(
                    startEquity = startEquity,
                    currentEquity = equity,
                    dailyLossLimitPercent = settings.dailyLossLimitPercent,
                    openStopRisk = openStopRisk
                ) ?: 0.0
                val allowedRiskPercent = minOf(
                    settings.riskPerTradePercent,
                    if (equity > 0.0) remainingRiskBudget / equity * 100.0 else 0.0
                )
                val riskSizing = IranBacktestMath.sizePosition(
                    cash = equity,
                    riskPercent = allowedRiskPercent,
                    entryPrice = price,
                    stopPrice = stop,
                    buyFeeRate = feeRate,
                    sellFeeRate = sellFeeRate,
                    slippageRatePerSide = slippageRate
                ) ?: continue
                val riskSizedValue = riskSizing.quantity * price
                if (!riskSizedValue.isFinite() || riskSizedValue <= 0.0) continue
                val maxBySymbol = equity * settings.maxSingleSymbolPercent / 100.0
                val maxTotal = equity * settings.maxCapitalUsagePercent / 100.0
                val used = (0 until retained.length()).sumOf { idx ->
                    val p = retained.optJSONObject(idx) ?: return@sumOf 0.0
                    p.optDouble("qty") * p.optDouble("last")
                }
                val allocation = minOf(riskSizedValue, maxBySymbol, maxTotal - used, cash / (1.0 + feeRate))
                val qty = floor(allocation / (price * (1.0 + feeRate)))
                if (!qty.isFinite() || qty < 1.0) continue
                val value = qty * price
                val buyFee = IranPaperExecutionModel.fee(value, feeRate)
                val cashAfterBuy = PaperLedgerAccounting.cashAfterPurchase(
                    availableCash = cash,
                    grossAmount = value,
                    fee = buyFee
                ) ?: continue
                cash = cashAfterBuy
                retained.put(JSONObject()
                    .put("symbol", symbol).put("qty", qty).put("entry", price)
                    .put("entry_gross", value).put("entry_fee", buyFee)
                    .put("buy_fee_rate", feeRate)
                    .put("reference_entry", referencePrice)
                    .put("stop", stop).put("target", target).put("last", price)
                    .put("opened_at", System.currentTimeMillis()))
                tradesToday++
                opened++
                // Revalue after every entry so execution costs can stop further entries
                // in the same scan cycle, rather than waiting for the next scheduled run.
                equity = calculateEquity()
                dailyDrawdown = IranBacktestMath.drawdownPercent(startEquity, equity) ?: 100.0
                dailyLimitReached = dailyDrawdown >= settings.dailyLossLimitPercent
                if (dailyLimitReached) break
            }
        }

        val updated = JSONObject()
            .put("cash", cash)
            .put("start_equity", startEquity)
            .put("day", today())
            .put("trades_today", tradesToday)
            .put("positions", retained)
            .put("history", history)
            .put("pending_settlements", unsettled)
            .put("daily_loss_limit_reached", dailyLimitReached)
            .put("last_settled_amount", settledAmount)
        check(prefs.edit().putString(LEDGER, updated.toString()).commit()) {
            "ذخیره دفتر معاملات آزمایشی ناموفق بود؛ تغییرات اعمال نشد."
        }
        Pair(opened, closed)
    }

    fun paperSummary(context: Context): String {
        val ledger = JSONObject(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(LEDGER, "{}") ?: "{}")
        if (ledger.length() == 0) return "حساب شبیه‌سازی هنوز ساخته نشده است."
        val positions = ledger.optJSONArray("positions") ?: JSONArray()
        val history = ledger.optJSONArray("history") ?: JSONArray()
        val cash = ledger.optDouble("cash", 0.0)
        val marketValue = (0 until positions.length()).sumOf { i ->
            val p = positions.optJSONObject(i) ?: return@sumOf 0.0
            val gross = p.optDouble("qty") * IranPaperExecutionModel.sellFill(context, p.optDouble("last"))
            (gross - IranPaperExecutionModel.fee(gross, IranPaperExecutionModel.sellFeeRate(context))).coerceAtLeast(0.0)
        }
        val pending = ledger.optJSONArray("pending_settlements") ?: JSONArray()
        val pendingValue = (0 until pending.length()).sumOf { i ->
            pending.optJSONObject(i)?.optDouble("net_amount") ?: 0.0
        }
        val professional = TradeMasterProfessionalSettings.load(context)
        val realized = (0 until history.length()).sumOf { i ->
            history.optJSONObject(i)?.optDouble("pnl") ?: 0.0
        }
        return "حساب آزمایشی مستقل\nوجه نقد قابل‌استفاده: " + IranStockMarketData.formatRial(cash) +
            " ریال\nمطالبات در انتظار تسویه: " + IranStockMarketData.formatRial(pendingValue) +
            " ریال\nارزش خالص موقعیت‌ها: " + IranStockMarketData.formatRial(marketValue) +
            " ریال\nارزش کل: " + IranStockMarketData.formatRial(cash + pendingValue + marketValue) +
            " ریال\nسود/زیان بسته‌شده پس از هزینه‌ها: " + IranStockMarketData.formatRial(realized) +
            " ریال\nموقعیت‌های باز: " + positions.length() +
            "\nمعاملات بسته‌شده: " + history.length() +
            "\nهزینه فرضی خرید: " + (IranPaperExecutionModel.buyFeeRate(context) * 100) +
            "% | فروش: " + (IranPaperExecutionModel.sellFeeRate(context) * 100) +
            "% | لغزش هر سمت: " + (IranPaperExecutionModel.slippageRate(context) * 100) +
            "%\nتسویه فروش: T+2 روز کاری (بدون تعطیلات رسمی)" +
            buildString {
                if (positions.length() > 0) {
                    append("\n\nموقعیت‌های باز:")
                    for (i in 0 until positions.length()) {
                        val p = positions.optJSONObject(i) ?: continue
                        append("\n${p.optString("symbol")} | تعداد ${p.optDouble("qty")} | ورود ")
                        append(IranDateFormatter.format(context, p.optLong("opened_at"), false))
                    }
                }
                if (pending.length() > 0) {
                    append("\n\nمطالبات در انتظار تسویه:")
                    for (i in 0 until pending.length()) {
                        val item = pending.optJSONObject(i) ?: continue
                        append("\n${item.optString("symbol")} | ")
                        append(IranStockMarketData.formatRial(item.optDouble("net_amount")))
                        append(" ریال | موعد ")
                        append(IranDateFormatter.format(context, item.optLong("settles_at"), false))
                    }
                }
                if (history.length() > 0) {
                    append("\n\n۱۰ معامله بسته‌شده اخیر:")
                    val first = maxOf(0, history.length() - 10)
                    for (i in history.length() - 1 downTo first) {
                        val item = history.optJSONObject(i) ?: continue
                        append("\n${item.optString("symbol")} | سود/زیان ")
                        append(IranStockMarketData.formatRial(item.optDouble("pnl")))
                        append(" ریال | تاریخ ")
                        append(IranDateFormatter.format(context, item.optLong("closed_at"), false))
                    }
                }
            }
    }
}
