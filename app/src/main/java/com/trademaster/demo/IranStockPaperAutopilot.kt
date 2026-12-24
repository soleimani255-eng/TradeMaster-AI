package com.trademaster.demo

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.floor
import java.util.concurrent.atomic.AtomicBoolean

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
    private val cycleRunning = AtomicBoolean(false)
    private val cancelRequested = AtomicBoolean(false)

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

        if (!cycleRunning.compareAndSet(false, true)) {
            callback(null, "یک چرخه پایش دیگر در حال اجراست؛ کمی بعد دوباره تلاش کنید.")
            return
        }
        cancelRequested.set(false)
        Thread({
            try {
                val pool = Executors.newFixedThreadPool(4)
                val tasks = symbols.map { symbol ->
                    pool.submit<IranStockTechnicalAnalysis?> {
                        analyzeSymbol(symbol)
                    }
                }
                val analyses = tasks.mapNotNull { task ->
                    try { task.get(75, TimeUnit.SECONDS) } catch (_: Exception) { null }
                }
                pool.shutdownNow()
                if (cancelRequested.get()) throw IllegalStateException("چرخه پایش توسط سیستم یا کاربر متوقف شد.")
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
                    append("این گزارش بر پایه داده‌های روزانه است؛ امتیاز، احتمال سود نیست. معاملات ثبت‌شده فقط شبیه‌سازی‌اند و کارمزدی در این مرحله منظور نشده است.")
                }
                main.post { callback(IranPaperCycleResult(report, analyses, trading.first, trading.second), null) }
            } catch (e: Exception) {
                main.post { callback(null, e.message ?: "اجرای پایش ناموفق بود.") }
            } finally {
                cycleRunning.set(false)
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
            val instrument = matches.firstOrNull { it.symbol.equals(symbol, true) }
                ?: matches.firstOrNull()
                ?: return null
            val quote = await<IranStockQuote> { IranStockMarketData.fetchQuote(instrument.insCode, it) }
            val candles = await<List<IranStockCandle>>(40) {
                IranStockMarketData.fetchDailyHistory(instrument.insCode, 120, it)
            }
            IranStockTechnicalAnalyzer.analyze(instrument, quote, candles)
        } catch (_: Exception) { null }
    }

    fun cancelCurrentCycle() {
        cancelRequested.set(true)
    }

    private fun isPaperEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", false)

    fun enablePaper(context: Context): Boolean {
        val settings = IranPortfolioAutomationStore.load(context)
        if (!settings.settingsSaved) return false
        val current = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val existing = current.getString(LEDGER, null)
        if (existing.isNullOrBlank()) {
            val capital = IranPortfolioManager.summary(context).totalAssets
            if (!capital.isFinite() || capital <= 0.0) return false
            val ledger = JSONObject()
                .put("cash", capital)
                .put("start_equity", capital)
                .put("day", today())
                .put("trades_today", 0)
                .put("positions", JSONArray())
                .put("history", JSONArray())
            if (!current.edit().putString(LEDGER, ledger.toString()).commit()) return false
        }
        val armed = context.getSharedPreferences("iran_portfolio_autopilot_v1", Context.MODE_PRIVATE)
            .edit().putBoolean("emergency_stop", false).commit()
        if (!armed) return false
        val enabled = current.edit().putBoolean("enabled", true).commit()
        if (!enabled) return false
        val scheduled = IranStockPaperScheduler.schedule(context)
        if (!scheduled) {
            current.edit().putBoolean("enabled", false).commit()
            context.getSharedPreferences("iran_portfolio_autopilot_v1", Context.MODE_PRIVATE)
                .edit().putBoolean("emergency_stop", true).commit()
            return false
        }
        return true
    }

    fun disablePaper(context: Context) {
        cancelCurrentCycle()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean("enabled", false).commit()
        IranStockPaperScheduler.cancel(context)
    }

    private fun today(): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    private fun applyPaperRules(
        context: Context,
        analyses: List<IranStockTechnicalAnalysis>,
        settings: IranPortfolioAutomationSettings
    ): Pair<Int, Int> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ledger = JSONObject(prefs.getString(LEDGER, "{}") ?: "{}")
        var cash = ledger.optDouble("cash", 0.0)
        val positions = ledger.optJSONArray("positions") ?: JSONArray()
        val history = ledger.optJSONArray("history") ?: JSONArray()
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
            val canManage = !cancelRequested.get() && isPaperEnabled(context) &&
                !IranPortfolioAutomationStore.load(context).emergencyStop
            val exit = canManage && (price <= stop || price >= target || bearish)
            if (exit && qty > 0.0 && price > 0.0) {
                cash += qty * price
                history.put(JSONObject()
                    .put("symbol", symbol).put("qty", qty).put("entry", entry)
                    .put("exit", price).put("pnl", (price - entry) * qty)
                    .put("closed_at", System.currentTimeMillis()))
                tradesToday++
                closed++
            } else retained.put(p)
        }

        var equity = cash
        for (i in 0 until retained.length()) {
            val p = retained.optJSONObject(i) ?: continue
            equity += p.optDouble("qty") * p.optDouble("last")
        }
        if (ledger.optString("day") != today()) startEquity = equity
        val dailyDrawdown = if (startEquity > 0.0) ((startEquity - equity) / startEquity) * 100.0 else 100.0
        val dailyLimitReached = dailyDrawdown >= settings.dailyLossLimitPercent

        if (!dailyLimitReached && tradesToday < settings.maxDailyTrades &&
            retained.length() < settings.maxConcurrentPositions) {
            for (analysis in analyses.sortedByDescending { it.score }) {
                if (cancelRequested.get() || !isPaperEnabled(context) ||
                    IranPortfolioAutomationStore.load(context).emergencyStop ||
                    tradesToday >= settings.maxDailyTrades ||
                    retained.length() >= settings.maxConcurrentPositions) break
                val symbol = analysis.snapshot.symbol.uppercase(Locale.ROOT)
                if (analysis.baseSignal != "BUY" || analysis.score < 70) continue
                if ((0 until retained.length()).any { retained.optJSONObject(it)?.optString("symbol") == symbol }) continue
                val allow = settings.allowedSymbols.split(',', '،').map { it.trim().uppercase(Locale.ROOT) }
                if (symbol !in allow) continue
                val price = analysis.latestPrice
                val stop = price * 0.965
                val target = price * 1.07
                val sizing = RiskManager.calculate(equity, settings.riskPerTradePercent, price, stop, target)
                    ?: continue
                val maxBySymbol = equity * settings.maxSingleSymbolPercent / 100.0
                val maxTotal = equity * settings.maxCapitalUsagePercent / 100.0
                val used = (0 until retained.length()).sumOf { idx ->
                    val p = retained.optJSONObject(idx) ?: return@sumOf 0.0
                    p.optDouble("qty") * p.optDouble("last")
                }
                val allocation = minOf(sizing.positionValue, maxBySymbol, maxTotal - used, cash)
                val qty = floor(allocation / price)
                if (!qty.isFinite() || qty < 1.0) continue
                val value = qty * price
                cash -= value
                retained.put(JSONObject()
                    .put("symbol", symbol).put("qty", qty).put("entry", price)
                    .put("stop", stop).put("target", target).put("last", price)
                    .put("opened_at", System.currentTimeMillis()))
                tradesToday++
                opened++
            }
        }

        val updated = JSONObject()
            .put("cash", cash)
            .put("start_equity", startEquity)
            .put("day", today())
            .put("trades_today", tradesToday)
            .put("positions", retained)
            .put("history", history)
            .put("daily_loss_limit_reached", dailyLimitReached)
        prefs.edit().putString(LEDGER, updated.toString()).commit()
        return Pair(opened, closed)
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
            p.optDouble("qty") * p.optDouble("last")
        }
        val realized = (0 until history.length()).sumOf { i ->
            history.optJSONObject(i)?.optDouble("pnl") ?: 0.0
        }
        return "حساب آزمایشی مستقل\nوجه نقد: ${IranStockMarketData.formatRial(cash)} ریال\nارزش موقعیت‌ها: ${IranStockMarketData.formatRial(marketValue)} ریال\nارزش کل: ${IranStockMarketData.formatRial(cash + marketValue)} ریال\nسود/زیان بسته‌شده: ${IranStockMarketData.formatRial(realized)} ریال\nموقعیت‌های باز: ${positions.length()}\nمعاملات بسته‌شده: ${history.length()}"
    }
}
